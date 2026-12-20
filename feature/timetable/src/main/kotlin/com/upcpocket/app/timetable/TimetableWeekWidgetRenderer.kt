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
import java.time.ZoneId
import java.time.ZonedDateTime

data class TimetableWeekWidgetActions(
    val openApp: PendingIntent,
    val prevWeek: PendingIntent? = null,
    val nextWeek: PendingIntent? = null,
    val jumpToday: PendingIntent? = null,
)

/**
 * 「本周课表」RemoteViews 渲染器（4×4 日历网格）。
 *
 * 只接收七日日期/课程名/地点/色槽/节次和显式 PendingIntent；不读账号、不联网、不写缓存。
 * 顶部展示月份与周次并支持本地周切换；7 列（周日–周六）× 5 大节时段网格，今日日期带实心圆徽标。
 * 缺日、冲突、学期外、读取失败、无账号、恢复与清理分别呈现，绝不把缺数据伪装成“全周无课”。
 */
object TimetableWeekWidgetRenderer {

    private val ZONE: ZoneId = TIMETABLE_ZONE

    private val SLOT_RANGES = listOf(
        1..2,
        3..4,
        5..6,
        7..8,
        9..14,
    )

    private val WEEKDAY_IDS = intArrayOf(
        R.id.widget_timetable_week_col_weekday_0,
        R.id.widget_timetable_week_col_weekday_1,
        R.id.widget_timetable_week_col_weekday_2,
        R.id.widget_timetable_week_col_weekday_3,
        R.id.widget_timetable_week_col_weekday_4,
        R.id.widget_timetable_week_col_weekday_5,
        R.id.widget_timetable_week_col_weekday_6,
    )

    private val DATE_IDS = intArrayOf(
        R.id.widget_timetable_week_col_date_0,
        R.id.widget_timetable_week_col_date_1,
        R.id.widget_timetable_week_col_date_2,
        R.id.widget_timetable_week_col_date_3,
        R.id.widget_timetable_week_col_date_4,
        R.id.widget_timetable_week_col_date_5,
        R.id.widget_timetable_week_col_date_6,
    )

    private val TILE_IDS = intArrayOf(
        R.id.widget_timetable_week_tile_0,
        R.id.widget_timetable_week_tile_1,
        R.id.widget_timetable_week_tile_2,
        R.id.widget_timetable_week_tile_3,
        R.id.widget_timetable_week_tile_4,
        R.id.widget_timetable_week_tile_5,
        R.id.widget_timetable_week_tile_6,
    )

    private val NAME_IDS = intArrayOf(
        R.id.widget_timetable_week_name_0,
        R.id.widget_timetable_week_name_1,
        R.id.widget_timetable_week_name_2,
        R.id.widget_timetable_week_name_3,
        R.id.widget_timetable_week_name_4,
        R.id.widget_timetable_week_name_5,
        R.id.widget_timetable_week_name_6,
    )

    private val LOC_IDS = intArrayOf(
        R.id.widget_timetable_week_loc_0,
        R.id.widget_timetable_week_loc_1,
        R.id.widget_timetable_week_loc_2,
        R.id.widget_timetable_week_loc_3,
        R.id.widget_timetable_week_loc_4,
        R.id.widget_timetable_week_loc_5,
        R.id.widget_timetable_week_loc_6,
    )

    private val WEEKDAY_LABELS = arrayOf("日", "一", "二", "三", "四", "五", "六")

    fun render(
        context: Context,
        snapshot: TimetableWeekWidgetSnapshot,
        layout: TimetableWeekWidgetLayout = TimetableWeekWidgetLayout(),
        openIntent: PendingIntent,
        appearance: WidgetAppearance = WidgetAppearance.SOLID,
        now: ZonedDateTime = ZonedDateTime.now(ZONE),
    ): RemoteViews = render(
        context = context,
        snapshot = snapshot,
        layout = layout,
        actions = TimetableWeekWidgetActions(openApp = openIntent),
        appearance = appearance,
        now = now,
    )

