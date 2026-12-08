@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.grades

internal class GradesProtocolException(val failure: GradesRemoteFailure) :
    Exception(failure.name, null, false, false)

/** 校内成绩响应协议已闭源；本机成绩快照和统计继续公开。 */
internal object GradesProtocol {
    const val MAX_COURSES_PER_TERM = 5_000
    fun parseIndex(raw: String): GradesIndex = throw GradesProtocolException(GradesRemoteFailure.ACCESS_DENIED)
    fun parseTerm(raw: String, term: GradesTerm): List<GradesCourse> =
        throw GradesProtocolException(GradesRemoteFailure.ACCESS_DENIED)
}
