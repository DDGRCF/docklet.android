package dev.ddgrcf.docklet.data.metadata

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.relay.RelayDevice
import dev.ddgrcf.docklet.core.store.SecretPrefs
import dev.ddgrcf.docklet.proto.v1.MetadataItem
import dev.ddgrcf.docklet.proto.v1.MetadataSyncRequest
import dev.ddgrcf.docklet.proto.v1.MetadataSyncResponse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MetadataSyncTest {
    private val key = MetadataKey("title", "2:pi:c:42")

    private fun item(content: String, revision: Long) =
        MetadataItem(field_ = key.field, entity_id = key.id, content = content, revision = revision)

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun peersFollowPairingOnlineAndReconnectIndependently() = runTest {
        val connection = MutableStateFlow(ConnectionState.OFFLINE)
        val a = RelayDevice(id = "a", kind = "bridge", name = "A", pubkey = "", online = true)
        val b = a.copy(id = "b")
        val bridges = MutableStateFlow(listOf(a, b, a.copy(id = "c")))
        val prefs = MutableStateFlow(SecretPrefs(peerPins = mapOf("a" to "pin", "b" to "pin")))
        val started = mutableListOf<String>()
        val active = mutableSetOf<String>()
        val watcher = launch {
            watchMetadataPeers(connection, bridges, prefs) { id ->
                started.add(id)
                check(active.add(id))
                try { awaitCancellation() } finally { active.remove(id) }
            }
        }
        runCurrent()
        assertTrue(started.isEmpty())
        connection.value = ConnectionState.CONNECTED
        runCurrent()
        assertEquals(setOf("a", "b"), active)
        bridges.value = listOf(a.copy(online = false), b)
        runCurrent()
        assertEquals(setOf("b"), active)
        bridges.value = listOf(a, b)
        runCurrent()
        assertEquals(listOf("a", "b", "a"), started)
        prefs.value = prefs.value.copy(peerPins = mapOf("b" to "pin"))
        runCurrent()
        assertEquals(setOf("b"), active)
        connection.value = ConnectionState.CONNECTING
        runCurrent()
        assertTrue(active.isEmpty())
        connection.value = ConnectionState.CONNECTED
        runCurrent()
        assertEquals(listOf("a", "b", "a", "b"), started)
        watcher.cancelAndJoin()
        assertTrue(active.isEmpty())
    }

    @Test
    fun olderReplyAdvancesBaseButCannotReplaceLaterEdit() {
        val a = MetadataQueue().edit(mapOf(key to "原名")).stage()
        val b = a.edit(mapOf(key to "改名")).edit(mapOf(key to "定稿"))
        assertEquals(a.request(), b.stage().request())
        val confirmed = a.request().mutations.single().copy(revision = 7)
        val request = b.accept(
            MetadataSyncResponse(results = listOf(confirmed), changes = listOf(item("初稿", 2)), next_revision = 2),
        ).stage().request()
        val mutation = request.mutations.single()
        assertEquals("定稿", mutation.content)
        assertEquals(7L, mutation.revision)
        assertEquals(2L, request.after_revision)
        assertNotEquals(a.request().mutations.single().operation_id, mutation.operation_id)
    }

    @Test
    fun secondEditDuringConflictCannotBypassVersionCheck() {
        val q = MetadataQueue().edit(mapOf(key to "未确认")).stage().edit(mapOf(key to "本机新编辑"))
        val winner = item("另一台已确认", 7).copy(operation_id = "other")
        val pending = q.accept(MetadataSyncResponse(results = listOf(winner), next_revision = 7)).stage()
        assertEquals("本机新编辑", pending.rows.getValue(key).content)
        assertEquals(0L, pending.request().mutations.single().revision)
        val resolved = pending.accept(MetadataSyncResponse(results = listOf(winner), next_revision = 7))
        assertEquals("另一台已确认", resolved.rows.getValue(key).content)
        assertTrue(resolved.stage().request().mutations.isEmpty())
    }

    @Test
    fun conflictAcceptsWinnerAndEarlierPagesDoNotUndoIt() {
        val q = MetadataQueue().edit(mapOf(key to "手机")).stage()
        val winner = q.accept(MetadataSyncResponse(results = listOf(item("电脑", 7)), next_revision = 1))
        val next = winner.accept(MetadataSyncResponse(changes = listOf(item("早期", 4)), next_revision = 4))
        assertEquals("电脑", next.rows.getValue(key).content)
        assertTrue(next.stage().request().mutations.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { q.accept(MetadataSyncResponse()) }
        val reset = next.accept(MetadataSyncResponse(changes = listOf(item("新工作站", 1)), next_revision = 1))
        assertEquals("新工作站", reset.rows.getValue(key).content)
    }

    @Test
    fun pagedChangesRespectPendingEditsAndDeletes() {
        val edits = (0..64).associate { MetadataKey("project.name", "id-$it") to "项目 $it" }
        val batch = MetadataQueue().edit(edits).stage()
        val sent = batch.request().mutations
        assertEquals(64, sent.size)
        assertEquals(64, sent.map { it.operation_id }.toSet().size)
        val last = edits.keys.last()
        val rest = batch.accept(
            MetadataSyncResponse(
                results = sent.mapIndexed { i, item -> item.copy(revision = i.toLong() + 2) },
                changes = listOf(MetadataItem(field_ = last.field, entity_id = last.id, content = "远端", revision = 1)),
                next_revision = 1, has_more = true,
            ),
        ).stage()
        val final = rest.request().mutations.single()
        assertEquals("项目 64", final.content)
        assertEquals(0L, final.revision)
        val deleted = rest.accept(
            MetadataSyncResponse(results = listOf(final.copy(deleted = true, content = "", revision = 66)), next_revision = 66),
        )
        assertEquals(null, deleted.rows.getValue(last).content)
        assertTrue(deleted.edit(mapOf(edits.keys.first() to null)).stage().request().mutations.single().deleted)
    }

    @Test
    fun boundsAreBytesNotCharacters() {
        assertThrows(IllegalArgumentException::class.java) { MetadataKey("title", "中".repeat(342)) }
        assertThrows(IllegalArgumentException::class.java) { MetadataQueue().edit(mapOf(key to "中".repeat(342))) }
        assertEquals(1024, MetadataQueue().edit(mapOf(key to "x".repeat(1024))).rows.getValue(key).content?.length)
    }

    @Test
    fun startupEditsRespectRestoredNamesAndTombstonesWithoutNetwork() = runBlocking {
        withTimeout(10_000) {
            val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test-startup", 0)
            val name = MetadataKey("project.name", "existing")
            val removed = MetadataKey("project.name", "removed")
            val placement = MetadataKey("placement", key.id)
            val old = MetadataQueue(rows = mapOf(name to MetadataRow("新名称", 5), removed to MetadataRow(null, 6)))
            val json = Json { allowStructuredMapKeys = true }
            prefs.edit().putString("metadata:startup", json.encodeToString(old)).commit()
            val sync = MetadataSync(prefs, "startup")
            sync.edit(MetadataEdit(mapOf(placement to "existing"), mapOf(
                name to mapOf(name to "旧名称"), removed to mapOf(removed to "已删除"),
            )))
            sync.edit(mapOf(key to "主动改名"))
            assertEquals("主动改名", sync.values.value[key])
            assertEquals("existing", sync.values.value[placement])
            sync.ready.first { it }
            assertEquals(mapOf(name to "新名称", removed to null, placement to "existing", key to "主动改名"), sync.values.value)
        }
        Unit
    }

    @Test
    fun reconnectRestoresInFlightIdAndWakesOnNextEdit() = runBlocking {
        withTimeout(10_000) {
            val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test-metadata", 0)
            val requests = Channel<MetadataSyncRequest>(1)
            val replies = Channel<MetadataSyncResponse>(1)
            val send: suspend (MetadataSyncRequest) -> MetadataSyncResponse = {
                requests.send(it)
                replies.receive()
            }
            val first = MetadataSync(prefs, "one")
            first.edit(mapOf(key to "离线"))
            assertEquals("离线", first.values.value[key])
            val initial = launch { first.run(send) }
            val lost = requests.receive()
            initial.cancelAndJoin()
            val restored = MetadataSync(prefs, "one")
            restored.ready.first { it }
            assertEquals("离线", restored.values.value[key])
            val run = launch { restored.run(send) }
            assertEquals(lost, requests.receive())
            replies.send(MetadataSyncResponse(results = listOf(lost.mutations.single().copy(revision = 7)), next_revision = 7))
            restored.edit(mapOf(key to "下一次"))
            val fresh = requests.receive().mutations.single()
            assertEquals(7L, fresh.revision)
            assertEquals("下一次", fresh.content)
            run.cancelAndJoin()
            val other = MetadataSync(prefs, "two")
            other.ready.first { it }
            assertFalse(other.values.value.containsKey(key))
        }
    }

    @Test
    fun blockedRequestDoesNotBlockRenamesOrMovesAndOnlyFinalEditsAreSent() = runBlocking {
        withTimeout(10_000) {
            val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test-slow", 0)
            val sync = MetadataSync(prefs, "slow-bridge")
            val placement = MetadataKey("placement", key.id)
            val sent = Channel<MetadataSyncRequest>(1)
            val replies = Channel<MetadataSyncResponse>()
            sync.edit(mapOf(key to "第一次"))
            val worker = launch { sync.run { sent.send(it); replies.receive() } }
            val outstanding = sent.receive().mutations.single()
            // 不回包，连续更改标题和归属。每次都必须能读回本机刚写入的值。
            repeat(10) { index ->
                val changes = mapOf(key to "标题 $index", placement to "project-$index")
                sync.edit(changes)
                assertEquals(changes, sync.values.value)
            }
            assertTrue(sent.tryReceive().isFailure)
            replies.send(MetadataSyncResponse(results = listOf(outstanding.copy(revision = 8)), next_revision = 8))
            val merged = sent.receive().mutations.associateBy { it.field_ }
            assertEquals(2, merged.size)
            assertEquals("标题 9", merged.getValue("title").content)
            assertEquals(8L, merged.getValue("title").revision)
            assertEquals("project-9", merged.getValue("placement").content)
            assertEquals(0L, merged.getValue("placement").revision)
            worker.cancelAndJoin()
        }
    }
}
