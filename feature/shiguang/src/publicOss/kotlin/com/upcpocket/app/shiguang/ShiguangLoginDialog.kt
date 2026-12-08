package com.upcpocket.app.shiguang
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.compose.runtime.Composable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun ShiguangLoginDialog(
    client: ShiguangService,
    attempt: ShiguangInteractiveAttempt,
    syntheticResources: ShiguangWebResourceProvider? = null,
    onSuccess: () -> Unit,
    onFailure: (ShiguangFailure?) -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(onDismissRequest = onClose, title = { Text("接口已闭源") }, text = { Text("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }, confirmButton = { TextButton(onClick = onClose) { Text("关闭") } })
}
internal interface ShiguangWebResourceProvider {
    fun intercept(request: WebResourceRequest): WebResourceResponse?
}
