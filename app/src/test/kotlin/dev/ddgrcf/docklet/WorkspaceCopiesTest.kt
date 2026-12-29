package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.proto.v1.ReadFileResponse
import dev.ddgrcf.docklet.ui.DownloadRequest
import dev.ddgrcf.docklet.ui.WorkspaceContent
import dev.ddgrcf.docklet.ui.WorkspaceCopies
import dev.ddgrcf.docklet.vm.MAX_PREVIEW_BYTES
import kotlinx.coroutines.*
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkspaceCopiesTest {
    @get:Rule val cache = TemporaryFolder()
    private val request = DownloadRequest("bridge", "session", "file.txt", path = "file.txt", cwd = "/repo")
    private val progress: (Long, Long) -> Unit = { _, _ -> }

    private fun response(version: String, text: String) = ReadFileResponse(
        revision = version, total_size = text.length.toLong(), data_ = text.encodeUtf8(),
        next_offset = text.length.toLong(), eof = true,
    )

    @Test fun previewAndDownloadShareOneTransferAcrossSessionAndRestart() = runBlocking {
        var bodies = 0
        val read = { _: DownloadRequest, _: Long, _: Int, revision: String ->
            if (revision == "v1") ReadFileResponse(revision = revision, not_modified = true, total_size = 3)
            else response("v1", "one").also { bodies++ }
        }
        fun store() = WorkspaceCopies(cache.root) { r, o, l, v -> read(r, o, l, v) }
        val first = store()
        val aliases = request.copy(session = "resumed", path = "/repo/./file.txt")
        val a = async { first.preview(request, progress) as WorkspaceContent.Local }
        val b = async { first.download(aliases, progress) }
        assertEquals(a.await().file, b.await())
        assertEquals("one", store().download(request, progress).readText())
        assertEquals(1, bodies)
        assertEquals("one", first.download(request.copy(bridge = "other"), progress).readText())
        assertEquals(2, bodies)
    }

    @Test fun sameSizeReplacementAndMissingCopyAreFetchedAgain() = runBlocking {
        var version = "one"
        var bodies = 0
        val store = WorkspaceCopies(cache.root) { _, _, _, revision ->
            if (revision == version) ReadFileResponse(revision = revision, not_modified = true, total_size = 3)
            else response(version, version).also { bodies++ }
        }
        val original = store.download(request, progress)
        version = "two"
        val next = store.download(request, progress)
        assertNotEquals(original, next)
        assertEquals("two", next.readText())
        next.writeText("x")
        assertEquals("two", store.download(request, progress).readText())
        assertTrue(next.delete())
        assertEquals("two", store.download(request, progress).readText())
        assertEquals(4, bodies)
    }

    @Test fun largeSourceStopsAtFirstPage() = runBlocking {
        val store = WorkspaceCopies(cache.root) { _, offset, limit, _ ->
            assertEquals(0L, offset)
            assertEquals(0, limit)
            response("v1", "first").copy(total_size = MAX_PREVIEW_BYTES + 1L, eof = false, truncated = true)
        }
        val page = store.preview(request, progress) as WorkspaceContent.Page
        assertEquals("first", page.first.data_.utf8())
        assertTrue(cache.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancelledAndChangedTransfersDoNotPublishPartialFiles() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var cancel = true
        val store = WorkspaceCopies(cache.root) { _, offset, _, revision ->
            if (offset == 0L) response("v1", "a").copy(eof = false, total_size = 2)
            else {
                assertEquals("v1", revision)
                started.complete(Unit)
                if (cancel) awaitCancellation()
                response("v2", "b").copy(next_offset = 2, total_size = 2)
            }
        }
        val job = launch { store.download(request, progress) }
        started.await()
        job.cancelAndJoin()
        assertFalse(cache.root.walk().any { it.isFile })
        cancel = false
        assertTrue(runCatching { store.download(request, progress) }.isFailure)
        assertFalse(cache.root.walk().any { it.isFile })
    }

    @Test fun secondChunkUsesTheFirstVersionAndPublishesOnlyOnCompletion() = runBlocking {
        val store = WorkspaceCopies(cache.root) { _, offset, _, revision ->
            if (offset == 0L) response("v1", "a").copy(eof = false, total_size = 2)
            else {
                assertEquals("v1", revision)
                assertEquals(1L, offset)
                response(revision, "b").copy(next_offset = 2, total_size = 2)
            }
        }
        val file = store.download(request, progress)
        assertEquals("ab", file.readText())
        assertEquals(listOf(file), cache.root.walk().filter { it.isFile }.toList())
    }

    @Test fun cacheNeverBypassesAuthorization() = runBlocking {
        val store = WorkspaceCopies(cache.root) { _, _, _, revision ->
            if (revision.isNotEmpty()) throw SecurityException()
            response("v1", "one")
        }
        store.download(request, progress)
        assertTrue(runCatching { store.preview(request, progress) }.exceptionOrNull() is SecurityException)
    }
}
