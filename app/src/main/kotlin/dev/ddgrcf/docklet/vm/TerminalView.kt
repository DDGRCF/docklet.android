package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.proto.v1.Backend
import dev.ddgrcf.docklet.proto.v1.Session
import dev.ddgrcf.docklet.proto.v1.Stream

/** 共享单聊在原 SID 上添加终端，其他受管工具仍需先交接进程。 */
internal fun supportsLiveTerminal(tool: String) = tool == "codex"

internal enum class HandoffBlocker { RUNNING, APPROVAL, INPUT }

/** 只看本轮的明确状态。终端首帧、重绘和其他事件均不能证明任务仍在执行。 */
internal fun handoffBlocker(
    draft: StreamingMessageState,
    config: SessionConfigUi?,
    pending: List<RuntimeRequestUi>,
): HandoffBlocker? = when {
    pending.any { it.kind == RuntimeRequestKindUi.APPROVAL } -> HandoffBlocker.APPROVAL
    pending.any { it.kind == RuntimeRequestKindUi.USER_INPUT && it.blocking } -> HandoffBlocker.INPUT
    draft.active || config?.isRunning == true -> HandoffBlocker.RUNNING
    else -> null
}

internal fun sessionStreams(
    tool: String,
    rpc: Boolean,
    structured: Boolean,
    livePty: Boolean,
    mode: SessionViewMode,
): List<Stream> = when {
    rpc && (mode != SessionViewMode.TERMINAL || !supportsLiveTerminal(tool)) ->
        listOf(Stream.STREAM_MESSAGES)
    mode == SessionViewMode.TERMINAL && (rpc || structured) ->
        listOf(Stream.STREAM_PTY, Stream.STREAM_MESSAGES)
    mode == SessionViewMode.TERMINAL || !structured -> listOf(Stream.STREAM_PTY)
    livePty -> listOf(Stream.STREAM_SCREEN, Stream.STREAM_MESSAGES)
    else -> listOf(Stream.STREAM_MESSAGES)
}

internal fun Session?.matchesTerminalView(sid: String, tool: String, conversation: String): Boolean {
    if (this == null || id != sid || this.tool != tool || !live || backend != Backend.BACKEND_RPC) return false
    val bound = this.conversation?.id?.takeIf { it.isNotBlank() } ?: return false
    return conversation.isBlank() || conversation.startsWith("_pending_") || conversation == bound
}
