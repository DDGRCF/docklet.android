package dev.ddgrcf.sidekick

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.data.ToolActivityKind
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun reply(seq: Long, lastSeq: Long = seq) = ChatTurn.Assistant(
    key = "asst-$seq", seq = seq, lastSeq = lastSeq, model = "codex",
    thinkingBlocks = emptyList(), activities = emptyList(), textBlocks = listOf("答复"), mediaParts = emptyList(),
)

private fun prompt(seq: Long) = ChatTurn.User("user-$seq", seq, listOf(UiPart.Text("提问")), emptyList())

class ReplyAvatarSelectionTest {
    private val turns = listOf(prompt(1), reply(2), prompt(3), reply(4, 8))
    private val waiting = OptimisticUserMessage("new", "新问题", 8L)
    private val queued = waiting.copy(queued = true)
    private val event = ChatTurn.SystemEvent("sys-9", 9L, "compact_started", "整理上下文")

    @Test fun onlyTheCurrentReplyMirrorsEvenWhenSystemEventsOrQueuedPromptsFollowIt() {
        val items = buildChatItems(turns + event, listOf(queued))
        assertEquals("asst-4", latestReplyAvatarKey(items, false, 0))
        assertEquals("asst-4", latestReplyAvatarKey(items, false, 6))
        assertNull(latestReplyAvatarKey(buildChatItems(turns, listOf(waiting)), false, 0))
        assertNull(latestReplyAvatarKey(buildChatItems(turns + prompt(9), emptyList()), false, 0))
        assertNull(latestReplyAvatarKey(emptyList(), false, 0))
    }

    @Test fun aNewDraftTakesOverButAnEmptyStatusCannotReanimateThePreviousTurn() {
        val items = buildChatItems(turns, listOf(queued), standalone = true)
        assertEquals(ChatItem.Live.key, latestReplyAvatarKey(items, true, 9))
        assertNull(latestReplyAvatarKey(items, false, 9))
        assertEquals("asst-4", latestReplyAvatarKey(items, false, 6))
        val committed = buildChatItems(turns, listOf(waiting.copy(afterSeq = 3)))
        assertEquals("asst-4", latestReplyAvatarKey(committed, false, 4))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w360dp-h720dp")
class ReplyAvatarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun draftToolAndFinalAnswerShareOneMirrorWithoutOverwritingApproval() {
        val controller = AgentAvatarController(greet = false)
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "reply-avatar")
        store.save("session", AgentIdentity("codex", 14, "赤凤"))
        val turns = mutableStateOf<List<ChatTurn>>(listOf(reply(1), prompt(2)))
        val draft = mutableStateOf(StreamingMessageState(active = true, text = "正在处理", ownerSeq = 2))
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                CompositionLocalProvider(
                    LocalSessionAvatarKey provides "session",
                    LocalAgentIdentities provides store,
                    LocalAgentAvatarController provides controller,
                ) {
                    Column {
                        AgentAvatar(
                            store.getOrNull("session", "codex")!!, 44.dp, "approval",
                            controller = controller, shareFrame = true, badgeTool = "codex",
                            modifier = Modifier.testTag("session_header_avatar"),
                        )
                        ChatView(
                            tool = "codex", messages = emptyList(), syncingHistory = false,
                            precomputedTurns = turns.value, streamingDraft = draft.value,
                            optimisticUserMessages = emptyList(), decodeParts = { emptyList() },
                            fetchedMediaPaths = emptyMap(), onCopyText = { _, _ -> }, onQuoteMessage = { _, _, _ -> },
                            onAutoFetchMedia = {}, onOpenImage = {}, onOpenVideo = {},
                        )
                    }
                }
            }
        }
        fun checkMirrors(count: Int) {
            compose.onAllNodesWithTag("latest_reply_avatar", useUnmergedTree = true).assertCountEquals(count)
            val badge = hasContentDescription(ToolVisuals.label("codex"))
            fun badgeCount(tag: String) = compose.onAllNodes(badge and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
            badgeCount("session_header_avatar").assertCountEquals(1)
            badgeCount("latest_reply_avatar").assertCountEquals(0)
            compose.runOnIdle { assertEquals("approval", controller.director.activeAction) }
        }
        checkMirrors(1)
        val tool = TranslatedToolActivity("call", ToolActivityKind.READ, "读取", "说明", "执行中", true, false)
        compose.runOnIdle {
            turns.value += reply(3).copy(textBlocks = emptyList(), timeline = listOf(TurnWorkStep.Activity(tool)))
            draft.value = StreamingMessageState(active = true, status = "等待审批", ownerSeq = 2)
        }
        checkMirrors(1)
        compose.runOnIdle {
            turns.value = turns.value.dropLast(1) + reply(3, 5)
            draft.value = StreamingMessageState()
        }
        checkMirrors(1)
        compose.runOnIdle { turns.value += prompt(6) }
        checkMirrors(0)
    }
}
