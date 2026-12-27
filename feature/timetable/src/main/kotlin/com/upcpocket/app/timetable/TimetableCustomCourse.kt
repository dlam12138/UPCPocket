package com.upcpocket.app.timetable

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

internal const val CUSTOM_MEETING_SOURCE_PREFIX = "custom:"

val TimetableMeeting.customCourseId: String?
    get() = sectionsSource
        .takeIf { it.startsWith(CUSTOM_MEETING_SOURCE_PREFIX) }
        ?.removePrefix(CUSTOM_MEETING_SOURCE_PREFIX)
        ?.takeIf { it.isNotBlank() }

val TimetableMeeting.isCustom: Boolean
    get() = customCourseId != null

@Serializable
data class CustomTimetableCourse(
    val id: String,
    val termYear: String,
    val term: String,
    val courseName: String,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: List<Int>,
    val teacher: String? = null,
    val location: String? = null,
    val note: String? = null,
    val ignoredConflictSignatures: Set<String> = emptySet(),
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
) {
    init {
        require(id.isNotBlank()) { "自建课程 ID 不能为空" }
        require(termYear.isNotBlank() && term.isNotBlank()) { "学期标识不能为空" }
        require(courseName.isNotBlank()) { "课程名不能为空" }
        require(weekday in 1..7) { "ISO weekday 必须在 1–7" }
        require(startPeriod in 1..14 && endPeriod in startPeriod..14) { "节次超出 1–14" }
        require(weeks.isNotEmpty() && weeks.all { it in 1..30 }) { "周次超出 1–30" }
        require(weeks == weeks.distinct().sorted()) { "周次必须去重并升序排列" }
    }
}

data class CustomTimetableCourseDraft(
    val termYear: String,
    val term: String,
    val courseName: String,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: List<Int>,
    val teacher: String? = null,
    val location: String? = null,
    val note: String? = null,
) {
    fun normalized(): CustomTimetableCourseDraft? {
        val cleanName = courseName.trim().take(60)
        val cleanYear = termYear.trim()
        val cleanTerm = term.trim()
        val cleanWeeks = weeks.filter { it in 1..30 }.distinct().sorted()
        if (cleanName.isEmpty() || cleanYear.isEmpty() || cleanTerm.isEmpty() || cleanWeeks.isEmpty()) {
            return null
        }
        if (weekday !in 1..7 || startPeriod !in 1..14 || endPeriod !in startPeriod..14) {
            return null
        }
        return copy(
            termYear = cleanYear,
            term = cleanTerm,
            courseName = cleanName,
            weeks = cleanWeeks,
            teacher = teacher?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
            location = location?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
            note = note?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
        )
    }
}

enum class TimetableConflictKind {
    DUPLICATE,
    TIME_OVERLAP,
}

data class TimetableCourseConflict(
    val customCourseId: String,
    val customCourseName: String,
    val officialCourseName: String,
    val date: LocalDate,
    val week: Int,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val officialStartPeriod: Int,
    val officialEndPeriod: Int,
    val kind: TimetableConflictKind,
    val signature: String,
)

/**
 * 与随包公开校历（`academic-calendar-2026-2027.json`）一致的内置教学学期兜底列表，
 * 供未绑定账号、未同步官方课表或纯模块单测场景使用；官方学期元信息到达后以官方为准。
 */
object UpcBuiltInTimetableTerms {
    val DEFAULT: List<TimetableTerm> = listOf(
        TimetableTerm(
            year = "2026-2027",
            term = "1",
            startDay = LocalDate.parse("2026-09-06"),
            totalWeeks = 19,
            label = "2026-2027 第一学期",
        ),
        TimetableTerm(
            year = "2026-2027",
            term = "2",
            startDay = LocalDate.parse("2027-02-21"),
            totalWeeks = 18,
            label = "2026-2027 第二学期",
        ),
        TimetableTerm(
            year = "2026-2027",
            term = "3",
            startDay = LocalDate.parse("2027-06-27"),
            totalWeeks = 3,
            label = "2026-2027 夏季小学期",
        ),
    )
}

