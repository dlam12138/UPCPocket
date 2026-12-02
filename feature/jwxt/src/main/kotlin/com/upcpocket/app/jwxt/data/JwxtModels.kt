package com.upcpocket.app.jwxt.data

import com.upcpocket.app.account.api.SchoolAccountReference

/** 教务模块 8 大只读功能子视图。 */
enum class JwxtSectionKind(
    val title: String,
    val shortTitle: String,
    val subtitle: String,
) {
    GRADES("成绩与平时明细", "成绩明细", "官方绩点、全部/最好成绩与平时分"),
    EXAMS("考试与等级考试", "考试等级", "考试安排、随堂考、四六级与缓考"),
    PLAN("培养方案与学业进度", "学业方案", "要求/已修学分、通识模块与执行计划"),
    SCHEDULE("教务课表与教学周历", "教务周历", "学期理论课表（含实验）与教学周历"),
    SELECTION("选课与教学进度", "选课进度", "选课结果、预选查询与教学进度"),
    CLASSROOM("教室排课表", "教室排课", "校区楼栋排课网格（非空闲教室）"),
    PROFILE("学籍与毕业", "学籍毕业", "学籍卡片、毕业结论、预警与异动"),
    NOTICES("教务通知", "教务通知", "已收公告、消息通知与已收留言"),
}

/** 固定教务模块错误语义；绝不承载异常原文、URL、学号或 HTML。 */
enum class JwxtFailure {
    ACCOUNT_REQUIRED,
    ACCOUNT_UNAVAILABLE,
    ACCOUNT_BLOCKED,
    ACCOUNT_CHANGED,
    INVALID_CREDENTIALS,
    INTERACTION_REQUIRED,
    IDENTITY_MISMATCH,
    IDENTITY_MISSING,
    NETWORK_UNAVAILABLE,
    TLS_ERROR,
    UPSTREAM_ERROR,
    PROTOCOL_ERROR,
    SESSION_EXPIRED,
    ACCESS_DENIED,
    BUSY,
}

data class JwxtOption(
    val value: String,
    val label: String,
    val selected: Boolean = false,
)

sealed interface JwxtLoadState<out T> {
    data object Idle : JwxtLoadState<Nothing>
    data object Loading : JwxtLoadState<Nothing>
    data class Loaded<T>(val data: T, val loadedAtEpochMillis: Long) : JwxtLoadState<T>
    data class Failed<T>(val failure: JwxtFailure, val retained: T? = null) : JwxtLoadState<T>
}

data class JwxtTableData<T>(
    val items: List<T>,
    val isExplicitEmpty: Boolean,
)

data class JwxtPagedTable<T>(
    val items: List<T>,
    val pageIndex: Int,
    val hasMore: Boolean,
    val isExplicitEmpty: Boolean,
)

// ── 1. 成绩与平时明细 ──────────────────────────────────────────────────────

data class JwxtGradeDetailParams(
    val xs0101id: String,
    val jx0404id: String,
    val cj0708id: String,
    val zcj: String,
)

data class JwxtGradeItem(
    val index: String,
    val term: String,
    val courseCode: String,
    val courseName: String,
    val score: String,
    val scoreMark: String,
    val credits: String,
    val totalHours: String,
    val gpa: String,
    val retakeTerm: String,
    val assessmentMethod: String,
    val examNature: String,
    val courseAttribute: String,
    val courseNature: String,
    val generalCategory: String,
    val inPlan: String,
    val detailParams: JwxtGradeDetailParams? = null,
)

data class JwxtGradesResult(
    val terms: List<JwxtOption>,
    val displayModes: List<JwxtOption>,
    val selectedTerm: String,
    val selectedDisplayMode: String,
    val averageGpa: String? = null,
    val creditWeightedScore: String? = null,
    val items: List<JwxtGradeItem> = emptyList(),
    val isExplicitEmpty: Boolean = false,
)

data class JwxtGradeDetailItem(
    val usualScore: String,
    val usualRatio: String,
    val midtermScore: String,
    val midtermRatio: String,
    val finalScore: String,
    val finalRatio: String,
    val totalScore: String,
)

