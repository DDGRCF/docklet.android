package dev.ddgrcf.docklet.vm.session

import dev.ddgrcf.docklet.vm.SessionConfigUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** Idle-event threshold before the watchdog asks the bridge for authoritative state. */
private const val RUNNING_WATCHDOG_MS = 20_000L
private const val RUNNING_WATCHDOG_TICK_MS = 5_000L

/** 静默只触发权威状态查询，不用消息刷新时间推断运行状态。 */
internal suspend fun watchRunningSession(
    streaming: StateFlow<Boolean>,
    config: StateFlow<SessionConfigUi?>,
    refreshing: StateFlow<Boolean>,
    lastEventMs: StateFlow<Long>,
    now: () -> Long = System::currentTimeMillis,
    probe: (Long) -> Unit,
) {
    var lastProbeMs = 0L
    while (true) {
        if (!streaming.value && config.value?.isRunning != true) {
            combine(streaming, config) { active, cfg -> active || cfg?.isRunning == true }.first { it }
        }
        delay(RUNNING_WATCHDOG_TICK_MS)
        if (refreshing.value || (!streaming.value && config.value?.isRunning != true)) continue
        val time = now()
        val silentMs = time - maxOf(lastEventMs.value, lastProbeMs)
        if (silentMs < RUNNING_WATCHDOG_MS) continue
        lastProbeMs = time
        probe(silentMs)
    }
}
