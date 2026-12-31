package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.vm.ContextUsageUi
import dev.ddgrcf.docklet.vm.SessionConfigUi
import dev.ddgrcf.docklet.vm.forDisplay
import dev.ddgrcf.docklet.vm.shouldBackfillUsage
import dev.ddgrcf.docklet.data.catalogOnly
import dev.ddgrcf.docklet.data.forCache
import dev.ddgrcf.docklet.data.withMetadataFrom
import dev.ddgrcf.docklet.proto.v1.SessionConfig
import dev.ddgrcf.docklet.proto.v1.SessionCompaction
import dev.ddgrcf.docklet.proto.v1.ContextUsage
import dev.ddgrcf.docklet.proto.v1.QuotaInfo
import dev.ddgrcf.docklet.proto.v1.ModelOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageBackfillTest {
    @Test
    fun attachedSessionWithNoConfigIsBackfilled() {
        assertTrue(shouldBackfillUsage(null))
        assertTrue(shouldBackfillUsage(SessionConfigUi()))
    }

    @Test
    fun sessionWhoseUsageAlreadyArrivedIsNotPolled() {
        assertFalse(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(percent = 42))))
    }

    @Test
    fun partialUsageStillGetsBoundedWindowRecovery() {
        assertTrue(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(usedTokens = 50))))
        assertFalse(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(maxTokens = 1000, percent = 0))))
    }

    @Test
    fun independentMetadataCannotSuppressContextRecovery() {
        assertTrue(shouldBackfillUsage(SessionConfigUi(model = "gpt-5",
            quota = dev.ddgrcf.docklet.vm.QuotaInfoUi(plan = "plus"))))
    }

    private val snapshot = SessionConfig(
        session_id = "one", model = "alpha", is_running = true, turn_started_unix_ms = 123,
        supports_steer = true, available_models = listOf(ModelOption(id = "alpha", current = true)),
        context_usage = ContextUsage(used_tokens = 300, max_tokens = 1000, percent = 30),
        quota = QuotaInfo(plan = "test", updated_unix_ms = 20),
    )

    @Test
    fun compactCapabilitiesAndStatisticsNeverComeFromCacheOrPreviousReports() {
        val stats = SessionCompaction(auto_count = 3, frequent = true)
        val live = snapshot.copy(supports_compact = true, compact_via_command = true, compaction = stats)
        val cached = live.forCache()
        assertFalse(cached.supports_compact || cached.compact_via_command)
        assertNull(cached.compaction)
        for (tool in listOf("codex", "pi", "claude", "omp", "antigravity", "devin", "grok", "opencode")) {
            val confirmed = live.forDisplay(tool, live)
            assertTrue(tool, confirmed.supportsCompact && confirmed.compactViaCommand)
            assertEquals(stats, confirmed.compaction)
            val partial = SessionConfig(session_id = live.session_id)
            for (stale in listOf(live.forDisplay(tool, null), partial.withMetadataFrom(live, tool).forDisplay(tool, partial, confirmed))) {
                assertFalse(tool, stale.supportsCompact || stale.compactViaCommand)
                assertNull(stale.compaction)
            }
            val readOnly = partial.copy(compaction = stats)
            assertFalse(readOnly.forDisplay(tool, readOnly).supportsCompact)
            assertEquals(stats, readOnly.forDisplay(tool, readOnly).compaction)
        }
    }

    @Test
    fun quotaOnlyUpdateKeepsConfirmedIdleUsageButCannotReviveOldUsage() {
        val high = snapshot.copy(is_running = false, context_usage = ContextUsage(percent = 92))
        val partial = SessionConfig(session_id = "one", quota = QuotaInfo(plan = "new"))
        val merged = partial.withMetadataFrom(high, "codex")
        val idle = high.forDisplay("codex", high)
        assertTrue(merged.forDisplay("codex", partial, idle).contextUsageConfirmed)
        assertFalse(merged.forDisplay("codex", partial, idle.copy(isRunning = true)).contextUsageConfirmed)
        assertFalse(merged.forDisplay("codex", partial, idle.copy(sessionId = "two")).contextUsageConfirmed)
        assertFalse(merged.forDisplay("codex", partial, high.forDisplay("codex", null)).contextUsageConfirmed)
    }

    @Test
    fun cachedAcpChoicesNeedConfirmationFromThisConnection() {
        val cached = snapshot.forCache()
        val partial = SessionConfig(session_id = "one", model = "alpha")
        val merged = partial.withMetadataFrom(cached, "agy")
        assertTrue(cached.forDisplay("antigravity", null).cachedModelOptions)
        assertTrue(merged.forDisplay("agy", partial).cachedModelOptions)
        assertEquals("alpha", merged.forDisplay("agy", partial).availableModels.single().id)
        assertFalse(snapshot.forDisplay("agy", snapshot).cachedModelOptions)
        assertFalse(cached.forDisplay("codex", null).cachedModelOptions)
    }

    @Test
    fun partialSnapshotsPreserveSameModelObservationsButNotActivity() {
        val cached = snapshot.forCache()
        assertFalse(cached.is_running || cached.supports_steer)
        assertEquals(0L, cached.turn_started_unix_ms)
        val partial = SessionConfig(session_id = "one").withMetadataFrom(cached, "antigravity")
        assertEquals("alpha", partial.model)
        assertEquals(30, partial.context_usage?.percent)
        assertEquals("test", partial.quota?.plan)
        val resized = SessionConfig(context_usage = ContextUsage(max_tokens = 2000, percent = -1))
            .withMetadataFrom(partial, "antigravity")
        assertEquals(15, resized.context_usage?.percent)
        val newer = SessionConfig(context_usage = ContextUsage(used_tokens = 400, percent = -1))
            .withMetadataFrom(resized, "antigravity")
        assertEquals(20, newer.context_usage?.percent)
        val zero = SessionConfig(context_usage = ContextUsage(max_tokens = 1000, percent = 0))
        assertEquals(0, zero.withMetadataFrom(cached, "pi").context_usage?.percent)
        assertEquals(30, zero.withMetadataFrom(cached, "opencode").context_usage?.percent)
    }

    @Test
    fun modelAndConversationBoundariesDiscardPrivateState() {
        val changed = SessionConfig(model = "beta").withMetadataFrom(snapshot, "omp")
        assertNull(changed.context_usage)
        assertNull(changed.quota)
        val other = snapshot.catalogOnly("two")
        assertEquals("two", other.session_id)
        assertEquals("", other.model)
        assertFalse(other.available_models.single().current)
        assertNull(other.context_usage)
        assertNull(other.quota)
    }
}
