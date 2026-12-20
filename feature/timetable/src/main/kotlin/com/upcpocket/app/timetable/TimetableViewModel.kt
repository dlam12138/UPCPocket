package com.upcpocket.app.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class TimetableViewModel(
    private val service: TimetableService,
) : ViewModel() {

    val state = service.state
    private var operation: Job? = null
    private var interactiveAdoption: Job? = null
    private var interactiveCancellation: Job? = null
    private var started = false

    /**
     * Pager 预加载只允许建立页面/ViewModel，不允许在这里登录或查询课表。
     * 页面成为稳定活动页后才调用一次；重复进入 tab 不重新 open/refresh。
     */
    fun start() {
        if (started) return
        started = true
        operation = viewModelScope.launch {
            service.open()
        }
    }

    fun refresh() = run { service.refresh() }

    fun restoreTodayFromCache() {
        viewModelScope.launch { service.restoreTodayFromCache() }
    }

    fun selectTerm(term: TimetableTerm) = run { service.selectTerm(term) }

    fun selectWeek(week: Int) = run { service.selectWeek(week) }

    fun fetchSelectedWeek() = run { service.fetchSelectedWeek() }

    fun findCustomCourse(id: String?): CustomTimetableCourse? = service.findCustomCourse(id)

    fun addCustomCourse(draft: CustomTimetableCourseDraft, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            onComplete(service.addCustomCourse(draft) != null)
        }
    }

    fun updateCustomCourse(
        courseId: String,
        draft: CustomTimetableCourseDraft,
        onComplete: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch {
            onComplete(service.updateCustomCourse(courseId, draft) != null)
        }
    }

    fun deleteCustomCourse(courseId: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            onComplete(service.deleteCustomCourse(courseId))
        }
    }

    fun removeCustomCourseWeeks(courseId: String, weeksToRemove: Set<Int>) {
        viewModelScope.launch {
            service.removeCustomCourseWeeks(courseId, weeksToRemove)
        }
    }

    fun ignoreCustomCourseConflict(courseId: String, signature: String) {
        viewModelScope.launch {
            service.ignoreCustomCourseConflict(courseId, signature)
        }
    }

    fun beginInteractiveLogin(onReady: (String?) -> Unit) {
        viewModelScope.launch {
            interactiveCancellation?.join()
            onReady(service.beginInteractiveLogin())
        }
    }

    fun cancelInteractiveLogin() {
        interactiveAdoption?.cancel()
        interactiveAdoption = null
        interactiveCancellation = viewModelScope.launch { service.cancelInteractiveLogin() }
    }

    fun adoptInteractiveCookies(
        cookieHeader: String,
        diagnosticOperation: DiagnosticOperation,
        onAccepted: (Boolean) -> Unit,
    ): Job {
        operation?.cancel()
        val adoption = viewModelScope.launch {
            val accepted = service.adoptInteractiveCookies(
                cookieHeader = cookieHeader,
                operationId = diagnosticOperation.id,
                diagnosticOperation = diagnosticOperation,
            )
            onAccepted(accepted)
        }
        interactiveAdoption = adoption
        operation = adoption
        return adoption
    }

    private fun run(block: suspend () -> Unit) {
        operation?.cancel()
        operation = viewModelScope.launch { block() }
    }
}
