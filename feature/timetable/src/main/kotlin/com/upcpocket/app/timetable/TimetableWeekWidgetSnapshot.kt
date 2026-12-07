package com.upcpocket.app.timetable

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 「本周课表」桌面组件的只读模型。
 *
 * 一周固定为上海时区实际今天所在的周日至周六。每个日期单独判断缓存覆盖情况：
 * 只有七日都被成功缓存覆盖且没有课程时才允许表达“全周无课”；缺日、冲突、学期外
 * 和读取失败必须分别呈现，不能合并成空周。
 */
enum class TimetableWeekWidgetStatus {
    READING,
    OK,
    EMPTY,
    PARTIAL,
    NEEDS_SYNC,
    CONFLICT,
    READ_ERROR,
    NO_ACCOUNT,
    ACCOUNT_LOADING,
    CLEANUP,
    OUTSIDE_TERM,
}

enum class TimetableWeekWidgetDayState {
    COURSES,
    EMPTY,
    UNSYNCED,
    OUTSIDE_TERM,
    CONFLICT,
}

/** 组件只渲染课程名、地点、色槽和真实节次；重叠课程与非连续节次在装配层保持独立。 */
data class TimetableWeekWidgetCourse(
    val name: String,
    val startPeriod: Int,
    val endPeriod: Int,
    val location: String? = null,
    val colorSlot: Int = coursePaletteIndex(name),
) {
    init {
        require(name.isNotBlank()) { "课程名不能为空" }
        require(startPeriod in 1..14 && endPeriod in startPeriod..14) { "节次超出 1–14" }
    }

    val periodLabel: String
        get() = if (startPeriod == endPeriod) {
            "第${startPeriod}节"
        } else {
            "第${startPeriod}–${endPeriod}节"
        }

    val compactPeriodLabel: String
        get() = if (startPeriod == endPeriod) {
            "${startPeriod}节"
        } else {
            "${startPeriod}–${endPeriod}节"
        }
}

data class TimetableWeekWidgetDay(
    val date: LocalDate,
    val state: TimetableWeekWidgetDayState,
    val courses: List<TimetableWeekWidgetCourse> = emptyList(),
) {
    init {
        require(state == TimetableWeekWidgetDayState.COURSES || courses.isEmpty()) {
            "非课程日不能携带课程"
        }
        require(state != TimetableWeekWidgetDayState.COURSES || courses.isNotEmpty()) {
            "课程日必须有课程"
        }
    }
}

data class TimetableWeekWidgetSnapshot(
    val status: TimetableWeekWidgetStatus,
    val weekStart: LocalDate,
    val today: LocalDate,
    val days: List<TimetableWeekWidgetDay> = emptyList(),
    val fetchedAtEpochMillis: Long? = null,
    val weekNumber: Int? = null,
    val weekOffset: Int = 0,
) {
    init {
        require(weekStart.dayOfWeek == DayOfWeek.SUNDAY) { "周起点必须是周日" }
        require(weekStart == weekStartOf(today).plusWeeks(weekOffset.toLong())) {
            "周起点必须与今天和周偏移一致"
        }
        require(days.isEmpty() || days.size == 7) { "覆盖周必须恰好包含七天" }
        require(days.withIndex().all { (index, day) -> day.date == weekStart.plusDays(index.toLong()) }) {
            "周内日期必须从周日连续到周六"
        }
    }

    /**
     * 只有服务完成一次在提交锁内复核过的缓存读取才会被赋非零修订号；
     * 宿主据此区分“已读取的真实结果”和“撤下内容后的占位状态”。修订号
     * 不进入 RemoteViews，也不代表任何账号信息。
     */
    internal var revision: Long = 0L
        private set

    val isReadResult: Boolean get() = revision > 0L

    val weekEnd: LocalDate get() = weekStart.plusDays(6)

    internal fun assignRevision(value: Long) {
        revision = value
    }

    companion object {
        fun weekStartOf(date: LocalDate): LocalDate =
            date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    }
}

/**
 * 由宿主按真实 widget options + 系统字体缩放算出；七列五时段网格始终完整保留。
 */
data class TimetableWeekWidgetLayout(
    val showHeader: Boolean = true,
    val showSubtitle: Boolean = true,
    val showLocation: Boolean = true,
    val showFooter: Boolean = true,
    val compact: Boolean = false,
    val dense: Boolean = false,
    val maxNameLines: Int = 2,
    val textScale: Float = 1f,
) {
    companion object {
        fun forSize(widthDp: Int, heightDp: Int, fontScale: Float): TimetableWeekWidgetLayout {
            val width = widthDp.takeIf { it >= 100 } ?: 280
            val height = heightDp.takeIf { it >= 100 } ?: 280
            val compact = width < 230
            val dense = fontScale >= 1.3f || height < 210
            val maxTextScale = if (compact) 1.15f else 1.3f
            val requestedFontScale = fontScale.takeIf { it > 0f } ?: 1f
            return TimetableWeekWidgetLayout(
                showHeader = height >= if (requestedFontScale >= 1.3f) 190 else 165,
                showSubtitle = height >= if (requestedFontScale >= 1.3f) 230 else 200,
                showLocation = !compact && height >= if (requestedFontScale >= 1.3f) 260 else 220,
                showFooter = height >= if (requestedFontScale >= 1.3f) 240 else 210,
                compact = compact,
                dense = dense,
                maxNameLines = if (height >= 240 && requestedFontScale < 1.25f) 2 else 1,
                textScale = if (requestedFontScale > maxTextScale) {
                    maxTextScale / requestedFontScale
                } else {
                    1f
                },
            )
        }
    }
}

internal data class TimetableWeekWidgetCourseLines(
    val lines: List<String>,
    val hiddenCount: Int,
    val truncated: Boolean,
)

/**
 * 生成每日课程行。每行以真实节次开头，名称超出预算时只在末尾省略，
 * 不会被“+N”后缀挤掉节次；省略数由独立视图展示，不进入这里。非课程日返回空。
 */
internal fun weekCourseLines(
    courses: List<TimetableWeekWidgetCourse>,
    maxCourses: Int,
    maxChars: Int,
    compactPeriod: Boolean,
): TimetableWeekWidgetCourseLines {
    if (courses.isEmpty()) return TimetableWeekWidgetCourseLines(emptyList(), 0, false)
    val cap = maxCourses.coerceIn(1, MAX_COURSE_LINES)
    val visible = courses.take(cap)
    val hidden = courses.size - visible.size
    var truncated = false
    val lines = visible.map { course ->
        val period = if (compactPeriod) course.compactPeriodLabel else course.periodLabel
        val base = "$period ${course.name}"
        val fitted = fitLine(base, maxChars)
        truncated = truncated || fitted != base
        fitted
    }
    return TimetableWeekWidgetCourseLines(
        lines = lines,
        hiddenCount = hidden,
        truncated = truncated,
    )
}

private fun fitLine(text: String, maxChars: Int): String {
    val budget = maxChars.coerceAtLeast(1)
    if (text.length <= budget) return text
    if (budget == 1) return "…"
    return text.take(budget - 1).trimEnd() + "…"
}

internal const val MAX_COURSE_LINES: Int = 3
