package com.upcpocket.app.data.chaoxing

import com.upcpocket.app.library.SchoolWebCookies

/** 只执行本机默认浏览资料清理，不建立或识别学校会话。 */
object ChaoxingWebCookies {
    fun clearAll() = SchoolWebCookies.clearAllSchoolCookies()
    suspend fun clearAllAndAwait(timeoutMillis: Long = 3_000): Boolean = SchoolWebCookies.clearAllSchoolCookiesAndAwait(timeoutMillis)
    @Suppress("UNUSED_PARAMETER") fun hasSessionCookie(header: String): Boolean = false
}
