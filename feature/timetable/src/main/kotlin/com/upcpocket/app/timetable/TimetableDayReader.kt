package com.upcpocket.app.timetable

import java.time.LocalDate

fun interface TimetableDayReader {
    suspend fun read(date: LocalDate): TimetableDayResult
}

sealed interface TimetableDayResult {
    data class Ready(val meetings: List<TimetableMeeting>, val fetchedAtEpochMillis: Long) : TimetableDayResult
    data object NotSynced : TimetableDayResult
    data object ReadError : TimetableDayResult
    data object AccountChanged : TimetableDayResult
}
