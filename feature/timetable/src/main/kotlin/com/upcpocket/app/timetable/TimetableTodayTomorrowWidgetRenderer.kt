package com.upcpocket.app.timetable

import android.app.PendingIntent
import android.content.Context
import android.content.res.Configuration
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.upcpocket.app.designsystem.R as DesignSystemR
import com.upcpocket.app.designsystem.WidgetAppearance
import com.upcpocket.app.designsystem.WidgetRenderSupport
import com.upcpocket.app.feature.timetable.R
import java.time.LocalDate

/**
 * 「今明课表」RemoteViews 渲染器（4×2）。
 *
 * 只接收两天日期/课程名/地点/色槽/节次与显式导航 PendingIntent；不读账号、不联网、不写缓存。
 * 今日带实心圆日号徽标，每门课程以柔和圆角色块展示；两列各自保留独立状态与“+N”溢出数。
 */
object TimetableTodayTomorrowWidgetRenderer {

    private val DATE_IDS = intArrayOf(
        R.id.widget_timetable_tt_today_date,
        R.id.widget_timetable_tt_tomorrow_date,
    )

    private val MORE_IDS = intArrayOf(
        R.id.widget_timetable_tt_today_more,
        R.id.widget_timetable_tt_tomorrow_more,
    )

    private val STATUS_IDS = intArrayOf(
        R.id.widget_timetable_tt_today_status,
        R.id.widget_timetable_tt_tomorrow_status,
    )

    private val TILE_IDS = arrayOf(
        intArrayOf(
            R.id.widget_timetable_tt_today_tile_1,
            R.id.widget_timetable_tt_today_tile_2,
            R.id.widget_timetable_tt_today_tile_3,
            R.id.widget_timetable_tt_today_tile_4,
            R.id.widget_timetable_tt_today_tile_5,
            R.id.widget_timetable_tt_today_tile_6,
            R.id.widget_timetable_tt_today_tile_7,
            R.id.widget_timetable_tt_today_tile_8,
        ),
        intArrayOf(
            R.id.widget_timetable_tt_tomorrow_tile_1,
            R.id.widget_timetable_tt_tomorrow_tile_2,
            R.id.widget_timetable_tt_tomorrow_tile_3,
            R.id.widget_timetable_tt_tomorrow_tile_4,
            R.id.widget_timetable_tt_tomorrow_tile_5,
            R.id.widget_timetable_tt_tomorrow_tile_6,
            R.id.widget_timetable_tt_tomorrow_tile_7,
            R.id.widget_timetable_tt_tomorrow_tile_8,
        ),
    )

    private val COURSE_IDS = arrayOf(
        intArrayOf(
            R.id.widget_timetable_tt_today_course_1,
            R.id.widget_timetable_tt_today_course_2,
            R.id.widget_timetable_tt_today_course_3,
            R.id.widget_timetable_tt_today_course_4,
            R.id.widget_timetable_tt_today_course_5,
            R.id.widget_timetable_tt_today_course_6,
            R.id.widget_timetable_tt_today_course_7,
            R.id.widget_timetable_tt_today_course_8,
        ),
        intArrayOf(
            R.id.widget_timetable_tt_tomorrow_course_1,
            R.id.widget_timetable_tt_tomorrow_course_2,
            R.id.widget_timetable_tt_tomorrow_course_3,
            R.id.widget_timetable_tt_tomorrow_course_4,
            R.id.widget_timetable_tt_tomorrow_course_5,
            R.id.widget_timetable_tt_tomorrow_course_6,
            R.id.widget_timetable_tt_tomorrow_course_7,
            R.id.widget_timetable_tt_tomorrow_course_8,
        ),
    )

    private val LOC_IDS = arrayOf(
        intArrayOf(
            R.id.widget_timetable_tt_today_loc_1,
            R.id.widget_timetable_tt_today_loc_2,
            R.id.widget_timetable_tt_today_loc_3,
            R.id.widget_timetable_tt_today_loc_4,
            R.id.widget_timetable_tt_today_loc_5,
            R.id.widget_timetable_tt_today_loc_6,
            R.id.widget_timetable_tt_today_loc_7,
            R.id.widget_timetable_tt_today_loc_8,
        ),
        intArrayOf(
            R.id.widget_timetable_tt_tomorrow_loc_1,
            R.id.widget_timetable_tt_tomorrow_loc_2,
            R.id.widget_timetable_tt_tomorrow_loc_3,
            R.id.widget_timetable_tt_tomorrow_loc_4,
            R.id.widget_timetable_tt_tomorrow_loc_5,
            R.id.widget_timetable_tt_tomorrow_loc_6,
            R.id.widget_timetable_tt_tomorrow_loc_7,
            R.id.widget_timetable_tt_tomorrow_loc_8,
        ),
    )