internal fun mergeTimetableTerms(
    officialTerms: List<TimetableTerm>,
    builtInTerms: List<TimetableTerm>,
): List<TimetableTerm> {
    if (officialTerms.isEmpty()) return builtInTerms.distinctBy { it.year to it.term }
    if (builtInTerms.isEmpty()) return officialTerms.distinctBy { it.year to it.term }
    val officialKeys = officialTerms.mapTo(mutableSetOf()) { it.year to it.term }
    return officialTerms.distinctBy { it.year to it.term } +
        builtInTerms.filterNot { (it.year to it.term) in officialKeys }.distinctBy { it.year to it.term }
}

internal fun termWeekDates(term: TimetableTerm, week: Int): List<LocalDate> {
    val safeWeek = week.coerceIn(1, term.totalWeeks)
    val start = term.startDay.plusWeeks((safeWeek - 1).toLong())
    return (0L..6L).map(start::plusDays)
}

internal fun resolveTermWeekForDate(
    date: LocalDate,
    terms: List<TimetableTerm>,
): Pair<TimetableTerm, Int>? {
    for (term in terms) {
        val end = term.startDay.plusWeeks(term.totalWeeks.toLong()).minusDays(1)
        if (date in term.startDay..end) {
            val week = (ChronoUnit.DAYS.between(term.startDay, date) / 7L).toInt() + 1
            if (week in 1..term.totalWeeks) return term to week
        }
    }
    return null
}

/**
 * 返回 [today] 实际所处的教学学期；若处于寒暑假等非教学期，取下一个即将开始的学期，
 * 全部学期均已结束则回退最后一个学期。
 */
internal fun resolveRealCurrentTerm(
    today: LocalDate,
    terms: List<TimetableTerm>,
): TimetableTerm? {
    if (terms.isEmpty()) return null
    resolveTermWeekForDate(today, terms)?.first?.let { return it }
    val sorted = terms.sortedBy { it.startDay }
    return sorted.firstOrNull { !it.startDay.isBefore(today) } ?: sorted.lastOrNull()
}

internal fun formatCustomWeeksLabel(weeks: List<Int>): String {
    val sorted = weeks.filter { it in 1..30 }.distinct().sorted()
    if (sorted.isEmpty()) return ""
    if (sorted.size == 1) return sorted.single().toString()
    val allOdd = sorted.all { it % 2 == 1 }
    val allEven = sorted.all { it % 2 == 0 }
    if (sorted.size >= 2 && (allOdd || allEven)) {
        val stepTwo = sorted.zipWithNext().all { (a, b) -> b - a == 2 }
        if (stepTwo) {
            val tag = if (allOdd) "单" else "双"
            return "${sorted.first()}-${sorted.last()}($tag)"
        }
    }
    val ranges = mutableListOf<String>()
    var start = sorted.first()
    var prev = start
    for (index in 1 until sorted.size) {
        val value = sorted[index]
        if (value == prev + 1) {
            prev = value
        } else {
            ranges += if (start == prev) "$start" else "$start-$prev"
            start = value
            prev = value
        }
    }
    ranges += if (start == prev) "$start" else "$start-$prev"
    return ranges.joinToString(", ")
}

private fun CustomTimetableCourse.toMeeting(date: LocalDate): TimetableMeeting {
    val periods = (startPeriod..endPeriod).toList()
    return TimetableMeeting(
        courseName = courseName,
        weekday = weekday,
        startPeriod = startPeriod,
        endPeriod = endPeriod,
        periods = periods,
        sourcePeriods = periods,
        weeks = weeks,
        weekLabel = formatCustomWeeksLabel(weeks),
        teacher = teacher,
        location = location,
        courseId = null,
        weekType = null,
        order = null,
        totalLength = null,
        lessons = null,
        courseTime = null,
        sectionsSource = "$CUSTOM_MEETING_SOURCE_PREFIX$id",
        credit = null,
        courseType = "自定义日程",
        courseHour = null,
        examType = null,
        date = date,
    )
}

