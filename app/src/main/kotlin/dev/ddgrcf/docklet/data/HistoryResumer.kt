package dev.ddgrcf.docklet.data

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.core.protocol.RpcRemoteException
import dev.ddgrcf.docklet.proto.v1.ErrorCode
import dev.ddgrcf.docklet.proto.v1.Backend
import dev.ddgrcf.docklet.proto.v1.Conversation
import dev.ddgrcf.docklet.proto.v1.Session
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 只接受工作站本次清单中明确保留、已有原生绑定的单聊。旧缓存不能自行恢复。 */
internal fun Session.previousChat(): Pair<String, String>? {
    val bound = conversation ?: return null
    if (live || group_managed || backend != Backend.BACKEND_RPC || !bound.resumable ||
        id.isBlank() || id.startsWith("desktop:") || tool.isBlank() || tool == "shell" ||
        bound.provider != tool || bound.id.isBlank() || bound.id.startsWith("_pending_")
    ) return null
    return id to bound.id
}

/** 串行化同一工作站、工具、对话的挂接与恢复，避免并发点击重复启动。 */
internal class HistoryResumer {
    private val locks = Array(64) { Mutex() }

    suspend fun <T> resume(
        bridgeId: String,
        tool: String,
        conversationId: String,
        attach: suspend () -> T,
        restore: suspend () -> T,
        onRestored: () -> Unit = {},
    ): T {
        require(bridgeId.isNotBlank() && tool.isNotBlank() && conversationId.isNotBlank() && tool != "shell") {
            tr(R.string.docklet_missing_session_details_for_recovery)
        }
        val key = (bridgeId.hashCode() * 31 + tool.hashCode()) * 31 + conversationId.hashCode()
        return locks[key and (locks.size - 1)].withLock {
            try {
                attach()
            } catch (error: RpcRemoteException) {
                // 仅检查挂接响应的协议码。恢复自身的错误必须交回上层，不能降级为空白对话。
                if (error.codeName != ErrorCode.ERROR_CODE_NOT_FOUND.name) throw error
                restore().also { onRestored() }
            }
        }
    }
}

/** 恢复成功即绑定原对话，空会话没有首条消息可用来补齐编号。不能把新实例按临时 SID 分组。 */
internal fun Session.bindRestoredConversation(expectedTool: String, requested: String): Session {
    val current = conversation
    val reported = current?.id.orEmpty()
    val provider = current?.provider.orEmpty()
    check(tool == expectedTool && tool.isNotBlank() && id.isNotBlank() && requested.isNotBlank() &&
        (reported.isBlank() || reported == requested) &&
        (provider.isBlank() || provider == tool)
    ) { tr(R.string.docklet_the_returned_session_does_not_match) }
    if (reported == requested) return this
    return copy(conversation = Conversation(id = requested, provider = tool, resumable = true))
}

internal fun normalizeToolKey(tool: String): String =
    tool.trim().lowercase().let { if (it == "agy") "antigravity" else it }

/** 只交接由 Bridge 从聊天启动的终端。Pi 的真实对话号由终端扩展报告。 */
internal data class TerminalReturn(val tool: String, val sid: String, val conversation: String) {
    val capability get() = if (tool == "pi") "pi_terminal_return_v1" else "terminal_return_v1"

    fun accepts(session: Session): Boolean {
        val actual = session.conversation?.id.orEmpty()
        return session.live && session.backend == Backend.BACKEND_RPC && session.tool == tool &&
            session.id.isNotBlank() && session.id != sid && actual.isNotBlank() &&
            (tool == "pi" || actual == conversation)
    }
}

internal fun terminalReturn(tool: String, sid: String, conversation: String, backend: Backend?): TerminalReturn? {
    if (backend == Backend.BACKEND_RPC) return null
    if (sid.isBlank() || sid.startsWith("desktop:") || sid.startsWith("_resume_")) return null
    if (tool == "pi") return TerminalReturn(tool, sid, "")
    if (conversation.isBlank() || conversation.startsWith("_pending_")) return null
    return when (tool) {
        "codex" -> if (backend == Backend.BACKEND_CONPTY) TerminalReturn(tool, sid, conversation) else null
        "agy" -> TerminalReturn("antigravity", sid, conversation)
        "antigravity", "opencode", "devin", "grok", "claude", "omp" -> TerminalReturn(tool, sid, conversation)
        else -> null
    }
}

/** 新终端由工作站分配 SID。Codex 只有 ConPTY 独占交接可以更换 SID，且必须绑定原对话。 */
internal fun Session.matchesTerminalHandoff(sourceSid: String, sourceTool: String, sourceConv: String): Boolean {
    if (!live || id.isBlank() || id == sourceSid || normalizeToolKey(tool) != normalizeToolKey(sourceTool)) return false
    if (backend != Backend.BACKEND_CONPTY && backend != Backend.BACKEND_TMUX && backend != Backend.BACKEND_ZELLIJ) return false
    if (normalizeToolKey(tool) != "codex") return true
    val bound = conversation?.id?.takeIf { it.isNotBlank() } ?: return false
    return backend == Backend.BACKEND_CONPTY && bound == sourceConv && !bound.startsWith("_pending_")
}