    fun render(
        context: Context,
        snapshot: TimetableTodayTomorrowWidgetSnapshot,
        layout: TimetableTodayTomorrowWidgetLayout = TimetableTodayTomorrowWidgetLayout(),
        openIntent: PendingIntent,
        appearance: WidgetAppearance = WidgetAppearance.SOLID,
        agenda: TimetableWidgetAgenda? = null,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_timetable_today_tomorrow, R.id.widget_timetable_tt_root)
        WidgetRenderSupport.applyAppearance(views, R.id.widget_timetable_tt_root, appearance)
        views.setOnClickPendingIntent(R.id.widget_timetable_tt_root, openIntent)

        val primary = appearance.textColorResource(DesignSystemR.color.widget_primary)
        val secondary = appearance.textColorResource(DesignSystemR.color.widget_secondary)
        val tertiary = appearance.textColorResource(DesignSystemR.color.widget_tertiary)
        val accent = appearance.textColorResource(DesignSystemR.color.widget_accent)
        val error = appearance.textColorResource(DesignSystemR.color.widget_error)
        val dark = appearance != WidgetAppearance.FROSTED_GLASS &&
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        val hasDays = snapshot.days.size == 2
        val mainStatus = snapshot.status == TimetableTodayTomorrowWidgetStatus.OK ||
            snapshot.status == TimetableTodayTomorrowWidgetStatus.READ_ERROR
        if (!hasDays || !mainStatus) {
            views.setViewVisibility(R.id.widget_timetable_tt_content, View.GONE)
            showState(context, views, snapshot, secondary, error)
            val labels = listOfNotNull(agenda?.label(snapshot.today)?.let { "今天 $it" }, agenda?.label(snapshot.tomorrow)?.let { "明天 $it" })
            if (labels.isNotEmpty()) {
                views.setTextViewText(R.id.widget_timetable_tt_state_hint, labels.joinToString("\n"))
            }
            return views
        }

        views.setViewVisibility(R.id.widget_timetable_tt_state, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_tt_content, View.VISIBLE)

