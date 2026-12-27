package dev.ddgrcf.sidekick

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import dev.ddgrcf.sidekick.ui.SessionContent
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
    private var end by mutableStateOf(48)
    private var stage by mutableStateOf(TranscriptLoadState.READY)
    private var draft by mutableStateOf(false)
    private var reopenSignal by mutableStateOf(0)

    private fun show(preview: Boolean = false, owner: LifecycleOwner? = null) {
        ui.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides (owner ?: LocalLifecycleOwner.current)) {
                SidekickTheme(darkTheme = false) {
                    if (visible) SessionContent(
                        title = "聊天", tool = "codex", sessionId = "entry", historyOnly = preview,
                        reopenSignal = reopenSignal,
                        structuredHistory = true, connectionState = ConnectionState.CONNECTED,
                        messages = if (stage == TranscriptLoadState.READY) (1..end).map { n ->
                            MessageEntity("test", "entry", n.toLong(), "ROLE_USER", "段落 $n",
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
