package com.upcpocket.app.jwxt

import com.upcpocket.app.account.api.AccountDataScope
import com.upcpocket.app.account.api.SchoolAccountIdentityCheck
import com.upcpocket.app.account.api.SchoolAccountIdentityVerifier
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.jwxt.data.JwxtAcademicWarning
import com.upcpocket.app.jwxt.data.JwxtCalendar
import com.upcpocket.app.jwxt.data.JwxtClassroomGrid
import com.upcpocket.app.jwxt.data.JwxtClassroomMeta
import com.upcpocket.app.jwxt.data.JwxtCompletionReport
import com.upcpocket.app.jwxt.data.JwxtCourseSelectionItem
import com.upcpocket.app.jwxt.data.JwxtDeferredExamItem
import com.upcpocket.app.jwxt.data.JwxtEndpoint
import com.upcpocket.app.jwxt.data.JwxtExamArrangementItem
import com.upcpocket.app.jwxt.data.JwxtException
import com.upcpocket.app.jwxt.data.JwxtExecutionPlanItem
import com.upcpocket.app.jwxt.data.JwxtFailure
import com.upcpocket.app.jwxt.data.JwxtGradeDetailParams
import com.upcpocket.app.jwxt.data.JwxtGradeDetailResult
import com.upcpocket.app.jwxt.data.JwxtGradesResult
import com.upcpocket.app.jwxt.data.JwxtGraduationCourse
import com.upcpocket.app.jwxt.data.JwxtHttpClient
import com.upcpocket.app.jwxt.data.JwxtInClassExamItem
import com.upcpocket.app.jwxt.data.JwxtLevelExamItem
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtMessageItem
import com.upcpocket.app.jwxt.data.JwxtNoticeItem
import com.upcpocket.app.jwxt.data.JwxtOption
import com.upcpocket.app.jwxt.data.JwxtPagedTable
import com.upcpocket.app.jwxt.data.JwxtPreSelectionItem
import com.upcpocket.app.jwxt.data.JwxtProtocol
import com.upcpocket.app.jwxt.data.JwxtRemoteDataSource
import com.upcpocket.app.jwxt.data.JwxtSectionKind
import com.upcpocket.app.jwxt.data.JwxtSession
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.jwxt.data.JwxtStatusChange
import com.upcpocket.app.jwxt.data.JwxtStudentProfile
import com.upcpocket.app.jwxt.data.JwxtTableData
import com.upcpocket.app.jwxt.data.JwxtTeachingProgressItem
import com.upcpocket.app.jwxt.data.JwxtTermTimetable
import com.upcpocket.app.jwxt.data.JwxtUiState
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.Diagnostics
import com.upcpocket.app.upcauth.JwxtAuthenticator
import com.upcpocket.app.upcauth.UpcJwxtAuthFailure
import com.upcpocket.app.upcauth.UpcJwxtAuthResult
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 强智本科教务只读服务。
 *
 * 边界：
 *  - 首版会话与业务结果仅驻留运行期内存，不写文件、不进备份；
 *  - 每次新建立教务内存会话必须先读取 `/jsxsd/grxx/xsxx` `#xjkpTable` 学号并经
 *    [SchoolAccountIdentityVerifier.verifyLoginName] 核验返回 `MATCH` 后才采纳；
 *  - 严格按需点击加载，绝不在进入首页或切换账号时遍历并发查询；
 *  - 每次发布 UI 状态前双重复核 `(accountId, credentialGeneration, businessEpoch)`，丢弃迟到响应；
 *  - 业务请求返回 CAS 跳板（200 登录页或 302 回 CAS/sso）时，单次操作内最多重新认证恢复一次。
 */
