@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.timetable

import com.upcpocket.app.platform.diagnostics.DiagnosticDestination

/** 公开版关闭学校网页登录入口。 */
internal object TimetableLoginPolicy {
    fun isAllowed(raw: String): Boolean = false
    fun isAllowedEntry(raw: String): Boolean = false
    fun isSubmissionPage(raw: String?): Boolean = false
    fun canDisplayCasErrorPage(raw: String, status: Int): Boolean = false
    fun sameDocument(first: String?, second: String?): Boolean =
        first != null && second != null && first.substringBefore('#') == second.substringBefore('#')
    fun host(raw: String): String? = null
    fun destination(raw: String): DiagnosticDestination = DiagnosticDestination.UNKNOWN_DESTINATION
}
