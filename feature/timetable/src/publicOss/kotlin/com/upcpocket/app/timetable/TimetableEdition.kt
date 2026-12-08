package com.upcpocket.app.timetable

internal object TimetableEdition {
    const val host = "closed-source.invalid"
    const val deniedMessage = "该接口已闭源，公开版不提供在线同步。"
    val deniedDetail: com.upcpocket.app.platform.diagnostics.DiagnosticDetail? = null
    fun isLoginPage(prefix: String): Boolean = false
}
