package dev.ddgrcf.sidekick

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.decision.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DecisionPowerTest {
    @Test fun thresholdChargingAndSystemSaverAreHandledSeparately() {
        assertTrue(shouldPauseDecision(19, charging = false, powerSaveMode = false))
        assertFalse(shouldPauseDecision(20, charging = false, powerSaveMode = false))
        assertFalse(shouldPauseDecision(19, charging = true, powerSaveMode = false))
        assertFalse(shouldPauseDecision(Int.MIN_VALUE, charging = false, powerSaveMode = false))
        assertTrue(shouldPauseDecision(70, charging = false, powerSaveMode = true))
    }

    @Test fun firstReadAndPowerChangesUseCurrentSystemState() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val battery = shadowOf(checkNotNull(app.getSystemService(BatteryManager::class.java)))
        val power = shadowOf(checkNotNull(app.getSystemService(PowerManager::class.java)))
        val changes = mutableListOf<Boolean>()
        val monitor = DecisionPowerMonitor(app) { changes.add(it) }
        battery.setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 10)
        battery.setIsCharging(false)
        power.setIsPowerSaveMode(false)
        try {
            assertTrue(monitor.watch(true))
            battery.setIsCharging(true)
            monitor.onReceive(app, Intent(Intent.ACTION_BATTERY_CHANGED))
            assertFalse(changes.last())
            power.setIsPowerSaveMode(true)
            monitor.onReceive(app, Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            assertTrue(changes.last())
        } finally {
            assertFalse(monitor.watch(false))
        }
    }

    @Test fun idlePreferenceAndImmediateUnloadAvoidRedundantWarmUp() {
        val state = DecisionState(installed = true, enabled = true)
        assertTrue(state.pauseLowBattery)
        assertEquals(120, state.idleUnloadSec)
        for (value in listOf(0, 60, 120, 300)) assertEquals(value, idleUnloadSeconds(value))
        assertEquals(120, idleUnloadSeconds(-1))
        assertTrue(state.canRun(benchmark = false, warmUp = true))
        val immediate = state.copy(idleUnloadSec = 0)
        assertFalse(immediate.canRun(benchmark = false, warmUp = true))
        assertTrue(immediate.canRun(benchmark = false, warmUp = false))
    }

    @Test fun automaticPauseAllowsOnlyExplicitBenchmarkWithInstalledWeights() {
        val paused = DecisionState(installed = true, enabled = true, powerPaused = true)
        assertFalse(paused.canRun(benchmark = false, warmUp = false))
        assertFalse(paused.canRun(benchmark = false, warmUp = true))
        assertTrue(paused.canRun(benchmark = true, warmUp = false))
        assertFalse(paused.copy(installed = false).canRun(benchmark = true, warmUp = false))
        assertTrue(paused.copy(powerPaused = false).automatic)
    }

    @Test fun cancelledQueuedMessagesDoNotReplayAfterPowerRecovery() = runBlocking {
        val requests = DecisionRequests()
        val engine = Mutex(locked = true)
        val handled = mutableListOf<String>()
        fun request(name: String, manual: Boolean) = launch(start = CoroutineStart.UNDISPATCHED) {
            requests.run(manual) { engine.withLock { handled.add(name) } }
        }
        val direct = request("direct", false)
        val group = request("group", false)
        requests.cancel(automaticOnly = true)
        val benchmark = request("benchmark", true)
        requests.cancel(automaticOnly = true)
        engine.unlock()
        direct.join()
        group.join()
        benchmark.join()
        request("fresh", false).join()
        assertEquals(listOf("benchmark", "fresh"), handled)
    }

    @Test fun manualBenchmarkSkipsQueuedDecisionsAndDoesNotAccumulateNewOnes() = runBlocking {
        val requests = DecisionRequests()
        val engine = Mutex(locked = true)
        val old = launch(start = CoroutineStart.UNDISPATCHED) {
            requests.run(manual = false) { engine.withLock { fail("old auto") } }
        }
        val manual = launch(start = CoroutineStart.UNDISPATCHED) {
            requests.run(manual = true) { engine.withLock {} }
        }
        requests.run(manual = false) { fail("busy auto") }
        engine.unlock()
        old.join()
        manual.join()
        assertTrue(old.isCancelled)
        assertFalse(manual.isCancelled)
    }

    @Test fun trimCancelsAllWorkAndWaitersWithoutCancellingTheCallingScope() = runBlocking {
        val requests = DecisionRequests()
        val engine = Mutex()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            requests.run(manual = true) { engine.withLock { awaitCancellation() } }
        }
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) {
            requests.run(manual = true) { engine.withLock { fail("stale request") } }
        }
        requests.cancel(automaticOnly = false)
        first.join()
        waiting.join()
        assertTrue(first.isCancelled && waiting.isCancelled)
        assertFalse(engine.isLocked)
    }
}