    fun render(
        context: Context,
        snapshot: TimetableWeekWidgetSnapshot,
        layout: TimetableWeekWidgetLayout = TimetableWeekWidgetLayout(),
        actions: TimetableWeekWidgetActions,
        appearance: WidgetAppearance = WidgetAppearance.SOLID,
        now: ZonedDateTime = ZonedDateTime.now(ZONE),
        agenda: TimetableWidgetAgenda? = null,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_timetable_week, R.id.widget_timetable_week_root)
        WidgetRenderSupport.applyAppearance(views, R.id.widget_timetable_week_root, appearance)
        views.setOnClickPendingIntent(R.id.widget_timetable_week_root, actions.openApp)
        val agendaIds = intArrayOf(R.id.widget_timetable_week_agenda_0, R.id.widget_timetable_week_agenda_1,
            R.id.widget_timetable_week_agenda_2, R.id.widget_timetable_week_agenda_3,
            R.id.widget_timetable_week_agenda_4, R.id.widget_timetable_week_agenda_5, R.id.widget_timetable_week_agenda_6)
        var hasAgenda = false
        agendaIds.forEachIndexed { index, id ->
            val date = snapshot.weekStart.plusDays(index.toLong())
            val fullLabel = agenda?.label(date)
            val count = agenda?.on(date)?.size ?: 0
            val label = if (layout.compact && count > 0) "日程 $count" else fullLabel
            if (label != null) hasAgenda = true
            views.setTextViewText(id, label.orEmpty())
            views.setColorStateList(id, "setTextColor", appearance.textColorResource(DesignSystemR.color.widget_primary))
        }
        views.setViewVisibility(R.id.widget_timetable_week_agenda_row, if (hasAgenda) View.VISIBLE else View.GONE)
        views.setOnClickPendingIntent(
            R.id.widget_timetable_week_title_box,
            if (snapshot.weekOffset != 0) (actions.jumpToday ?: actions.openApp) else actions.openApp,
        )
        views.setOnClickPendingIntent(
            R.id.widget_timetable_week_btn_prev,
            actions.prevWeek ?: actions.openApp,
        )
        views.setOnClickPendingIntent(
            R.id.widget_timetable_week_btn_next,
            actions.nextWeek ?: actions.openApp,
        )

        val primary = appearance.textColorResource(DesignSystemR.color.widget_primary)
        val secondary = appearance.textColorResource(DesignSystemR.color.widget_secondary)
        val tertiary = appearance.textColorResource(DesignSystemR.color.widget_tertiary)
        val error = appearance.textColorResource(DesignSystemR.color.widget_error)
        val todayBadgeText = R.color.widget_timetable_today_badge_text
        val dark = appearance != WidgetAppearance.FROSTED_GLASS &&
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        views.setViewVisibility(
            R.id.widget_timetable_week_header,
            if (layout.showHeader) View.VISIBLE else View.GONE,
        )
        views.setColorStateList(R.id.widget_timetable_week_btn_prev, "setImageTintList", primary)
        views.setColorStateList(R.id.widget_timetable_week_btn_next, "setImageTintList", primary)

        views.setTextViewText(R.id.widget_timetable_week_title, formatMonthTitle(snapshot.weekStart))
        views.setColorStateList(R.id.widget_timetable_week_title, "setTextColor", primary)
        views.setTextViewTextSize(
            R.id.widget_timetable_week_title,
            TypedValue.COMPLEX_UNIT_SP,
            (if (layout.compact) 14f else 16f) * layout.textScale,
        )
        views.setViewVisibility(
            R.id.widget_timetable_week_range,
            if (layout.showHeader && layout.showSubtitle) View.VISIBLE else View.GONE,
        )
        views.setTextViewText(R.id.widget_timetable_week_range, formatWeekSubtitle(snapshot))
        views.setColorStateList(R.id.widget_timetable_week_range, "setTextColor", secondary)
        views.setTextViewTextSize(
            R.id.widget_timetable_week_range,
            TypedValue.COMPLEX_UNIT_SP,
            11f * layout.textScale,
        )

