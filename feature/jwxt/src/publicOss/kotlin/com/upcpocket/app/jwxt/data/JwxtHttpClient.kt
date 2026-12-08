@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.jwxt.data

import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.upcauth.UpcJwxtCookie
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/** 仅保留内存会话类型；不会发出或采纳网络 Cookie。 */
internal class JwxtSession(cookies: List<UpcJwxtCookie>, val owner: SchoolAccountReference) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
    override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
    fun clear() = Unit
    override fun toString(): String = "JwxtSession([REDACTED])"
}

internal enum class JwxtEndpoint(val path: String) {
    PROFILE(""),
    GRADES_QUERY(""),
    GRADES_LIST(""),
    GRADES_DETAIL(""),
    EXAMS_ARRANGEMENT_QUERY(""),
    EXAMS_ARRANGEMENT_LIST(""),
    EXAMS_IN_CLASS_QUERY(""),
    EXAMS_IN_CLASS_LIST(""),
    EXAMS_LEVEL_LIST(""),
    EXAMS_DEFERRED_QUERY(""),
    EXAMS_DEFERRED_LIST(""),
    EXAMS_MAKEUP_QUERY(""),
    PLAN_EXECUTION(""),
    PLAN_COMPLETION_INDEX(""),
    PLAN_COMPLETION_LIST(""),
    SCHEDULE_TIMETABLE(""),
    SCHEDULE_CALENDAR(""),
    SELECTION_RESULT_QUERY(""),
    SELECTION_RESULT_LIST(""),
    SELECTION_PRE_QUERY(""),
    SELECTION_PRE_LIST(""),
    SELECTION_PROGRESS_QUERY(""),
    SELECTION_PROGRESS_LIST(""),
    CLASSROOM_QUERY(""),
    CLASSROOM_BUILDINGS_AJAX(""),
    CLASSROOM_INIT_JC(""),
    CLASSROOM_GRID(""),
    GRADUATION_LIST(""),
    WARNING_LIST(""),
    STATUS_CHANGE_LIST(""),
    NOTICES_ANNOUNCEMENT(""),
    NOTICES_MESSAGE(""),
    NOTICES_LEAVE(""),
}

internal interface JwxtRemoteDataSource {
    suspend fun get(
        session: JwxtSession,
        endpoint: JwxtEndpoint,
        query: Map<String, String> = emptyMap(),
    ): String

    suspend fun postForm(
        session: JwxtSession,
        endpoint: JwxtEndpoint,
        form: Map<String, String> = emptyMap(),
    ): String
}

/** 校内教务 HTTP 实现已闭源，公开版固定拒绝网络调用。 */
internal class JwxtHttpClient(private val baseClient: OkHttpClient = OkHttpClient()) : JwxtRemoteDataSource {
    override suspend fun get(session: JwxtSession, endpoint: JwxtEndpoint, query: Map<String, String>): String =
        throw JwxtException(JwxtFailure.ACCESS_DENIED)
    override suspend fun postForm(session: JwxtSession, endpoint: JwxtEndpoint, form: Map<String, String>): String =
        throw JwxtException(JwxtFailure.ACCESS_DENIED)
}
