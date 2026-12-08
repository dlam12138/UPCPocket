package com.upcpocket.app.timetable

import java.time.LocalDate

fun interface TimetableDayReader {
    suspend fun read(date: LocalDate): TimetableDayResult
    suspend fun queryDay(date: LocalDate): TimetableDayResult = read(date)
}

enum class TimetableDayFreshness { LIVE, STALE }
enum class TimetableDayFailure { INTERACTION_REQUIRED, AUTH_REQUIRED, NETWORK_UNAVAILABLE, OTHER }

sealed interface TimetableDayResult {
    data class Ready(
        val meetings: List<TimetableMeeting>,
        val fetchedAtEpochMillis: Long,
        val freshness: TimetableDayFreshness = TimetableDayFreshness.STALE,
        val degradedBy: TimetableDayFailure? = null,
        val cacheSaved: Boolean = true,
    ) : TimetableDayResult
    data object OutOfTerm : TimetableDayResult
    data class Unavailable(val reason: TimetableDayFailure) : TimetableDayResult
    data object NotSynced : TimetableDayResult
    data object ReadError : TimetableDayResult
    data object AccountChanged : TimetableDayResult
}
