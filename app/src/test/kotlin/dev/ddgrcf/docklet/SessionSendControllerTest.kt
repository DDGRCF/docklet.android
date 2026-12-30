package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.core.store.SessionEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@OptIn(ExperimentalCoroutinesApi::class)
class SessionSendControllerTest {
    private val route = SessionRoute("bridge", "one", "codex", "a", "a", "/work")
    private val reference = SessionEntity("bridge", "two", "codex", "/work", null, null, true, 0, 0)
    private val sent = mutableListOf<OutgoingInput>()
    private val uploaded = mutableListOf<String>()
    private val rolledBack = mutableListOf<String?>()
    private val toast = MutableStateFlow<String?>(null)
    private fun file(name: String) = PendingAttachment(name, "content://$name", name, "text/plain", 7L, MediaKind.FILE)

    private fun CoroutineScope.sender(
        ready: suspend () -> String? = { "one" },
        afterSend: suspend () -> Unit = {},
        onUpload: suspend (PendingAttachment) -> Unit = {},
    ) = SessionSendController(
        scope = this,
        route = { route },
        awaitResume = ready,
        supportsSteer = { true },
        enqueue = { _, submit, _ -> if (submit) "pending" else null },
        rollback = { rolledBack.add(it) },
        send = { _, _, input -> sent.add(input); afterSend() },
        upload = { _, _, attachment, progress ->
            uploaded.add(attachment.name)
            progress(50)
            onUpload(attachment)
            ".docklet/attachments/${attachment.name}"
        },
        checkMissing = { _, _ -> },
        toast = toast,
    )

    @Test fun failedAttachmentSendKeepsDraftAndReusesUploadsOnRetry() = runTest {
        val sender = sender(afterSend = { if (sent.size == 1) error("disconnected") })
        sender.addReference(reference)
        sender.addAttachments(listOf(file("a"), file("b"), file("a")))
        sender.sendFiles(" hi ", queue = true)
        advanceUntilIdle()
        assertEquals(listOf("pending"), rolledBack)
        assertEquals(listOf(reference), sender.pendingAgentReferences.value)
        assertEquals(2, sender.pendingAttachments.value.size)
        assertNull(sender.sentAttachmentText.value)
        sender.sendFiles(" hi ", queue = false)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), uploaded)
        assertEquals(listOf("queue", "steer"), sent.map { it.delivery })
        assertEquals("hi\n\n@.docklet/attachments/a\n@.docklet/attachments/b", sent.last().text)
        assertEquals(listOf(reference), sent.last().references)
        assertTrue(sender.pendingAttachments.value.isEmpty())
        assertEquals(" hi ", sender.sentAttachmentText.value)
        assertFalse(sender.sendingFiles.value)
    }

    @Test fun pendingResumeCannotSendToAnotherSessionAfterReset() = runTest {
        val ready = CompletableDeferred<String?>()
        val sender = sender(ready = { ready.await() })
        sender.addReference(reference)
        sender.sendText("previous", submit = true, queue = false)
        runCurrent()
        sender.reset()
        ready.complete("next")
        advanceUntilIdle()
        assertTrue(sent.isEmpty())
        assertTrue(rolledBack.isEmpty())
        assertTrue(sender.pendingAgentReferences.value.isEmpty())
    }

    @Test fun failureDoesNotOverwriteNewReferences() = runTest {
        val done = CompletableDeferred<Unit>()
        val sender = sender(afterSend = { done.await(); error("offline") })
        sender.addReference(reference)
        sender.sendText("hello", submit = true, queue = false)
        runCurrent()
        val next = reference.copy(sid = "three")
        sender.addReference(next)
        done.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(next), sender.pendingAgentReferences.value)
        assertEquals(listOf("pending"), rolledBack)
    }

    @Test fun changingAttachmentsDuringUploadDoesNotSendRemovedFiles() = runTest {
        val done = CompletableDeferred<Unit>()
        val sender = sender(onUpload = { done.await() })
        sender.addAttachments(listOf(file("a")))
        sender.sendFiles("draft", queue = false)
        runCurrent()
        sender.removeAttachment("a")
        sender.addAttachments(listOf(file("b")))
        done.complete(Unit)
        advanceUntilIdle()
        assertTrue(sent.isEmpty())
        assertEquals(listOf(file("b")), sender.pendingAttachments.value)
        assertFalse(sender.sendingFiles.value)
    }
}
