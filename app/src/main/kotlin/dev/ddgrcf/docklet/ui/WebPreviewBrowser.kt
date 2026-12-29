package dev.ddgrcf.docklet.ui

import android.graphics.Bitmap
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.ddgrcf.docklet.data.WebPreview

/** 仅供单次工作站预览。禁止把授权头交给页面脚本、日志或系统浏览器。 */
@Suppress("SetJavaScriptEnabled")
internal fun WebView.loadWebPreview(preview: WebPreview, loaded: () -> Unit, failed: () -> Unit) {
    check(preview.allows(preview.url))
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    settings.apply {
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(true) // 新窗口交给 WebChromeClient，默认拒绝，不能替换当前视图。
        mediaPlaybackRequiresUserGesture = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_NO_CACHE
        // 许多单页应用在首屏读取 localStorage。预览使用单独的临时源。
        domStorageEnabled = true
        builtInZoomControls = true
        displayZoomControls = false
        useWideViewPort = true
        loadWithOverviewMode = true
        javaScriptEnabled = true
    }
    // 保留第一方 HttpOnly 授权 Cookie。不要修改其他 WebView 共用的全局开关。
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
    setDownloadListener { _, _, _, _, _ -> }
    webChromeClient = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()
    }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            !preview.allows(request.url.toString())

        // 此回调在后台执行，只检查不可变的源地址，不访问 WebView 或 Compose 状态。
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (!request.isForMainFrame && url.startsWith("data:image/", ignoreCase = true)) return null
            if (preview.allows(url)) return null
            return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), null)
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (!preview.allows(url)) {
                view.stopLoading()
                failed()
            }
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (preview.allows(url)) loaded()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) failed()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            // 开发服务自己返回的 404/500 页面包含调试信息，仍然交给网页展示。
            if (request.isForMainFrame && errorResponse.responseHeaders?.keys?.any {
                    it.equals("X-Docklet-Preview-Error", ignoreCase = true)
                } == true) failed()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            failed()
            return true
        }
    }
    loadUrl(preview.url, preview.headers)
}