        snapshot.days.forEachIndexed { index, day ->
            val agendaId = if (index == 0) R.id.widget_timetable_tt_today_agenda else R.id.widget_timetable_tt_tomorrow_agenda
            val agendaLabel = agenda?.label(day.date)
            views.setTextViewText(agendaId, agendaLabel.orEmpty())
            views.setViewVisibility(agendaId, if (agendaLabel == null) View.GONE else View.VISIBLE)
            views.setColorStateList(agendaId, "setTextColor", primary)

            val dateId = DATE_IDS[index]
            val moreId = MORE_IDS[index]
            val statusId = STATUS_IDS[index]
            val tileIds = TILE_IDS[index]
            val courseIds = COURSE_IDS[index]
            val locIds = LOC_IDS[index]

            views.setTextViewText(
                dateId,
                formatDate(context, day.date, snapshot.today, compact = layout.compactDate),
            )
            views.setColorStateList(dateId, "setTextColor", if (index == 0) accent else secondary)
            views.setTextViewTextSize(
                dateId,
                TypedValue.COMPLEX_UNIT_SP,
                (if (layout.compactDate) 10.5f else 11.5f) * layout.textScale,
            )

            views.setViewVisibility(moreId, View.GONE)
            views.setTextViewText(moreId, "")
            views.setColorStateList(moreId, "setTextColor", secondary)
            views.setTextViewTextSize(moreId, TypedValue.COMPLEX_UNIT_SP, 9.5f * layout.textScale)

            views.setViewVisibility(statusId, View.GONE)
            views.setTextViewText(statusId, "")
            views.setTextViewTextSize(
                statusId,
                TypedValue.COMPLEX_UNIT_SP,
                (if (layout.dense) 10f else 10.5f) * layout.textScale,
            )

            tileIds.indices.forEach { slot ->
                views.setViewVisibility(tileIds[slot], View.GONE)
                views.setTextViewText(courseIds[slot], "")
                views.setTextViewText(locIds[slot], "")
                views.setViewVisibility(locIds[slot], View.GONE)
                views.setTextViewTextSize(
                    courseIds[slot],
                    TypedValue.COMPLEX_UNIT_SP,
                    (if (layout.dense) 10f else 10.5f) * layout.textScale,
                )
                views.setTextViewTextSize(
                    locIds[slot],
                    TypedValue.COMPLEX_UNIT_SP,
                    (if (layout.dense) 8.5f else 9f) * layout.textScale,
                )
            }

            when (day.state) {
                TimetableTodayTomorrowWidgetDayState.COURSES -> {
                    val lines = todayTomorrowCourseLines(
                        courses = day.courses,
                        maxCourses = (layout.maxCoursesPerDay - if (agendaLabel != null) 1 else 0).coerceAtLeast(1),
                        maxChars = layout.maxCourseChars,
                        compactPeriod = layout.compactPeriod,
                    )
                    lines.lines.forEachIndexed { lineIndex, line ->
                        val course = day.courses[lineIndex]
                        val palette = widgetCourseTileColors(course.colorSlot, dark)
                        val tileId = tileIds[lineIndex]
                        val courseId = courseIds[lineIndex]
                        val locId = locIds[lineIndex]
                        views.setViewVisibility(tileId, View.VISIBLE)
                        views.setInt(tileId, "setBackgroundResource", palette.backgroundDrawableRes)
                        views.setTextViewText(courseId, line)
                        views.setTextColor(courseId, palette.titleArgb)
                        val loc = course.location?.trim()?.takeIf { it.isNotEmpty() }
                        if (layout.showLocation && loc != null) {
                            views.setTextViewText(locId, loc)
                            views.setTextColor(locId, palette.subtitleArgb)
                            views.setViewVisibility(locId, View.VISIBLE)
                        } else {
                            views.setViewVisibility(locId, View.GONE)
                        }
                    }
                    if (lines.hiddenCount > 0) {
                        views.setTextViewText(moreId, "+${lines.hiddenCount}")
                        views.setViewVisibility(moreId, View.VISIBLE)
                    }
                }
                TimetableTodayTomorrowWidgetDayState.EMPTY -> {
                    views.setTextViewText(statusId, context.getString(R.string.widget_timetable_tt_day_empty))
                    views.setColorStateList(statusId, "setTextColor", secondary)
                    views.setViewVisibility(statusId, View.VISIBLE)
                }
                TimetableTodayTomorrowWidgetDayState.UNSYNCED -> {
                    views.setTextViewText(statusId, context.getString(R.string.widget_timetable_tt_day_unsynced))
                    views.setColorStateList(statusId, "setTextColor", secondary)
                    views.setViewVisibility(statusId, View.VISIBLE)
                }
                TimetableTodayTomorrowWidgetDayState.OUTSIDE_TERM -> {
                    views.setTextViewText(statusId, context.getString(R.string.widget_timetable_tt_day_outside_term))
                    views.setColorStateList(statusId, "setTextColor", tertiary)
                    views.setViewVisibility(statusId, View.VISIBLE)
                }
                TimetableTodayTomorrowWidgetDayState.CONFLICT -> {
                    views.setTextViewText(statusId, context.getString(R.string.widget_timetable_tt_day_conflict))
                    views.setColorStateList(statusId, "setTextColor", error)
                    views.setViewVisibility(statusId, View.VISIBLE)
                }
                TimetableTodayTomorrowWidgetDayState.READ_ERROR -> {
                    views.setTextViewText(statusId, context.getString(R.string.widget_timetable_tt_day_read_error))
                    views.setColorStateList(statusId, "setTextColor", error)
                    views.setViewVisibility(statusId, View.VISIBLE)
                }
            }
        }
        return views
    }

    private fun showState(
        context: Context,
        views: RemoteViews,
        snapshot: TimetableTodayTomorrowWidgetSnapshot,
        secondary: Int,
        error: Int,
    ) {
        val (titleRes, hintRes, isError) = when (snapshot.status) {
            TimetableTodayTomorrowWidgetStatus.NO_ACCOUNT -> Triple(
                R.string.widget_timetable_tt_state_no_account,
                R.string.widget_timetable_tt_state_no_account_hint,
                true,
            )
            TimetableTodayTomorrowWidgetStatus.ACCOUNT_LOADING -> Triple(
                R.string.widget_timetable_tt_state_loading,
                R.string.widget_timetable_tt_state_loading_hint,
                false,
            )
            TimetableTodayTomorrowWidgetStatus.CLEANUP -> Triple(
                R.string.widget_timetable_tt_state_cleanup,
                R.string.widget_timetable_tt_state_cleanup_hint,
                true,
            )
            TimetableTodayTomorrowWidgetStatus.READING -> Triple(
                R.string.widget_timetable_tt_state_reading,
                R.string.widget_timetable_tt_state_reading_hint,
                false,
            )
            TimetableTodayTomorrowWidgetStatus.UNAVAILABLE -> Triple(
                R.string.widget_timetable_tt_state_unavailable,
                R.string.widget_timetable_tt_state_unavailable_hint,
                true,
            )
            TimetableTodayTomorrowWidgetStatus.OK,
            TimetableTodayTomorrowWidgetStatus.READ_ERROR,
            -> Triple(
                R.string.widget_timetable_tt_state_read_error,
                R.string.widget_timetable_tt_state_read_error_hint,
                true,
            )
        }
        views.setTextViewText(R.id.widget_timetable_tt_state_title, context.getString(titleRes))
        views.setColorStateList(R.id.widget_timetable_tt_state_title, "setTextColor", if (isError) error else secondary)
        views.setTextViewText(R.id.widget_timetable_tt_state_hint, context.getString(hintRes))
        views.setColorStateList(R.id.widget_timetable_tt_state_hint, "setTextColor", secondary)
        views.setViewVisibility(R.id.widget_timetable_tt_state, View.VISIBLE)
    }

    private fun formatDate(
        context: Context,
        date: LocalDate,
        today: LocalDate,
        compact: Boolean,
    ): String {
        val tag = when (date) {
            today -> context.getString(R.string.widget_timetable_tt_today)
            today.plusDays(1) -> context.getString(R.string.widget_timetable_tt_tomorrow)
            else -> null
        }
        val dateText = if (compact) {
            "${date.monthValue}/${date.dayOfMonth}"
        } else {
            "${date.monthValue}月 ${date.dayOfMonth}日"
        }
        return if (tag == null) dateText else "$dateText $tag"
    }
}
