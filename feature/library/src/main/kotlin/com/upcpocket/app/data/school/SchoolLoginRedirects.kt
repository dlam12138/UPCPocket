package com.upcpocket.app.data.school
import java.io.IOException

@Suppress("UNUSED_PARAMETER")
internal class SchoolLoginRedirects(
    private val allowed: (String) -> Boolean,
    private val businessAuth: (String) -> Boolean,
    private val fetch: (String) -> LoginHttpPage,
) {
    fun resolve(start: String): LoginDestination = throw LoginPageException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。")
}
internal data class LoginHttpPage(val status: Int, val location: String? = null, val html: String? = null)
internal data class LoginDestination(val url: String, val html: String? = null)
internal class LoginPageException(message: String) : IOException(message)
@Suppress("UNUSED_PARAMETER") internal fun isNativeSchoolAuthUrl(url: String): Boolean = false
@Suppress("UNUSED_PARAMETER") internal fun loginHost(url: String): String = "学校登录页"
@Suppress("UNUSED_PARAMETER") internal fun isCasLoginFrame(url: String): Boolean = false
@Suppress("UNUSED_PARAMETER") internal fun isCasLoginPage(url: String): Boolean = false
@Suppress("UNUSED_PARAMETER")
internal fun fetchLoginPage(url: String, userAgent: String, getCookie: (String) -> String?, setCookie: (String, String) -> Unit): LoginHttpPage = throw LoginPageException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。")
