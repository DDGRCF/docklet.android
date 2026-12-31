package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.core.store.MessageEntity
import dev.ddgrcf.docklet.data.UiPart
import dev.ddgrcf.docklet.data.compactionTail
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.CompactSessionResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun compactInstructions(input: String): String? {
    val text = input.trim()
    val command = "/compact"
    if (!text.startsWith(command, ignoreCase = true) || text.getOrNull(command.length)?.isWhitespace() == false) return null
    return text.drop(command.length).trim()
}

/** 受理回执、运行状态和消息事件可能以不同顺序抵达。已收到事件时由事件决定进度。 */
internal class CompactionController(
    private val scope: CoroutineScope,
    private val route: () -> SessionRoute,
    private val config: StateFlow<SessionConfigUi?>,
    private val messages: StateFlow<List<MessageEntity>?>,
    private val decode: (String) -> List<UiPart>,
    private val awaitResume: suspend () -> String?,
    private val request: suspend (String, String, String) -> CompactSessionResponse,
    private val toast: MutableStateFlow<String?>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val cachedMessages get() = messages.value.orEmpty()
    private val _compactingInFlight = MutableStateFlow(false)
    val isCompacting: StateFlow<Boolean> = combine(_compactingInFlight, messages, config) { inFlight, msgs, cfg ->
        inFlight || (cfg?.isRunning == true && isCompactingTail(msgs.orEmpty()))
    }.stateIn(scope, SharingStarted.Eagerly, false)
    private var compactGuardUntilMs: Long = 0L
    private var compactSawRunning: Boolean = false
    private var compactRequestJob: Job? = null
    private var lastStaleCompactRefreshSeq: Long = 0L
    private var generation = 0L

    val suppressPlaceholder get() = _compactingInFlight.value || isCompactingTail()

    fun reset() {
        generation++
        compactRequestJob?.cancel()
        compactRequestJob = null
        clearCompaction()
        lastStaleCompactRefreshSeq = 0L
    }

    /** 同一条卡住的开始消息至多补拉一次。 */
    fun shouldRefreshTail(running: Boolean): Boolean {
        if (running) {
            if (_compactingInFlight.value) compactSawRunning = true
            return false
        }
        val time = now()
        if (_compactingInFlight.value && (compactSawRunning || time >= compactGuardUntilMs)) clearCompaction()
        if (_compactingInFlight.value || time < compactGuardUntilMs) return false
        val seq = pendingCompactTailSeq() ?: return false
        if (seq == lastStaleCompactRefreshSeq) return false
        lastStaleCompactRefreshSeq = seq
        return true
    }

    fun startFromEvent(seq: Long, conversation: String, id: String): Boolean {
        val cached = cachedMessages.lastOrNull { it.seq == seq }
        if (cached != null && cached.convId == conversation && cached.messageId == id &&
            cached.role == "ROLE_SYSTEM" && decode(cached.partsJson).any {
                it is UiPart.SystemEvent && (it.kind == "compact_completed" || it.kind == "compact_failed")
            }
        ) return false
        _compactingInFlight.value = true
        compactSawRunning = true
        compactGuardUntilMs = 0L
        return true
    }

    fun finishFromEvent() {
        // 完成消息可能先于空闲配置到达，两帧之间不补出“思考中”。
        compactGuardUntilMs = 0L
        compactSawRunning = _compactingInFlight.value && config.value?.isRunning == true
        _compactingInFlight.value = compactSawRunning
    }

    private fun isCompactingTail(msgs: List<MessageEntity> = cachedMessages): Boolean {
        return pendingCompactTailSeq(msgs) != null
    }

    private fun pendingCompactTailSeq(msgs: List<MessageEntity> = cachedMessages): Long? =
        compactionTail(msgs, decode)?.takeIf { it.second == "compact_started" }?.first

    private fun isJustCompactedTail(): Boolean =
        compactionTail(cachedMessages, decode)?.second == "compact_completed"

    private fun clearCompaction() {
        _compactingInFlight.value = false
        compactGuardUntilMs = 0L
        compactSawRunning = false
    }

    private fun supportedConfig(sid: String): SessionConfigUi? =
        config.value?.takeIf { it.sessionId == sid && it.supportsCompact }

    fun compact(instructions: String) {
        val owner = route()
        val bridgeId = owner.bridge
        if (bridgeId.isBlank() || owner.session.isBlank()) return
        if (supportedConfig(owner.session) == null) {
            toast.value = tr(R.string.docklet_compact_unavailable)
            return
        }
        if (_compactingInFlight.value || (isCompactingTail() && config.value?.isRunning != false)) {
            toast.value = tr(R.string.docklet_compacting_context_please_wait)
            return
        }
        if (config.value?.isRunning == true) {
            toast.value = tr(R.string.docklet_session_is_running_a_task_wait)
            return
        }
        val trimmed = instructions.trim()
        if (trimmed.isEmpty() && isJustCompactedTail()) {
            toast.value = tr(R.string.docklet_context_already_compacted_no_need_to)
            return
        }
        val operation = ++generation
        fun stillCurrent(): Boolean {
            val active = route()
            return active.bridge == bridgeId && active.session == owner.session &&
                active.activeConversation == owner.activeConversation
        }
        _compactingInFlight.value = true
        compactSawRunning = false
        compactGuardUntilMs = now() + 5_000L
        compactRequestJob?.cancel()
        compactRequestJob = scope.launch {
            val targetSid = awaitResume()
            if (operation != generation) return@launch
            if (targetSid == null || targetSid != owner.session || !stillCurrent()) {
                clearCompaction()
                return@launch
            }
            val current = supportedConfig(targetSid)
            if (current == null || current.isRunning) {
                clearCompaction()
                toast.value = if (current == null) tr(R.string.docklet_compact_unavailable)
                    else tr(R.string.docklet_session_is_running_a_task_wait)
                return@launch
            }
            val result = runCatchingNonCancel { request(bridgeId, targetSid, trimmed) }
            // 专用请求以进度事件为准。命令可能先回到空闲，仍要显示转交结果。
            if (operation != generation || (!current.compactViaCommand && compactGuardUntilMs == 0L)) return@launch
            if (!stillCurrent()) {
                clearCompaction()
                return@launch
            }
            val resp = result.getOrElse { err ->
                clearCompaction()
                toast.value = err.message ?: tr(R.string.docklet_context_compaction_failed)
                return@launch
            }
            if (!resp.started) {
                clearCompaction()
                toast.value = resp.status.ifBlank { tr(R.string.docklet_could_not_start_context_compaction_try) }
            } else if (current.compactViaCommand || resp.status == "compact_forwarded") {
                // 转交回执不能证明压缩成功，部分 Agent 也不会发出结束事件。
                clearCompaction()
                toast.value = tr(R.string.docklet_compact_forwarded)
            }
        }
    }
}