class JwxtService internal constructor(
    private val account: SchoolAccountReferenceReader,
    private val authenticator: JwxtAuthenticator,
    private val identityVerifier: SchoolAccountIdentityVerifier,
    private val remote: JwxtRemoteDataSource = JwxtHttpClient(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val stateLock = Any()
    private val authMutex = Mutex()
    private val businessEpoch = AtomicLong(0)
    private var currentOwner: SchoolAccountReference? = currentValidOwner()
    private var verifiedSession: BoundVerifiedSession? = null
    private var cachedGradesMeta: Pair<List<JwxtOption>, List<JwxtOption>>? = null
    private val activeJobs = mutableListOf<Job>()

    private val mutableState = MutableStateFlow(initialStateFor(account.state.value, currentOwner))
    val state: StateFlow<JwxtUiState> = mutableState.asStateFlow()

    init {
        scope.launch {
            combine(account.state, account.accountReference) { accState, ref ->
                accState to ref
            }.collect { (accState, ref) ->
                synchronized(stateLock) {
                    val nextOwner = validOwner(accState, ref)
                    if (nextOwner != currentOwner ||
                        accState.blocksPersonalSessions != mutableState.value.accountBlocked ||
                        (accState.status == SchoolAccountStatus.LOADING) != mutableState.value.accountRestoring
                    ) {
                        resetStateLocked(accState, nextOwner, incrementEpoch = nextOwner != currentOwner)
                    }
                }
            }
        }
    }

    /** 宿主换号、删号、改密或清理恢复时调用；可重复执行并阻断迟到响应。 */
    fun invalidateForAccount(scope: AccountDataScope): Boolean {
        authenticator.clearSession()
        synchronized(stateLock) {
            val accState = account.state.value
            val nextOwner = if (scope == AccountDataScope.PERSONAL_DATA) null else currentValidOwner()
            resetStateLocked(accState, nextOwner, incrementEpoch = true)
        }
        Diagnostics.record(
            module = DiagnosticModule.JWXT,
            action = DiagnosticAction.CLEAR,
            result = DiagnosticResult.OK,
            phase = DiagnosticPhase.SESSION_ADOPT,
            detail = DiagnosticDetail.SESSION_CLEARED,
        )
        return true
    }

    fun openSection(kind: JwxtSectionKind) {
        val shouldLoad = synchronized(stateLock) {
            val cur = mutableState.value
            mutableState.value = cur.copy(activeSection = kind)
            cur.owner != null && !cur.accountBlocked && !cur.accountRestoring && isSectionIdle(cur, kind)
        }
        if (shouldLoad) {
            when (kind) {
                JwxtSectionKind.GRADES -> loadGrades()
                JwxtSectionKind.EXAMS -> loadExamArrangements()
                JwxtSectionKind.PLAN -> loadAcademicCompletion()
                JwxtSectionKind.SCHEDULE -> loadTimetable()
                JwxtSectionKind.SELECTION -> loadCourseSelections()
                JwxtSectionKind.CLASSROOM -> loadClassroomMeta()
                JwxtSectionKind.PROFILE -> loadProfile()
                JwxtSectionKind.NOTICES -> loadAnnouncements(1)
            }
        }
    }

    fun closeSection() {
        synchronized(stateLock) {
            mutableState.value = mutableState.value.copy(activeSection = null)
        }
    }

    fun authenticateAndVerify() {
        launchTask { binding, epoch ->
            ensureVerifiedSession(binding, epoch, forceRefresh = true)
        }
    }

    // ── 1. 成绩与平时明细 ──────────────────────────────────────────────────

    fun loadGrades(term: String? = null, displayMode: String? = null) {
        launchTask(
            onStart = { it.copy(grades = JwxtLoadState.Loading) },
            onFailure = { cur, failure ->
                cur.copy(grades = JwxtLoadState.Failed(failure, (cur.grades as? JwxtLoadState.Loaded)?.data))
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val meta = cachedGradesMeta ?: run {
                    val queryHtml = remote.get(session, JwxtEndpoint.GRADES_QUERY)
                    JwxtProtocol.parseGradesQueryOptions(queryHtml).also { cachedGradesMeta = it }
                }
                val (terms, modes) = meta
                val chosenTerm = term ?: terms.firstOrNull { it.selected }?.value ?: ""
                val chosenMode = displayMode ?: modes.firstOrNull { it.selected }?.value
                    ?: modes.firstOrNull()?.value ?: "all"
                val listHtml = remote.postForm(
                    session,
                    JwxtEndpoint.GRADES_LIST,
                    mapOf(
                        "kksj" to chosenTerm,
                        "kcxz" to "",
                        "kcsx" to "",
                        "kcmc" to "",
                        "xsfs" to chosenMode,
                        "sfxsbcxq1" to "1",
                        "sfxsbcxq" to "",
                        "mold" to "",
                    ),
                )
                JwxtProtocol.parseGradesList(listHtml, terms, modes, chosenTerm, chosenMode)
            }?.let { parsed ->
                publishIfCurrent(binding, epoch) {
                    it.copy(grades = JwxtLoadState.Loaded(parsed, clock()))
                }
            }
        }
    }

    fun loadGradeDetail(courseName: String, params: JwxtGradeDetailParams) {
        launchTask(
            onStart = {
                it.copy(
                    gradeDetailCourseName = courseName,
                    gradeDetail = JwxtLoadState.Loading,
                )
            },
            onFailure = { cur, failure ->
                cur.copy(gradeDetail = JwxtLoadState.Failed(failure))
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = remote.get(
                    session,
                    JwxtEndpoint.GRADES_DETAIL,
                    mapOf(
                        "xs0101id" to params.xs0101id,
                        "jx0404id" to params.jx0404id,
                        "cj0708id" to params.cj0708id,
                        "zcj" to params.zcj,
                    ),
                )
                JwxtProtocol.parseGradeDetail(html, courseName)
            }?.let { detail ->
                publishIfCurrent(binding, epoch) {
                    it.copy(gradeDetail = JwxtLoadState.Loaded(detail, clock()))
                }
            }
        }
    }

    fun dismissGradeDetail() {
        synchronized(stateLock) {
            mutableState.value = mutableState.value.copy(
                gradeDetailCourseName = null,
                gradeDetail = JwxtLoadState.Idle,
            )
        }
    }

    // ── 2. 考试与等级考试 ──────────────────────────────────────────────────

    fun loadExamArrangements(term: String? = null, category: String? = null) {
        launchTask(
            onStart = { it.copy(exams = it.exams.copy(arrangements = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    exams = cur.exams.copy(
                        arrangements = JwxtLoadState.Failed(
                            failure,
                            (cur.exams.arrangements as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val currentExams = synchronized(stateLock) { mutableState.value.exams }
                val (terms, categories) = if (currentExams.terms.isNotEmpty()) {
                    currentExams.terms to currentExams.examCategories
                } else {
                    val queryHtml = remote.get(session, JwxtEndpoint.EXAMS_ARRANGEMENT_QUERY)
                    JwxtProtocol.parseExamQueryOptions(queryHtml)
                }
                val chosenTerm = term ?: currentExams.selectedTerm.ifEmpty {
                    terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
                }
                val chosenCat = category ?: currentExams.selectedCategory.ifEmpty {
                    categories.firstOrNull { it.selected }?.value ?: ""
                }
                val catLabel = categories.firstOrNull { it.value == chosenCat }?.label.orEmpty()
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.EXAMS_ARRANGEMENT_LIST,
                    mapOf(
                        "xnxqid" to chosenTerm,
                        "xqlb" to chosenCat,
                        "xqlbmc" to catLabel,
                    ),
                )
                Triple(terms, categories, Triple(chosenTerm, chosenCat, JwxtProtocol.parseExamArrangements(html)))
            }?.let { (terms, categories, result) ->
                val (chosenTerm, chosenCat, table) = result
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        exams = it.exams.copy(
                            terms = terms,
                            examCategories = categories,
                            selectedTerm = chosenTerm,
                            selectedCategory = chosenCat,
                            arrangements = JwxtLoadState.Loaded(table, clock()),
                        ),
                    )
                }
            }
        }
    }

    fun loadInClassExams(term: String? = null, category: String? = null) {
        launchTask(
            onStart = { it.copy(exams = it.exams.copy(inClassExams = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    exams = cur.exams.copy(
                        inClassExams = JwxtLoadState.Failed(
                            failure,
                            (cur.exams.inClassExams as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val currentExams = synchronized(stateLock) { mutableState.value.exams }
                val (terms, categories) = if (currentExams.inClassTerms.isNotEmpty()) {
                    currentExams.inClassTerms to currentExams.inClassCategories
                } else {
                    val queryHtml = remote.get(session, JwxtEndpoint.EXAMS_IN_CLASS_QUERY)
                    JwxtProtocol.parseExamQueryOptions(queryHtml)
                }
                val chosenTerm = term ?: currentExams.selectedInClassTerm.ifEmpty {
                    terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
                }
                val chosenCat = category ?: currentExams.selectedInClassCategory.ifEmpty {
                    categories.firstOrNull { it.selected }?.value ?: ""
                }
                val catLabel = categories.firstOrNull { it.value == chosenCat }?.label.orEmpty()
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.EXAMS_IN_CLASS_LIST,
                    mapOf(
                        "xnxqid" to chosenTerm,
                        "xqlb" to chosenCat,
                        "xqlbmc" to catLabel,
                    ),
                )
                Triple(terms, categories, Triple(chosenTerm, chosenCat, JwxtProtocol.parseInClassExams(html)))
            }?.let { (terms, categories, result) ->
                val (chosenTerm, chosenCat, table) = result
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        exams = it.exams.copy(
                            inClassTerms = terms,
                            inClassCategories = categories,
                            selectedInClassTerm = chosenTerm,
                            selectedInClassCategory = chosenCat,
                            inClassExams = JwxtLoadState.Loaded(table, clock()),
                        ),
                    )
                }
            }
        }
    }

    fun loadLevelExams() {
        launchTask(
            onStart = { it.copy(exams = it.exams.copy(levelExams = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    exams = cur.exams.copy(
                        levelExams = JwxtLoadState.Failed(
                            failure,
                            (cur.exams.levelExams as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = remote.get(session, JwxtEndpoint.EXAMS_LEVEL_LIST)
                JwxtProtocol.parseLevelExams(html)
            }?.let { table ->
                publishIfCurrent(binding, epoch) {
                    it.copy(exams = it.exams.copy(levelExams = JwxtLoadState.Loaded(table, clock())))
                }
            }
        }
    }

    fun loadDeferredExams(term: String? = null) {
        launchTask(
            onStart = { it.copy(exams = it.exams.copy(deferredExams = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    exams = cur.exams.copy(
                        deferredExams = JwxtLoadState.Failed(
                            failure,
                            (cur.exams.deferredExams as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val currentExams = synchronized(stateLock) { mutableState.value.exams }
                val terms = currentExams.deferredTerms.ifEmpty {
                    JwxtProtocol.parseDeferredTerms(remote.get(session, JwxtEndpoint.EXAMS_DEFERRED_QUERY))
                }
                val chosenTerm = term ?: currentExams.selectedDeferredTerm.ifEmpty {
                    terms.firstOrNull { it.selected }?.value ?: ""
                }
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.EXAMS_DEFERRED_LIST,
                    mapOf("xnxqid" to chosenTerm, "kch" to "", "iswfmes" to ""),
                )
                val table = JwxtProtocol.parseDeferredExams(html)
                val makeupMessage = currentExams.makeupStatusMessage ?: runCatching {
                    val makeupHtml = remote.get(session, JwxtEndpoint.EXAMS_MAKEUP_QUERY)
                    JwxtProtocol.parseMakeupStatus(makeupHtml)
                }.getOrNull()
                Triple(terms, chosenTerm, table to makeupMessage)
            }?.let { (terms, chosenTerm, result) ->
                val (table, makeupMessage) = result
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        exams = it.exams.copy(
                            deferredTerms = terms,
                            selectedDeferredTerm = chosenTerm,
                            deferredExams = JwxtLoadState.Loaded(table, clock()),
                            makeupStatusMessage = makeupMessage,
                        ),
                    )
                }
            }
        }
    }

    // ── 3. 培养方案与学业进度 ──────────────────────────────────────────────

    fun loadAcademicCompletion() {
        launchTask(
            onStart = { it.copy(plan = it.plan.copy(completion = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    plan = cur.plan.copy(
                        completion = JwxtLoadState.Failed(
                            failure,
                            (cur.plan.completion as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val indexHtml = remote.get(session, JwxtEndpoint.PLAN_COMPLETION_INDEX)
                val (majorLabel, params) = JwxtProtocol.parseCompletionFormParams(indexHtml)
                val listHtml = remote.postForm(session, JwxtEndpoint.PLAN_COMPLETION_LIST, params)
                JwxtProtocol.parseCompletionReport(listHtml, majorLabel)
            }?.let { report ->
                publishIfCurrent(binding, epoch) {
                    it.copy(plan = it.plan.copy(completion = JwxtLoadState.Loaded(report, clock())))
                }
            }
        }
    }

    fun loadExecutionPlan() {
        launchTask(
            onStart = { it.copy(plan = it.plan.copy(executionPlan = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    plan = cur.plan.copy(
                        executionPlan = JwxtLoadState.Failed(
                            failure,
                            (cur.plan.executionPlan as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = remote.get(session, JwxtEndpoint.PLAN_EXECUTION)
                JwxtProtocol.parseExecutionPlan(html)
            }?.let { table ->
                publishIfCurrent(binding, epoch) {
                    it.copy(plan = it.plan.copy(executionPlan = JwxtLoadState.Loaded(table, clock())))
                }
            }
        }
    }

    // ── 4. 教务课表与教学周历 ──────────────────────────────────────────────

    fun loadTimetable(term: String? = null, week: String? = null) {
        launchTask(
            onStart = { it.copy(schedule = it.schedule.copy(timetable = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    schedule = cur.schedule.copy(
                        timetable = JwxtLoadState.Failed(
                            failure,
                            (cur.schedule.timetable as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = if (term == null && week == null) {
                    remote.get(session, JwxtEndpoint.SCHEDULE_TIMETABLE)
                } else {
                    val existing = (synchronized(stateLock) { mutableState.value.schedule.timetable }
                        as? JwxtLoadState.Loaded)?.data
                    val targetTerm = term ?: existing?.selectedTerm.orEmpty()
                    val targetWeek = week ?: existing?.selectedWeek.orEmpty()
                    remote.postForm(
                        session,
                        JwxtEndpoint.SCHEDULE_TIMETABLE,
                        mapOf(
                            "cj0701id" to "",
                            "zc" to targetWeek,
                            "demo" to "",
                            "xnxq01id" to targetTerm,
                            "sfFD" to "1",
                            "wkbkc" to "",
                            "kbjcmsid" to "",
                        ),
                    )
                }
                JwxtProtocol.parseTermTimetable(html)
            }?.let { timetable ->
                publishIfCurrent(binding, epoch) {
                    it.copy(schedule = it.schedule.copy(timetable = JwxtLoadState.Loaded(timetable, clock())))
                }
            }
        }
    }

    fun loadCalendar(term: String? = null) {
        launchTask(
            onStart = { it.copy(schedule = it.schedule.copy(calendar = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    schedule = cur.schedule.copy(
                        calendar = JwxtLoadState.Failed(
                            failure,
                            (cur.schedule.calendar as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = if (term == null) {
                    remote.get(session, JwxtEndpoint.SCHEDULE_CALENDAR)
                } else {
                    remote.postForm(
                        session,
                        JwxtEndpoint.SCHEDULE_CALENDAR,
                        mapOf("xnxq01id" to term, "xqt" to term),
                    )
                }
                JwxtProtocol.parseCalendar(html)
            }?.let { calendar ->
                publishIfCurrent(binding, epoch) {
                    it.copy(schedule = it.schedule.copy(calendar = JwxtLoadState.Loaded(calendar, clock())))
                }
            }
        }
    }

    // ── 5. 选课与教学进度 ──────────────────────────────────────────────────

    fun loadCourseSelections(term: String? = null) {
        launchTask(
            onStart = { it.copy(selection = it.selection.copy(selectionResults = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    selection = cur.selection.copy(
                        selectionResults = JwxtLoadState.Failed(
                            failure,
                            (cur.selection.selectionResults as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val curSel = synchronized(stateLock) { mutableState.value.selection }
                val terms = curSel.selectionTerms.ifEmpty {
                    JwxtProtocol.parseSelectionTermOptions(remote.get(session, JwxtEndpoint.SELECTION_RESULT_QUERY))
                }
                val chosenTerm = term ?: curSel.selectedSelectionTerm.ifEmpty {
                    terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
                }
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.SELECTION_RESULT_LIST,
                    mapOf("xnxqid" to chosenTerm),
                )
                Triple(terms, chosenTerm, JwxtProtocol.parseCourseSelections(html))
            }?.let { (terms, chosenTerm, table) ->
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        selection = it.selection.copy(
                            selectionTerms = terms,
                            selectedSelectionTerm = chosenTerm,
                            selectionResults = JwxtLoadState.Loaded(table, clock()),
                        ),
                    )
                }
            }
        }
    }

    fun loadPreSelections(term: String? = null) {
        launchTask(
            onStart = { it.copy(selection = it.selection.copy(preSelectionResults = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    selection = cur.selection.copy(
                        preSelectionResults = JwxtLoadState.Failed(
                            failure,
                            (cur.selection.preSelectionResults as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val curSel = synchronized(stateLock) { mutableState.value.selection }
                val terms = curSel.preSelectionTerms.ifEmpty {
                    JwxtProtocol.parseSelectionTermOptions(remote.get(session, JwxtEndpoint.SELECTION_PRE_QUERY))
                }
                val chosenTerm = term ?: curSel.selectedPreSelectionTerm.ifEmpty {
                    terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
                }
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.SELECTION_PRE_LIST,
                    mapOf("xnxqid" to chosenTerm),
                )
                Triple(terms, chosenTerm, JwxtProtocol.parsePreSelections(html))
            }?.let { (terms, chosenTerm, table) ->
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        selection = it.selection.copy(
                            preSelectionTerms = terms,
                            selectedPreSelectionTerm = chosenTerm,
                            preSelectionResults = JwxtLoadState.Loaded(table, clock()),
                        ),
                    )
                }
            }
        }
    }

    fun loadTeachingProgress(term: String? = null) {
        launchTask(
            onStart = { it.copy(selection = it.selection.copy(teachingProgress = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    selection = cur.selection.copy(
                        teachingProgress = JwxtLoadState.Failed(
                            failure,
                            (cur.selection.teachingProgress as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val curSel = synchronized(stateLock) { mutableState.value.selection }
                val terms = curSel.progressTerms.ifEmpty {
                    JwxtProtocol.parseSelectionTermOptions(remote.get(session, JwxtEndpoint.SELECTION_PROGRESS_QUERY))
                }
                val chosenTerm = term ?: curSel.selectedProgressTerm.ifEmpty {
                    terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
                }
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.SELECTION_PROGRESS_LIST,
                    mapOf(
                        "xnxqid" to chosenTerm,
                        "kkyx" to "",
                        "kcmc" to "",
                        "skjs" to "",
                    ),
                )
                Triple(terms, chosenTerm, JwxtProtocol.parseTeachingProgress(html))
            }?.let { (terms, chosenTerm, table) ->
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        selection = it.selection.copy(
                            progressTerms = terms,
                            selectedProgressTerm = chosenTerm,
                            teachingProgress = JwxtLoadState.Loaded(table, clock()),
                        ),
                    )
                }
            }
        }
    }

    // ── 6. 教室排课表 ──────────────────────────────────────────────────────

    fun loadClassroomMeta() {
        launchTask(
            onStart = {
                it.copy(classroom = it.classroom.copy(metaLoading = true, metaFailure = null))
            },
            onFailure = { cur, failure ->
                cur.copy(classroom = cur.classroom.copy(metaLoading = false, metaFailure = failure))
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val formHtml = remote.get(session, JwxtEndpoint.CLASSROOM_QUERY)
                val baseMeta = JwxtProtocol.parseClassroomMeta(formHtml)
                val buildings = if (baseMeta.buildings.isNotEmpty()) {
                    baseMeta.buildings
                } else {
                    val ajaxJson = remote.postForm(
                        session,
                        JwxtEndpoint.CLASSROOM_BUILDINGS_AJAX,
                        mapOf("xqid" to baseMeta.selectedCampus),
                    )
                    JwxtProtocol.parseBuildingsAjaxJson(ajaxJson)
                }
                val maxSections = if (baseMeta.selectedPeriodMode.isNotEmpty()) {
                    runCatching {
                        val jcJson = remote.get(
                            session,
                            JwxtEndpoint.CLASSROOM_INIT_JC,
                            mapOf("xnxq" to baseMeta.selectedTerm, "kbjcmsid" to baseMeta.selectedPeriodMode),
                        )
                        JwxtProtocol.parseInitJcJson(jcJson)
                    }.getOrDefault(baseMeta.maxSectionCount)
                } else {
                    baseMeta.maxSectionCount
                }
                baseMeta.copy(
                    buildings = buildings,
                    selectedBuilding = baseMeta.selectedBuilding.ifEmpty {
                        buildings.firstOrNull()?.value.orEmpty()
                    },
                    maxSectionCount = maxSections,
                )
            }?.let { meta ->
                publishIfCurrent(binding, epoch) {
                    it.copy(
                        classroom = it.classroom.copy(
                            meta = meta,
                            metaLoading = false,
                            metaFailure = null,
                        ),
                    )
                }
            }
        }
    }

    fun selectClassroomCampus(campusId: String) {
        val currentMeta = synchronized(stateLock) { mutableState.value.classroom.meta } ?: return
        launchTask(
            onStart = {
                it.copy(
                    classroom = it.classroom.copy(
                        meta = currentMeta.copy(selectedCampus = campusId),
                        buildingsLoading = true,
                        metaFailure = null,
                    ),
                )
            },
            onFailure = { cur, failure ->
                cur.copy(classroom = cur.classroom.copy(buildingsLoading = false, metaFailure = failure))
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val json = remote.postForm(
                    session,
                    JwxtEndpoint.CLASSROOM_BUILDINGS_AJAX,
                    mapOf("xqid" to campusId),
                )
                JwxtProtocol.parseBuildingsAjaxJson(json)
            }?.let { buildings ->
                publishIfCurrent(binding, epoch) { cur ->
                    val latest = cur.classroom.meta ?: currentMeta
                    cur.copy(
                        classroom = cur.classroom.copy(
                            meta = latest.copy(
                                selectedCampus = campusId,
                                buildings = buildings,
                                selectedBuilding = buildings.firstOrNull()?.value.orEmpty(),
                            ),
                            buildingsLoading = false,
                            metaFailure = null,
                        ),
                    )
                }
            }
        }
    }

    fun selectClassroomPeriodMode(term: String, periodModeId: String) {
        val currentMeta = synchronized(stateLock) { mutableState.value.classroom.meta } ?: return
        launchTask(
            onStart = {
                it.copy(
                    classroom = it.classroom.copy(
                        meta = currentMeta.copy(selectedTerm = term, selectedPeriodMode = periodModeId),
                    ),
                )
            },
            onFailure = { cur, _ -> cur },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val json = remote.get(
                    session,
                    JwxtEndpoint.CLASSROOM_INIT_JC,
                    mapOf("xnxq" to term, "kbjcmsid" to periodModeId),
                )
                JwxtProtocol.parseInitJcJson(json)
            }?.let { maxSections ->
                publishIfCurrent(binding, epoch) { cur ->
                    val latest = cur.classroom.meta ?: currentMeta
                    cur.copy(
                        classroom = cur.classroom.copy(
                            meta = latest.copy(
                                selectedTerm = term,
                                selectedPeriodMode = periodModeId,
                                maxSectionCount = maxSections,
                            ),
                        ),
                    )
                }
            }
        }
    }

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
    ) {
        launchTask(
            onStart = {
                val curMeta = it.classroom.meta
                it.copy(
                    classroom = it.classroom.copy(
                        meta = curMeta?.copy(
                            selectedTerm = term,
                            selectedPeriodMode = periodMode,
                            selectedCampus = campus,
                            selectedBuilding = building,
                        ),
                        grid = JwxtLoadState.Loading,
                    ),
                )
            },
            onFailure = { cur, failure ->
                cur.copy(
                    classroom = cur.classroom.copy(
                        grid = JwxtLoadState.Failed(
                            failure,
                            (cur.classroom.grid as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = remote.postForm(
                    session,
                    JwxtEndpoint.CLASSROOM_GRID,
                    mapOf(
                        "xnxqh" to term,
                        "kbjcmsid" to periodMode,
                        "skyx" to "",
                        "xqid" to campus,
                        "jzwid" to building,
                        "jxlvalue" to "",
                        "skjsid" to "",
                        "skjs" to "",
                        "jsid" to "",
                        "zc1" to weekStart,
                        "zc2" to weekEnd,
                        "skxq1" to weekdayStart,
                        "skxq2" to weekdayEnd,
                        "jc1" to sectionStart,
                        "jc2" to sectionEnd,
                    ),
                )
                JwxtProtocol.parseClassroomGrid(html)
            }?.let { grid ->
                publishIfCurrent(binding, epoch) {
                    it.copy(classroom = it.classroom.copy(grid = JwxtLoadState.Loaded(grid, clock())))
                }
            }
        }
    }

    // ── 7. 学籍与毕业 ──────────────────────────────────────────────────────

    fun loadProfile(forceRefresh: Boolean = false) {
        val existingProfile = synchronized(stateLock) {
            if (!forceRefresh) verifiedSession?.takeIf {
                it.owner == currentOwner && it.businessEpoch == businessEpoch.get()
            }?.profile else null
        }
        if (existingProfile != null) {
            synchronized(stateLock) {
                mutableState.value = mutableState.value.copy(
                    profile = mutableState.value.profile.copy(
                        profile = JwxtLoadState.Loaded(existingProfile, clock()),
                    ),
                )
            }
            return
        }
        launchTask(
            onStart = { it.copy(profile = it.profile.copy(profile = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    profile = cur.profile.copy(
                        profile = JwxtLoadState.Failed(
                            failure,
                            (cur.profile.profile as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = remote.get(session, JwxtEndpoint.PROFILE)
                val parsed = JwxtProtocol.parseStudentProfile(html)
                verifyIdentityStrict(binding, epoch, parsed.studentId)
                parsed
            }?.let { profile ->
                publishIfCurrent(binding, epoch) {
                    it.copy(profile = it.profile.copy(profile = JwxtLoadState.Loaded(profile, clock())))
                }
            }
        }
    }

    fun loadGraduationCourses() {
        launchTask(
            onStart = { it.copy(profile = it.profile.copy(graduation = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    profile = cur.profile.copy(
                        graduation = JwxtLoadState.Failed(
                            failure,
                            (cur.profile.graduation as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                JwxtProtocol.parseGraduationCourses(remote.get(session, JwxtEndpoint.GRADUATION_LIST))
            }?.let { table ->
                publishIfCurrent(binding, epoch) {
                    it.copy(profile = it.profile.copy(graduation = JwxtLoadState.Loaded(table, clock())))
                }
            }
        }
    }

    fun loadAcademicWarnings() {
        launchTask(
            onStart = { it.copy(profile = it.profile.copy(warnings = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    profile = cur.profile.copy(
                        warnings = JwxtLoadState.Failed(
                            failure,
                            (cur.profile.warnings as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                JwxtProtocol.parseAcademicWarnings(remote.get(session, JwxtEndpoint.WARNING_LIST))
            }?.let { table ->
                publishIfCurrent(binding, epoch) {
                    it.copy(profile = it.profile.copy(warnings = JwxtLoadState.Loaded(table, clock())))
                }
            }
        }
    }

    fun loadStatusChanges() {
        launchTask(
            onStart = { it.copy(profile = it.profile.copy(statusChanges = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    profile = cur.profile.copy(
                        statusChanges = JwxtLoadState.Failed(
                            failure,
                            (cur.profile.statusChanges as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                JwxtProtocol.parseStatusChanges(remote.get(session, JwxtEndpoint.STATUS_CHANGE_LIST))
            }?.let { table ->
                publishIfCurrent(binding, epoch) {
                    it.copy(profile = it.profile.copy(statusChanges = JwxtLoadState.Loaded(table, clock())))
                }
            }
        }
    }

    // ── 8. 教务通知 ────────────────────────────────────────────────────────

    fun loadAnnouncements(pageIndex: Int = 1) {
        val page = pageIndex.coerceAtLeast(1)
        launchTask(
            onStart = { it.copy(notices = it.notices.copy(announcements = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    notices = cur.notices.copy(
                        announcements = JwxtLoadState.Failed(
                            failure,
                            (cur.notices.announcements as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = if (page == 1) {
                    remote.get(session, JwxtEndpoint.NOTICES_ANNOUNCEMENT)
                } else {
                    remote.postForm(
                        session,
                        JwxtEndpoint.NOTICES_ANNOUNCEMENT,
                        mapOf("pageIndex" to page.toString()),
                    )
                }
                JwxtProtocol.parseAnnouncements(html, page)
            }?.let { paged ->
                publishIfCurrent(binding, epoch) {
                    it.copy(notices = it.notices.copy(announcements = JwxtLoadState.Loaded(paged, clock())))
                }
            }
        }
    }

    fun loadMessages(pageIndex: Int = 1) {
        val page = pageIndex.coerceAtLeast(1)
        launchTask(
            onStart = { it.copy(notices = it.notices.copy(messages = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    notices = cur.notices.copy(
                        messages = JwxtLoadState.Failed(
                            failure,
                            (cur.notices.messages as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = if (page == 1) {
                    remote.get(session, JwxtEndpoint.NOTICES_MESSAGE)
                } else {
                    remote.postForm(
                        session,
                        JwxtEndpoint.NOTICES_MESSAGE,
                        mapOf("pageIndex" to page.toString()),
                    )
                }
                JwxtProtocol.parseMessages(html, page)
            }?.let { paged ->
                publishIfCurrent(binding, epoch) {
                    it.copy(notices = it.notices.copy(messages = JwxtLoadState.Loaded(paged, clock())))
                }
            }
        }
    }

    fun loadLeaves(pageIndex: Int = 1) {
        val page = pageIndex.coerceAtLeast(1)
        launchTask(
            onStart = { it.copy(notices = it.notices.copy(leaves = JwxtLoadState.Loading)) },
            onFailure = { cur, failure ->
                cur.copy(
                    notices = cur.notices.copy(
                        leaves = JwxtLoadState.Failed(
                            failure,
                            (cur.notices.leaves as? JwxtLoadState.Loaded)?.data,
                        ),
                    ),
                )
            },
        ) { binding, epoch ->
            withVerifiedSession(binding, epoch) { session ->
                val html = if (page == 1) {
                    remote.get(session, JwxtEndpoint.NOTICES_LEAVE)
                } else {
                    remote.postForm(
                        session,
                        JwxtEndpoint.NOTICES_LEAVE,
                        mapOf("pageIndex" to page.toString()),
                    )
                }
                JwxtProtocol.parseLeaves(html, page)
            }?.let { paged ->
                publishIfCurrent(binding, epoch) {
                    it.copy(notices = it.notices.copy(leaves = JwxtLoadState.Loaded(paged, clock())))
                }
            }
        }
    }

    // ── 核心：会话建立、本人学号核验与单次失效恢复 ─────────────────────────

    private fun launchTask(
        onStart: ((JwxtUiState) -> JwxtUiState)? = null,
        onFailure: ((JwxtUiState, JwxtFailure) -> JwxtUiState)? = null,
        block: suspend (binding: SchoolAccountReference, epoch: Long) -> Unit,
    ) {
        val (binding, capturedEpoch) = synchronized(stateLock) {
            val owner = currentValidOwner() ?: run {
                val accState = account.state.value
                val reason = when {
                    accState.status == SchoolAccountStatus.LOADING -> JwxtFailure.ACCOUNT_UNAVAILABLE
                    accState.blocksPersonalSessions -> JwxtFailure.ACCOUNT_BLOCKED
                    else -> JwxtFailure.ACCOUNT_REQUIRED
                }
                onFailure?.let { mutableState.value = it(mutableState.value, reason) }
                return
            }
            currentOwner = owner
            val epoch = businessEpoch.get()
            onStart?.let { mutableState.value = it(mutableState.value) }
            owner to epoch
        }

        val job = scope.launch {
            try {
                Diagnostics.record(
                    module = DiagnosticModule.JWXT,
                    action = DiagnosticAction.QUERY_START,
                    result = DiagnosticResult.PENDING,
                    phase = DiagnosticPhase.BUSINESS_SESSION,
                )
                block(binding, capturedEpoch)
                Diagnostics.record(
                    module = DiagnosticModule.JWXT,
                    action = DiagnosticAction.QUERY_COMPLETE,
                    result = DiagnosticResult.OK,
                    phase = DiagnosticPhase.PUBLISH,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (ex: JwxtException) {
                Diagnostics.record(
                    module = DiagnosticModule.JWXT,
                    action = DiagnosticAction.QUERY_FAIL,
                    result = DiagnosticResult.FAIL,
                    reason = ex.failure.toDiagnosticReason(),
                    phase = DiagnosticPhase.RESPONSE,
                )
                publishIfCurrent(binding, capturedEpoch) { cur ->
                    onFailure?.invoke(cur, ex.failure) ?: cur.copy(
                        sessionStatus = JwxtSessionStatus.FAILED,
                        sessionFailure = ex.failure,
                    )
                }
            } catch (_: Exception) {
                Diagnostics.record(
                    module = DiagnosticModule.JWXT,
                    action = DiagnosticAction.QUERY_FAIL,
                    result = DiagnosticResult.FAIL,
                    reason = DiagnosticReason.UNKNOWN,
                    phase = DiagnosticPhase.RESPONSE,
                )
                publishIfCurrent(binding, capturedEpoch) { cur ->
                    onFailure?.invoke(cur, JwxtFailure.PROTOCOL_ERROR) ?: cur.copy(
                        sessionStatus = JwxtSessionStatus.FAILED,
                        sessionFailure = JwxtFailure.PROTOCOL_ERROR,
                    )
                }
            } finally {
                val selfJob = kotlin.coroutines.coroutineContext[Job]
                synchronized(stateLock) {
                    if (selfJob != null) activeJobs.remove(selfJob)
                }
            }
        }
        synchronized(stateLock) {
            if (job.isActive) activeJobs += job
        }
    }

    private suspend fun <T> withVerifiedSession(
        binding: SchoolAccountReference,
        capturedEpoch: Long,
        block: suspend (JwxtSession) -> T,
    ): T? {
        val firstSession = ensureVerifiedSession(binding, capturedEpoch, forceRefresh = false)
            ?: return null
        return try {
            val result = block(firstSession)
            if (!isCurrent(binding, capturedEpoch)) {
                recordStaleDiscarded()
                null
            } else {
                result
            }
        } catch (expired: JwxtException) {
            if (expired.failure != JwxtFailure.SESSION_EXPIRED) throw expired
            if (!isCurrent(binding, capturedEpoch)) {
                recordStaleDiscarded()
                return null
            }
            // 单次操作内最多尝试重新认证恢复一次，不循环提交密码
            synchronized(stateLock) {
                if (verifiedSession?.session === firstSession) {
                    verifiedSession?.session?.clear()
                    verifiedSession = null
                }
            }
            val recovered = ensureVerifiedSession(binding, capturedEpoch, forceRefresh = true)
                ?: return null
            val retried = block(recovered)
            if (!isCurrent(binding, capturedEpoch)) {
                recordStaleDiscarded()
                null
            } else {
                retried
            }
        }
    }

    private suspend fun ensureVerifiedSession(
        binding: SchoolAccountReference,
        capturedEpoch: Long,
        forceRefresh: Boolean,
    ): JwxtSession? {
        if (!forceRefresh) {
            synchronized(stateLock) {
                val existing = verifiedSession
                if (existing != null && existing.owner == binding && existing.businessEpoch == capturedEpoch) {
                    return existing.session
                }
            }
        }

        return authMutex.withLock {
            if (!isCurrent(binding, capturedEpoch)) {
                recordStaleDiscarded()
                return@withLock null
            }
            if (!forceRefresh) {
                synchronized(stateLock) {
                    val existing = verifiedSession
                    if (existing != null && existing.owner == binding && existing.businessEpoch == capturedEpoch) {
                        return@withLock existing.session
                    }
                }
            }

            publishIfCurrent(binding, capturedEpoch) {
                it.copy(
                    sessionStatus = JwxtSessionStatus.AUTHENTICATING,
                    sessionFailure = null,
                    interactionUrl = null,
                )
            }

            val auth = authenticator.authenticate(
                expectedAccountId = binding.accountId,
                expectedCredentialGeneration = binding.credentialGeneration.value,
            )
            if (!isCurrent(binding, capturedEpoch)) {
                recordStaleDiscarded()
                return@withLock null
            }

            val cookies = when (auth) {
                is UpcJwxtAuthResult.Success -> {
                    if (auth.binding != binding) {
                        publishAuthFailure(binding, capturedEpoch, JwxtFailure.ACCOUNT_CHANGED, null)
                        throw JwxtException(JwxtFailure.ACCOUNT_CHANGED)
                    }
                    auth.cookies
                }
                is UpcJwxtAuthResult.Failure -> {
                    val mapped = auth.reason.toJwxtFailure()
                    publishAuthFailure(binding, capturedEpoch, mapped, auth.interactionUrl)
                    throw JwxtException(mapped)
                }
            }

            val candidateSession = JwxtSession(cookies, binding)
            val profile = try {
                val profileHtml = remote.get(candidateSession, JwxtEndpoint.PROFILE)
                val parsedProfile = JwxtProtocol.parseStudentProfile(profileHtml)
                verifyIdentityStrict(binding, capturedEpoch, parsedProfile.studentId)
                parsedProfile
            } catch (ex: JwxtException) {
                candidateSession.clear()
                publishAuthFailure(binding, capturedEpoch, ex.failure, null)
                throw ex
            } catch (cancel: CancellationException) {
                candidateSession.clear()
                throw cancel
            } catch (_: Exception) {
                candidateSession.clear()
                publishAuthFailure(binding, capturedEpoch, JwxtFailure.PROTOCOL_ERROR, null)
                throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
            }

            val adopted = synchronized(stateLock) {
                if (!isCurrent(binding, capturedEpoch)) {
                    false
                } else {
                    verifiedSession?.session?.clear()
                    verifiedSession = BoundVerifiedSession(
                        owner = binding,
                        businessEpoch = capturedEpoch,
                        session = candidateSession,
                        profile = profile,
                    )
                    val cur = mutableState.value
                    mutableState.value = cur.copy(
                        sessionStatus = JwxtSessionStatus.VERIFIED,
                        sessionFailure = null,
                        interactionUrl = null,
                        identityVerified = true,
                        profile = if (cur.profile.profile is JwxtLoadState.Idle) {
                            cur.profile.copy(profile = JwxtLoadState.Loaded(profile, clock()))
                        } else {
                            cur.profile
                        },
                    )
                    true
                }
            }
            if (!adopted) {
                candidateSession.clear()
                recordStaleDiscarded()
                return@withLock null
            }
            candidateSession
        }
    }

    private suspend fun verifyIdentityStrict(
        binding: SchoolAccountReference,
        capturedEpoch: Long,
        studentId: String,
    ) {
        val check = identityVerifier.verifyLoginName(
            expectedAccountId = binding.accountId,
            expectedCredentialGeneration = binding.credentialGeneration,
            candidateLoginName = studentId,
        )
        if (!isCurrent(binding, capturedEpoch)) {
            throw JwxtException(JwxtFailure.ACCOUNT_CHANGED)
        }
        when (check) {
            SchoolAccountIdentityCheck.MATCH -> {
                Diagnostics.record(
                    module = DiagnosticModule.JWXT,
                    action = DiagnosticAction.AUTH_STAGE,
                    result = DiagnosticResult.OK,
                    phase = DiagnosticPhase.PERSONAL_VERIFY,
                    detail = DiagnosticDetail.PERSONAL_IDENTITY_VERIFIED,
                )
            }
            SchoolAccountIdentityCheck.MISMATCH -> {
                Diagnostics.record(
                    module = DiagnosticModule.JWXT,
                    action = DiagnosticAction.AUTH_STOP,
                    result = DiagnosticResult.FAIL,
                    reason = DiagnosticReason.AUTH,
                    phase = DiagnosticPhase.PERSONAL_VERIFY,
                    detail = DiagnosticDetail.PERSONAL_IDENTITY_MISMATCH,
                )
                throw JwxtException(JwxtFailure.IDENTITY_MISMATCH)
            }
            SchoolAccountIdentityCheck.CHANGED -> throw JwxtException(JwxtFailure.ACCOUNT_CHANGED)
            SchoolAccountIdentityCheck.UNAVAILABLE -> throw JwxtException(JwxtFailure.ACCOUNT_UNAVAILABLE)
        }
    }

    private fun publishAuthFailure(
        binding: SchoolAccountReference,
        capturedEpoch: Long,
        failure: JwxtFailure,
        interactionUrl: String?,
    ) {
        publishIfCurrent(binding, capturedEpoch) {
            it.copy(
                sessionStatus = JwxtSessionStatus.FAILED,
                sessionFailure = failure,
                interactionUrl = interactionUrl,
                identityVerified = false,
            )
        }
    }

    private fun publishIfCurrent(
        binding: SchoolAccountReference,
        capturedEpoch: Long,
        transform: (JwxtUiState) -> JwxtUiState,
    ) {
        synchronized(stateLock) {
            if (!isCurrentLocked(binding, capturedEpoch)) {
                recordStaleDiscarded()
                return
            }
            mutableState.value = transform(mutableState.value)
        }
    }

    private fun isCurrent(binding: SchoolAccountReference, capturedEpoch: Long): Boolean =
        synchronized(stateLock) { isCurrentLocked(binding, capturedEpoch) }

    private fun isCurrentLocked(binding: SchoolAccountReference, capturedEpoch: Long): Boolean =
        currentValidOwner() == binding &&
            currentOwner == binding &&
            businessEpoch.get() == capturedEpoch

    private fun resetStateLocked(
        accState: SchoolAccountState,
        nextOwner: SchoolAccountReference?,
        incrementEpoch: Boolean,
    ) {
        if (incrementEpoch) {
            businessEpoch.incrementAndGet()
        }
        activeJobs.toList().forEach { it.cancel() }
        activeJobs.clear()
        verifiedSession?.session?.clear()
        verifiedSession = null
        cachedGradesMeta = null
        currentOwner = nextOwner
        val preservedSection = if (incrementEpoch) null else mutableState.value.activeSection
        mutableState.value = initialStateFor(accState, nextOwner).copy(activeSection = preservedSection)
    }

    private fun currentValidOwner(): SchoolAccountReference? =
        validOwner(account.state.value, account.accountReference.value)

    private fun validOwner(
        accState: SchoolAccountState,
        ref: SchoolAccountReference?,
    ): SchoolAccountReference? {
        if (!accState.isCredentialSaved || accState.blocksPersonalSessions) return null
        return ref?.takeIf { it.credentialGeneration == accState.generation }
    }

    private fun initialStateFor(
        accState: SchoolAccountState,
        owner: SchoolAccountReference?,
    ): JwxtUiState = JwxtUiState(
        owner = owner,
        accountAvailable = owner != null,
        accountBlocked = accState.blocksPersonalSessions,
        accountRestoring = accState.status == SchoolAccountStatus.LOADING,
    )

    private fun isSectionIdle(state: JwxtUiState, kind: JwxtSectionKind): Boolean = when (kind) {
        JwxtSectionKind.GRADES -> state.grades is JwxtLoadState.Idle
        JwxtSectionKind.EXAMS -> state.exams.arrangements is JwxtLoadState.Idle
        JwxtSectionKind.PLAN -> state.plan.completion is JwxtLoadState.Idle
        JwxtSectionKind.SCHEDULE -> state.schedule.timetable is JwxtLoadState.Idle
        JwxtSectionKind.SELECTION -> state.selection.selectionResults is JwxtLoadState.Idle
        JwxtSectionKind.CLASSROOM -> state.classroom.meta == null && !state.classroom.metaLoading
        JwxtSectionKind.PROFILE -> state.profile.profile is JwxtLoadState.Idle
        JwxtSectionKind.NOTICES -> state.notices.announcements is JwxtLoadState.Idle
    }

    private fun recordStaleDiscarded() {
        Diagnostics.record(
            module = DiagnosticModule.JWXT,
            action = DiagnosticAction.STALE_RESULT,
            result = DiagnosticResult.SKIPPED,
            reason = DiagnosticReason.STALE,
            phase = DiagnosticPhase.PUBLISH,
            detail = DiagnosticDetail.STALE_DISCARDED,
        )
    }

    private data class BoundVerifiedSession(
        val owner: SchoolAccountReference,
        val businessEpoch: Long,
        val session: JwxtSession,
        val profile: JwxtStudentProfile,
    )
}

private fun UpcJwxtAuthFailure.toJwxtFailure(): JwxtFailure = when (this) {
    UpcJwxtAuthFailure.INVALID_CREDENTIALS -> JwxtFailure.INVALID_CREDENTIALS
    UpcJwxtAuthFailure.INTERACTION_REQUIRED -> JwxtFailure.INTERACTION_REQUIRED
    UpcJwxtAuthFailure.NETWORK_UNAVAILABLE -> JwxtFailure.NETWORK_UNAVAILABLE
    UpcJwxtAuthFailure.TLS_ERROR -> JwxtFailure.TLS_ERROR
    UpcJwxtAuthFailure.UPSTREAM_ERROR -> JwxtFailure.UPSTREAM_ERROR
    UpcJwxtAuthFailure.PROTOCOL_ERROR -> JwxtFailure.PROTOCOL_ERROR
    UpcJwxtAuthFailure.ACCOUNT_UNAVAILABLE -> JwxtFailure.ACCOUNT_UNAVAILABLE
    UpcJwxtAuthFailure.ACCOUNT_CHANGED -> JwxtFailure.ACCOUNT_CHANGED
    UpcJwxtAuthFailure.ACCESS_DENIED -> JwxtFailure.ACCESS_DENIED
    UpcJwxtAuthFailure.BUSY -> JwxtFailure.BUSY
}

private fun JwxtFailure.toDiagnosticReason(): DiagnosticReason = when (this) {
    JwxtFailure.ACCOUNT_REQUIRED,
    JwxtFailure.ACCOUNT_UNAVAILABLE,
    JwxtFailure.ACCOUNT_BLOCKED,
    JwxtFailure.ACCOUNT_CHANGED,
    -> DiagnosticReason.ACCOUNT
    JwxtFailure.INVALID_CREDENTIALS,
    JwxtFailure.IDENTITY_MISMATCH,
    JwxtFailure.IDENTITY_MISSING,
    JwxtFailure.SESSION_EXPIRED,
    -> DiagnosticReason.AUTH
    JwxtFailure.INTERACTION_REQUIRED -> DiagnosticReason.INTERACTION
    JwxtFailure.NETWORK_UNAVAILABLE -> DiagnosticReason.NETWORK
    JwxtFailure.TLS_ERROR -> DiagnosticReason.TLS
    JwxtFailure.UPSTREAM_ERROR -> DiagnosticReason.HTTP
    JwxtFailure.PROTOCOL_ERROR -> DiagnosticReason.SCHEMA
    JwxtFailure.ACCESS_DENIED,
    JwxtFailure.BUSY,
    -> DiagnosticReason.POLICY
}
