package dev.ddgrcf.docklet.data

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.core.relay.RelaySocketManager
import dev.ddgrcf.docklet.core.store.HistoryMerge
import dev.ddgrcf.docklet.core.store.MessageEntity
import dev.ddgrcf.docklet.core.store.DockletDatabase
import dev.ddgrcf.docklet.proto.v1.Frame
import dev.ddgrcf.docklet.proto.v1.GetMessagesRequest
import dev.ddgrcf.docklet.proto.v1.GetMessagesResponse
import dev.ddgrcf.docklet.proto.v1.Message
import dev.ddgrcf.docklet.proto.v1.MessageAnchor
import dev.ddgrcf.docklet.proto.v1.ResetReason
import dev.ddgrcf.docklet.util.ChatTrace
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun compactionTail(
    rows: List<MessageEntity>,
    decode: (String) -> List<UiPart>,
): Pair<Long, String>? {
    val row = rows.lastOrNull()?.takeIf { it.role == "ROLE_SYSTEM" } ?: return null
    val event = decode(row.partsJson).filterIsInstance<UiPart.SystemEvent>().firstOrNull() ?: return null
    return row.seq to event.kind
}

/** 唯一的历史分页和实时消息入库入口。每个会话的历史请求串行，推送独立写入。 */
internal class TranscriptRepository(
    private val db: DockletDatabase,
    private val json: Json,
    private val request: suspend (String, (Long) -> Frame) -> Frame,
) {
    constructor(db: DockletDatabase, socket: RelaySocketManager, json: Json) :
        this(db, json, { bridge, build -> socket.request(bridge, build = build) })

    companion object {
        /** Enough to paint the tail of a conversation without downloading all of it. */
        const val FIRST_PAGE_LIMIT: Int = 40
        const val FULL_PAGE_LIMIT: Int = 500
    }

    /** Re-home cached rows after the provider conversation id becomes known. */
    suspend fun rebindConversation(bridgeId: String, sid: String, fromConvId: String, toConvId: String) {
        if (fromConvId.isBlank() || toConvId.isBlank() || fromConvId == toConvId) return
        val before = runCatching { db.messageDao().convIdsForSid(bridgeId, sid) }.getOrDefault(emptyList())
        db.messageDao().rebindConversation(bridgeId, sid, fromConvId, toConvId)
        val after = runCatching { db.messageDao().convIdsForSid(bridgeId, sid) }.getOrDefault(emptyList())
        ChatTrace.i(
            "repo.rebind",
            "bridge=${bridgeId.take(8)} sid=$sid from=$fromConvId to=$toConvId convsBefore=$before convsAfter=$after",
        )
        if (after.size > 1) {
            ChatTrace.w(
                "repo.rebind",
                "sid=$sid still spans ${after.size} conversations after rebind: $after — rows under a " +
                    "conversation this session no longer owns will not be shown",
            )
        }
    }

    // 旧缓存的最大序号可能高于实时推送，单看最大行的快照无法发现中途写入。
    private class SyncSlot {
        val history = Mutex()
        val writes = Mutex()
        var watching: Pair<String, String>? = null
        var pushedThrough = 0L
    }

    private val slots = Array(64) { SyncSlot() }
    private fun slot(bridge: String, conv: String) =
        slots[(bridge.hashCode() * 31 + conv.hashCode()) and slots.lastIndex]

    /**
     * Pulls the conversation tail.
     *
     * The first sync of a long transcript sends no cursor at all so the bridge answers with the
     * newest [FIRST_PAGE_LIMIT] messages; that is enough to paint the screen and costs a fraction
     * of downloading history nobody has scrolled to yet. Later syncs ask for everything after the
     * highest cached seq.
     */
    suspend fun fetchMessages(
        bridgeId: String,
        tool: String,
        convId: String,
        sid: String = "",
        forceTailRefresh: Boolean = false,
        replaceTail: Boolean = false,
    ): Boolean {
        val queued = System.nanoTime()
        val slot = slot(bridgeId, convId)
        return slot.history.withLock {
            val start = System.nanoTime()
            try {
                slot.writes.withLock {
                    slot.watching = bridgeId to convId
                    slot.pushedThrough = 0L
                }
                fetchWindow(bridgeId, tool, convId, sid, forceTailRefresh, replaceTail)
            } finally {
                ChatTrace.i(
                    "history.timing",
                    "reset=$replaceTail force=$forceTailRefresh waitMs=${(start - queued) / 1_000_000} " +
                        "fetchMs=${(System.nanoTime() - start) / 1_000_000}",
                )
            }
        }
    }

    private suspend fun fetchWindow(
        bridgeId: String, tool: String, convId: String, sid: String,
        forceTailRefresh: Boolean, replaceTail: Boolean,
    ): Boolean {
        val snapshot = db.messageDao().latestMessages(bridgeId, convId, 1).firstOrNull()
        val cachedMax = snapshot?.seq ?: 0L
        // 协议要求正向游标携带有效锚点。没有原生 ID 时直接校验尾页。
        val tailPage = snapshot?.messageId.isNullOrBlank() || replaceTail
        // Overlap one record in the existing request. Zero would switch to a tail page.
        var after = if (tailPage) 0L else (cachedMax - 1L).coerceAtLeast(1L)
        var pendingCompactSeq: Long? = null
        if (!tailPage) {
            val gap = db.messageDao().firstTailGap(bridgeId, convId, cachedMax)
            if (gap != null) after = minOf(after, gap)
            if (forceTailRefresh) after = minOf(after, (cachedMax - 40L).coerceAtLeast(1L))
            // Re-fetch any trailing messages still marked RUNNING/PENDING locally, or any
            // unsettled compact_started system event (rewritten in place at the same seq by
            // the bridge on completion/failure), so stale spinners overwrite on re-entry.
            val recentTail = db.messageDao().latestMessages(bridgeId, convId, 40).asReversed()
            val earliestRunningSeq = recentTail.firstOrNull { entity ->
                entity.partsJson.contains("TOOL_CALL_STATUS_RUNNING") ||
                    entity.partsJson.contains("TOOL_CALL_STATUS_PENDING") ||
                    entity.partsJson.contains("compact_started")
            }?.seq
            if (earliestRunningSeq != null) {
                after = minOf(after, (earliestRunningSeq - 1L).coerceAtLeast(0L))
            }
            pendingCompactSeq = db.messageDao().earliestPendingCompactSeq(bridgeId, convId)
            if (pendingCompactSeq != null && cachedMax - pendingCompactSeq < FULL_PAGE_LIMIT) {
                after = minOf(after, (pendingCompactSeq - 1L).coerceAtLeast(0L))
            }
        }
        val dao = db.messageDao()
        var cursor = after
        var base = cachedMax
        var expectedTail = snapshot
        var replacing = replaceTail || (tailPage && snapshot != null)
        while (true) {
            val body = request(bridgeId) { id ->
                Frame(id = id, get_messages = GetMessagesRequest(
                    tool = tool, conversation_id = convId,
                    after_seq = cursor.takeIf { it > 0 },
                    before_seq = 0L.takeIf { cursor == 0L },
                    anchor = expectedTail?.takeIf { !replacing && it.messageId.isNotBlank() }
                        ?.let { MessageAnchor(seq = it.seq, message_id = it.messageId) },
                    limit = if (tailPage || replacing) FIRST_PAGE_LIMIT else FULL_PAGE_LIMIT,
                ))
            }.messages ?: error(tr(R.string.docklet_missing_message_history_response))
            if (body.reset_reason != ResetReason.RESET_REASON_NONE) {
                ChatTrace.w("history.reset", "conv=$convId reason=server cached=$cachedMax cursor=$cursor")
                check(!replacing) { tr(R.string.docklet_the_host_is_rebuilding_history) }
                replacing = true
                cursor = 0
                continue
            }
            val rows = withContext(Dispatchers.Default) {
                body.messages.map { it.toEntity(bridgeId, convId, sid) }
            }
            if (!replacing && snapshot != null && cursor in 1 until cachedMax) {
                val anchor = rows.firstOrNull { it.seq == cachedMax }
                if ((anchor != null && historyAnchorChanged(snapshot, anchor)) ||
                    (anchor == null && !body.has_more && pendingCompactSeq == null)
                ) {
                    ChatTrace.w("history.reset", "conv=$convId reason=anchor cached=$cachedMax cursor=$cursor remote=${rows.lastOrNull()?.seq}")
                    // Fetch a valid tail before replacing anything. mergeHistoryPage
                    // rejects this replacement if a live push won the race.
                    replacing = true
                    cursor = 0
                    continue
                }
            }
            val high = rows.maxOfOrNull { it.seq }
            if (replacing && body.latest_seq > 0L) {
                check(high == body.latest_seq) { tr(R.string.docklet_history_is_incomplete_local_messages_were) }
            }
            val prune = when {
                replacing || tailPage || body.has_more -> null
                high != null && high < base && pendingCompactSeq != null && high < pendingCompactSeq -> high
                high == null && pendingCompactSeq != null && cursor < base -> cursor
                else -> null
            }
            val merge = if (replacing && high != null && high < base) {
                val verified = verifyShortTail(bridgeId, tool, convId, expectedTail, body)
                val slot = slot(bridgeId, convId)
                slot.writes.withLock {
                    val confirmed = verified && slot.pushedThrough <= high
                    ChatTrace.i("history.reset", "conv=$convId cached=$base remote=$high pushed=${slot.pushedThrough} confirmed=$confirmed")
                    if (!confirmed) HistoryMerge.REJECTED
                    else dao.mergeHistoryPage(bridgeId, convId, base, rows, true, null, expectedTail, high)
                }
            } else dao.mergeHistoryPage(bridgeId, convId, base, rows, replacing, prune, expectedTail)
            if (merge == HistoryMerge.UNCHANGED) return false
            val applied = merge == HistoryMerge.APPLIED
            if (replacing || !applied || rows.any { it.seq > base }) {
                ChatTrace.i("history.merge", "conv=$convId cursor=$cursor first=${rows.firstOrNull()?.seq} last=$high reset=$replacing applied=$applied")
            }
            check(applied || (!replacing && prune == null)) { tr(R.string.docklet_history_has_not_synced_yet_local) }
            ChatTrace.d("repo.fetch", "conv=$convId after=$cursor rows=${rows.size} reset=$replacing more=${body.has_more} applied=$applied")
            // after_seq=0 返回最新一页，has_more 指向更早历史。正向增量则必须追完后续页。
            if (cursor == 0L || !body.has_more || replacing) return applied && (replacing || prune != null)
            check(high != null && high > cursor) { tr(R.string.docklet_the_message_cursor_did_not_advance) }
            cursor = high
            if (high >= base) expectedTail = rows.last { it.seq == high }
            base = maxOf(base, high)
        }
    }

    // 旧尾部序号作为游标。优先验证新尾页中的锚点，Bridge 只需返回越界状态。
    // 整页均无原生 ID 时，用旧锚点要求 Bridge 明确报告改写，并逐条对照返回的尾页。
    private suspend fun verifyShortTail(
        bridge: String, tool: String, conv: String, previous: MessageEntity?, page: GetMessagesResponse,
    ): Boolean {
        val messages = page.messages
        if (previous == null || page.latest_seq <= 0 || page.latest_seq != messages.lastOrNull()?.seq ||
            messages.zipWithNext().any { (a, b) -> a.seq + 1 != b.seq }
        ) return false
        val known = messages.lastOrNull { it.id.isNotBlank() }
        val anchor = when {
            known != null -> MessageAnchor(seq = known.seq, message_id = known.id)
            previous.messageId.isNotBlank() -> MessageAnchor(seq = previous.seq, message_id = previous.messageId)
            else -> return false
        }
        val proof = request(bridge) { id ->
            Frame(id = id, get_messages = GetMessagesRequest(
                tool = tool, conversation_id = conv, after_seq = previous.seq, anchor = anchor,
                limit = if (known != null) 1 else FIRST_PAGE_LIMIT,
            ))
        }.messages ?: return false
        if (proof.latest_seq != page.latest_seq) return false
        return if (known != null) {
            proof.reset_reason == ResetReason.RESET_REASON_CURSOR_AHEAD && proof.messages.isEmpty() && !proof.has_more
        } else {
            proof.reset_reason == ResetReason.RESET_REASON_HISTORY_REWRITE &&
                proof.messages == messages && proof.has_more == page.has_more
        }
    }

    /** Backfills one older page so scrolling up does not require the whole transcript up front. */
    suspend fun fetchOlderMessages(
        bridgeId: String,
        tool: String,
        convId: String,
        sid: String = "",
        limit: Int = FIRST_PAGE_LIMIT,
    ): Boolean {
        val oldest = db.messageDao().minSeq(bridgeId, convId)
        if (oldest == null || oldest <= 1L) return false
        val tail = db.messageDao().latestMessages(bridgeId, convId, 1).firstOrNull() ?: return false
        if (tail.messageId.isBlank()) return false
        val resp = request(bridgeId) { id ->
            Frame(
                id = id,
                get_messages = GetMessagesRequest(
                    tool = tool,
                    conversation_id = convId,
                    before_seq = oldest,
                    anchor = MessageAnchor(seq = tail.seq, message_id = tail.messageId),
                    limit = limit,
                ),
            )
        }
        val body = resp.messages ?: return false
        if (body.reset_reason != ResetReason.RESET_REASON_NONE) {
            fetchMessages(bridgeId, tool, convId, sid, replaceTail = true)
            return false
        }
        if (body.messages.isEmpty()) {
            ChatTrace.d("repo.older", "conv=$convId before=$oldest: no older page")
            return false
        }
        db.messageDao().insertMissing(withContext(Dispatchers.Default) { body.messages.map { it.toEntity(bridgeId, convId, sid) } })
        ChatTrace.i(
            "repo.older",
            "conv=$convId before=$oldest added=${body.messages.size} " +
                "seqRange=${body.messages.minOf { it.seq }}..${body.messages.maxOf { it.seq }}",
        )
        return true
    }

    suspend fun saveIncomingMessages(bridgeId: String, convId: String, sid: String = "", msgs: List<Message>) {
        if (convId.isBlank() || msgs.isEmpty()) return
        val owners = runCatching { db.messageDao().sidsForConv(bridgeId, convId) }.getOrDefault(emptyList())
        if (owners.isNotEmpty() && sid.isNotBlank() && owners.any { it != sid }) {
            // Two sessions writing the same conversation id is the exact shape of chat cross-talk:
            // whichever screen is bound to this conv renders the other session's rows.
            ChatTrace.w(
                "repo.incoming",
                "conv=$convId written by sid=$sid but already owned by $owners — " +
                    "seqs=${msgs.map { it.seq }}",
            )
        }
        val rows = msgs.map { it.toEntity(bridgeId, convId, sid) }
        val hasCompactStart = msgs.any { msg -> msg.parts.any { it.system_event?.kind == "compact_started" } }
        val slot = slot(bridgeId, convId)
        slot.writes.withLock {
            if (slot.watching == (bridgeId to convId)) {
                slot.pushedThrough = maxOf(slot.pushedThrough, rows.maxOf { it.seq })
            }
            if (hasCompactStart || (rows.size > 1 && owners.isNotEmpty())) {
                db.messageDao().saveChanged(bridgeId, convId, rows)
            } else {
                db.messageDao().upsertAll(rows)
            }
        }
        ChatTrace.i(
            "repo.incoming",
            "bridge=${bridgeId.take(8)} sid=$sid conv=$convId n=${msgs.size} " +
                "seq=${msgs.first().seq}..${msgs.last().seq} users=${msgs.count { it.role.name == "ROLE_USER" }} " +
                "texts=${msgs.count { m -> m.parts.any { it.text != null } }} tools=${msgs.count { m -> m.parts.any { it.tool_call != null } }}",
        )
    }

    suspend fun resetMessages(bridgeId: String, convId: String) {
        if (convId.isBlank()) return
        ChatTrace.i("repo.reset", "bridge=${bridgeId.take(8)} conv=$convId")
        db.messageDao().resetMessages(bridgeId, convId)
    }

    private fun Message.toEntity(bridgeId: String, convId: String, sid: String = ""): MessageEntity {
        val uiParts = parts.mapNotNull { p ->
            when {
                p.text != null -> UiPart.Text(p.text!!.text)
                p.thinking != null -> UiPart.Thinking(p.thinking!!.text)
                p.tool_call != null -> {
                    val tc = p.tool_call!!
                    UiPart.ToolCall(tc.call_id, tc.name, tc.input_json, tc.status.name)
                }
                p.tool_result != null -> {
                    val tr = p.tool_result!!
                    UiPart.ToolResult(tr.call_id, tr.output, tr.is_error, tr.truncated)
                }
                p.system_event != null -> {
                    val se = p.system_event!!
                    UiPart.SystemEvent(
                        kind = se.kind,
                        title = se.title,
                        detail = se.detail,
                        isError = se.is_error,
                    )
                }
                p.media != null -> p.media!!.toUiMedia()
                else -> null
            }
        }
        return MessageEntity(
            bridgeId = bridgeId,
            convId = convId,
            seq = seq,
            role = role.name,
            messageId = id,
            partsJson = json.encodeToString(uiParts),
            createdMs = created_unix_ms,
            model = model.ifEmpty { null },
            sid = sid,
        )
    }

}

