package com.upcpocket.app.ui.library
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.upcpocket.app.library.ChaoxingService

@Composable
@Suppress("UNUSED_PARAMETER")
fun ChaoxingLoginScreen(service: ChaoxingService, onBack: () -> Unit, onLoggedIn: () -> Unit) {
    Column {
        Text("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。")
        TextButton(onClick = onBack) { Text("返回") }
    }
}

@Suppress("UNUSED_PARAMETER") internal fun shouldKeepLoginLoading(raw: String): Boolean = false
@Suppress("UNUSED_PARAMETER") internal fun shouldReloadSeatAfterSso(raw: String): Boolean = false
@Suppress("UNUSED_PARAMETER") internal fun isAllowedChaoxingLoginUrl(raw: String): Boolean = false
@Suppress("UNUSED_PARAMETER") internal fun chaoxingLoginDestination(raw: String): com.upcpocket.app.platform.diagnostics.DiagnosticDestination = com.upcpocket.app.platform.diagnostics.DiagnosticDestination.UNKNOWN_DESTINATION
internal val chaoxingLoginHosts: Set<String> = emptySet()

internal fun chaoxingLoginMessage(reason: com.upcpocket.app.library.ChaoxingAuthFailure): String = when (reason) {
    com.upcpocket.app.library.ChaoxingAuthFailure.INVALID_CREDENTIALS ->
        "账号或密码不正确，请更新后重试。"
    com.upcpocket.app.library.ChaoxingAuthFailure.INTERACTION_REQUIRED ->
        "需要验证码或二次验证，请用网页登录。"
    com.upcpocket.app.library.ChaoxingAuthFailure.ACCOUNT_UNAVAILABLE -> "没有可用的已保存账号。"
    com.upcpocket.app.library.ChaoxingAuthFailure.ACCOUNT_CHANGED -> "账号已更换，请重新登录。"
    com.upcpocket.app.library.ChaoxingAuthFailure.IDENTITY_MISMATCH -> "登录账号与已保存账号不一致，已拒绝。"
    com.upcpocket.app.library.ChaoxingAuthFailure.SESSION_EXPIRED -> "登录已失效，请重新登录。"
    com.upcpocket.app.library.ChaoxingAuthFailure.INVALID_SESSION -> "登录后没有取得有效会话。"
    com.upcpocket.app.library.ChaoxingAuthFailure.NETWORK_UNAVAILABLE -> "网络不可用，登录未完成。"
    com.upcpocket.app.library.ChaoxingAuthFailure.TLS_ERROR -> "无法安全连接学校服务，请稍后重试。"
    com.upcpocket.app.library.ChaoxingAuthFailure.UPSTREAM_ERROR -> "学校服务暂时不可用，请稍后重试。"
    com.upcpocket.app.library.ChaoxingAuthFailure.ACCESS_DENIED -> "该接口已按安全要求闭源。"
    com.upcpocket.app.library.ChaoxingAuthFailure.PROTOCOL_ERROR -> "登录返回异常，请用网页登录。"
    com.upcpocket.app.library.ChaoxingAuthFailure.CLEANUP_IN_PROGRESS ->
        "正在清理上次登录，完成前不能重新登录。"
    com.upcpocket.app.library.ChaoxingAuthFailure.COOKIE_CLEANUP_FAILED ->
        "上次登录清理失败，请先重试清理。"
    com.upcpocket.app.library.ChaoxingAuthFailure.STALE_WEB_ENTRY ->
        "登录页已过期，请重新打开。"
}
