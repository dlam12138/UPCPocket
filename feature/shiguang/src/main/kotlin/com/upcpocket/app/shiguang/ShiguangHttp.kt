package com.upcpocket.app.shiguang

import com.upcpocket.app.upcauth.UpcShiguangCookie
import okhttp3.*

internal enum class ShiguangEndpoint(val path: String) { ACTIVITIES(""), PARTICIPATIONS(""), ACTIVITY_DETAIL(""), PRACTICE_DETAIL(""), SUMMARY("") }
@Suppress("UNUSED_PARAMETER")
internal class ShiguangSession(cookies: List<UpcShiguangCookie>, val identityVerified: Boolean) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
    override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
    fun clear() = Unit
    override fun toString() = "ShiguangSession([REDACTED])"
}
internal interface ShiguangDataSource {
    suspend fun page(session: ShiguangSession, page: Int, keyword: String, mine: Boolean): ShiguangPage
    suspend fun detail(session: ShiguangSession, item: ShiguangActivity): ShiguangDetail
    suspend fun summary(session: ShiguangSession): ShiguangSummary
}
@Suppress("UNUSED_PARAMETER")
internal class ShiguangApi(private val client: OkHttpClient = OkHttpClient()) : ShiguangDataSource {
    override suspend fun page(session: ShiguangSession, page: Int, keyword: String, mine: Boolean): ShiguangPage = throw ShiguangException(ShiguangFailure.ACCESS_DENIED)
    override suspend fun detail(session: ShiguangSession, item: ShiguangActivity): ShiguangDetail = throw ShiguangException(ShiguangFailure.ACCESS_DENIED)
    override suspend fun summary(session: ShiguangSession): ShiguangSummary = throw ShiguangException(ShiguangFailure.ACCESS_DENIED)
}