        val today = now.withZoneSameInstant(ZONE).toLocalDate()
        for (col in 0 until 7) {
            val date = snapshot.weekStart.plusDays(col.toLong())
            val isToday = date == today
            views.setTextViewText(WEEKDAY_IDS[col], WEEKDAY_LABELS[col])
            views.setColorStateList(WEEKDAY_IDS[col], "setTextColor", secondary)
            views.setTextViewTextSize(
                WEEKDAY_IDS[col],
                TypedValue.COMPLEX_UNIT_SP,
                (if (layout.dense) 9.5f else 10.5f) * layout.textScale,
            )
            views.setTextViewText(DATE_IDS[col], date.dayOfMonth.toString())
            views.setTextViewTextSize(
                DATE_IDS[col],
                TypedValue.COMPLEX_UNIT_SP,
                (if (layout.dense) 11f else 12f) * layout.textScale,
            )
            if (isToday) {
                views.setInt(DATE_IDS[col], "setBackgroundResource", R.drawable.widget_timetable_today_circle)
                views.setColorStateList(DATE_IDS[col], "setTextColor", todayBadgeText)
            } else {
                views.setInt(DATE_IDS[col], "setBackgroundResource", 0)
                views.setColorStateList(DATE_IDS[col], "setTextColor", primary)
            }
        }

        views.setViewVisibility(R.id.widget_timetable_week_days, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_week_state, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_week_footer, View.GONE)

        if (snapshot.days.size != 7 ||
            snapshot.status == TimetableWeekWidgetStatus.NEEDS_SYNC ||
            snapshot.status == TimetableWeekWidgetStatus.CONFLICT ||
            snapshot.status == TimetableWeekWidgetStatus.READ_ERROR ||
            snapshot.status == TimetableWeekWidgetStatus.OUTSIDE_TERM ||
            snapshot.status == TimetableWeekWidgetStatus.NO_ACCOUNT ||
            snapshot.status == TimetableWeekWidgetStatus.ACCOUNT_LOADING ||
            snapshot.status == TimetableWeekWidgetStatus.CLEANUP ||
            snapshot.status == TimetableWeekWidgetStatus.READING
        ) {
            views.removeAllViews(R.id.widget_timetable_week_days)
            showState(context, views, snapshot, secondary, error)
            return views
        }