internal fun dev.ddgrcf.docklet.proto.v1.MediaPart.toUiMedia(): UiPart.Media {
    val mp = this
    val thumb = mp.thumbnail.toByteArray()
    val thumbB64 = if (thumb.isNotEmpty()) Base64.getEncoder().encodeToString(thumb) else null
    val shaHex = mp.sha256_plain.toByteArray().joinToString("") { "%02x".format(it) }
    val extLower = mp.filename.substringAfterLast('.', "").lowercase()
    val mimeLower = mp.mime_type.lowercase()
    val kindStr = when (mp.kind.name) {
        "MEDIA_KIND_IMAGE" -> "image"
        "MEDIA_KIND_VIDEO" -> "video"
        "MEDIA_KIND_AUDIO" -> "audio"
        else -> if (mimeLower.startsWith("image/") || extLower in setOf("png", "jpg", "jpeg", "webp", "gif")) {
            "image"
        } else {
            "file"
        }
    }
    return UiPart.Media(
        mediaId = mp.media_id,
        kind = kindStr,
        mimeType = mp.mime_type,
        name = mp.filename,
        sizeBytes = mp.size_bytes,
        width = mp.width,
        height = mp.height,
        durationMs = mp.duration_ms,
        thumbnailB64 = thumbB64,
        sha256Hex = shaHex,
        path = mp.path,
    )
}