internal fun projectCustomCoursesForWeek(
    customCourses: List<CustomTimetableCourse>,
    term: TimetableTerm,
    week: Int,
    dates: List<LocalDate>,
): List<TimetableMeeting> {
    if (customCourses.isEmpty() || dates.isEmpty()) return emptyList()
    return customCourses.mapNotNull { course ->
        if (course.termYear != term.year || course.term != term.term || week !in course.weeks) {
            return@mapNotNull null
        }
        val date = dates.firstOrNull { it.dayOfWeek.value == course.weekday } ?: return@mapNotNull null
        course.toMeeting(date)
    }
}

internal fun projectCustomCoursesForDate(
    customCourses: List<CustomTimetableCourse>,
    date: LocalDate,
    term: TimetableTerm,
    week: Int,
): List<TimetableMeeting> {
    if (customCourses.isEmpty()) return emptyList()
    val weekday = date.dayOfWeek.value
    return customCourses.mapNotNull { course ->
        if (course.termYear == term.year &&
            course.term == term.term &&
            week in course.weeks &&
            course.weekday == weekday
        ) {
            course.toMeeting(date)
        } else {
            null
        }
    }
}

private val CONFLICT_STRIP_REGEX = Regex("""[\s()（）【】\[\]\-—_·:：,，.。/、]+""")

internal fun normalizeCourseNameForConflict(raw: String): String =
    raw.trim().lowercase().replace(CONFLICT_STRIP_REGEX, "")

internal fun detectCustomCourseConflicts(
    officialMeetings: List<TimetableMeeting>,
    customCourses: List<CustomTimetableCourse>,
    term: TimetableTerm,
    week: Int,
    dates: List<LocalDate>,
): List<TimetableCourseConflict> {
    if (officialMeetings.isEmpty() || customCourses.isEmpty() || dates.isEmpty()) return emptyList()
    val realOfficials = officialMeetings.filterNot { it.isCustom }
    if (realOfficials.isEmpty()) return emptyList()
    val byId = customCourses.associateBy { it.id }
    val customMeetings = projectCustomCoursesForWeek(customCourses, term, week, dates)
    val conflicts = mutableListOf<TimetableCourseConflict>()
    for (customMeeting in customMeetings) {
        val courseId = customMeeting.customCourseId ?: continue
        val course = byId[courseId] ?: continue
        val normCustom = normalizeCourseNameForConflict(customMeeting.courseName)
        for (official in realOfficials) {
            if (official.date != customMeeting.date) continue
            val overlaps = customMeeting.startPeriod <= official.endPeriod &&
                official.startPeriod <= customMeeting.endPeriod
            if (!overlaps) continue
            val normOfficial = normalizeCourseNameForConflict(official.courseName)
            val isDuplicate = normCustom.isNotEmpty() && normOfficial.isNotEmpty() && (
                normCustom == normOfficial ||
                    (normCustom.length >= 2 && normOfficial.length >= 2 &&
                        (normCustom.contains(normOfficial) || normOfficial.contains(normCustom)))
                )
            val kind = if (isDuplicate) TimetableConflictKind.DUPLICATE else TimetableConflictKind.TIME_OVERLAP
            val signature = "${kind.name}|$week|${customMeeting.weekday}|" +
                "${customMeeting.startPeriod}-${customMeeting.endPeriod}|$normOfficial"
            if (signature in course.ignoredConflictSignatures) continue
            conflicts += TimetableCourseConflict(
                customCourseId = course.id,
                customCourseName = course.courseName,
                officialCourseName = official.courseName,
                date = customMeeting.date,
                week = week,
                weekday = customMeeting.weekday,
                startPeriod = customMeeting.startPeriod,
                endPeriod = customMeeting.endPeriod,
                officialStartPeriod = official.startPeriod,
                officialEndPeriod = official.endPeriod,
                kind = kind,
                signature = signature,
            )
        }
    }
    return conflicts
        .distinctBy { it.customCourseId to it.signature }
        .sortedWith(
            compareBy<TimetableCourseConflict>(
                { if (it.kind == TimetableConflictKind.DUPLICATE) 0 else 1 },
                { it.date },
                { it.startPeriod },
                { it.customCourseName },
            ),
        )
}