data class JwxtGradeDetailResult(
    val courseName: String,
    val items: List<JwxtGradeDetailItem>,
    val isExplicitEmpty: Boolean,
)

// ── 2. 考试与等级考试 ──────────────────────────────────────────────────────

data class JwxtExamArrangementItem(
    val campus: String,
    val examCampus: String,
    val sessionName: String,
    val courseCode: String,
    val courseName: String,
    val teacher: String,
    val examTime: String,
    val room: String,
    val seatNo: String,
    val ticketNo: String,
    val remark: String,
)

data class JwxtInClassExamItem(
    val term: String,
    val courseCode: String,
    val courseName: String,
    val examWeek: String,
    val weekday: String,
    val section: String,
    val invigilator: String,
    val room: String,
    val examTime: String,
    val examType: String,
    val remark: String,
)

data class JwxtLevelExamItem(
    val examCourse: String,
    val numericScore: String,
    val gradeScore: String,
    val startTime: String,
    val endTime: String,
    val auditStatus: String,
    val writtenScore: String,
    val machineScore: String,
    val totalScore: String,
    val nonNumericScore: String,
)

data class JwxtDeferredExamItem(
    val term: String,
    val courseName: String,
    val hours: String,
    val credits: String,
    val examMethod: String,
    val scoreMark: String,
    val reason: String,
    val auditStatus: String,
    val applyTime: String,
)

data class JwxtExamsData(
    val terms: List<JwxtOption> = emptyList(),
    val examCategories: List<JwxtOption> = emptyList(),
    val selectedTerm: String = "",
    val selectedCategory: String = "",
    val arrangements: JwxtLoadState<JwxtTableData<JwxtExamArrangementItem>> = JwxtLoadState.Idle,
    val inClassTerms: List<JwxtOption> = emptyList(),
    val inClassCategories: List<JwxtOption> = emptyList(),
    val selectedInClassTerm: String = "",
    val selectedInClassCategory: String = "",
    val inClassExams: JwxtLoadState<JwxtTableData<JwxtInClassExamItem>> = JwxtLoadState.Idle,
    val levelExams: JwxtLoadState<JwxtTableData<JwxtLevelExamItem>> = JwxtLoadState.Idle,
    val deferredTerms: List<JwxtOption> = emptyList(),
    val selectedDeferredTerm: String = "",
    val deferredExams: JwxtLoadState<JwxtTableData<JwxtDeferredExamItem>> = JwxtLoadState.Idle,
    val makeupStatusMessage: String? = null,
)

// ── 3. 培养方案与学业进度 ──────────────────────────────────────────────────

data class JwxtAcademicSummaryRow(
    val category: String,
    val requiredCredits: String,
    val earnedCredits: String,
    val extra: String = "",
)

data class JwxtAcademicCourseRow(
    val courseCode: String,
    val courseName: String,
    val credits: String,
    val courseAttribute: String,
    val courseNature: String,
    val courseType: String,
    val remark: String,
)

data class JwxtAcademicSection(
    val title: String,
    val summaryRows: List<JwxtAcademicSummaryRow> = emptyList(),
    val courseRows: List<JwxtAcademicCourseRow> = emptyList(),
)

data class JwxtCompletionReport(
    val majorLabel: String? = null,
    val sections: List<JwxtAcademicSection> = emptyList(),
    val isExplicitEmpty: Boolean = false,
)

data class JwxtExecutionPlanItem(
    val term: String,
    val courseCode: String,
    val courseName: String,
    val department: String,
    val credits: String,
    val totalHours: String,
    val assessmentMethod: String,
    val courseNature: String,
    val courseAttribute: String,
    val isExam: String,
)

data class JwxtPlanData(
    val completion: JwxtLoadState<JwxtCompletionReport> = JwxtLoadState.Idle,
    val executionPlan: JwxtLoadState<JwxtTableData<JwxtExecutionPlanItem>> = JwxtLoadState.Idle,
)

// ── 4. 教务课表与教学周历 ──────────────────────────────────────────────────

