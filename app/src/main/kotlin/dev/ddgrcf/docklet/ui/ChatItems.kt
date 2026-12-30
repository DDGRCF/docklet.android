package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import dev.ddgrcf.docklet.core.store.MessageEntity
import dev.ddgrcf.docklet.vm.OptimisticUserMessage

internal sealed interface ChatItem {
    val key: String
    val contentType: String

    data class Turn(val turn: ChatTurn) : ChatItem {
        override val key: String get() = turn.key
        override val contentType: String get() = when (turn) {
            is ChatTurn.User -> "user_turn"
            is ChatTurn.Assistant -> "assistant_turn"
            is ChatTurn.SystemEvent -> "system_event_turn"
        }
    }

    // 仅标记位置，草稿正文变化不重建列表。
    data object Live : ChatItem {
        override val key = "streaming-assistant-draft"
        override val contentType = "streaming_turn"
    }

    data class Optimistic(val message: OptimisticUserMessage) : ChatItem {
        override val key: String get() = "opt-${message.id}"
        override val contentType: String get() = "opt_user_turn"
    }
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat get() = DateTimeFormatter.ofPattern(tr(R.string.docklet_mmm_d_hh_mm))
private val yearFormat get() = DateTimeFormatter.ofPattern(tr(R.string.docklet_mmm_d_yyyy_hh_mm))

internal fun chatTimeLabel(previousMs: Long?, currentMs: Long, zone: ZoneId, today: LocalDate): String? {
    if (currentMs <= 0) return null
    val current = Instant.ofEpochMilli(currentMs).atZone(zone)
    val date = current.toLocalDate()
    if (previousMs != null && previousMs > 0) {
        if (currentMs <= previousMs) return null
        if (currentMs - previousMs < 30 * 60_000L &&
            Instant.ofEpochMilli(previousMs).atZone(zone).toLocalDate() == date
        ) return null
    }
    return when {
        date == today -> current.format(clockFormat)
        date == today.minusDays(1) -> tr(R.string.docklet_yesterday) + current.format(clockFormat)
        date.year == today.year -> current.format(dateFormat)
        else -> current.format(yearFormat)
    }
}

// 只查询当前可见项。助手回合可能包含很多条工具消息，间隔从最后一条算起。
internal fun ChatItem.timeMs(messages: List<MessageEntity>, end: Boolean): Long = when (this) {
    ChatItem.Live -> 0L
    is ChatItem.Optimistic -> message.createdMs
    is ChatItem.Turn -> {
        val seq = if (end) turn.lastSeq else turn.seq
        messages.getOrNull(messages.binarySearchBy(seq) { it.seq })?.createdMs ?: 0L
    }
}

/**
 * Merges committed turns with prompts that have not reached the bridge yet.
 *
 * A growing assistant turn cannot move a new prompt above already visible work.
 * Only the beginning of a distinct turn can carry it below the pending prompt.
 */
internal fun buildChatItems(
    turns: List<ChatTurn>,
    optimistic: List<OptimisticUserMessage>,
    standalone: Boolean = false,
): List<ChatItem> {
    val out = ArrayList<ChatItem>(turns.size + optimistic.size + if (standalone) 1 else 0)
    var oi = 0
    // 后发的插话仍属于当前轮，显式排队的消息始终排在当前草稿之后。
    val ordered = optimistic.sortedBy { it.queued }
    val queuedStart = ordered.indexOfFirst { it.queued }.let { if (it < 0) optimistic.size else it }
    for (turn in turns) {
        // afterSeq == 0 means "nothing cached yet when this was queued" — the anchor is unknown, so
        // it stays at the tail instead of jumping above a transcript that loaded afterwards.
        while (oi < queuedStart && ordered[oi].afterSeq in 1 until turn.seq) {
            out += ChatItem.Optimistic(ordered[oi])
            oi++
        }
        out += ChatItem.Turn(turn)
    }
    while (oi < queuedStart) out += ChatItem.Optimistic(ordered[oi++])
    if (standalone) out += ChatItem.Live
    while (oi < optimistic.size) {
        out += ChatItem.Optimistic(ordered[oi])
        oi++
    }
    return out
}

/** 每轮只镜像一个头像。排队和系统事件不换轮，已发出的提问立即让旧回复静止。 */
internal fun latestReplyAvatarKey(
    items: List<ChatItem>,
    standaloneReply: Boolean,
    ownerSeq: Long,
): String? {
    for (index in items.indices.reversed()) {
        when (val item = items[index]) {
            // 等待首个字时只有提示行。工具调用之间的短暂等待仍可沿用本轮助手头像。
            ChatItem.Live -> if (standaloneReply) return item.key
            is ChatItem.Optimistic -> if (!item.message.queued) return null
            is ChatItem.Turn -> when (val turn = item.turn) {
                is ChatTurn.User -> return null
                is ChatTurn.Assistant -> return turn.key.takeIf { ownerSeq <= turn.lastSeq }
                is ChatTurn.SystemEvent -> continue
            }
        }
    }
    return null
}

internal fun turnMediaIds(turn: ChatTurn): List<String> = when (turn) {
    is ChatTurn.User -> turn.mediaParts.map { it.mediaId }
    is ChatTurn.Assistant -> turn.mediaParts.map { it.mediaId }
    is ChatTurn.SystemEvent -> emptyList()
}
