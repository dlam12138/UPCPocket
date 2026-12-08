package com.upcpocket.app.data.classroom

import java.time.Instant
import java.time.LocalDate

data class FreeClassroomPeriodSlot(
    val period: Int,
    val occupied: Boolean,
    val label: String? = null,
)

data class FreeClassroomDayCourse(
    val periods: List<Int>,
    val name: String,
)

data class FreeClassroomDaySchedule(
    val roomCode: String,
    val date: LocalDate,
    val weekLabel: String?,
    val slots: List<FreeClassroomPeriodSlot>,
    val courses: List<FreeClassroomDayCourse>,
)

fun interface FreeClassroomDetailRepository {
    suspend fun queryDetail(roomCode: String, date: LocalDate): FreeClassroomDaySchedule
}
