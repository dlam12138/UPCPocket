package com.upcpocket.app.ui.school
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.SslErrorHandler
import android.net.http.SslError
import kotlinx.coroutines.CoroutineScope

/** 公开版本不再打开学校认证页面。 */
@Suppress("UNUSED_PARAMETER")
internal open class SchoolLoginWebViewClient(
    private val scope: CoroutineScope,
    private val allowed: (String) -> Boolean,
    private val onLoading: (Boolean) -> Unit,
    private val onError: (String?) -> Unit,
    private val onResolved: (String) -> Boolean = { false },
    private val nativeGetUrl: (String) -> Boolean = { false },
) : WebViewClient() {
    fun load(view: WebView, url: String) { onLoading(false); onError("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) { handler.cancel() }
    fun dispose(view: WebView?) = Unit
}
internal const val CAS_VIEWPORT_REPAIR = ""
