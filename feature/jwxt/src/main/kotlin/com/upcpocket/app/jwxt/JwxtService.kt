@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.jwxt

import com.upcpocket.app.account.api.*
import com.upcpocket.app.jwxt.data.*
import com.upcpocket.app.upcauth.JwxtAuthenticator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** 校内教务接口已闭源；稳定入口仅展示停用状态，不读取账密或触发业务网络。 */
class JwxtService internal constructor(
    private val account: SchoolAccountReferenceReader,
    private val authenticator: JwxtAuthenticator,
    private val identityVerifier: SchoolAccountIdentityVerifier,
    private val remote: JwxtRemoteDataSource = JwxtHttpClient(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val stateLock = Any()
    private val mutableState = MutableStateFlow(closedState())
    val state: StateFlow<JwxtUiState> = mutableState.asStateFlow()
    init {
        scope.launch {
            combine(account.state, account.accountReference) { state, reference -> state to reference }
                .collect {
                    synchronized(stateLock) {
                        mutableState.value = closedState().copy(activeSection = mutableState.value.activeSection)
                    }
                }
        }
    }
    private fun closedState(): JwxtUiState {
        val acc = account.state.value
        val owner = account.accountReference.value?.takeIf {
            acc.status == SchoolAccountStatus.SAVED_UNVERIFIED && !acc.blocksPersonalSessions &&
                acc.generation == it.credentialGeneration
        }
        return JwxtUiState(
            owner = owner,
            accountAvailable = owner != null,
            accountBlocked = acc.blocksPersonalSessions,
            accountRestoring = acc.status == SchoolAccountStatus.LOADING,
            sessionStatus = JwxtSessionStatus.FAILED,
            sessionFailure = JwxtFailure.ACCESS_DENIED,
        )
    }
    private fun deny() {
        synchronized(stateLock) {
            mutableState.value = closedState().copy(activeSection = mutableState.value.activeSection)
        }
    }
    fun invalidateForAccount(scope: AccountDataScope): Boolean {
        authenticator.clearSession()
        synchronized(stateLock) { mutableState.value = closedState() }
        return true
    }

    fun openSection(kind: JwxtSectionKind): Unit { synchronized(stateLock) { mutableState.value = closedState().copy(activeSection = kind) } }

    fun closeSection(): Unit { synchronized(stateLock) { mutableState.value = mutableState.value.copy(activeSection = null) } }

    fun authenticateAndVerify(): Unit = deny()

    fun loadGrades(term: String? = null, displayMode: String? = null): Unit = deny()

    fun loadGradeDetail(courseName: String, params: JwxtGradeDetailParams): Unit = deny()

    fun dismissGradeDetail(): Unit { synchronized(stateLock) { mutableState.value = mutableState.value.copy(gradeDetailCourseName = null, gradeDetail = JwxtLoadState.Idle) } }

    fun loadExamArrangements(term: String? = null, category: String? = null): Unit = deny()

    fun loadInClassExams(term: String? = null, category: String? = null): Unit = deny()

    fun loadLevelExams(): Unit = deny()

    fun loadDeferredExams(term: String? = null): Unit = deny()

    fun loadAcademicCompletion(): Unit = deny()

    fun loadExecutionPlan(): Unit = deny()

    fun loadTimetable(term: String? = null, week: String? = null): Unit = deny()

    fun loadCalendar(term: String? = null): Unit = deny()

    fun loadCourseSelections(term: String? = null): Unit = deny()

    fun loadPreSelections(term: String? = null): Unit = deny()

    fun loadTeachingProgress(term: String? = null): Unit = deny()

    fun loadClassroomMeta(): Unit = deny()

    fun selectClassroomCampus(campusId: String): Unit = deny()

    fun selectClassroomPeriodMode(term: String, periodModeId: String): Unit = deny()

    fun queryClassroomGrid(
        term: String,
        periodMode: String,
        campus: String,
        building: String,
        weekStart: String = "",
        weekEnd: String = "",
        weekdayStart: String = "",
        weekdayEnd: String = "",
        sectionStart: String = "",
        sectionEnd: String = "",
    ): Unit = deny()

    fun loadProfile(forceRefresh: Boolean = false): Unit = deny()

    fun loadGraduationCourses(): Unit = deny()

    fun loadAcademicWarnings(): Unit = deny()

    fun loadStatusChanges(): Unit = deny()

    fun loadAnnouncements(pageIndex: Int = 1): Unit = deny()

    fun loadMessages(pageIndex: Int = 1): Unit = deny()

    fun loadLeaves(pageIndex: Int = 1): Unit = deny()
}
