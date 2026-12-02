package com.upcpocket.app.jwxt.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal class JwxtException(val failure: JwxtFailure) : Exception(null, null, false, false)

/**
 * 强智本科教务系统只读协议解析器。
 *
 * 所有解析器先检查非空 HTML 与 CAS 跳板页面标记；明确空表仅以成功表头或「未查询到数据」
 * 判定，缺失预期表格标记统一抛出 [JwxtFailure.PROTOCOL_ERROR]。
 */
internal object JwxtProtocol {

    // ── 0. 共用校验 ────────────────────────────────────────────────────────

    fun requireAuthenticatedHtml(html: String) {
        if (html.isBlank()) throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        if (JwxtHtmlLite.isCasLoginStub(html)) throw JwxtException(JwxtFailure.SESSION_EXPIRED)
    }

    // ── 1. 学籍卡片（本人核验）与毕业/预警/异动 ──────────────────────────────

    fun parseStudentProfile(html: String): JwxtStudentProfile {
        requireAuthenticatedHtml(html)
        val table = JwxtHtmlLite.findTableById(html, "xjkpTable")
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val fields = mutableListOf<Pair<String, String>>()
        var studentId: String? = null
        table.rows.forEach { row ->
            val cells = row.cells
            var i = 0
            while (i < cells.size) {
                val cellText = normalizeInline(cells[i].text)
                if (cellText.isEmpty() || cellText.startsWith("data:image")) {
                    i++
                    continue
                }
                val colonIdx = cellText.indexOfAny(charArrayOf('：', ':'))
                if (colonIdx > 0) {
                    val inlineLabel = cellText.substring(0, colonIdx).trim()
                    val inlineValue = cellText.substring(colonIdx + 1).trim()
                    if (inlineLabel.isNotEmpty() && inlineLabel.length <= 24 && !inlineLabel.contains("照片") && inlineValue.isNotEmpty()) {
                        if (inlineLabel.filterNot(Char::isWhitespace) == "学号") {
                            studentId = inlineValue
                        }
                        if (!inlineValue.startsWith("data:image")) {
                            fields += inlineLabel to inlineValue
                        }
                        i++
                        continue
                    }
                }
                if (i + 1 < cells.size && cells[i].colSpan < 6) {
                    val rawValue = normalizeInline(cells[i + 1].text)
                    val cleanLabel = cellText.trimEnd('：', ':').trim()
                    if (cleanLabel.isNotEmpty() && !cleanLabel.contains("照片") && cleanLabel.length <= 24) {
                        if (cleanLabel.filterNot(Char::isWhitespace) == "学号" && rawValue.isNotEmpty()) {
                            studentId = rawValue
                        }
                        if (rawValue.isNotEmpty() && !rawValue.startsWith("data:image")) {
                            fields += cleanLabel to rawValue
                        }
                        i += 2
                        continue
                    }
                }
                i++
            }
        }
        val resolvedId = studentId?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw JwxtException(JwxtFailure.IDENTITY_MISSING)
        return JwxtStudentProfile(studentId = resolvedId, fields = fields)
    }

    fun parseGraduationCourses(html: String): JwxtTableData<JwxtGraduationCourse> =
        parseDataListTable(html) { headers, cells ->
            JwxtGraduationCourse(
                term = cellAt(headers, cells, "学年学期", "开课学期", fallbackIndex = 1),
                curriculumSystem = cellAt(headers, cells, "课程体系", fallbackIndex = 2),
                courseName = cellAt(headers, cells, "课程", "课程名称", fallbackIndex = 3),
                totalScore = cellAt(headers, cells, "总成绩", "成绩", fallbackIndex = 4),
                courseAttribute = cellAt(headers, cells, "课程属性", fallbackIndex = 5),
                courseNature = cellAt(headers, cells, "课程性质", fallbackIndex = 6),
                credits = cellAt(headers, cells, "学分", fallbackIndex = 7),
            )
        }

    fun parseAcademicWarnings(html: String): JwxtTableData<JwxtAcademicWarning> =
        parseDataListTable(html, "预警") { headers, cells ->
            JwxtAcademicWarning(
                term = cellAt(headers, cells, "预警学期", "学年学期", fallbackIndex = 1),
                warningName = cellAt(headers, cells, "预警名称", "名称", fallbackIndex = 2),
                condition = cellAt(headers, cells, "预警条件", "条件", fallbackIndex = 3),
                result = cellAt(headers, cells, "处理结果", "结果", fallbackIndex = 4),
                prompt = cellAt(headers, cells, "提示信息", fallbackIndex = 5),
                targetName = cellAt(headers, cells, "对象名称", fallbackIndex = 6),
                actualValue = cellAt(headers, cells, "实际值", fallbackIndex = 7),
            )
        }

    fun parseStatusChanges(html: String): JwxtTableData<JwxtStatusChange> =
        parseDataListTable(html, "异动") { headers, cells ->
            JwxtStatusChange(
                originalClass = cellAt(headers, cells, "原班级", fallbackIndex = 1),
                originalStatus = cellAt(headers, cells, "原学籍", "原学籍状态", fallbackIndex = 2),
                newDepartment = cellAt(headers, cells, "新院系", "异动后院系", fallbackIndex = 3),
                newMajor = cellAt(headers, cells, "新专业", "异动后专业", fallbackIndex = 4),
                newClass = cellAt(headers, cells, "新班级", "异动后班级", fallbackIndex = 5),
                newStatus = cellAt(headers, cells, "新学籍", "异动后学籍", fallbackIndex = 6),
                changeType = cellAt(headers, cells, "异动类别", fallbackIndex = 7),
                finalAuditStatus = cellAt(headers, cells, "终审状态", "审核状态", fallbackIndex = 8),
            )
        }

    // ── 2. 成绩与平时明细 ──────────────────────────────────────────────────

