@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.timetable

import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import kotlinx.serialization.json.JsonElement

enum class TimetableErrorCode {
    ACCESS_DENIED,
    AUTH_REQUIRED,
    LOGIN_PAGE,
    UPSTREAM_ERROR,
    SCHEMA_CHANGED,
    INVALID_INPUT,
    RESPONSE_TOO_LARGE,
}

class TimetableParseException(
    val code: TimetableErrorCode,
    val detail: DiagnosticDetail = DiagnosticDetail.RESPONSE_NON_JSON,
) : Exception(code.name, null, false, false)

/** 校内课表响应协议已闭源；缓存模型与本机日期算法继续公开。 */
object TimetableProtocol {
    const val MAX_WEEKS = 30
    const val MAX_PERIOD = 14
    fun parseIndex(raw: String): TimetableIndex = denied()
    fun parseWeek(raw: String, term: TimetableTerm, week: Int): TimetableWeek = denied()
    internal fun parseIndex(root: JsonElement): TimetableIndex = denied()
    internal fun parseWeek(root: JsonElement, term: TimetableTerm, week: Int): TimetableWeek = denied()
    private fun denied(): Nothing = throw TimetableParseException(TimetableErrorCode.ACCESS_DENIED)
}
