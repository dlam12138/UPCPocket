package com.upcpocket.app.shiguang

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

internal enum class ShiguangActivityFilter { ALL, CAMPUS, SOCIAL_PRACTICE }

internal data class ShiguangPageFilterResult(
    val visible: List<ShiguangActivity>,
    val kindMatchedCount: Int,
    val hiddenEndedCount: Int,
)

private val ShanghaiZone = ZoneId.of("Asia/Shanghai")
private val StatusKeys = listOf("活动状态", "状态", "进行状态", "活动进度")
private val EndedStatusValues = setOf("已结束", "活动已结束", "已完结", "已取消", "已关闭")
private val EventTimeKeys = listOf("活动时间", "起止时间", "活动起止时间")
private val ExplicitEndKeys = listOf("结束时间", "活动结束时间")

private const val DATE_PATTERN = "(?:\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}|\\d{4}年\\d{1,2}月\\d{1,2}日)"
private const val SHORT_DATE_PATTERN = "(?:\\d{1,2}[-/.]\\d{1,2}|\\d{1,2}月\\d{1,2}日)"
private const val TIME_PATTERN = "(?:[01]?\\d|2[0-3])[:：][0-5]\\d(?:[:：][0-5]\\d)?"
private const val SEP_PATTERN = "(?:至|到|-{1,2}|[~～—–]{1,2})"

private val DateTokenRegex = Regex(DATE_PATTERN)
private val DateTimeRange = Regex(
    "^\\s*(?<startDate>${DATE_PATTERN})(?:\\s+|T)(?<startTime>${TIME_PATTERN})" +
        "\\s*${SEP_PATTERN}\\s*" +
        "(?:(?<endDate>${DATE_PATTERN}|${SHORT_DATE_PATTERN})(?:\\s+|T)?)?(?<endTime>${TIME_PATTERN})(?<tail>.*)$"
)
private val DateOnlyRange = Regex(
    "^\\s*(?<startDate>${DATE_PATTERN})(?:(?:\\s+|T)(?<startTime>${TIME_PATTERN}))?" +
        "\\s*${SEP_PATTERN}\\s*" +
        "(?<endDate>${DATE_PATTERN}|${SHORT_DATE_PATTERN})(?<tail>.*)$"
)
private val DateTimeTailAllowed = Regex("^(?:$|\\s+.*|[（(【,，;；].*)$")
private val DateOnlyTailAllowed = Regex("^(?:$|\\s*(?:[（(【,，;；].*|[^\\d\\s:：].*))$")
private val ExplicitEndTime = Regex("^\\s*(?<date>${DATE_PATTERN})(?:\\s+|T)(?<time>${TIME_PATTERN})\\s*$")
private val ExplicitEndDate = Regex("^\\s*(?<date>${DATE_PATTERN})\\s*$")
private val TimeSplitRegex = Regex("[:：]")
private val NumberRegex = Regex("\\d+")

/** Filters only this already loaded server page. Unknown or partial event times stay visible. */
internal fun ShiguangPage.filterActivities(
    filter: ShiguangActivityFilter,
    hideEnded: Boolean,
    now: Instant = Clock.systemUTC().instant(),
): ShiguangPageFilterResult {
    val kindMatched = items.filter { activity ->
        when (filter) {
            ShiguangActivityFilter.ALL -> true
            ShiguangActivityFilter.CAMPUS -> activity.kind == ShiguangKind.ACTIVITY
            ShiguangActivityFilter.SOCIAL_PRACTICE -> activity.kind == ShiguangKind.SOCIAL_PRACTICE
        }
    }
    if (!hideEnded) {
        return ShiguangPageFilterResult(
            visible = kindMatched,
            kindMatchedCount = kindMatched.size,
            hiddenEndedCount = 0,
        )
    }
    val visible = kindMatched.filterNot { it.hasExplicitlyEnded(now) }
    return ShiguangPageFilterResult(
        visible = visible,
        kindMatchedCount = kindMatched.size,
        hiddenEndedCount = kindMatched.size - visible.size,
    )
}

/** Filters only this already loaded server page. Unknown or partial event times stay visible. */
internal fun ShiguangPage.visibleActivities(
    filter: ShiguangActivityFilter,
    hideEnded: Boolean,
    now: Instant = Clock.systemUTC().instant(),
): List<ShiguangActivity> = filterActivities(filter, hideEnded, now).visible