    fun parseGradesQueryOptions(html: String): Pair<List<JwxtOption>, List<JwxtOption>> {
        requireAuthenticatedHtml(html)
        val terms = JwxtHtmlLite.extractSelectOptions(html, "kksj")
        val modes = JwxtHtmlLite.extractSelectOptions(html, "xsfs")
        if (terms.isEmpty() && modes.isEmpty()) {
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        val effectiveModes = modes.ifEmpty {
            listOf(
                JwxtOption("all", "显示全部成绩", selected = true),
                JwxtOption("max", "显示最好成绩", selected = false),
            )
        }
        return terms to effectiveModes
    }

    fun parseGradesList(
        html: String,
        terms: List<JwxtOption>,
        displayModes: List<JwxtOption>,
        selectedTerm: String,
        selectedDisplayMode: String,
    ): JwxtGradesResult {
        requireAuthenticatedHtml(html)
        val table = JwxtHtmlLite.findTableById(html, "dataList")
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val plainText = JwxtHtmlLite.inlineText(html)
        val avgGpa = AVG_GPA_REGEX.find(plainText)?.groupValues?.get(1)
        val creditScore = extractCreditScore(plainText)
        if (JwxtHtmlLite.isExplicitEmptyTable(table)) {
            return JwxtGradesResult(
                terms = terms,
                displayModes = displayModes,
                selectedTerm = selectedTerm,
                selectedDisplayMode = selectedDisplayMode,
                averageGpa = avgGpa,
                creditWeightedScore = creditScore,
                items = emptyList(),
                isExplicitEmpty = true,
            )
        }
        val headerRow = table.rows.firstOrNull() ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val headers = extractHeaderIndices(headerRow)
        val items = table.rows.drop(1).mapNotNull { row ->
            if (row.cells.isEmpty() || row.isHeaderRow) return@mapNotNull null
            if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
            val cells = row.cells
            val detailParams = extractGradeDetailParams(rawCellAt(headers, cells, "成绩", fallbackIndex = 4))
                ?: extractGradeDetailParams(rawCellAt(headers, cells, "操作", fallbackIndex = cells.lastIndex))
                ?: cells.firstNotNullOfOrNull { extractGradeDetailParams(it.rawHtml) }
            JwxtGradeItem(
                index = cellAt(headers, cells, "序号", fallbackIndex = 0),
                term = cellAt(headers, cells, "开课学期", fallbackIndex = 1),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 2),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 3),
                score = cellAt(headers, cells, "成绩", fallbackIndex = 4),
                scoreMark = cellAt(headers, cells, "成绩标识", fallbackIndex = 5),
                credits = cellAt(headers, cells, "学分", fallbackIndex = 6),
                totalHours = cellAt(headers, cells, "总学时", fallbackIndex = 7),
                gpa = cellAt(headers, cells, "课程绩点", "绩点", fallbackIndex = 8),
                retakeTerm = cellAt(headers, cells, "补重学期", fallbackIndex = 9),
                assessmentMethod = cellAt(headers, cells, "考核方式", fallbackIndex = 10),
                examNature = cellAt(headers, cells, "考试性质", fallbackIndex = 11),
                courseAttribute = cellAt(headers, cells, "课程属性", fallbackIndex = 12),
                courseNature = cellAt(headers, cells, "课程性质", fallbackIndex = 13),
                generalCategory = cellAt(headers, cells, "通选课类别", fallbackIndex = 14),
                inPlan = cellAt(headers, cells, "计划内课程", fallbackIndex = 15),
                detailParams = detailParams,
            )
        }
        return JwxtGradesResult(
            terms = terms,
            displayModes = displayModes,
            selectedTerm = selectedTerm,
            selectedDisplayMode = selectedDisplayMode,
            averageGpa = avgGpa,
            creditWeightedScore = creditScore,
            items = items,
            isExplicitEmpty = items.isEmpty(),
        )
    }

    internal fun extractGradeDetailParams(rawHtml: String): JwxtGradeDetailParams? {
        val match = PSCJ_LINK_REGEX.find(rawHtml) ?: return null
        val query = JwxtHtmlLite.decodeEntities(match.groupValues[1])
        val params = parseQueryMap(query)
        val xs0101id = params["xs0101id"]?.takeIf { it.isNotBlank() } ?: return null
        val jx0404id = params["jx0404id"]?.takeIf { it.isNotBlank() } ?: return null
        val cj0708id = params["cj0708id"] ?: ""
        val zcj = params["zcj"] ?: ""
        return JwxtGradeDetailParams(
            xs0101id = xs0101id,
            jx0404id = jx0404id,
            cj0708id = cj0708id,
            zcj = zcj,
        )
    }

    fun parseGradeDetail(html: String, courseName: String): JwxtGradeDetailResult {
        requireAuthenticatedHtml(html)
        val table = JwxtHtmlLite.findTableById(html, "dataList")
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        if (JwxtHtmlLite.isExplicitEmptyTable(table)) {
            return JwxtGradeDetailResult(courseName, emptyList(), isExplicitEmpty = true)
        }
        val headerRow = table.rows.firstOrNull() ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val headers = extractHeaderIndices(headerRow)
        val items = table.rows.drop(1).mapNotNull { row ->
            if (row.cells.isEmpty() || row.isHeaderRow) return@mapNotNull null
            if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
            val cells = row.cells
            JwxtGradeDetailItem(
                usualScore = cellAt(headers, cells, "平时成绩", fallbackIndex = 0),
                usualRatio = cellAt(headers, cells, "平时成绩比例", fallbackIndex = 1),
                midtermScore = cellAt(headers, cells, "期中成绩", fallbackIndex = 2),
                midtermRatio = cellAt(headers, cells, "期中成绩比例", fallbackIndex = 3),
                finalScore = cellAt(headers, cells, "期末成绩", fallbackIndex = 4),
                finalRatio = cellAt(headers, cells, "期末成绩比例", fallbackIndex = 5),
                totalScore = cellAt(headers, cells, "总成绩", fallbackIndex = 6),
            )
        }
        return JwxtGradeDetailResult(
            courseName = courseName,
            items = items,
            isExplicitEmpty = items.isEmpty(),
        )
    }

    // ── 3. 考试与等级考试 ──────────────────────────────────────────────────

    fun parseExamQueryOptions(html: String): Pair<List<JwxtOption>, List<JwxtOption>> {
        requireAuthenticatedHtml(html)
        val terms = JwxtHtmlLite.extractSelectOptions(html, "xnxqid")
        val categories = JwxtHtmlLite.extractSelectOptions(html, "xqlb")
        if (terms.isEmpty() && categories.isEmpty()) {
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        return terms to categories
    }

    fun parseExamArrangements(html: String): JwxtTableData<JwxtExamArrangementItem> =
        parseDataListTable(html) { headers, cells ->
            JwxtExamArrangementItem(
                campus = cellAt(headers, cells, "校区", fallbackIndex = 1),
                examCampus = cellAt(headers, cells, "考试校区", fallbackIndex = 2),
                sessionName = cellAt(headers, cells, "场次", fallbackIndex = 3),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 4),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 5),
                teacher = cellAt(headers, cells, "授课教师", "教师", fallbackIndex = 6),
                examTime = cellAt(headers, cells, "考试时间", fallbackIndex = 7),
                room = cellAt(headers, cells, "考场", fallbackIndex = 8),
                seatNo = cellAt(headers, cells, "座位号", fallbackIndex = 9),
                ticketNo = cellAt(headers, cells, "准考证号", fallbackIndex = 10),
                remark = cellAt(headers, cells, "备注", fallbackIndex = 11),
            )
        }

    fun parseInClassExams(html: String): JwxtTableData<JwxtInClassExamItem> =
        parseDataListTable(html) { headers, cells ->
            JwxtInClassExamItem(
                term = cellAt(headers, cells, "学年学期", fallbackIndex = 1),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 2),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 3),
                examWeek = cellAt(headers, cells, "考试周次", fallbackIndex = 4),
                weekday = cellAt(headers, cells, "星期", fallbackIndex = 5),
                section = cellAt(headers, cells, "节次", fallbackIndex = 6),
                invigilator = cellAt(headers, cells, "监考/主考", "监考", "主考", fallbackIndex = 7),
                room = cellAt(headers, cells, "教室", fallbackIndex = 8),
                examTime = cellAt(headers, cells, "考试时间", fallbackIndex = 9),
                examType = cellAt(headers, cells, "类型", fallbackIndex = 10),
                remark = cellAt(headers, cells, "备注", fallbackIndex = 11),
            )
        }

    fun parseLevelExams(html: String): JwxtTableData<JwxtLevelExamItem> =
        parseDataListTable(html) { headers, cells ->
            JwxtLevelExamItem(
                examCourse = cellAt(headers, cells, "考级课程（等级）", "考级课程(等级)", "考级课程", fallbackIndex = 1),
                numericScore = cellAt(headers, cells, "分数类成绩", fallbackIndex = 2),
                gradeScore = cellAt(headers, cells, "等级类成绩", fallbackIndex = 3),
                startTime = cellAt(headers, cells, "开始时间", fallbackIndex = 4),
                endTime = cellAt(headers, cells, "结束时间", fallbackIndex = 5),
                auditStatus = cellAt(headers, cells, "审核状态", fallbackIndex = 6),
                writtenScore = cellAt(headers, cells, "笔试", "笔试成绩", fallbackIndex = 7),
                machineScore = cellAt(headers, cells, "机试", "机试成绩", fallbackIndex = 8),
                totalScore = cellAt(headers, cells, "总成绩", fallbackIndex = 9),
                nonNumericScore = cellAt(headers, cells, "非百分制成绩", fallbackIndex = 10),
            )
        }

    fun parseDeferredTerms(html: String): List<JwxtOption> {
        requireAuthenticatedHtml(html)
        return JwxtHtmlLite.extractSelectOptions(html, "xnxqid")
    }

    fun parseDeferredExams(html: String): JwxtTableData<JwxtDeferredExamItem> =
        parseDataListTable(html, "缓考") { headers, cells ->
            JwxtDeferredExamItem(
                term = cellAt(headers, cells, "学期", "学年学期", fallbackIndex = 1),
                courseName = cellAt(headers, cells, "课程", "课程名称", fallbackIndex = 2),
                hours = cellAt(headers, cells, "学时", "总学时", fallbackIndex = 3),
                credits = cellAt(headers, cells, "学分", fallbackIndex = 4),
                examMethod = cellAt(headers, cells, "考试方式", "考核方式", fallbackIndex = 5),
                scoreMark = cellAt(headers, cells, "成绩标识", fallbackIndex = 6),
                reason = cellAt(headers, cells, "缓考原因", fallbackIndex = 7),
                auditStatus = cellAt(headers, cells, "审核状态", fallbackIndex = 8),
                applyTime = cellAt(headers, cells, "申请时间", fallbackIndex = 9),
            )
        }

    fun parseMakeupStatus(html: String): String {
        requireAuthenticatedHtml(html)
        val text = JwxtHtmlLite.inlineText(html)
        return when {
            "不在报名时间" in text || "未在报名时间" in text -> "当前不在补考报名时间"
            "补考报名" in text -> "补考报名页可访问（只读状态，如需办理请使用学校教务网页）"
            else -> "已读取补考报名状态（仅只读提示）"
        }
    }

    // ── 4. 培养方案与学业进度 ──────────────────────────────────────────────

    fun parseExecutionPlan(html: String): JwxtTableData<JwxtExecutionPlanItem> =
        parseDataListTable(html) { headers, cells ->
            JwxtExecutionPlanItem(
                term = cellAt(headers, cells, "开课学期", fallbackIndex = 1),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 2),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 3),
                department = cellAt(headers, cells, "开课单位", fallbackIndex = 4),
                credits = cellAt(headers, cells, "学分", fallbackIndex = 5),
                totalHours = cellAt(headers, cells, "总学时", fallbackIndex = 6),
                assessmentMethod = cellAt(headers, cells, "考核方式", fallbackIndex = 7),
                courseNature = cellAt(headers, cells, "课程性质", fallbackIndex = 8),
                courseAttribute = cellAt(headers, cells, "课程属性", fallbackIndex = 9),
                isExam = cellAt(headers, cells, "是否考试", fallbackIndex = 10),
            )
        }

    fun parseCompletionFormParams(html: String): Pair<String?, Map<String, String>> {
        requireAuthenticatedHtml(html)
        val inputs = JwxtHtmlLite.extractInputValues(html)
        val ndzydmOptions = JwxtHtmlLite.extractSelectOptions(html, "ndzydm")
        val selectedNdzydm = ndzydmOptions.firstOrNull { it.selected }
            ?: ndzydmOptions.firstOrNull { it.value.isNotBlank() }
        val ndzydm = selectedNdzydm?.value ?: inputs["ndzydm"]
        val jx0301zxjhid = inputs["jx0301zxjhid"]
            ?: JwxtHtmlLite.extractSelectOptions(html, "jx0301zxjhid").firstOrNull { it.selected }?.value
            ?: ""
        if (ndzydm.isNullOrBlank()) throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val params = linkedMapOf(
            "ndzydm" to ndzydm,
            "jx0301zxjhid" to jx0301zxjhid,
        )
        inputs["nj"]?.takeIf { it.isNotBlank() }?.let { params["nj"] = it }
        inputs["yxdm"]?.takeIf { it.isNotBlank() }?.let { params["yxdm"] = it }
        return selectedNdzydm?.label to params
    }

    fun parseCompletionReport(html: String, majorLabel: String? = null): JwxtCompletionReport {
        requireAuthenticatedHtml(html)
        val tables = JwxtHtmlLite.findAllTables(html)
        if (tables.isEmpty()) {
            if (JwxtHtmlLite.isExplicitEmptyMessage(JwxtHtmlLite.inlineText(html))) {
                return JwxtCompletionReport(majorLabel, emptyList(), isExplicitEmpty = true)
            }
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        val sections = mutableListOf<JwxtAcademicSection>()
        tables.forEachIndexed { idx, table ->
            val headerRow = table.rows.firstOrNull { it.cells.isNotEmpty() } ?: return@forEachIndexed
            val headers = extractHeaderIndices(headerRow)
            val headerKeys = headers.keys
            val isSummary = headerKeys.any { "要求学分" in it || "已修学分" in it || "获得学分" in it } &&
                headerKeys.none { "课程名称" in it }
            val isCourseDetail = headerKeys.any { "课程名称" in it || "课程编号" in it }
            if (!isSummary && !isCourseDetail) return@forEachIndexed

            if (isSummary) {
                val categoryHeader = headerKeys.firstOrNull {
                    it in setOf("课程属性", "课程类别", "课程模块", "通识教育", "通识模块", "模块名称")
                } ?: headerRow.cells.firstOrNull()?.text.orEmpty()
                val summaryRows = table.rows.drop(1).mapNotNull { row ->
                    if (row.cells.isEmpty() || row.isHeaderRow) return@mapNotNull null
                    if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
                    val category = normalizeInline(row.cells.getOrNull(0)?.text.orEmpty())
                    if (category.isEmpty()) return@mapNotNull null
                    val req = cellAt(headers, row.cells, "要求学分", "应修学分", fallbackIndex = 1)
                    val earned = cellAt(headers, row.cells, "已修学分", "获得学分", fallbackIndex = 2)
                    val extra = cellAt(headers, row.cells, "未修学分", "差额", "备注", fallbackIndex = -1)
                    JwxtAcademicSummaryRow(
                        category = category,
                        requiredCredits = req,
                        earnedCredits = earned,
                        extra = extra,
                    )
                }
                val title = categoryHeader.ifBlank { "学业完成汇总 ${idx + 1}" }
                sections += JwxtAcademicSection(title = title, summaryRows = summaryRows)
            } else {
                val courseRows = table.rows.drop(1).mapNotNull { row ->
                    if (row.cells.isEmpty() || row.isHeaderRow) return@mapNotNull null
                    if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
                    JwxtAcademicCourseRow(
                        courseCode = cellAt(headers, row.cells, "课程编号", fallbackIndex = 0),
                        courseName = cellAt(headers, row.cells, "课程名称", fallbackIndex = 1),
                        credits = cellAt(headers, row.cells, "学分", fallbackIndex = 2),
                        courseAttribute = cellAt(headers, row.cells, "课程属性", fallbackIndex = 3),
                        courseNature = cellAt(headers, row.cells, "课程性质", fallbackIndex = 4),
                        courseType = cellAt(headers, row.cells, "课程类型", fallbackIndex = 5),
                        remark = cellAt(headers, row.cells, "备注", fallbackIndex = 6),
                    )
                }
                sections += JwxtAcademicSection(
                    title = "课程明细 ${sections.size + 1}",
                    courseRows = courseRows,
                )
            }
        }
        if (sections.isEmpty()) {
            if (JwxtHtmlLite.isExplicitEmptyMessage(JwxtHtmlLite.inlineText(html))) {
                return JwxtCompletionReport(majorLabel, emptyList(), isExplicitEmpty = true)
            }
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        return JwxtCompletionReport(
            majorLabel = majorLabel,
            sections = sections,
            isExplicitEmpty = sections.all { it.summaryRows.isEmpty() && it.courseRows.isEmpty() },
        )
    }

    // ── 5. 教务课表与教学周历 ──────────────────────────────────────────────

    fun parseTermTimetable(html: String): JwxtTermTimetable {
        requireAuthenticatedHtml(html)
        val terms = JwxtHtmlLite.extractSelectOptions(html, "xnxq01id")
        val weeks = JwxtHtmlLite.extractSelectOptions(html, "zc")
        val selectedTerm = terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
        val selectedWeek = weeks.firstOrNull { it.selected }?.value ?: ""

        val timetable = JwxtHtmlLite.findTableById(html, "timetable")
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val grid = timetable.expandGrid()
        if (grid.isEmpty()) throw JwxtException(JwxtFailure.PROTOCOL_ERROR)

        val headerCells = grid.first()
        val weekdayHeaders = headerCells.drop(1).mapNotNull { cell ->
            cell?.text?.let(::normalizeInline)?.takeIf { it.isNotEmpty() }
        }.ifEmpty { listOf("星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六") }

        val gridRows = grid.drop(1).mapNotNull { rowCells ->
            val sectionLabel = normalizeInline(rowCells.firstOrNull()?.text.orEmpty())
            if (sectionLabel.isEmpty()) return@mapNotNull null
            if ("备注" in sectionLabel && rowCells.drop(1).all { it == null || it.text.isBlank() }) {
                return@mapNotNull null
            }
            val dayCells = (1..weekdayHeaders.size).map { col ->
                val rawCellHtml = rowCells.getOrNull(col)?.rawHtml.orEmpty()
                parseScheduleCellBlocks(rawCellHtml)
            }
            JwxtTimetableRow(sectionLabel = sectionLabel, dayCells = dayCells)
        }

        val unscheduled = JwxtHtmlLite.findTableById(html, "dataTables")
            ?.let(::parseTimetableCourseList)
            .orEmpty()
        val scheduled = JwxtHtmlLite.findTableById(html, "dataTables2")
            ?.let(::parseTimetableCourseList)
            .orEmpty()

        val hasAnyBlock = gridRows.any { row -> row.dayCells.any { it.isNotEmpty() } }
        return JwxtTermTimetable(
            terms = terms,
            weeks = weeks,
            selectedTerm = selectedTerm,
            selectedWeek = selectedWeek,
            weekdayHeaders = weekdayHeaders,
            gridRows = gridRows,
            unscheduledCourses = unscheduled,
            scheduledCourses = scheduled,
            isExplicitEmpty = !hasAnyBlock && unscheduled.isEmpty() && scheduled.isEmpty(),
        )
    }

    private fun parseTimetableCourseList(table: JwxtHtmlTable): List<JwxtTimetableCourseListItem> {
        if (JwxtHtmlLite.isExplicitEmptyTable(table)) return emptyList()
        val headerRow = table.rows.firstOrNull() ?: return emptyList()
        val headers = extractHeaderIndices(headerRow)
        return table.rows.drop(1).mapNotNull { row ->
            if (row.cells.isEmpty() || row.isHeaderRow) return@mapNotNull null
            if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
            val cells = row.cells
            JwxtTimetableCourseListItem(
                className = cellAt(headers, cells, "上课班级", fallbackIndex = 1),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 2),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 3),
                teacher = cellAt(headers, cells, "授课教师", "教师", fallbackIndex = 4),
                enrollmentInfo = cellAt(headers, cells, "排课/选课人数", "选课人数", "排课人数", fallbackIndex = 5),
                courseNature = cellAt(headers, cells, "课程性质", fallbackIndex = 6),
                courseAttribute = cellAt(headers, cells, "课程属性", fallbackIndex = 7),
            )
        }
    }

    internal fun parseScheduleCellBlocks(rawCellHtml: String): List<JwxtTimetableCourseBlock> {
        val cleanCellHtml = JwxtHtmlLite.stripCommentsAndScripts(rawCellHtml)
        if (cleanCellHtml.isBlank()) return emptyList()
        val kb1 = JwxtHtmlLite.findElementsByClass(cleanCellHtml, "div", "kbcontent1")
        val primaryContainers = kb1.ifEmpty {
            JwxtHtmlLite.findElementsByClass(cleanCellHtml, "div", "kbcontent")
        }
        val itemBoxes = primaryContainers.flatMap { container ->
            val boxes = JwxtHtmlLite.findElementsByClass(container, "div", "item-box")
            if (boxes.isEmpty()) {
                listOf(container)
            } else {
                var remainder = container
                boxes.forEach { box -> remainder = remainder.replace(box, "") }
                boxes + listOf(remainder)
            }
        }
        val blocksToParse = itemBoxes.ifEmpty { listOf(cleanCellHtml) }

        val result = mutableListOf<JwxtTimetableCourseBlock>()
        blocksToParse.forEach { blockHtml ->
            val stripped = JwxtHtmlLite.stripCommentsAndScripts(blockHtml)
            val blockText = JwxtHtmlLite.htmlToText(stripped)
            if (blockText.isBlank() || blockText == "&nbsp;") return@forEach

            // 同一容器可能含多个以 <br>-----<br> 分隔的课程段
            val segments = SEPARATOR_REGEX.split(stripped)
            segments.forEach { segment ->
                val segText = JwxtHtmlLite.htmlToText(segment)
                if (segText.isBlank()) return@forEach
                val teacher = extractFontByTitle(segment, "教师", "老师")
                val weeksAndSections = extractFontByTitle(segment, "周次(节次)", "周次节次")
                val classroom = extractFontByTitle(segment, "教室")
                val lines = segText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val courseName = lines.firstOrNull { line ->
                    line != teacher && line != weeksAndSections && line != classroom
                } ?: lines.firstOrNull().orEmpty()
                if (courseName.isNotEmpty()) {
                    result += JwxtTimetableCourseBlock(
                        courseName = courseName,
                        teacher = teacher,
                        weeksAndSections = weeksAndSections,
                        classroom = classroom,
                        isExperiment = "实验" in segText,
                    )
                }
            }
        }
        return result.distinct()
    }

    private fun extractFontByTitle(html: String, vararg titles: String): String {
        for (title in titles) {
            val fonts = JwxtHtmlLite.findElementsWithAttr(html, "font", "title", title)
            if (fonts.isNotEmpty()) {
                return JwxtHtmlLite.inlineText(fonts.first())
            }
        }
        return ""
    }

    fun parseCalendar(html: String): JwxtCalendar {
        requireAuthenticatedHtml(html)
        val terms = JwxtHtmlLite.extractSelectOptions(html, "xnxq01id")
        val selectedTerm = terms.firstOrNull { it.selected }?.value ?: terms.firstOrNull()?.value.orEmpty()
        val table = JwxtHtmlLite.findTableById(html, "kbtable")
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val rows = table.rows
        if (rows.isEmpty()) throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val headerRow = rows.first()
        val headers = headerRow.cells.drop(1).map { normalizeInline(it.text) }.filter { it.isNotEmpty() }
        val weekdayHeaders = if (headers.size >= 7) headers.take(7) else listOf("日", "一", "二", "三", "四", "五", "六")
        val weekRows = rows.drop(1).mapNotNull { row ->
            if (row.cells.size < 2 || row.isHeaderRow) return@mapNotNull null
            if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
            val weekNum = normalizeInline(row.cells.first().text)
            if (weekNum.isEmpty()) return@mapNotNull null
            val days = (1..7).map { idx -> normalizeInline(row.cells.getOrNull(idx)?.text.orEmpty()) }
            val remark = normalizeInline(row.cells.getOrNull(8)?.text.orEmpty())
            val highlighted = row.cells.any { cell ->
                val raw = cell.rawHtml.lowercase(Locale.ROOT)
                val bg = cell.attributes["bgcolor"].orEmpty().lowercase(Locale.ROOT)
                val style = cell.attributes["style"].orEmpty().lowercase(Locale.ROOT)
                val cls = cell.attributes["class"].orEmpty().lowercase(Locale.ROOT)
                bg.isNotEmpty() || "current" in cls || "today" in cls ||
                    "background" in style || "bgcolor" in raw || "current" in raw || "today" in raw
            }
            JwxtCalendarWeekRow(
                weekNumber = weekNum,
                dayDates = days,
                remark = remark,
                isCurrentWeek = highlighted,
            )
        }
        return JwxtCalendar(
            terms = terms,
            selectedTerm = selectedTerm,
            weekdayHeaders = weekdayHeaders,
            rows = weekRows,
            isExplicitEmpty = weekRows.isEmpty(),
        )
    }

    // ── 6. 选课与教学进度 ──────────────────────────────────────────────────

    fun parseSelectionTermOptions(html: String): List<JwxtOption> {
        requireAuthenticatedHtml(html)
        return JwxtHtmlLite.extractSelectOptions(html, "xnxqid")
            .ifEmpty { JwxtHtmlLite.extractSelectOptions(html, "xnxq01id") }
    }

    fun parseCourseSelections(html: String): JwxtTableData<JwxtCourseSelectionItem> =
        parseCourseOrFirstTable(html) { headers, cells ->
            JwxtCourseSelectionItem(
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 1),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 2),
                className = cellAt(headers, cells, "上课班级", "教学班", fallbackIndex = 3),
                teacher = cellAt(headers, cells, "授课教师", "教师", fallbackIndex = 4),
                totalHours = cellAt(headers, cells, "总学时", fallbackIndex = 5),
                credits = cellAt(headers, cells, "学分", fallbackIndex = 6),
                courseAttribute = cellAt(headers, cells, "课程属性", fallbackIndex = 7),
                courseNature = cellAt(headers, cells, "课程性质", fallbackIndex = 8),
            )
        }

    fun parsePreSelections(html: String): JwxtTableData<JwxtPreSelectionItem> =
        parseCourseOrFirstTable(html) { headers, cells ->
            JwxtPreSelectionItem(
                courseGroup = cellAt(headers, cells, "课程组", fallbackIndex = 1),
                creditRequirement = cellAt(headers, cells, "学分要求", fallbackIndex = 2),
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 3),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 4),
                department = cellAt(headers, cells, "开课单位", fallbackIndex = 5),
                selectedCount = cellAt(headers, cells, "已选人数", fallbackIndex = 6),
                totalHours = cellAt(headers, cells, "总学时", fallbackIndex = 7),
                credits = cellAt(headers, cells, "学分", fallbackIndex = 8),
            )
        }

    fun parseTeachingProgress(html: String): JwxtTableData<JwxtTeachingProgressItem> =
        parseCourseOrFirstTable(html) { headers, cells ->
            JwxtTeachingProgressItem(
                courseCode = cellAt(headers, cells, "课程编号", fallbackIndex = 1),
                courseName = cellAt(headers, cells, "课程名称", fallbackIndex = 2),
                studentCount = cellAt(headers, cells, "上课人数", fallbackIndex = 3),
                totalHours = cellAt(headers, cells, "总学时", fallbackIndex = 4),
                department = cellAt(headers, cells, "开课单位", fallbackIndex = 5),
                teacher = cellAt(headers, cells, "授课教师", "教师", fallbackIndex = 6),
                className = cellAt(headers, cells, "上课班级", fallbackIndex = 7),
                groupName = cellAt(headers, cells, "分组名称", fallbackIndex = 8),
            )
        }

    // ── 7. 教室排课表 ──────────────────────────────────────────────────────

    fun parseClassroomMeta(html: String): JwxtClassroomMeta {
        requireAuthenticatedHtml(html)
        val terms = JwxtHtmlLite.extractSelectOptions(html, "xnxqh")
        val periodModes = JwxtHtmlLite.extractSelectOptions(html, "kbjcmsid")
        val campuses = JwxtHtmlLite.extractSelectOptions(html, "xqid")
            .filter { it.value.isNotBlank() }
        val buildings = JwxtHtmlLite.extractSelectOptions(html, "jzwid")
            .filter { it.value.isNotBlank() }
        if (terms.isEmpty() || campuses.isEmpty()) {
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        return JwxtClassroomMeta(
            terms = terms,
            periodModes = periodModes,
            campuses = campuses,
            buildings = buildings,
            maxSectionCount = 12,
            selectedTerm = terms.firstOrNull { it.selected }?.value ?: terms.first().value,
            selectedPeriodMode = periodModes.firstOrNull { it.selected }?.value
                ?: periodModes.firstOrNull()?.value.orEmpty(),
            selectedCampus = campuses.firstOrNull { it.selected }?.value ?: campuses.first().value,
            selectedBuilding = buildings.firstOrNull { it.selected }?.value
                ?: buildings.firstOrNull()?.value.orEmpty(),
        )
    }

    fun parseBuildingsAjaxJson(json: String): List<JwxtOption> {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull()
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val array = root as? JsonArray ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
            val dm = (obj["dm"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val dmmc = (obj["dmmc"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (dm.isEmpty() && dmmc.isEmpty()) null
            else JwxtOption(value = dm, label = dmmc.ifEmpty { dm })
        }
    }

    fun parseInitJcJson(json: String): Int {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull()
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val obj = root as? JsonObject ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val success = (obj["success"] as? JsonPrimitive)?.booleanOrNull ?: true
        if (!success) throw JwxtException(JwxtFailure.UPSTREAM_ERROR)
        val mtdjs = (obj["mtdjs"] as? JsonPrimitive)?.intOrNull
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        return mtdjs.coerceIn(1, 20)
    }

    fun parseClassroomGrid(html: String): JwxtClassroomGrid {
        requireAuthenticatedHtml(html)
        val table = JwxtHtmlLite.findTableById(html, "timetable")
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val grid = timetableExpand(table)
        if (grid.isEmpty()) throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val headerCells = grid.first()
        val weekdayHeaders = headerCells.drop(1).mapNotNull { cell ->
            cell?.text?.let(::normalizeInline)?.takeIf { it.isNotEmpty() }
        }.ifEmpty { listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日") }
        val rows = grid.drop(1).mapNotNull { rowCells ->
            val roomName = normalizeInline(rowCells.firstOrNull()?.text.orEmpty())
            if (roomName.isEmpty()) return@mapNotNull null
            if (JwxtHtmlLite.isExplicitEmptyMessage(roomName)) return@mapNotNull null
            val dayCells = (1..weekdayHeaders.size).map { col ->
                parseScheduleCellBlocks(rowCells.getOrNull(col)?.rawHtml.orEmpty())
            }
            JwxtClassroomRow(roomName = roomName, dayCells = dayCells)
        }
        return JwxtClassroomGrid(
            weekdayHeaders = weekdayHeaders,
            rows = rows,
            isExplicitEmpty = rows.isEmpty() || rows.all { r -> r.dayCells.all { it.isEmpty() } },
        )
    }

    // ── 8. 教务通知 ────────────────────────────────────────────────────────

    fun parseAnnouncements(html: String, pageIndex: Int): JwxtPagedTable<JwxtNoticeItem> {
        val tableData = parseDataListTable(html) { headers, cells ->
            JwxtNoticeItem(
                title = cellAt(headers, cells, "标题", "公告标题", fallbackIndex = 1),
                category = cellAt(headers, cells, "类别", "公告类别", fallbackIndex = 2),
                sender = cellAt(headers, cells, "发送人", "发布人", fallbackIndex = 3),
                sendTime = cellAt(headers, cells, "发送时间", "发布时间", fallbackIndex = 4),
                status = cellAt(headers, cells, "状态", fallbackIndex = 5),
            )
        }
        val hasMore = detectHasNextPage(html, pageIndex)
        return JwxtPagedTable(
            items = tableData.items,
            pageIndex = pageIndex,
            hasMore = hasMore,
            isExplicitEmpty = tableData.isExplicitEmpty,
        )
    }

    fun parseLeaves(html: String, pageIndex: Int): JwxtPagedTable<JwxtNoticeItem> {
        val tableData = parseDataListTable(html) { headers, cells ->
            JwxtNoticeItem(
                title = cellAt(headers, cells, "标题", "留言标题", fallbackIndex = 1),
                category = cellAt(headers, cells, "类别", "留言类别", fallbackIndex = 2),
                sender = cellAt(headers, cells, "发送人", fallbackIndex = 3),
                sendTime = cellAt(headers, cells, "发送时间", fallbackIndex = 4),
                status = "",
            )
        }
        return JwxtPagedTable(
            items = tableData.items,
            pageIndex = pageIndex,
            hasMore = detectHasNextPage(html, pageIndex),
            isExplicitEmpty = tableData.isExplicitEmpty,
        )
    }

    fun parseMessages(html: String, pageIndex: Int): JwxtPagedTable<JwxtMessageItem> {
        val tableData = parseDataListTable(html) { headers, cells ->
            JwxtMessageItem(
                businessName = cellAt(headers, cells, "业务名称", "名称", fallbackIndex = 1),
                content = cellAt(headers, cells, "消息内容", "内容", fallbackIndex = 2),
                pushTime = cellAt(headers, cells, "推送时间", "发送时间", fallbackIndex = 3),
            )
        }
        return JwxtPagedTable(
            items = tableData.items,
            pageIndex = pageIndex,
            hasMore = detectHasNextPage(html, pageIndex),
            isExplicitEmpty = tableData.isExplicitEmpty,
        )
    }

    // ── 内部工具 ───────────────────────────────────────────────────────────

    private fun detectHasNextPage(html: String, currentPage: Int): Boolean {
        val match = TOTAL_PAGES_REGEX.find(html) ?: return false
        val totalPages = (match.groupValues[1].ifEmpty { match.groupValues[2] }).toIntOrNull() ?: return false
        return currentPage < totalPages
    }

    private fun timetableExpand(table: JwxtHtmlTable): List<List<JwxtHtmlCell?>> = table.expandGrid()

    private inline fun <T> parseDataListTable(
        html: String,
        vararg headerHints: String,
        mapper: (headers: Map<String, Int>, cells: List<JwxtHtmlCell>) -> T,
    ): JwxtTableData<T> {
        requireAuthenticatedHtml(html)
        val table = JwxtHtmlLite.findTableById(html, "dataList")
            ?: JwxtHtmlLite.findAllTables(html).firstOrNull { candidate ->
                candidate.className?.contains("layui-table", ignoreCase = true) == true ||
                    candidate.rows.any { row ->
                        row.cells.any { cell ->
                            JwxtHtmlLite.isExplicitEmptyMessage(cell.text) ||
                                headerHints.any { hint -> hint in cell.text }
                        }
                    }
            }
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        return mapHtmlTable(table, mapper)
    }

    private inline fun <T> parseCourseOrFirstTable(
        html: String,
        mapper: (headers: Map<String, Int>, cells: List<JwxtHtmlCell>) -> T,
    ): JwxtTableData<T> {
        requireAuthenticatedHtml(html)
        val table = JwxtHtmlLite.findTableById(html, "dataList")
            ?: JwxtHtmlLite.findAllTables(html).firstOrNull { candidate ->
                candidate.rows.any { row ->
                    row.cells.any { "课程" in it.text || "未查询到数据" in it.text }
                }
            }
            ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        return mapHtmlTable(table, mapper)
    }

    private inline fun <T> mapHtmlTable(
        table: JwxtHtmlTable,
        mapper: (headers: Map<String, Int>, cells: List<JwxtHtmlCell>) -> T,
    ): JwxtTableData<T> {
        if (JwxtHtmlLite.isExplicitEmptyTable(table)) {
            return JwxtTableData(emptyList(), isExplicitEmpty = true)
        }
        val headerRow = table.rows.firstOrNull() ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val headers = extractHeaderIndices(headerRow)
        val items = table.rows.drop(1).mapNotNull { row ->
            if (row.cells.isEmpty() || row.isHeaderRow) return@mapNotNull null
            if (row.cells.any { JwxtHtmlLite.isExplicitEmptyMessage(it.text) }) return@mapNotNull null
            mapper(headers, row.cells)
        }
        return JwxtTableData(items = items, isExplicitEmpty = items.isEmpty())
    }

    private fun extractHeaderIndices(headerRow: JwxtHtmlRow): Map<String, Int> {
        val map = linkedMapOf<String, Int>()
        headerRow.cells.forEachIndexed { idx, cell ->
            val key = normalizeHeaderKey(cell.text)
            if (key.isNotEmpty()) map.putIfAbsent(key, idx)
        }
        return map
    }

    private fun normalizeHeaderKey(raw: String): String =
        raw.replace(Regex("[\\s：:]+"), "").trim()

    private fun normalizeInline(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim()

    private fun cellAt(
        headers: Map<String, Int>,
        cells: List<JwxtHtmlCell>,
        vararg names: String,
        fallbackIndex: Int,
    ): String {
        for (name in names) {
            val idx = headers[normalizeHeaderKey(name)]
            if (idx != null && idx in cells.indices) {
                return normalizeInline(cells[idx].text)
            }
        }
        if (fallbackIndex in cells.indices) {
            return normalizeInline(cells[fallbackIndex].text)
        }
        return ""
    }

    private fun rawCellAt(
        headers: Map<String, Int>,
        cells: List<JwxtHtmlCell>,
        vararg names: String,
        fallbackIndex: Int,
    ): String {
        for (name in names) {
            val idx = headers[normalizeHeaderKey(name)]
            if (idx != null && idx in cells.indices) {
                return cells[idx].rawHtml
            }
        }
        if (fallbackIndex in cells.indices) {
            return cells[fallbackIndex].rawHtml
        }
        return ""
    }

    private fun parseQueryMap(query: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        query.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                val value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
                result[key] = value
            }
        }
        return result
    }

    private fun extractCreditScore(plainText: String): String? =
        REQUIRED_CREDIT_SCORE_REGEX.find(plainText)?.groupValues?.get(1)
            ?: CREDIT_SCORE_REGEX.find(plainText)?.groupValues?.get(1)
            ?: AVG_COURSE_SCORE_REGEX.find(plainText)?.groupValues?.get(1)

    private val AVG_GPA_REGEX = Regex("平均学分绩点[：:\\s]*([0-9]+(?:\\.[0-9]+)?)")
    private val REQUIRED_CREDIT_SCORE_REGEX = Regex("必修平均学分绩[：:\\s]*([0-9]+(?:\\.[0-9]+)?)")
    private val CREDIT_SCORE_REGEX = Regex("(?<!平均)学分绩[：:\\s]*([0-9]+(?:\\.[0-9]+)?)")
    private val AVG_COURSE_SCORE_REGEX = Regex("平均成绩[：:\\s]*([0-9]+(?:\\.[0-9]+)?)")
    private val PSCJ_LINK_REGEX = Regex("pscj_list\\.do\\?([^\"'\\s)]+)", RegexOption.IGNORE_CASE)
    private val SEPARATOR_REGEX = Regex("-{4,}")
    private val TOTAL_PAGES_REGEX = Regex("(?:totalPages|pageCount)\\s*[=:]\\s*(\\d+)|共\\s*(\\d+)\\s*页")
}
