package dev.ddgrcf.sidekick.decision

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job

internal const val DEFAULT_IDLE_UNLOAD_SEC = 120

internal fun idleUnloadSeconds(value: Int) = when (value) {
    0, 60, 120, 300 -> value
    else -> DEFAULT_IDLE_UNLOAD_SEC
}

internal fun shouldPauseDecision(percent: Int, charging: Boolean, powerSaveMode: Boolean) =
    powerSaveMode || (!charging && percent in 0 until 20)

/** 只在用户启用自动动作和省电开关时监听。状态取自系统服务，不信任广播附带的数值。 */
internal class DecisionPowerMonitor(
    private val app: Context,
    private val changed: (Boolean) -> Unit,
) : BroadcastReceiver() {
    private var watching = false

    private fun paused(): Boolean {
        val battery = app.getSystemService(BatteryManager::class.java)
        val power = app.getSystemService(PowerManager::class.java)
        return shouldPauseDecision(
            battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1,
            battery?.isCharging == true,
            power?.isPowerSaveMode == true,
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        changed(paused())
    }

    // 由 DecisionModel 在引擎锁内切换。首次注册时同步读取，避免先预热再收到粘性广播。
    fun watch(enabled: Boolean): Boolean {
        if (enabled != watching) {
            if (enabled) {
                val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                }
                ContextCompat.registerReceiver(app, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            } else {
                app.unregisterReceiver(this)
            }
            watching = enabled
        }
        return enabled && paused()
    }
}

/** 登记等待引擎锁和正在使用引擎的任务。只取消本次调用，不取消页面或模型下载。 */
internal class DecisionRequests {
    private val pending = mutableMapOf<Job, Boolean>()

    suspend fun <T> run(manual: Boolean, block: suspend () -> T): T? = coroutineScope {
        val job = coroutineContext.job
        // 测速优先。取消排队动作和正在进行的下一题，原生调用仍由引擎锁保护。
        val stale = synchronized(pending) {
            if (!manual && pending.containsValue(true)) return@coroutineScope null
            pending[job] = manual
            if (manual) pending.filterValues { !it }.keys else emptySet()
        }
        stale.forEach { it.cancel() }
        try {
            block()
        } finally {
            synchronized(pending) { pending.remove(job) }
        }
    }

    fun cancel(automaticOnly: Boolean) {
        val jobs = synchronized(pending) {
            pending.filterValues { manual -> !automaticOnly || !manual }.keys
        }
        jobs.forEach { it.cancel() }
    }
}
