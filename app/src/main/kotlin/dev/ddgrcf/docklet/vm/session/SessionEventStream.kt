package dev.ddgrcf.docklet.vm.session

import dev.ddgrcf.docklet.core.relay.PeerFrameEvent
import dev.ddgrcf.docklet.proto.v1.PresenceSource
import dev.ddgrcf.docklet.proto.v1.SessionEvent
import dev.ddgrcf.docklet.util.ChatTrace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/** 同步分发帧，避免同一订阅内的消息、草稿和审批相互超车。恢复后 sid 可能改变。 */
internal class SessionEventStream(
    private val cursor: SubscriptionCursor,
    private val activeSession: () -> String,
    private val closed: () -> Boolean,
    private val onTyping: (Boolean) -> Unit,
    private val onActivity: () -> Unit,
    private val resetEvents: () -> Unit,
    private val startSnapshot: () -> Unit,
    private val resync: () -> Unit,
) {
    suspend fun collect(bridge: String, frames: Flow<PeerFrameEvent>, dispatch: suspend (SessionEvent) -> Unit) {
        frames.collect incoming@{ frame ->
            if (frame.bridgeId != bridge) return@incoming
            val sid = activeSession()
            try {
                frame.frame.presence?.let {
                    if (it.session_id == sid && it.source == PresenceSource.PRESENCE_SOURCE_LOCAL) onTyping(it.typing)
                }
                val event = frame.frame.event ?: return@incoming
                if (closed() || event.session_id != sid) return@incoming
                onActivity()
                if (accept(event)) dispatch(event)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                // 序号已推进，单帧处理异常后补齐历史并继续处理下一帧。
                ChatTrace.e("vm.event", "event handler crashed sid=$sid seq=${cursor.sequence}", error)
                resync()
            }
        }
    }

    private fun accept(event: SessionEvent): Boolean {
        val seq = event.event_seq
        // 重连首帧可能先于订阅回调，共享终端也可能先于配置送达。
        val snapshot = seq == 1L && (event.config_updated != null || event.pty_output != null)
        if (snapshot && cursor.sequence > 0L) resetEvents()
        val previous = cursor.sequence
        when (cursor.event(seq)) {
            SubscriptionCursor.Event.STALE -> {
                ChatTrace.w("event.sequence", "drop seq=$seq last=$previous sid=${event.session_id}")
                return false
            }
            SubscriptionCursor.Event.GAP -> {
                ChatTrace.w("event.sequence", "gap $previous -> $seq sid=${event.session_id}")
                // 重置帧会拉取完整尾页，无需再为同一缺口发起增量请求。
                if (event.reset != true) resync()
            }
            SubscriptionCursor.Event.ACCEPT -> Unit
        }
        if (snapshot) startSnapshot()
        return true
    }
}