internal fun ShiguangActivity.hasExplicitlyEnded(now: Instant = Clock.systemUTC().instant()): Boolean {
    if (StatusKeys.any { key -> fields[key]?.normalizeSpaces()?.trim() in EndedStatusValues }) {
        return true
    }
    val eventEnd = EventTimeKeys.firstNotNullOfOrNull { key -> fields[key]?.let(::eventRangeEnd) }
    val explicitEnd = ExplicitEndKeys.firstNotNullOfOrNull { key -> fields[key]?.let(::explicitEnd) }
    val end = eventEnd ?: explicitEnd ?: return false
    return end.isBefore(now)
}

private fun eventRangeEnd(raw: String): Instant? {
    val value = raw.normalizeSpaces()
    DateTimeRange.matchEntire(value)?.let { match ->
        val tail = match.groups["tail"]?.value.orEmpty()
        if (!DateTimeTailAllowed.matches(tail) || DateTokenRegex.containsMatchIn(tail)) return null
        val startDate = match.groups["startDate"]?.value?.let(::parseDate) ?: return null
        val startTime = match.groups["startTime"]?.value?.let(::parseTime) ?: return null
        val endDateText = match.groups["endDate"]?.value
        val endDate = if (endDateText == null) startDate else parseEndDate(endDateText, startDate.year) ?: return null
        val endTime = match.groups["endTime"]?.value?.let(::parseTime) ?: return null
        val start = startDate.atTime(startTime)
        val end = endDate.atTime(endTime)
        if (end.isBefore(start)) return null
        return end.atZone(ShanghaiZone).toInstant()
    }
    DateOnlyRange.matchEntire(value)?.let { match ->
        val tail = match.groups["tail"]?.value.orEmpty()
        if (!DateOnlyTailAllowed.matches(tail) || DateTokenRegex.containsMatchIn(tail)) return null
        val startDate = match.groups["startDate"]?.value?.let(::parseDate) ?: return null
        match.groups["startTime"]?.value?.let { if (parseTime(it) == null) return null }
        val endDateText = match.groups["endDate"]?.value ?: return null
        val endDate = parseEndDate(endDateText, startDate.year) ?: return null
        if (endDate.isBefore(startDate)) return null
        return endDate.atTime(LocalTime.MAX).atZone(ShanghaiZone).toInstant()
    }
    return null
}

private fun explicitEnd(raw: String): Instant? {
    val value = raw.normalizeSpaces()
    ExplicitEndTime.matchEntire(value)?.let { match ->
        val date = match.groups["date"]?.value?.let(::parseDate) ?: return null
        val time = match.groups["time"]?.value?.let(::parseTime) ?: return null
        return date.atTime(time).atZone(ShanghaiZone).toInstant()
    }
    ExplicitEndDate.matchEntire(value)?.let { match ->
        val date = match.groups["date"]?.value?.let(::parseDate) ?: return null
        return date.atTime(LocalTime.MAX).atZone(ShanghaiZone).toInstant()
    }
    return null
}

private fun parseDate(value: String): LocalDate? {
    val parts = NumberRegex.findAll(value).mapNotNull { it.value.toIntOrNull() }.toList()
    if (parts.size != 3 || parts[0] !in 1000..9999) return null
    // LocalDate.of rejects invalid dates instead of normalizing them (for example, Feb 30).
    return runCatching { LocalDate.of(parts[0], parts[1], parts[2]) }.getOrNull()
}

private fun parseEndDate(value: String, startYear: Int): LocalDate? {
    val parts = NumberRegex.findAll(value).mapNotNull { it.value.toIntOrNull() }.toList()
    return when (parts.size) {
        3 -> if (parts[0] in 1000..9999) runCatching { LocalDate.of(parts[0], parts[1], parts[2]) }.getOrNull() else null
        2 -> runCatching { LocalDate.of(startYear, parts[0], parts[1]) }.getOrNull()
        else -> null
    }
}

private fun parseTime(value: String): LocalTime? {
    val parts = value.split(TimeSplitRegex).mapNotNull(String::toIntOrNull)
    return when (parts.size) {
        2 -> runCatching { LocalTime.of(parts[0], parts[1]) }.getOrNull()
        3 -> runCatching { LocalTime.of(parts[0], parts[1], parts[2]) }.getOrNull()
        else -> null
    }
}

private fun String.normalizeSpaces(): String = replace('\u00A0', ' ').replace('\u3000', ' ')