        views.removeAllViews(R.id.widget_timetable_week_days)
        val statusTileDrawable = widgetStatusTileDrawable(dark)
        SLOT_RANGES.forEachIndexed { slotIndex, slotRange ->
            val rowView = RemoteViews(context.packageName, R.layout.widget_timetable_week_slot_row)
            for (col in 0 until 7) {
                val day = snapshot.days[col]
                val tileId = TILE_IDS[col]
                val nameId = NAME_IDS[col]
                val locId = LOC_IDS[col]
                rowView.setInt(nameId, "setMaxLines", layout.maxNameLines)
                rowView.setTextViewTextSize(
                    nameId,
                    TypedValue.COMPLEX_UNIT_SP,
                    (if (layout.dense) 8.5f else 10f) * layout.textScale,
                )
                rowView.setTextViewTextSize(
                    locId,
                    TypedValue.COMPLEX_UNIT_SP,
                    (if (layout.dense) 7.5f else 8.5f) * layout.textScale,
                )

                when (day.state) {
                    TimetableWeekWidgetDayState.COURSES -> {
                        val matching = day.courses.filter { course ->
                            course.startPeriod <= slotRange.last && course.endPeriod >= slotRange.first
                        }
                        if (matching.isEmpty()) {
                            rowView.setViewVisibility(tileId, View.INVISIBLE)
                        } else {
                            val primaryCourse = matching.first()
                            val extraCount = matching.size - 1
                            val palette = widgetCourseTileColors(primaryCourse.colorSlot)
                            rowView.setViewVisibility(tileId, View.VISIBLE)
                            rowView.setCourseTileBackground(tileId, palette.fill)
                            rowView.setTextViewText(nameId, primaryCourse.name)
                            rowView.setColorStateList(nameId, "setTextColor", palette.text)
                            val subText = when {
                                extraCount > 0 && layout.showLocation && !primaryCourse.location.isNullOrBlank() ->
                                    "${primaryCourse.location} · +$extraCount"
                                extraCount > 0 -> "+$extraCount"
                                layout.showLocation && !primaryCourse.location.isNullOrBlank() ->
                                    primaryCourse.location
                                else -> null
                            }
                            if (subText != null) {
                                rowView.setTextViewText(locId, subText)
                                rowView.setColorStateList(locId, "setTextColor", palette.text)
                                rowView.setViewVisibility(locId, View.VISIBLE)
                            } else {
                                rowView.setViewVisibility(locId, View.GONE)
                            }
                        }
                    }
                    TimetableWeekWidgetDayState.EMPTY -> {
                        rowView.setViewVisibility(tileId, View.INVISIBLE)
                    }
                    TimetableWeekWidgetDayState.UNSYNCED,
                    TimetableWeekWidgetDayState.OUTSIDE_TERM,
                    TimetableWeekWidgetDayState.CONFLICT,
                    -> {
                        if (slotIndex == 0) {
                            val labelRes = when (day.state) {
                                TimetableWeekWidgetDayState.UNSYNCED -> R.string.widget_timetable_week_day_unsynced
                                TimetableWeekWidgetDayState.OUTSIDE_TERM -> R.string.widget_timetable_week_day_outside_term
                                TimetableWeekWidgetDayState.CONFLICT -> R.string.widget_timetable_week_day_conflict
                                TimetableWeekWidgetDayState.COURSES,
                                TimetableWeekWidgetDayState.EMPTY -> R.string.widget_timetable_week_day_unsynced
                            }
                            val textColor = if (day.state == TimetableWeekWidgetDayState.CONFLICT) error else secondary
                            rowView.setViewVisibility(tileId, View.VISIBLE)
                            rowView.setInt(tileId, "setBackgroundResource", statusTileDrawable)
                            rowView.setTextViewText(nameId, context.getString(labelRes))
                            rowView.setColorStateList(nameId, "setTextColor", textColor)
                            rowView.setViewVisibility(locId, View.GONE)
                        } else {
                            rowView.setViewVisibility(tileId, View.INVISIBLE)
                        }
                    }
                }
            }
            views.addView(R.id.widget_timetable_week_days, rowView)
        }
        views.setViewVisibility(R.id.widget_timetable_week_days, View.VISIBLE)

