package dev.ddgrcf.sidekick

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.TextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import dev.ddgrcf.sidekick.vm.BtwSheetState
import dev.ddgrcf.sidekick.vm.BtwTurnUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h720dp")
class GroupComposerMotionTest {
    @get:Rule val ui = createComposeRule()

    @Test fun composerHeightMovesInBothDirectionsWithoutDuplicatingButtons() {
        var expanded by mutableStateOf(false)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                ComposerRows(expanded = expanded, leading = { Box(Modifier.size(48.dp)) },
                    field = { modifier -> TextField("", {}, modifier) }, tools = {},
                    trailing = { ComposerTrailingControls(false, hasPayload = false, onSend = {}, onInterrupt = {}) })
            }
        }
        fun height(): Float {
            ui.onAllNodesWithTag("composer_send_button").assertCountEquals(1)
            return ui.onNodeWithTag("composer_rows").fetchSemanticsNode().boundsInRoot.height
        }
        val idle = height()
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnIdle { expanded = true }
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(80)
            val rising = height()
            ui.mainClock.advanceTimeBy(300)
            val full = height()
            assertTrue("展开过渡 $idle < $rising < $full", rising > idle && rising < full)
            ui.runOnIdle { expanded = false }
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(80)
            val falling = height()
            assertTrue("收起过渡 $idle < $falling < $full", falling > idle && falling < full)
            ui.mainClock.advanceTimeBy(300)
            assertEquals(idle, height(), 1f)
        } finally { ui.mainClock.autoAdvance = true }
    }

    private fun aside(turns: List<BtwTurnUi> = emptyList()) {
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BtwBottomSheet("codex", BtwSheetState(visible = true, turns = turns), onDismiss = {},
                    onSendQuestion = {}, onCancelQuery = {}, onRetryTurn = {}, onClearQuote = {},
                    onClearHistory = {}, onCopyText = { _, _ -> })
            }
        }
        ui.mainClock.advanceTimeBy(1500)
    }

    @Test fun quickQuestionsHaveIntermediateHeightsInBothDirectionsAndReverseWithoutRemovingDraft() {
        aside()
        val input = ui.onNodeWithTag("btw_input_field")
        input.performTextInput("保留草稿")
        val open = ui.onNodeWithContentDescription("展开快捷提问")
        val close = ui.onNodeWithContentDescription("收起快捷提问")
        fun height() = ui.onNodeWithTag("btw_suggestions", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            open.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(144)
            val rising = height()
            ui.mainClock.advanceTimeBy(480)
            val full = height()
            assertTrue("打开时有中间帧 $rising / $full", rising > 0f && rising < full)
            close.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(144)
            val falling = height()
            assertTrue("收起时有中间帧 $falling / $full", falling > 0f && falling < full)
            open.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(480)
            assertEquals(full, height(), 1f)
            close.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(480)
            ui.onNodeWithText("目前进展到哪了？").assertDoesNotExist()
            input.assertTextContains("保留草稿")
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun quickQuestionsRemainReachableAfterLongHistory() {
        aside(List(8) { BtwTurnUi(id = "q$it", question = "进度 $it", answer = "已经完成第 $it 项。".repeat(4), isLoading = false) })
        ui.onNodeWithContentDescription("展开快捷提问").performClick()
        ui.onNodeWithText("目前进展到哪了？").assertIsDisplayed()
        ui.captureGroupPreview("btw-expanded")
        ui.onNodeWithText("下一步要注意什么？").assertIsDisplayed()
        ui.onNodeWithTag("btw_input_field").assertIsDisplayed()
        ui.onNodeWithContentDescription("收起快捷提问").performClick()
        ui.onNodeWithText("目前进展到哪了？").assertDoesNotExist()
    }

    @Test fun historyLookupStartsCollapsedAndOnlyOpensOnRequest() {
        val parsed = checkNotNull(dev.ddgrcf.sidekick.data.groupTaskInput(groupLookupExample))
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                GroupTaskPrompt(parsed) { _, _ -> }
            }
        }
        val header = ui.onNodeWithText("查阅了 1 条群消息")
        header.assertIsDisplayed()
        ui.onNodeWithText("青铜订单按原价交接。").assertDoesNotExist()
        header.performClick()
        ui.onNodeWithText("青铜订单按原价交接。").assertIsDisplayed()
        ui.onNodeWithText("group_history", substring = true).assertDoesNotExist()
        header.performClick()
        ui.onNodeWithText("青铜订单按原价交接。").assertDoesNotExist()
    }

    @Test fun originalSessionShowsOneCleanQuestionAndCanInspectPeerInput() {
        val messages = listOf(
            MessageEntity("b", "c", 1, "ROLE_USER", groupInputExample("answer"), createdMs = 1L, model = null),
            MessageEntity("b", "c", 2, "ROLE_ASSISTANT", "正在核对登录页。", createdMs = 2L, model = null),
            MessageEntity("b", "c", 3, "ROLE_USER", groupInputExample("review"), createdMs = 3L, model = null),
            MessageEntity("b", "c", 4, "ROLE_ASSISTANT", "我看过了，登录按钮已经恢复。", createdMs = 4L, model = null),
        )
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                Dialog({}, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                    SessionContent(title = "登录页 · Codex", tool = "codex", structuredHistory = true,
                        connectionState = ConnectionState.CONNECTED, messages = messages, decodeParts = { listOf(UiPart.Text(it)) },
                        screenLines = emptyList(), screenRevision = 1L, toast = null, onClearToast = {}, onBack = {},
                        onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {})
                }
            }
        }
        ui.mainClock.advanceTimeBy(600)
        ui.onNodeWithText("群聊 · 小林 · 验收").assertIsDisplayed()
        ui.onAllNodesWithText("请检查登录页").assertCountEquals(1)
        ui.onNodeWithText("界面.png").assertIsDisplayed()
        ui.onNodeWithText("已修复登录按钮").assertDoesNotExist()
        ui.onNodeWithText("public_history", substring = true).assertDoesNotExist()
        ui.captureGroupPreview("task")
        ui.onNodeWithText("小林 接话 · 参考 Pi 的回复").performClick()
        ui.onNodeWithText("已修复登录按钮").assertIsDisplayed()
        ui.onNodeWithText("之前的问题").assertDoesNotExist()
        ui.onNodeWithText("自己的回答").assertDoesNotExist()
        ui.captureGroupPreview("task-review")
    }
}
