package com.upcpocket.app.library

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** 旧学校域清单已闭源。账号清理现在删除默认 WebView 全部 Cookie，可能退出其他默认网页。 */
object SchoolWebCookies {
    fun clearAllSchoolCookies() {
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
    }
    suspend fun clearAllSchoolCookiesAndAwait(timeoutMillis: Long = 3_000): Boolean =
        withContext(Dispatchers.Main.immediate) {
            withTimeoutOrNull(timeoutMillis) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        val manager = CookieManager.getInstance()
                        manager.removeAllCookies {
                            val clean = runCatching { manager.flush(); !manager.hasCookies() }.getOrDefault(false)
                            if (continuation.isActive) continuation.resume(clean)
                        }
                    } catch (_: Exception) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
            } ?: false
        }
    internal fun cookieNames(header: String): Set<String> = header.split(';').mapNotNull {
        it.trim().substringBefore('=', "").trim().takeIf(String::isNotEmpty)
    }.toSet()
}
