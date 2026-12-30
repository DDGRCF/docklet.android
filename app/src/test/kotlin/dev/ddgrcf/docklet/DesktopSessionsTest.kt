package dev.ddgrcf.docklet

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.core.store.SessionEntity
import dev.ddgrcf.docklet.proto.v1.*
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import dev.ddgrcf.docklet.vm.QuotaInfoUi
import dev.ddgrcf.docklet.vm.QuotaWindowUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class DesktopSessionsTest {
    @get:Rule val ui = createComposeRule()

    private val entry = HistoryEntry(tool = "codex", title = "桌面项目", cwd = "/work/Example",
        conversation = Conversation(id = "id", resumable = true))
    private val calls = mutableListOf<String>()
    private var opened = ""
    private fun render(mode: String, supported: Boolean = true, scan: (suspend () -> DesktopSessionsResponse)? = null) {
        val actions = DesktopActions(
            request = { action, token ->
                calls += action
                if (action == "scan" && scan != null) scan()
                else if (action == "claim") {
                    check(token == "selected")
                    DesktopSessionsResponse(session = Session(id = "desktop:link", tool = entry.tool))
                } else {
                    DesktopSessionsResponse(candidates = listOf(DesktopCandidate(
                        token = "selected", entry = entry, mode = if (action == "status") "resume" else mode)))
                }
            },
            page = { item, _, _ ->
                check(item == entry)
                GetMessagesResponse(messages = listOf(Message(seq = 1, role = Role.ROLE_USER,
                    parts = listOf(Part(text = TextPart(text = "只读内容"))))))
            },
            open = { opened = it.id },
        )
        ui.setContent {
            DockletTheme(darkTheme = false) {
                BridgeContent(bridgeId = "bridge", bridgeName = "Demo", sessions = emptyList(), history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> },
                    desktop = actions.takeIf { supported })
            }
        }
        ui.onNodeWithContentDescription("新建会话").performClick()
        ui.runOnIdle { assertEquals(emptyList<String>(), calls) }
    }

    @Test fun menuKeepsPinFirstAndDetachesWithoutStop() {
        val link = SessionEntity("b", "desktop:link", "codex", "/work", "桌面项目", null, true, 1, 1)
        var detached = false
        ui.setContent {
            DockletTheme(darkTheme = false) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = listOf(link), history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> },
                    onDeleteSession = { detached = it == link })
            }
        }
        ui.onNodeWithText("桌面项目").performTouchInput { longClick() }
        val order = listOf("置顶会话", "移入工程", "复制会话 ID", "解除接管")
            .map { ui.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(order.sorted(), order)
        ui.onNodeWithText("停止并移除会话").assertDoesNotExist()
        ui.onNodeWithText("解除接管").performClick()
        ui.onNodeWithText("桌面 Agent 会继续运行", substring = true).assertIsDisplayed()
        ui.onNode(hasText("解除接管") and hasClickAction()).performClick()
        ui.runOnIdle { assertEquals(true, detached) }
    }

    @Test fun inspectingOtherQuotaKeepsTheChosenAgentAndWorkspace() {
        var started: Pair<String, String>? = null
        val quota = QuotaInfoUi(windows = listOf(
            QuotaWindowUi("Gemini 5h", 10), QuotaWindowUi("Gemini 7d", 85),
            QuotaWindowUi("Claude/GPT 5h", 5), QuotaWindowUi("Claude/GPT 7d", 3),
        ))
        ui.setContent {
            DockletTheme(darkTheme = false) {
                BridgeContent(bridgeName = "Demo", sessions = emptyList(), history = emptyList(),
                    tools = listOf("codex", "agy").map { ToolInfo(name = it, installed = true) },
                    workspaces = listOf("/a/src", "/b/src").map { Workspace(cwd = it, name = "src") },
                    toolQuotas = mapOf("antigravity" to quota), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { tool, cwd, _ -> started = tool to cwd })
            }
        }
        ui.onNodeWithContentDescription("新建会话").performClick()
        ui.onNodeWithText("/a/src").performClick()
        ui.onNodeWithText("浏览目录或新建工作区").assertIsDisplayed()
        ui.onNodeWithText("/b/src").performClick()
        ui.onNodeWithText("Gemini 7d 剩 15%").assertIsDisplayed()
        ui.onNodeWithText("另 3 项").performClick()
        ui.onNodeWithText("Claude/GPT 7d", substring = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("codex").assertIsSelected()
        ui.onNodeWithText("启动会话").performClick()
        assertEquals("codex" to "/b/src", started)
    }

    @Test fun stationWithoutDesktopDiscoveryHidesEntry() {
        render("view", supported = false)
        ui.onNodeWithText("桌面会话").assertDoesNotExist()
    }

    @Test fun loadingAndEmptyDesktopKeepTheFormHeight() {
        val result = kotlinx.coroutines.CompletableDeferred<DesktopSessionsResponse>()
        render("view", scan = { result.await() })
        val pages = ui.onNodeWithTag("session_pages")
        val height = pages.getUnclippedBoundsInRoot()
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("正在扫描桌面会话…").assertIsDisplayed()
        assertEquals(height, pages.getUnclippedBoundsInRoot())
        ui.runOnIdle { result.complete(DesktopSessionsResponse()) }
        ui.waitForIdle()
        ui.onNodeWithText("未发现可识别的桌面会话", substring = true).assertIsDisplayed()
        assertEquals(height, pages.getUnclippedBoundsInRoot())
        assertEquals(listOf("scan"), calls)
    }

    @Test fun switchingSlidesWithinTheNewSessionHeight() {
        render("view")
        fun bounds() = ui.onNodeWithTag("session_pages").getUnclippedBoundsInRoot()
        val form = bounds()
        val terminal = ui.onNodeWithTag("start_shell_terminal_button")
        val start = terminal.getUnclippedBoundsInRoot().left
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithText("桌面会话").performClick()
            ui.mainClock.advanceTimeBy(112)
            val left = terminal.getUnclippedBoundsInRoot().left
            check(left < start && left > start - (form.right - form.left))
            assertEquals(form, bounds())
            ui.onNodeWithText("新建会话").performClick()
            ui.mainClock.advanceTimeBy(64)
            assertEquals(form, bounds())
        } finally {
            ui.mainClock.autoAdvance = true
        }
        assertEquals(form, bounds())
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").assertIsDisplayed().performClick()
        assertEquals(form, bounds())
        ui.onNodeWithText("新建会话").performClick()
        assertEquals(form, bounds())
        terminal.assertIsDisplayed()
    }

    @Test fun desktopResultsAndPositionOutliveDetailAndTabChanges() {
        val candidates = List(24) { index ->
            DesktopCandidate(token = "item-$index", entry = entry.copy(title = "项目 $index"), mode = "view")
        }
        render("view", scan = { DesktopSessionsResponse(candidates = candidates) })
        ui.onNodeWithText("桌面会话").performClick()
        val search = ui.onNode(hasSetTextAction())
        search.performTextInput("example")
        ui.onNodeWithTag("desktop_candidates").performScrollToIndex(12)
        val row = ui.onNodeWithText("项目 12")
        val position = row.assertIsDisplayed().getUnclippedBoundsInRoot()
        row.performClick()
        ui.onNodeWithTag("desktop_detail_back").performClick()
        assertEquals(position, row.getUnclippedBoundsInRoot())
        row.performClick()
        ui.onNodeWithText("新建会话").performClick()
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithTag("desktop_detail_back").assertDoesNotExist()
        search.assertTextContains("example")
        assertEquals(position, row.getUnclippedBoundsInRoot())
        ui.runOnIdle { assertEquals(listOf("scan"), calls) }
    }

    @Test fun refreshKeepsResultsVisibleUntilReplacementArrives() {
        val refreshed = kotlinx.coroutines.CompletableDeferred<DesktopSessionsResponse>()
        val row = DesktopCandidate(token = "selected", entry = entry, mode = "view")
        render("view", scan = {
            if (calls.size == 1) DesktopSessionsResponse(candidates = listOf(row)) else refreshed.await()
        })
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").assertIsDisplayed()
        ui.onNode(hasContentDescription("刷新") and hasAnyAncestor(hasTestTag("session_pages"))).performClick()
        ui.onNodeWithText("桌面项目").assertIsDisplayed().assertIsNotEnabled()
        ui.runOnIdle {
            assertEquals(listOf("scan", "scan"), calls)
            refreshed.complete(DesktopSessionsResponse(candidates = listOf(row.copy(entry = entry.copy(title = "新项目")))))
        }
        ui.onNodeWithText("新项目").assertIsDisplayed().assertIsEnabled()
    }

    @Test fun previewIsReadOnlyAndScanIsExplicit() {
        render("attach")
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").performClick()
        ui.onNodeWithText("查看完整对话（只读）").performClick()
        ui.onNodeWithText("只读内容").assertIsDisplayed()
        ui.onNodeWithTag("desktop_detail_back").assertContentDescriptionEquals("返回").performClick()
        ui.runOnIdle { assertEquals(listOf("scan"), calls) }
        ui.onNodeWithText("接管会话").performClick()
        ui.runOnIdle {
            assertEquals("desktop:link", opened)
            assertEquals(listOf("scan", "claim"), calls)
        }
    }

    @Test fun waitingDoesNotAutomaticallyResume() {
        render("wait")
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").performClick()
        ui.onNodeWithText("等待接管").performClick()
        ui.onNodeWithText("恢复会话").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals("", opened)
            assertEquals(listOf("scan", "status"), calls)
        }
    }

    @Test fun viewOnlyAndSearch() {
        val rows = listOf(DesktopCandidate(entry = entry))
        assertEquals(rows, rows.matchingDesktop("example"))
        assertEquals(rows, rows.matchingDesktop(" CoDeX "))
        assertEquals(emptyList<DesktopCandidate>(), rows.matchingDesktop("id"))
        render("view")
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").performClick()
        ui.onNodeWithText("接管会话").assertDoesNotExist()
        ui.onNodeWithText("恢复会话").assertDoesNotExist()
    }
}