data class JwxtTimetableCourseBlock(
    val courseName: String,
    val teacher: String = "",
    val weeksAndSections: String = "",
    val classroom: String = "",
    val isExperiment: Boolean = false,
)

data class JwxtTimetableRow(
    val sectionLabel: String,
    val dayCells: List<List<JwxtTimetableCourseBlock>>,
)

data class JwxtTimetableCourseListItem(
    val className: String,
    val courseCode: String,
    val courseName: String,
    val teacher: String,
    val enrollmentInfo: String,
    val courseNature: String,
    val courseAttribute: String,
)

data class JwxtTermTimetable(
    val terms: List<JwxtOption>,
    val weeks: List<JwxtOption>,
    val selectedTerm: String,
    val selectedWeek: String,
    val weekdayHeaders: List<String>,
    val gridRows: List<JwxtTimetableRow>,
    val unscheduledCourses: List<JwxtTimetableCourseListItem>,
    val scheduledCourses: List<JwxtTimetableCourseListItem>,
    val isExplicitEmpty: Boolean,
)

data class JwxtCalendarWeekRow(
    val weekNumber: String,
    val dayDates: List<String>,
    val remark: String,
    val isCurrentWeek: Boolean,
)

data class JwxtCalendar(
    val terms: List<JwxtOption>,
    val selectedTerm: String,
    val weekdayHeaders: List<String>,
    val rows: List<JwxtCalendarWeekRow>,
    val isExplicitEmpty: Boolean,
)

data class JwxtScheduleData(
    val timetable: JwxtLoadState<JwxtTermTimetable> = JwxtLoadState.Idle,
    val calendar: JwxtLoadState<JwxtCalendar> = JwxtLoadState.Idle,
)

// ── 5. 选课与教学进度 ──────────────────────────────────────────────────────

data class JwxtCourseSelectionItem(
    val courseName: String,
    val courseCode: String,
    val className: String,
    val teacher: String,
    val totalHours: String,
    val credits: String,
    val courseAttribute: String,
    val courseNature: String,
)

data class JwxtPreSelectionItem(
    val courseGroup: String,
    val creditRequirement: String,
    val courseCode: String,
    val courseName: String,
    val department: String,
    val selectedCount: String,
    val totalHours: String,
    val credits: String,
)

data class JwxtTeachingProgressItem(
    val courseCode: String,
    val courseName: String,
    val studentCount: String,
    val totalHours: String,
    val department: String,
    val teacher: String,
    val className: String,
    val groupName: String,
)

data class JwxtSelectionData(
    val selectionTerms: List<JwxtOption> = emptyList(),
    val selectedSelectionTerm: String = "",
    val selectionResults: JwxtLoadState<JwxtTableData<JwxtCourseSelectionItem>> = JwxtLoadState.Idle,
    val preSelectionTerms: List<JwxtOption> = emptyList(),
    val selectedPreSelectionTerm: String = "",
    val preSelectionResults: JwxtLoadState<JwxtTableData<JwxtPreSelectionItem>> = JwxtLoadState.Idle,
    val progressTerms: List<JwxtOption> = emptyList(),
    val selectedProgressTerm: String = "",
    val teachingProgress: JwxtLoadState<JwxtTableData<JwxtTeachingProgressItem>> = JwxtLoadState.Idle,
)

// ── 6. 教室排课表 ──────────────────────────────────────────────────────────

data class JwxtClassroomMeta(
    val terms: List<JwxtOption>,
    val periodModes: List<JwxtOption>,
    val campuses: List<JwxtOption>,
    val buildings: List<JwxtOption>,
    val maxSectionCount: Int,
    val selectedTerm: String,
    val selectedPeriodMode: String,
    val selectedCampus: String,
    val selectedBuilding: String,
)

data class JwxtClassroomRow(
    val roomName: String,
    val dayCells: List<List<JwxtTimetableCourseBlock>>,
)

data class JwxtClassroomGrid(
    val weekdayHeaders: List<String>,
    val rows: List<JwxtClassroomRow>,
    val isExplicitEmpty: Boolean,
)

