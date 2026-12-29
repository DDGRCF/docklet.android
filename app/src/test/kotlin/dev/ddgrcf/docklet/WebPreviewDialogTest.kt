package dev.ddgrcf.docklet

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.data.WebPreview
import dev.ddgrcf.docklet.data.WebPreviewTarget
import dev.ddgrcf.docklet.ui.*
import dev.ddgrcf.docklet.ui.theme.DockletTheme
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w400dp-h900dp")
class WebPreviewDialogTest {
    @get:Rule val compose = createComposeRule()

    private class Preview : WebPreview {
        override val url = "http://127.0.0.1:41001/"
        override val headers = mapOf("X-Test" to "sample")
        override val expiredCookie = "test=; Max-Age=0"
        override val latencyMs = 42L
        override val failed = MutableStateFlow(false)
        override fun allows(url: String) = url.startsWith(this.url)
        var closed = 0
        override fun close() { closed++ }
    }

    @Test fun chatWaitsForTapThenClosesTheConnectionOnDisconnectFailureAndDismiss() {
        val opened = mutableListOf<Preview>()
        val selected = mutableStateOf<WebPreviewTarget?>(null)
        val handler = MarkdownLinkHandler(webPreview = WebPreviewLauncher("Fedora") { selected.value = it })
        compose.setContent {
            DockletTheme(darkTheme = false) {
                CompositionLocalProvider(LocalMarkdownLinkHandler provides handler) {
                    MarkdownContent("http://localhost:5173", Color.Black, {})
                    selected.value?.let { target ->
                        WebPreviewDialog("Fedora", target, open = { Preview().also { opened.add(it) } }) {
                            selected.value = null
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("通过 Fedora 预览").assertIsDisplayed()
        assertTrue(opened.isEmpty())
        compose.onNodeWithTag("web_preview_card").performClick()
        compose.onNodeWithTag("web_preview_page").assertIsDisplayed()
        compose.onNodeWithText("127.0.0.1:41001", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("刷新预览").performClick()
        compose.onNodeWithText("Fedora").performClick()
        compose.onNodeWithText("42 毫秒").assertIsDisplayed()
        compose.onNodeWithText("断开连接").performClick()
        compose.onNodeWithText("预览已断开").assertIsDisplayed()
        compose.onNodeWithTag("web_preview_page").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, opened.single().closed) }

        compose.onNodeWithText("重新连接").performClick()
        compose.runOnIdle { opened[1].failed.value = true }
        compose.onNodeWithText("无法打开预览").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithContentDescription("关闭预览").performClick()
        compose.onNodeWithTag("web_preview_dialog").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(1, 1, 1), opened.map { it.closed }) }
    }

    @Test fun openingFailureIncludesActionableAdviceButNoPrivateAddressOrException() {
        val target = checkNotNull(WebPreviewTarget.parse("http://127.0.0.1:3000/app?q=private"))
        compose.setContent {
            DockletTheme(darkTheme = false) {
                WebPreviewDialog("Work", target, open = { throw IOException("private") }) {}
            }
        }
        compose.onNodeWithText("127.0.0.1:3000/app").assertIsDisplayed()
        compose.onNodeWithText("web_preview_ports", substring = true).assertIsDisplayed()
        compose.onNodeWithText("private", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("web_preview_page").assertDoesNotExist()
    }

    @Test fun webViewOnlyAllowsTheActivePhoneOriginForBothPagesAndResources() {
        val preview = Preview()
        val view = WebView(ApplicationProvider.getApplicationContext())
        try {
            view.loadWebPreview(preview, loaded = {}, failed = { fail("unexpected load failure") })
            assertFalse(view.settings.allowFileAccess)
            assertFalse(view.settings.allowContentAccess)
            assertTrue(view.settings.javaScriptEnabled)
            assertTrue(view.settings.domStorageEnabled)
            val client = view.webViewClient
            for (url in listOf("https://example.org", "http://127.0.0.1:41002/", "file:///tmp/test", "content://example/test")) {
                assertTrue(client.shouldOverrideUrlLoading(view, Request(url)))
                assertEquals(403, client.shouldInterceptRequest(view, Request(url))?.statusCode)
            }
            val local = Request(preview.url + "app.js")
            assertFalse(client.shouldOverrideUrlLoading(view, local))
            assertNull(client.shouldInterceptRequest(view, local))
            val data = "data:image/png;base64,AA=="
            assertNull(client.shouldInterceptRequest(view, Request(data, main = false)))
            assertEquals(403, client.shouldInterceptRequest(view, Request(data))?.statusCode)
            assertEquals(403, client.shouldInterceptRequest(view, Request("data:text/html,hello", main = false))?.statusCode)
        } finally {
            view.destroy()
        }
    }

    private class Request(private val address: String, private val main: Boolean = true) : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(address)
        override fun isForMainFrame() = main
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = "GET"
        override fun getRequestHeaders() = emptyMap<String, String>()
    }
}
