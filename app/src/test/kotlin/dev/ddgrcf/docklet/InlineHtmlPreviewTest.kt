package dev.ddgrcf.docklet

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w400dp-h900dp")
class InlineHtmlPreviewTest {
    @get:Rule val compose = createComposeRule()
    private val html = "<button onclick='this.textContent=2'>1</button>"
    private val open = "```html-preview\n$html"
    private val closed = "$open\n```"

    @Test
    fun fullscreenMarkdownLoadsHtmlAndSvgWhileBackgroundWaits() {
        val markdown = "```html\n<div>one</div>\n```\n\n```svg\n<svg></svg>\n```"
        val blocks = parseMarkdownBlocks(markdown).filterIsInstance<MdBlock.Code>()
        assertEquals(2, blocks.size)
        val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).asImageBitmap()
        for (block in blocks) {
            RenderCaches.putBitmap(documentSnapshotKey(block.code, block.lang == "svg", false, 368, 208, false), bitmap)
        }
        val shown = mutableStateOf(true)
        var backgroundActive = false
        compose.setContent {
            DockletTheme(darkTheme = false) {
                val active = isPreviewForeground()
                androidx.compose.runtime.SideEffect { backgroundActive = active }
                if (shown.value) HtmlPreviewDialog("md", markdown, {}, { shown.value = false })
            }
        }
        val images = compose.onAllNodesWithContentDescription("文档预览", useUnmergedTree = true)
        compose.waitUntil(5000) { images.fetchSemanticsNodes().size == 2 }
        compose.runOnIdle { assertFalse(backgroundActive) }
        compose.onNodeWithContentDescription("关闭预览").performClick()
        compose.runOnIdle { assertTrue(backgroundActive) }
    }

    @Test
    fun closingNestedPreviewRestoresOnlyItsParent() {
        val child = mutableStateOf(false)
        var active = emptyList<Boolean>()
        compose.setContent {
            val background = isPreviewForeground()
            val parent = rememberPreviewOwner()
            CompositionLocalProvider(LocalPreviewOwner provides parent) {
                val foreground = isPreviewForeground()
                if (child.value) rememberPreviewOwner()
                androidx.compose.runtime.SideEffect { active = listOf(background, foreground) }
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(false, true), active)
            child.value = true
        }
        compose.runOnIdle {
            assertEquals(listOf(false, false), active)
            child.value = false
        }
        compose.runOnIdle { assertEquals(listOf(false, true), active) }
    }

    @Test
    fun oversizedThumbnailShowsBoundedSourceAndKeepsOpenAction() {
        val code = "<article>" + "x".repeat(512 * 1024)
        var opened = false
        compose.setContent {
            DockletTheme(darkTheme = false) {
                DocumentThumbnail("html", code) { opened = true }
            }
        }
        compose.onNodeWithText(code.take(800)).assertIsDisplayed()
        compose.onNodeWithTag("document_thumbnail").performClick()
        assertTrue(opened)
    }

    @Test
    fun staticPreviewUsesRenderedAspectRatioAndRemembersItAfterRecycling() {
        val code = "<section>short</section>"
        val key = documentSnapshotKey(code, svg = false, dark = false, width = 400, height = 492, adaptive = true)
        // 用半分辨率位图模拟高密度屏幕缩小后的截图。显示高度应为 80dp。
        RenderCaches.putBitmap(key, Bitmap.createBitmap(200, 40, Bitmap.Config.ARGB_8888).asImageBitmap())
        val mounted = mutableStateOf(true)
        compose.setContent {
            DockletTheme(darkTheme = false) {
                val session = rememberHtmlSession("a")
                val holder = rememberSaveableStateHolder()
                if (mounted.value) holder.SaveableStateProvider("short") {
                    HtmlPreviewCard(session, MdBlock.Code("html-preview", code)) {}
                }
            }
        }
        val card = compose.onNodeWithTag("html_card")
        compose.waitUntil(5000) {
            card.getUnclippedBoundsInRoot().let { it.bottom - it.top } == 128.dp
        }
        compose.runOnIdle { mounted.value = false }
        card.assertDoesNotExist()
        compose.runOnIdle {
            RenderCaches.clearImages()
            mounted.value = true
        }
        card.assertHeightIsEqualTo(128.dp)
    }

    @Test
    fun passiveSnapshotDoesNotResizeTheCardWhileReadingHistory() {
        val code = "<p>history</p>"
        val key = documentSnapshotKey(code, svg = false, dark = false, width = 400, height = 492, adaptive = true)
        RenderCaches.putBitmap(key, Bitmap.createBitmap(200, 40, Bitmap.Config.ARGB_8888).asImageBitmap())
        compose.setContent {
            DockletTheme(darkTheme = false) {
                CompositionLocalProvider(LocalReadingHistory provides true) {
                    HtmlPreviewCard(rememberHtmlSession("history"), MdBlock.Code("html-preview", code)) {}
                }
            }
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithContentDescription("文档预览").fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("html_card").assertHeightIsEqualTo(308.dp)
        compose.onNodeWithTag("html_interact").performClick()
        compose.onNodeWithText("结束交互").assertIsDisplayed()
    }

    @Test
    fun changingContentAndWindowHeightRespectTheWholeCardLimit() {
        val screen = mutableStateOf(900)
        lateinit var session: HtmlSession
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply { screenHeightDp = screen.value }
            CompositionLocalProvider(LocalConfiguration provides config) {
                DockletTheme(darkTheme = false) {
                    session = rememberHtmlSession("a")
                    MarkdownContent(closed, Color.Black, {}, htmlSession = session)
                }
            }
        }
        val card = compose.onNodeWithTag("html_card")
        compose.onNodeWithTag("html_interact").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("html_live").fetchSemanticsNodes().isNotEmpty() }
        val page = compose.runOnIdle { checkNotNull(session.active) }
        val view = checkNotNull(page.view)
        // Robolectric 没有 Chromium 排版引擎，直接改变子视图的测量高度。
        fun changeHeight(height: Int) {
            compose.runOnIdle {
                view.layoutParams = android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, height)
                view.requestLayout()
                page.loaded = true
            }
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
        }
        changeHeight(84)
        card.assertHeightIsEqualTo(132.dp)
        changeHeight(20000)
        card.assertHeightIsEqualTo(540.dp)
        compose.runOnIdle { screen.value = 360 }
        card.assertHeightIsEqualTo(216.dp)
        compose.onNodeWithTag("html_interact").assertIsDisplayed()
        compose.runOnIdle { assertSame(view, session.active?.view) }
        changeHeight(64)
        card.assertHeightIsEqualTo(112.dp)
    }

    @Test
    fun waitsForTheClosingFenceAndKeepsTheCardHeight() {
        val markdown = mutableStateOf(streamingMarkdown(open))
        compose.setContent {
            DockletTheme(darkTheme = false) {
                MarkdownContent(markdown.value, Color.Black, {}, htmlSession = rememberHtmlSession("a"), streaming = true)
            }
        }
        val card = compose.onNodeWithTag("html_card")
        val height = card.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        compose.onNodeWithTag("html_interact").assertIsNotEnabled()
        compose.onNodeWithText(html, substring = true).assertDoesNotExist()
        compose.runOnIdle { markdown.value = streamingMarkdown(closed) }
        compose.onNodeWithTag("html_interact").assertIsEnabled()
        card.assertHeightIsEqualTo(height)
        compose.onNodeWithTag("html_live").assertDoesNotExist()
        compose.runOnIdle { markdown.value = closed.replace("html-preview", "html") }
        card.assertDoesNotExist()
        compose.onNodeWithTag("document_thumbnail").assertExists()
    }

    @Test
    fun stoppedOrTruncatedPageDoesNotWaitForeverOrRunPartialScript() {
        val streaming = mutableStateOf(true)
        compose.setContent {
            DockletTheme(darkTheme = false) {
                MarkdownContent(open, Color.Black, {}, htmlSession = rememberHtmlSession("incomplete"), streaming = streaming.value)
            }
        }
        compose.onNodeWithText("等待 HTML 内容完整…").assertExists()
        compose.runOnIdle { streaming.value = false }
        compose.onNodeWithText("等待 HTML 内容完整…").assertDoesNotExist()
        compose.onNodeWithText("网页内容不完整", substring = true).assertExists()
        compose.onNodeWithTag("html_interact").assertIsNotEnabled()
        compose.onNodeWithTag("html_live").assertDoesNotExist()
    }

    @Test
    fun livePageSurvivesFullscreenSourceAndItemRecycling() {
        val mounted = mutableStateOf(true)
        val copies = mutableListOf<String>()
        lateinit var session: HtmlSession
        compose.setContent {
            DockletTheme(darkTheme = false) {
                session = rememberHtmlSession("bridge", "chat")
                val holder = rememberSaveableStateHolder()
                if (mounted.value) holder.SaveableStateProvider("message") {
                    MarkdownContent(closed, Color.Black, { copies += it }, htmlSession = session)
                }
            }
        }
        compose.onNodeWithContentDescription("源码").performClick()
        compose.onNodeWithTag("document_source").assertExists()
        compose.runOnIdle { assertNull(session.active) }
        compose.onNodeWithContentDescription("另存为").assertExists()
        compose.onNodeWithContentDescription("关闭预览").performClick()
        compose.onNodeWithTag("html_interact").performClick()
        compose.onNodeWithText("结束交互").assertIsDisplayed()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("html_live").fetchSemanticsNodes().isNotEmpty() }
        val view = compose.runOnIdle { checkNotNull(session.active?.view) }
        compose.runOnIdle {
            assertTrue(view.settings.javaScriptEnabled)
            assertTrue(view.settings.blockNetworkLoads)
            assertFalse(view.settings.allowContentAccess)
            assertFalse(view.settings.allowFileAccess)
            assertFalse(view.settings.domStorageEnabled)
            view.webViewClient.onPageFinished(view, "about:blank")
            assertTrue(checkNotNull(session.active).loaded)
            assertNull(shadowOf(view).lastEvaluatedJavascript)
        }
        compose.onNodeWithContentDescription("全屏预览").performClick()
        compose.onNodeWithTag("html_preview_dialog").assertIsDisplayed()
        compose.onNodeWithTag("html_live").assertIsDisplayed()
        compose.onNodeWithText("源码").performClick()
        compose.onNodeWithTag("document_source").assertExists()
        compose.onNode(hasContentDescription("复制源码") and hasAnyAncestor(hasTestTag("html_preview_dialog"))).performClick()
        compose.onNodeWithText("预览").performClick()
        compose.onNodeWithContentDescription("关闭预览").performClick()
        compose.onNodeWithTag("html_live").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(html), copies)
            assertSame(view, session.active?.view)
            mounted.value = false
        }
        compose.runOnIdle {
            assertNull(view.parent)
            mounted.value = true
        }
        compose.onNodeWithTag("html_live").assertIsDisplayed()
        compose.runOnIdle { assertSame(view, session.active?.view) }
        compose.onNodeWithTag("html_interact").performClick()
        compose.runOnIdle { assertNull(session.active) }
    }

    @Test
    fun identicalCardsDoNotShareAnInteractivePage() {
        lateinit var session: HtmlSession
        compose.setContent {
            DockletTheme(darkTheme = false) {
                session = rememberHtmlSession("a")
                Column {
                    repeat(2) { MarkdownContent(closed, Color.Black, {}, htmlSession = session) }
                }
            }
        }
        val buttons = compose.onAllNodesWithTag("html_interact")
        buttons[0].performClick()
        val first = compose.runOnIdle { checkNotNull(session.active) }
        buttons[1].assertIsDisplayed().performClick()
        compose.runOnIdle { assertNotSame(first, session.active) }
        compose.onAllNodesWithText("结束交互").assertCountEquals(1)
    }
}
