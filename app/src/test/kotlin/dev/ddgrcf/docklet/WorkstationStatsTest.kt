package dev.ddgrcf.docklet

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.proto.v1.ResourceGroup
import dev.ddgrcf.docklet.proto.v1.WorkstationStatsResponse
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class WorkstationStatsTest {
    @get:Rule val ui = createComposeRule()

    private val report = WorkstationStatsResponse(
        cpu_permille = 124, total_bytes = 8L shl 30, used_bytes = 2L shl 30,
        groups = listOf(ResourceGroup(name = "Bridge", processes = 1, cpu_permille = -1, rss_bytes = 80L shl 20)),
        devices = listOf("GPU A", "GPU B"), encoders = listOf("nvenc", "va"),
        preferred = "va", streaming = true, codec = "H264", encoder = "nvenc", encode_us = 2_000,
    )

    @Test fun requestingStopsWithCollectorAndSlowRpcNeverOverlaps() = runTest {
        var calls = 0
        val started = CompletableDeferred<Unit>()
        val never = CompletableDeferred<WorkstationStatsResponse>()
        var cancelled = false
        val samples = stationSamples {
            calls++
            started.complete(Unit)
            try {
                never.await()
            } finally {
                cancelled = true
            }
        }
        assertEquals(0, calls)
        val job = launch { samples.collect() }
        started.await()
        delay(4500)
        assertEquals(1, calls)
        job.cancelAndJoin()
        assertTrue(cancelled)
    }

    @Test fun errorsReplaceValuesAndRetryAfterInterval() = runTest {
        var calls = 0
        val rows = stationSamples {
            if (++calls == 2) error("offline")
            report
        }.take(4).toList()
        assertEquals(4_000L, testScheduler.currentTime)
        assertEquals(listOf(StationSample(), StationSample(report), StationSample(failed = true), StationSample(report)), rows)
    }

    @Test fun missingAndIdleValuesDoNotFabricateHardwareOrUsage() {
        assertEquals("—", cpuLabel(-1))
        assertEquals("0.0%", cpuLabel(0))
        assertEquals("100.0%", cpuLabel(1000))
        val inactive = report.copy(streaming = false, total_bytes = 0, cpu_permille = -1)
        assertEquals("CPU —", inactive.previewLabel())
        assertTrue(report.previewLabel().contains("H264 · nvenc"))
        assertFalse(report.previewLabel().contains("va"))
    }

    @Test fun warmupDoesNotInventUptimeOrHideIndependentVideoStats() {
        val waiting = WorkstationStatsResponse(cpu_permille = -1, streaming = true, codec = "VP8")
        ui.setContent {
            DockletTheme(darkTheme = false) { WorkstationTitle("b", "Demo", true) { waiting } }
        }
        ui.onNodeWithText("Demo").performClick()
        ui.onNodeWithText("正在采集电脑数据…").assertExists()
        ui.onNodeWithText("00:00", substring = true).assertDoesNotExist()
        ui.onNodeWithText("VP8").assertExists()
        assertEquals("正在采集电脑数据… · VP8", waiting.previewLabel())
        assertEquals("CPU 0.0%", WorkstationStatsResponse(cpu_permille = 0).previewLabel())
    }

    @Test fun workstationNameOpensLiveDetailsAndOfflineShowsNoStaleData() {
        val online = mutableStateOf(true)
        var calls = 0
        ui.setContent {
            DockletTheme(darkTheme = false) {
                WorkstationTitle("b", "Demo", online.value) { id ->
                    check(id == "b")
                    calls++
                    report
                }
            }
        }
        ui.runOnIdle { assertEquals(0, calls) }
        ui.onNodeWithText("Demo").performClick()
        ui.onNodeWithText("12.4%").assertExists()
        ui.onNodeWithText("Bridge × 1").assertExists()
        ui.onNodeWithText("80.0 MiB").assertExists()
        ui.onNodeWithText("GPU A\nGPU B").assertExists()
        ui.onNodeWithText("va").assertExists()
        ui.onNodeWithText("H264 · nvenc").assertExists()
        ui.runOnIdle { online.value = false }
        ui.onNodeWithText("H264 · nvenc").assertDoesNotExist()
        ui.onNodeWithText("离线").assertExists()
        ui.runOnIdle { online.value = true }
        ui.onNodeWithText("H264 · nvenc").assertExists()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("H264 · nvenc").assertDoesNotExist()
    }
}
