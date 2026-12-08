package com.upcpocket.app.ui.ecard

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.upcpocket.app.ui.components.GlassAlertDialog
import com.upcpocket.app.data.cardhistory.*
import java.util.concurrent.atomic.AtomicBoolean

@Suppress("UNUSED_PARAMETER")
internal fun showCasHttpErrorPage(url: String, status: Int, navigation: CardHistoryWebNavigation): Boolean = false

internal class CardHistoryLoginCallbackGate {
    private val active = AtomicBoolean(true)
    fun isActive(): Boolean = active.get()
    fun finish(): Boolean = active.getAndSet(false)
    fun invalidate() { active.set(false) }
}

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun CardHistoryLoginDialog(
    client: CardHistoryClient,
    attempt: CardHistoryInteractiveAttempt,
    syntheticResources: CardHistoryWebResourceProvider? = null,
    onSuccess: () -> Unit,
    onFailure: (CardHistoryFailure?) -> Unit,
    onClose: () -> Unit,
) {
    GlassAlertDialog(
        onDismissRequest = onClose,
        title = { Text("校园卡接口已闭源") },
        text = { Text("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
}

internal fun interface CardHistoryWebResourceProvider {
    fun intercept(request: WebResourceRequest): WebResourceResponse?
}