data class JwxtClassroomData(
    val meta: JwxtClassroomMeta? = null,
    val metaLoading: Boolean = false,
    val metaFailure: JwxtFailure? = null,
    val buildingsLoading: Boolean = false,
    val grid: JwxtLoadState<JwxtClassroomGrid> = JwxtLoadState.Idle,
)

// ── 7. 学籍与毕业 ──────────────────────────────────────────────────────────

data class JwxtStudentProfile(
    val studentId: String,
    val fields: List<Pair<String, String>>,
)

data class JwxtGraduationCourse(
    val term: String,
    val curriculumSystem: String,
    val courseName: String,
    val totalScore: String,
    val courseAttribute: String,
    val courseNature: String,
    val credits: String,
)

data class JwxtAcademicWarning(
    val term: String,
    val warningName: String,
    val condition: String,
    val result: String,
    val prompt: String,
    val targetName: String,
    val actualValue: String,
)

data class JwxtStatusChange(
    val originalClass: String,
    val originalStatus: String,
    val newDepartment: String,
    val newMajor: String,
    val newClass: String,
    val newStatus: String,
    val changeType: String,
    val finalAuditStatus: String,
)

data class JwxtProfileData(
    val profile: JwxtLoadState<JwxtStudentProfile> = JwxtLoadState.Idle,
    val graduation: JwxtLoadState<JwxtTableData<JwxtGraduationCourse>> = JwxtLoadState.Idle,
    val warnings: JwxtLoadState<JwxtTableData<JwxtAcademicWarning>> = JwxtLoadState.Idle,
    val statusChanges: JwxtLoadState<JwxtTableData<JwxtStatusChange>> = JwxtLoadState.Idle,
)

// ── 8. 教务通知 ────────────────────────────────────────────────────────────

data class JwxtNoticeItem(
    val title: String,
    val category: String,
    val sender: String,
    val sendTime: String,
    val status: String = "",
)

data class JwxtMessageItem(
    val businessName: String,
    val content: String,
    val pushTime: String,
)

data class JwxtNoticesData(
    val announcements: JwxtLoadState<JwxtPagedTable<JwxtNoticeItem>> = JwxtLoadState.Idle,
    val messages: JwxtLoadState<JwxtPagedTable<JwxtMessageItem>> = JwxtLoadState.Idle,
    val leaves: JwxtLoadState<JwxtPagedTable<JwxtNoticeItem>> = JwxtLoadState.Idle,
)

// ── 聚合页面状态 ───────────────────────────────────────────────────────────

enum class JwxtSessionStatus {
    IDLE,
    AUTHENTICATING,
    VERIFIED,
    FAILED,
}

data class JwxtUiState(
    val owner: SchoolAccountReference? = null,
    val accountAvailable: Boolean = false,
    val accountBlocked: Boolean = false,
    val accountRestoring: Boolean = false,
    val sessionStatus: JwxtSessionStatus = JwxtSessionStatus.IDLE,
    val sessionFailure: JwxtFailure? = null,
    val interactionUrl: String? = null,
    val identityVerified: Boolean = false,
    val activeSection: JwxtSectionKind? = null,
    val grades: JwxtLoadState<JwxtGradesResult> = JwxtLoadState.Idle,
    val gradeDetailCourseName: String? = null,
    val gradeDetail: JwxtLoadState<JwxtGradeDetailResult> = JwxtLoadState.Idle,
    val exams: JwxtExamsData = JwxtExamsData(),
    val plan: JwxtPlanData = JwxtPlanData(),
    val schedule: JwxtScheduleData = JwxtScheduleData(),
    val selection: JwxtSelectionData = JwxtSelectionData(),
    val classroom: JwxtClassroomData = JwxtClassroomData(),
    val profile: JwxtProfileData = JwxtProfileData(),
    val notices: JwxtNoticesData = JwxtNoticesData(),
) {
    override fun toString(): String =
        "JwxtUiState(accountAvailable=$accountAvailable, sessionStatus=$sessionStatus, " +
            "identityVerified=$identityVerified, activeSection=$activeSection)"
}
