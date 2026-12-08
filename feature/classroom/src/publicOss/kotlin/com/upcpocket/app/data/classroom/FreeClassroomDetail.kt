@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.data.classroom

import java.io.IOException
import java.time.LocalDate

/** 校内教室响应协议已闭源，不能把缺失数据当作空闲。 */
internal object FreeClassroomDetailProtocol {
    const val ENDPOINT = "https://closed-source.invalid"
    fun formBody(roomCode: String, date: LocalDate): String = throw IOException(CLASSROOM_CLOSED_MESSAGE)
    fun parse(body: String, roomCode: String, date: LocalDate): FreeClassroomDaySchedule =
        throw IOException(CLASSROOM_CLOSED_MESSAGE)
}
