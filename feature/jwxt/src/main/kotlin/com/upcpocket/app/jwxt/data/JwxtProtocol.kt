@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.jwxt.data

internal class JwxtException(val failure: JwxtFailure) : Exception(null, null, false, false)

/** 校内教务响应解析已闭源；公开版仅保留领域模型与拒绝调用的签名。 */
internal object JwxtProtocol {
    fun requireAuthenticatedHtml(html: String): Unit = denied()

    fun parseStudentProfile(html: String): JwxtStudentProfile = denied()

    fun parseGraduationCourses(html: String): JwxtTableData<JwxtGraduationCourse> = denied()

    fun parseAcademicWarnings(html: String): JwxtTableData<JwxtAcademicWarning> = denied()

    fun parseStatusChanges(html: String): JwxtTableData<JwxtStatusChange> = denied()

    fun parseGradesQueryOptions(html: String): Pair<List<JwxtOption>, List<JwxtOption>> = denied()

    fun parseGradesList(
        html: String,
        terms: List<JwxtOption>,
        displayModes: List<JwxtOption>,
        selectedTerm: String,
        selectedDisplayMode: String,
    ): JwxtGradesResult = denied()

    internal fun extractGradeDetailParams(rawHtml: String): JwxtGradeDetailParams? = denied()

    fun parseGradeDetail(html: String, courseName: String): JwxtGradeDetailResult = denied()

    fun parseExamQueryOptions(html: String): Pair<List<JwxtOption>, List<JwxtOption>> = denied()

    fun parseExamArrangements(html: String): JwxtTableData<JwxtExamArrangementItem> = denied()

    fun parseInClassExams(html: String): JwxtTableData<JwxtInClassExamItem> = denied()

    fun parseLevelExams(html: String): JwxtTableData<JwxtLevelExamItem> = denied()

    fun parseDeferredTerms(html: String): List<JwxtOption> = denied()

    fun parseDeferredExams(html: String): JwxtTableData<JwxtDeferredExamItem> = denied()

    fun parseMakeupStatus(html: String): String = denied()

    fun parseExecutionPlan(html: String): JwxtTableData<JwxtExecutionPlanItem> = denied()

    fun parseCompletionFormParams(html: String): Pair<String?, Map<String, String>> = denied()

    fun parseCompletionReport(html: String, majorLabel: String? = null): JwxtCompletionReport = denied()

    fun parseTermTimetable(html: String): JwxtTermTimetable = denied()

    internal fun parseScheduleCellBlocks(rawCellHtml: String): List<JwxtTimetableCourseBlock> = denied()

    fun parseCalendar(html: String): JwxtCalendar = denied()

    fun parseSelectionTermOptions(html: String): List<JwxtOption> = denied()

    fun parseCourseSelections(html: String): JwxtTableData<JwxtCourseSelectionItem> = denied()

    fun parsePreSelections(html: String): JwxtTableData<JwxtPreSelectionItem> = denied()

    fun parseTeachingProgress(html: String): JwxtTableData<JwxtTeachingProgressItem> = denied()

    fun parseClassroomMeta(html: String): JwxtClassroomMeta = denied()

    fun parseBuildingsAjaxJson(json: String): List<JwxtOption> = denied()

    fun parseInitJcJson(json: String): Int = denied()

    fun parseClassroomGrid(html: String): JwxtClassroomGrid = denied()

    fun parseAnnouncements(html: String, pageIndex: Int): JwxtPagedTable<JwxtNoticeItem> = denied()

    fun parseLeaves(html: String, pageIndex: Int): JwxtPagedTable<JwxtNoticeItem> = denied()

    fun parseMessages(html: String, pageIndex: Int): JwxtPagedTable<JwxtMessageItem> = denied()
    private fun denied(): Nothing = throw JwxtException(JwxtFailure.ACCESS_DENIED)
}
