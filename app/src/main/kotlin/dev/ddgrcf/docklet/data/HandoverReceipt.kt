package dev.ddgrcf.docklet.data

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.HandoverContext

/** 由 Bridge 确认实际发送的上下文状态，原文仅供查看详情。 */
internal class HandoverReceipt(val prompt: String, contextStatus: HandoverContext) {
    val message = when (contextStatus.takeIf { prompt.isNotBlank() }) {
        HandoverContext.HANDOVER_CONTEXT_NOT_REQUESTED -> tr(R.string.docklet_handed_off_with_the_source_and_2)
        HandoverContext.HANDOVER_CONTEXT_EMPTY -> tr(R.string.docklet_sent_the_source_and_instructions_recent)
        HandoverContext.HANDOVER_CONTEXT_INCLUDED -> tr(R.string.docklet_handed_off_with_the_source_and)
        HandoverContext.HANDOVER_CONTEXT_UNSPECIFIED, null -> tr(R.string.docklet_handoff_unconfirmed)
    }
}

/** Short-lived, one-shot delivery across the navigation boundary. No transcript or saved-state writes. */
internal class HandoverInbox {
    private val pending = linkedMapOf<Pair<String, String>, Pair<Long, HandoverReceipt>>()

    @Synchronized
    fun put(bridge: String, sid: String, receipt: HandoverReceipt, now: Long = System.nanoTime()) {
        val key = bridge to sid
        pending.remove(key)
        if (pending.size >= 8) pending.remove(pending.keys.first())
        pending[key] = now to receipt
    }

    @Synchronized
    fun take(bridge: String, sid: String, now: Long = System.nanoTime()): HandoverReceipt? {
        val (created, receipt) = pending.remove(bridge to sid) ?: return null
        return receipt.takeIf { now - created < 60_000_000_000L }
    }
}