        val footer = footerText(context, snapshot, layout)
        if (footer != null) {
            views.setTextViewText(R.id.widget_timetable_week_footer, footer)
            views.setColorStateList(
                R.id.widget_timetable_week_footer,
                "setTextColor",
                if (footerIsError(snapshot)) error else tertiary,
            )
            views.setViewVisibility(R.id.widget_timetable_week_footer, View.VISIBLE)
        }
        return views
    }

    private fun showState(
        context: Context,
        views: RemoteViews,
        snapshot: TimetableWeekWidgetSnapshot,
        secondary: Int,
        error: Int,
    ) {
        val (titleRes, hintRes, isError) = when (snapshot.status) {
            TimetableWeekWidgetStatus.NO_ACCOUNT -> Triple(
                R.string.widget_timetable_week_state_no_account,
                R.string.widget_timetable_week_state_no_account_hint,
                true,
            )
            TimetableWeekWidgetStatus.ACCOUNT_LOADING -> Triple(
                R.string.widget_timetable_week_state_loading,
                R.string.widget_timetable_week_state_loading_hint,
                false,
            )
            TimetableWeekWidgetStatus.CLEANUP -> Triple(
                R.string.widget_timetable_week_state_cleanup,
                R.string.widget_timetable_week_state_cleanup_hint,
                true,
            )
            TimetableWeekWidgetStatus.READING -> Triple(
                R.string.widget_timetable_week_state_reading,
                R.string.widget_timetable_week_state_reading_hint,
                false,
            )
            TimetableWeekWidgetStatus.CONFLICT -> Triple(
                R.string.widget_timetable_week_state_conflict,
                R.string.widget_timetable_week_state_conflict_hint,
                true,
            )
            TimetableWeekWidgetStatus.READ_ERROR -> Triple(
                R.string.widget_timetable_week_state_read_error,
                R.string.widget_timetable_week_state_read_error_hint,
                true,
            )
            TimetableWeekWidgetStatus.OUTSIDE_TERM -> Triple(
                R.string.widget_timetable_week_state_outside_term,
                R.string.widget_timetable_week_state_outside_term_hint,
                false,
            )
            TimetableWeekWidgetStatus.OK,
            TimetableWeekWidgetStatus.EMPTY,
            TimetableWeekWidgetStatus.PARTIAL,
            TimetableWeekWidgetStatus.NEEDS_SYNC,
            -> Triple(
                R.string.widget_timetable_week_state_needs_sync,
                R.string.widget_timetable_week_state_needs_sync_hint,
                true,
            )
        }
        views.setTextViewText(R.id.widget_timetable_week_state_title, context.getString(titleRes))
        views.setColorStateList(R.id.widget_timetable_week_state_title, "setTextColor", if (isError) error else secondary)
        views.setTextViewText(R.id.widget_timetable_week_state_hint, context.getString(hintRes))
        views.setColorStateList(R.id.widget_timetable_week_state_hint, "setTextColor", secondary)
        views.setViewVisibility(R.id.widget_timetable_week_state, View.VISIBLE)
    }

    private fun footerText(
        context: Context,
        snapshot: TimetableWeekWidgetSnapshot,
        layout: TimetableWeekWidgetLayout,
    ): String? {
        if (!layout.showFooter) return null
        return when (snapshot.status) {
            TimetableWeekWidgetStatus.EMPTY ->
                context.getString(R.string.widget_timetable_week_empty_footer)
            TimetableWeekWidgetStatus.PARTIAL -> when {
                snapshot.days.any { it.state == TimetableWeekWidgetDayState.CONFLICT } ->
                    context.getString(R.string.widget_timetable_week_conflict_footer)
                snapshot.fetchedAtEpochMillis == null &&
                    snapshot.days.any { it.state == TimetableWeekWidgetDayState.COURSES } ->
                    context.getString(R.string.widget_timetable_week_custom_only_footer)
                snapshot.days.any { it.state == TimetableWeekWidgetDayState.UNSYNCED } ->
                    context.getString(R.string.widget_timetable_week_partial_footer)
                else -> null
            }
            else -> null
        }
    }

    private fun footerIsError(snapshot: TimetableWeekWidgetSnapshot): Boolean =
        snapshot.status == TimetableWeekWidgetStatus.PARTIAL &&
            snapshot.days.any { it.state == TimetableWeekWidgetDayState.CONFLICT }

    private fun formatMonthTitle(weekStart: LocalDate): String {
        val weekEnd = weekStart.plusDays(6)
        return if (weekStart.monthValue == weekEnd.monthValue) {
            "${weekStart.monthValue}月"
        } else {
            "${weekStart.monthValue}月 - ${weekEnd.monthValue}月"
        }
    }

    private fun formatWeekSubtitle(snapshot: TimetableWeekWidgetSnapshot): String {
        val weekPrefix = snapshot.weekNumber?.let { "第 $it 周" }
        val offsetTag = when (snapshot.weekOffset) {
            0 -> "本周"
            1 -> "下周"
            -1 -> "上周"
            else -> {
                val end = snapshot.weekStart.plusDays(6)
                "${snapshot.weekStart.monthValue}/${snapshot.weekStart.dayOfMonth}–${end.monthValue}/${end.dayOfMonth}"
            }
        }
        return if (weekPrefix != null) "$weekPrefix · $offsetTag" else offsetTag
    }
}
