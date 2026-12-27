package dev.ddgrcf.sidekick

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.MediaPartCard
import dev.ddgrcf.sidekick.ui.RenderCaches
import dev.ddgrcf.sidekick.ui.SessionContent
import dev.ddgrcf.sidekick.ui.mediaBitmapCacheKey
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.TranscriptLoadState
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class ChatEntryTest {
    @get:Rule val ui = createComposeRule()
    private var visible by mutableStateOf(true)
    private var start by mutableStateOf(1)
    private var end by mutableStateOf(48)
    private var loadingOlder by mutableStateOf(false)
    private var requests = 0
    private var stage by mutableStateOf(TranscriptLoadState.READY)
    private var draft by mutableStateOf(false)
    private var reopenSignal by mutableStateOf(0)

    private fun show(preview: Boolean = false, owner: LifecycleOwner? = null, assistant: Boolean = false) {
        ui.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides (owner ?: LocalLifecycleOwner.current)) {
                SidekickTheme(darkTheme = false) {
                    if (visible) SessionContent(
                        title = "聊天", tool = "codex", sessionId = "entry", historyOnly = preview,
                        reopenSignal = reopenSignal,
                        structuredHistory = true, connectionState = ConnectionState.CONNECTED,
                        loadingOlder = loadingOlder, onLoadOlder = { requests++ },
                        messages = if (stage == TranscriptLoadState.READY) (start..end).map { n ->
                            MessageEntity("test", "entry", n.toLong(),
                                if (assistant) "ROLE_ASSISTANT" else "ROLE_USER", "段落 $n",
                                createdMs = n.toLong(), model = null)
                        } else emptyList(),
                        transcriptLoadState = stage,
                        streamingDraft = if (draft) StreamingMessageState(active = true, text = "最新回复")
                            else StreamingMessageState(),
                        decodeParts = { listOf(UiPart.Text(it)) }, screenLines = emptyList(),
                        screenRevision = 1L, toast = null, onClearToast = {}, onBack = {},
                        onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                    )
                }
            }
        }
    }

    @Test fun readsAheadOncePerPageAndKeepsTheCurrentRowAcrossLargePrepends() {
        start = 201
        end = 248
        show()
        val list = ui.onNodeWithTag("chat_list")
        list.assertIsDisplayed()
        assertEquals(0, requests)
        list.performScrollToIndex(5)
        ui.waitForIdle()
        assertEquals(1, requests)
        ui.runOnIdle { loadingOlder = true }
        list.performScrollToIndex(2)
        ui.runOnIdle { loadingOlder = false }
        ui.waitForIdle()
        // 请求已结束，Room 和分组还没有交付新页。
        assertEquals(1, requests)
        fun top() = ui.onNodeWithText("段落 203").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.runOnIdle { start = 41; end++ }
        assertEquals(before, top(), 1f)
        list.performScrollToIndex(3)
        ui.waitForIdle()
        assertEquals(2, requests)
    }

    @Test fun backfillDoesNotMoveTextWhenTheFirstTimeLabelDisappears() {
        start = 21
        show(preview = true)
        ui.onNodeWithTag("chat_list").performScrollToIndex(0)
        assertStableDuringBackfill("段落 21")
    }

    @Test fun backfillIntoOneLongAssistantTurnKeepsTheSameParagraphOnScreen() {
        start = 11
        show(assistant = true)
        ui.onNodeWithTag("chat_list").performScrollToIndex(0)
        assertStableDuringBackfill("段落 13")
    }

    private fun assertStableDuringBackfill(text: String) {
        fun top() = ui.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnIdle { start = 1 }
            repeat(5) {
                ui.mainClock.advanceTimeByFrame()
                assertEquals(before, top(), 1f)
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithTag("chat_list").performScrollToIndex(0)
        ui.onNodeWithText("段落 1").assertIsDisplayed()
    }

    @Test fun imageDecodeKeepsTheNextParagraphInPlace() {
        var path by mutableStateOf<String?>(null)
        val image = UiPart.Media("preview", "image", "image/png", "example.png", width = 640, height = 320)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                Column {
                    MediaPartCard(image, path, onAutoFetch = {}, onOpenImage = {}, onOpenVideo = {})
                    Text("图片下方")
                }
            }
        }
        fun top() = ui.onNodeWithText("图片下方").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = top()
        ui.runOnIdle {
            val file = "/test/scroll-preview.png"
            val bitmap = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888).asImageBitmap()
            RenderCaches.putBitmap(checkNotNull(mediaBitmapCacheKey(file, null, null, 1080)), bitmap)
            path = file
        }
        ui.onNodeWithContentDescription("example.png").assertIsDisplayed()
        assertEquals(before, top(), 1f)
    }

    @Test fun reopeningIgnoresOldPositionAndDoesNotWriteAnotherOne() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("chat_reading_positions", Context.MODE_PRIVATE)
        val key = UUID.nameUUIDFromBytes("test\u0000entry".toByteArray()).toString()
        prefs.edit().putString(key, "user-15:16").apply()
        show()
        ui.onNodeWithText("段落 48").assertIsDisplayed()
        ui.onNodeWithTag("chat_list").performScrollToIndex(6)
        ui.onNodeWithText("段落 7").assertIsDisplayed()
        ui.runOnIdle { end = 49 }
        ui.onNodeWithText("段落 7").assertIsDisplayed()
        ui.onNodeWithText("段落 49").assertDoesNotExist()
        ui.runOnIdle { visible = false }
        ui.waitForIdle()
        assertEquals("user-15:16", prefs.getString(key, null))
        ui.runOnIdle { visible = true }
        ui.onNodeWithText("段落 49").assertIsDisplayed()
        ui.onNodeWithText("段落 7").assertDoesNotExist()
    }

    @Test fun historyReopensAtTailEvenWhenDraftPrecedesTheCache() {
        show(preview = true)
        ui.onNodeWithTag("chat_list").performScrollToIndex(14)
        ui.onNodeWithText("段落 15").assertIsDisplayed()
        ui.runOnIdle { visible = false }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnIdle { stage = TranscriptLoadState.LOADING_CACHE; draft = true; visible = true }
            repeat(3) {
                ui.mainClock.advanceTimeByFrame()
                ui.onNodeWithTag("chat_list").assertDoesNotExist()
            }
            ui.runOnIdle { stage = TranscriptLoadState.READY }
            repeat(12) {
                ui.mainClock.advanceTimeByFrame()
                ui.onNodeWithText("段落 48").assertIsDisplayed()
                // 流式回复末尾还会显示光标。
                ui.onNodeWithText("最新回复", substring = true).assertIsDisplayed()
                ui.onNodeWithText("段落 15").assertDoesNotExist()
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun tappingNotificationForCurrentSessionStartsAtLatest() {
        show()
        ui.onNodeWithTag("chat_list").performScrollToIndex(10)
        ui.onNodeWithText("段落 11").assertIsDisplayed()
        ui.runOnIdle { reopenSignal++ }
        ui.onNodeWithText("段落 48").assertIsDisplayed()
        ui.onNodeWithText("段落 11").assertDoesNotExist()
    }

    @Test fun backgroundReturnFollowsNewMessagesAgain() {
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        ui.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        show(owner = owner)
        ui.onNodeWithTag("chat_list").performScrollToIndex(10)
        ui.onNodeWithText("段落 11").assertIsDisplayed()
        ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        ui.runOnIdle { end = 51; owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        ui.onNodeWithText("段落 51").assertIsDisplayed()
        ui.onNodeWithText("段落 11").assertDoesNotExist()
    }
}
