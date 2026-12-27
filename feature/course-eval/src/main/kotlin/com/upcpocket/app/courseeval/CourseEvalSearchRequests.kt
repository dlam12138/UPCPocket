package com.upcpocket.app.courseeval

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CourseEvalSearchRequest(
    val query: String,
    val courseOnly: Boolean = false,
)

/**
 * Thread-safe one-shot handoff allowing Timetable, Curriculum, and Directory
 * to jump into Course Eval with a prefilled search query via host capability wiring.
 */
class CourseEvalSearchRequests {
    private val _pending = MutableStateFlow<CourseEvalSearchRequest?>(null)
    val pending: StateFlow<CourseEvalSearchRequest?> = _pending.asStateFlow()

    fun offer(query: String, courseOnly: Boolean = false) {
        val trimmed = query.trim().take(100)
        if (trimmed.isEmpty()) return
        _pending.value = CourseEvalSearchRequest(query = trimmed, courseOnly = courseOnly)
    }

    fun consume(): CourseEvalSearchRequest? {
        val current = _pending.value
        _pending.value = null
        return current
    }
}
