package com.upcpocket.app.data.classroom

import java.time.Instant
import java.time.LocalDate

enum class FreeClassroomCampus(val label: String) {
    TANGDAOWAN("唐岛湾校区"), GUZHENKOU("古镇口校区"),
}

data class FreeClassroomQuery(
    val campus: FreeClassroomCampus,
    val date: LocalDate,
    val building: String = "全部",
    val periods: Set<Int> = setOf(1, 2),
) {
    fun validate() {
        require(building.isNotBlank() && building.length <= 100) { "请选择教学楼" }
        require(periods.isNotEmpty() && periods.all { it in 1..13 }) { "请选择 1–13 节中的至少一节" }
    }
}

data class FreeClassroomRoom(
    val code: String,
    val name: String,
    val building: String,
    val campus: String,
    val capacity: Int?,
    val available: Boolean,
)

data class FreeClassroomResult(
    val query: FreeClassroomQuery,
    val buildings: List<String>,
    val rooms: List<FreeClassroomRoom>,
    val fetchedAt: Instant,
) {
    val availableRooms: List<FreeClassroomRoom> get() = rooms.filter { it.available }
}

fun interface FreeClassroomRepository {
    suspend fun query(query: FreeClassroomQuery): FreeClassroomResult
}
