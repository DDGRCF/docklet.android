package dev.ddgrcf.docklet

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w400dp-h900dp")
class DocumentPreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun quotedHtmlMeasuresWithoutIntrinsicLayout() {
        val input = "> ```html\n> <p>hello</p>\n> ```"
        compose.setContent {
            DockletTheme(darkTheme = false) {
                MarkdownBlocks(parseMarkdownBlocks(input), Color.Black, {})
            }
        }
        compose.onNodeWithTag("document_thumbnail").assertIsDisplayed()
    }

    @Test
    fun viewportFollowsDoctypeAndHeadAttributes() {
        val doc = "<!DOCTYPE html><html><head lang='en'><title>A</title></head><body>Hello</body></html>"
        val html = offlineDocument(buildSandboxedHtmlDocument(doc, false, false))
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue(html.indexOf("viewport") > html.indexOf("<head lang='en'>"))
        val existing = "<html><head><META name = 'viewport' content='width=640'></head></html>"
        assertEquals(existing, buildSandboxedHtmlDocument(existing, false, false))
        val prefixed = "<!-- note -->\n<!DOCTYPE HTML>"
        val formatted = offlineDocument(buildSandboxedHtmlDocument(prefixed + "<body>Hi</body>", false, false))
        assertTrue(formatted.startsWith(prefixed))
        assertTrue(formatted.indexOf("Content-Security-Policy") < formatted.indexOf("viewport"))
        val bare = "<!doctype html><body>test</body>"
        assertTrue(buildSandboxedHtmlDocument(bare, false, false).startsWith("<!doctype html>"))
    }

    @Test
    fun commentOnly() {
        val blocks = parseMarkdownBlocks("## Section\n\n<!-- internal note -->\n\nVisible")
        compose.setContent { DockletTheme(darkTheme = false) { MarkdownBlocks(blocks, Color.Black, {}) } }
        compose.onNodeWithTag("document_thumbnail").assertDoesNotExist()
        compose.onNodeWithText("Visible").assertExists()
        assertTrue(parseMarkdownBlocks("<div><!-- comment --><b>OK</b></div>").single() is MdBlock.Html)
        assertTrue(parseMarkdownBlocks("```html\n<!-- example -->\n```").single() is MdBlock.Code)
    }

    @Test
    fun fullScreenInlinePreview() {
        val markdown = "```html-preview\n<p>Example</p>\n```"
        compose.setContent { DockletTheme(darkTheme = false) { HtmlPreviewDialog("md", markdown, {}, {}) } }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("html_card").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("html_live").assertDoesNotExist()
        compose.onNodeWithTag("html_card").assertIsDisplayed()
        compose.onNodeWithContentDescription("全屏预览").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("html_live").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun readingPositionSurvivesSourceToggle() {
        val markdown = (1..100).joinToString("\n\n") { "## Chapter $it" }
        compose.setContent { DockletTheme(darkTheme = false) { HtmlPreviewDialog("md", markdown, {}, {}) } }
        fun waitForList() = compose.waitUntil(5000) { compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() }
        waitForList()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(51)
        compose.onNodeWithText("Chapter 52").assertIsDisplayed()
        compose.onNodeWithText("源码").performClick()
        compose.onNodeWithTag("document_source").assertExists()
        compose.onNodeWithText("预览").performClick()
        waitForList()
        compose.onNodeWithText("Chapter 52").assertIsDisplayed()
    }

    @Test
    fun webViewUnavailableReturnsNoPage() {
        assertNull(loadOfflinePage("<p>test</p>") { throw IllegalStateException("No provider") })
    }

    @Test
    fun pdfPanAccountsForLetterboxingAndZoom() {
        val portrait = IntSize(400, 800)
        val landscape = IntSize(800, 400)
        val pan = Offset(900f, -700f)
        assertEquals(Offset.Zero, clampPdfPan(pan, 1f, portrait, portrait))
        assertEquals(Offset(0f, -200f), clampPdfPan(pan, 2f, landscape, portrait))
        assertEquals(Offset(200f, 0f), clampPdfPan(pan, 2f, portrait, landscape))
        assertEquals(Offset(200f, -400f), clampPdfPan(pan, 2f, portrait, portrait))
    }
}
