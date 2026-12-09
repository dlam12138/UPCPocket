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

/**
 * 课表组件 RemoteViews 渲染器。只接收最小今日快照和显式导航 PendingIntent，不读账号、
 * 不发网络；所有“无账号/未同步/清理中/非教学周/无课”状态都显式呈现。
 *
 * 当前时刻由调用方注入（默认上海时区此刻），便于确定性测试；只有状态为今天且时刻落在
 * 合法 [startMinute, endMinute) 内的当前课才显示“剩 N 分钟”。次课和页脚按
 * [TimetableWidgetLayout] 既有规则让位；过矮卡片（[TimetableWidgetLayout.tight]）再让
 * 地点行，失败提示仍保留。
 *
 * 空间顺序固定为：页头 → 日期/状态 → 主课（课程名最多两行、时间、剩余分钟、地点）→
 * 次课 → 更新时间。主课不在 weighted 容器里，空间再紧也不会先把课程名压没；短矮网格由
 * [TimetableWidgetLayout.dense] 先删日期/页脚，而不是删主课。
 */
object TimetableWidgetRenderer {

    private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    fun render(
        context: Context,
        snapshot: TimetableWidgetSnapshot,
        layout: TimetableWidgetLayout = TimetableWidgetLayout(),
        refreshing: Boolean,
        failed: Boolean,
        openIntent: PendingIntent,
        appearance: WidgetAppearance = WidgetAppearance.SOLID,
        now: ZonedDateTime = ZonedDateTime.now(ZONE),
        agenda: TimetableWidgetAgenda? = null,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_timetable_today, R.id.widget_timetable_root)
        WidgetRenderSupport.applyAppearance(views, R.id.widget_timetable_root, appearance)
        views.setOnClickPendingIntent(R.id.widget_timetable_root, openIntent)
        val agendaLabel = agenda?.label(now.withZoneSameInstant(ZONE).toLocalDate())
        views.setTextViewText(R.id.widget_timetable_agenda, agendaLabel.orEmpty())
        views.setViewVisibility(R.id.widget_timetable_agenda, if (agendaLabel == null) View.GONE else View.VISIBLE)
        views.setColorStateList(R.id.widget_timetable_agenda, "setTextColor", appearance.textColorResource(DesignSystemR.color.widget_primary))

        val primary = appearance.textColorResource(DesignSystemR.color.widget_primary)
        val secondary = appearance.textColorResource(DesignSystemR.color.widget_secondary)
        val tertiary = appearance.textColorResource(DesignSystemR.color.widget_tertiary)
        val accent = appearance.textColorResource(DesignSystemR.color.widget_accent)
        val error = appearance.textColorResource(DesignSystemR.color.widget_error)
        val dark = appearance != WidgetAppearance.FROSTED_GLASS &&
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        views.setTextViewTextSize(
            R.id.widget_timetable_course,
            TypedValue.COMPLEX_UNIT_SP,
            if (layout.dense || layout.compact) 16f else 17f,
        )
        val metaSize = if (layout.dense || layout.compact) 12f else 12.5f
        views.setTextViewTextSize(
            R.id.widget_timetable_time,
            TypedValue.COMPLEX_UNIT_SP,
            metaSize,
        )
        views.setTextViewTextSize(
            R.id.widget_timetable_remaining,
            TypedValue.COMPLEX_UNIT_SP,
            metaSize,
        )
        views.setTextViewTextSize(
            R.id.widget_timetable_location,
            TypedValue.COMPLEX_UNIT_SP,
            metaSize,
        )
        val padding = dp(
            context,
            when {
                layout.dense -> 10
                layout.compact -> 9
                else -> 14
            },
        )
        views.setViewPadding(
            R.id.widget_timetable_content,
            padding,
            padding,
            padding,
            padding,
        )

        // 每次渲染先回到“只有页头 + 主课”的最小集合；状态分支再显式打开需要的行。
        views.setViewVisibility(R.id.widget_timetable_meta_row, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_date, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_status, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_secondary, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_side_panel, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_upcoming_1, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_upcoming_2, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_upcoming_3, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_upcoming_more, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_footer, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_bar, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_time, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_remaining, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_location, View.GONE)
        views.setViewVisibility(R.id.widget_timetable_main, View.VISIBLE)
        views.setInt(R.id.widget_timetable_main, "setBackgroundResource", 0)
        views.setViewPadding(R.id.widget_timetable_main, 0, 0, 0, 0)
        views.setColorStateList(R.id.widget_timetable_course, "setTextColor", primary)
        views.setColorStateList(R.id.widget_timetable_date, "setTextColor", secondary)
        views.setColorStateList(R.id.widget_timetable_time, "setTextColor", secondary)
        views.setColorStateList(R.id.widget_timetable_remaining, "setTextColor", accent)
        views.setColorStateList(R.id.widget_timetable_location, "setTextColor", secondary)
        views.setColorStateList(R.id.widget_timetable_footer, "setTextColor", tertiary)

        val localNow = now.withZoneSameInstant(ZONE)
        val today = localNow.toLocalDate()
        val dateLabel = formatDate(today)

        when (snapshot.status) {
            TimetableWidgetStatus.NO_ACCOUNT -> {
                showMeta(
                    context, views, layout, dateLabel,
                    R.string.widget_timetable_status_no_account, error,
                )
                showState(
                    views = views,
                    headline = context.getString(R.string.widget_timetable_no_account),
                    hint = context.getString(R.string.widget_timetable_no_account_hint),
                    hintColor = secondary,
                    footer = null,
                    footerColor = tertiary,
                    primary = primary,
                    layout = layout,
                )
                return views
            }

            TimetableWidgetStatus.ACCOUNT_LOADING -> {
                showMeta(
                    context, views, layout, dateLabel,
                    R.string.widget_timetable_status_loading, secondary,
                )
                showState(
                    views = views,
                    headline = context.getString(R.string.widget_timetable_loading),
                    hint = context.getString(R.string.widget_timetable_loading_hint),
                    hintColor = secondary,
                    footer = null,
                    footerColor = tertiary,
                    primary = primary,
                    layout = layout,
                )
                return views
            }

            TimetableWidgetStatus.CLEANUP -> {
                showMeta(
                    context, views, layout, dateLabel,
                    R.string.widget_timetable_status_cleanup, error,
                )
                showState(
                    views = views,
                    headline = context.getString(R.string.widget_timetable_cleanup),
                    hint = context.getString(R.string.widget_timetable_cleanup_hint),
                    hintColor = secondary,
                    footer = null,
                    footerColor = tertiary,
                    primary = primary,
                    layout = layout,
                )
                return views
            }

            TimetableWidgetStatus.NEEDS_SYNC -> {
                showMeta(
                    context, views, layout, dateLabel,
                    R.string.widget_timetable_status_error, error,
                )
                showState(
                    views = views,
                    headline = context.getString(R.string.widget_timetable_needs_sync),
                    hint = context.getString(R.string.widget_timetable_needs_sync_hint),
                    hintColor = secondary,
                    footer = null,
                    footerColor = tertiary,
                    primary = primary,
                    layout = layout,
                )
                return views
            }

            TimetableWidgetStatus.OUTSIDE_TERM -> {
                showMeta(
                    context, views, layout, dateLabel,
                    R.string.widget_timetable_status_outside_term, secondary,
                )
                showState(
                    views = views,
                    headline = context.getString(R.string.widget_timetable_outside_term),
                    hint = context.getString(R.string.widget_timetable_outside_term_hint),
                    hintColor = secondary,
                    footer = null,
                    footerColor = tertiary,
                    primary = primary,
                    layout = layout,
                )
                return views
            }

            TimetableWidgetStatus.OK -> Unit
        }

        if (snapshot.date != today) {
            showMeta(
                context, views, layout, dateLabel,
                R.string.widget_timetable_status_stale, error,
            )
            showState(
                views = views,
                headline = context.getString(R.string.widget_timetable_stale),
                hint = context.getString(R.string.widget_timetable_stale_hint),
                hintColor = secondary,
                footer = null,
                footerColor = tertiary,
                primary = primary,
                layout = layout,
            )
            return views
        }

        if (snapshot.courses.isEmpty()) {
            val firstAgenda = agenda?.takeIf { it.status == TimetableAgendaStatus.READY }?.on(today)?.firstOrNull()
            showMeta(
                context, views, layout, dateLabel,
                R.string.widget_timetable_status_empty, secondary,
            )
            showState(
                views = views,
                headline = firstAgenda?.title ?: context.getString(R.string.widget_timetable_empty),
                hint = firstAgenda?.let {
                    val kind = when (it.kind) {
                        TimetableAgendaKind.SCHEDULE -> "日程"
                        TimetableAgendaKind.DEADLINE -> "截止"
                        TimetableAgendaKind.REMINDER -> "提醒"
                    }
                    "$kind ${it.time}"
                } ?: context.getString(R.string.widget_timetable_empty_hint),
                hintColor = secondary,
                footer = footerText(context, snapshot, layout, refreshing, failed),
                footerColor = footerColor(context, refreshing, failed, appearance),
                primary = primary,
                layout = layout,
            )
            return views
        }

        val nowMinute = localNow.hour * 60 + localNow.minute
        val currentEntry = snapshot.courses.firstNotNullOfOrNull { course ->
            course.minuteRange?.takeIf { it.contains(nowMinute) }?.let { course to it }
        }
        val current = currentEntry?.first
        val currentRange = currentEntry?.second
        val next = snapshot.courses.firstOrNull { course ->
            course.minuteRange?.let { it.startMinute > nowMinute } == true
        }
        val unknownTime = snapshot.courses.firstOrNull { it.timeLabel == null }
        val main = current ?: next ?: unknownTime ?: snapshot.courses.last()
        val statusText = when {
            current != null -> R.string.widget_timetable_status_current
            next != null -> R.string.widget_timetable_status_next
            main.timeLabel == null -> R.string.widget_timetable_status_unknown
            else -> R.string.widget_timetable_status_ended
        }
        val statusColor = if (current != null || next != null) accent else secondary

        views.setTextViewText(R.id.widget_timetable_course, main.name)
        views.setTextViewText(
            R.id.widget_timetable_time,
            main.timeLabel ?: main.periodLabel,
        )
        views.setViewVisibility(R.id.widget_timetable_time, View.VISIBLE)
        val footer = if (layout.showFooter) {
            footerText(context, snapshot, layout, refreshing, failed)
        } else {
            null
        }
        val countdownVisible = currentRange != null && !(failed && footer == null)
        if (countdownVisible) {
            views.setTextViewText(
                R.id.widget_timetable_remaining,
                context.getString(
                    R.string.widget_timetable_remaining,
                    currentRange.endMinute - nowMinute,
                ),
            )
            views.setViewVisibility(R.id.widget_timetable_remaining, View.VISIBLE)
        }
        val location = main.location?.trim().orEmpty()
        if (layout.showLocation && location.isNotEmpty() && !(countdownVisible && layout.tight)) {
            views.setTextViewText(R.id.widget_timetable_location, location)
            views.setViewVisibility(R.id.widget_timetable_location, View.VISIBLE)
        }

        val slot = main.colorSlot ?: coursePaletteIndex(main.name)
        val mainTile = widgetCourseTileColors(slot, dark)
        val tilePadH = dp(context, if (layout.dense) 5 else if (layout.tight) 6 else 8)
        val tilePadV = dp(context, if (layout.dense) 2 else if (layout.tight) 4 else 7)
        views.setInt(
            R.id.widget_timetable_main,
            "setBackgroundResource",
            mainTile.backgroundDrawableRes,
        )
        views.setViewPadding(R.id.widget_timetable_main, tilePadH, tilePadV, tilePadH, tilePadV)
        views.setTextColor(R.id.widget_timetable_course, mainTile.titleArgb)
        views.setTextColor(R.id.widget_timetable_time, mainTile.subtitleArgb)
        views.setTextColor(R.id.widget_timetable_remaining, mainTile.titleArgb)
        views.setTextColor(R.id.widget_timetable_location, mainTile.subtitleArgb)
        views.setViewVisibility(R.id.widget_timetable_bar, View.GONE)

        showMeta(context, views, layout, dateLabel, statusText, statusColor)
        if (footer != null) {
            views.setTextViewText(R.id.widget_timetable_footer, footer)
            views.setColorStateList(
                R.id.widget_timetable_footer,
                "setTextColor",
                footerColor(context, refreshing, failed, appearance),
            )
            views.setViewVisibility(R.id.widget_timetable_footer, View.VISIBLE)
        } else if (failed) {
            // 短矮网格没有页脚：把失败放在地点行，主课名与时间仍完整保留。
            views.setTextViewText(
                R.id.widget_timetable_location,
                context.getString(R.string.widget_timetable_failed_compact),
            )
            views.setColorStateList(R.id.widget_timetable_location, "setTextColor", error)
            views.setViewVisibility(R.id.widget_timetable_location, View.VISIBLE)
        }

        val mainIndex = snapshot.courses.indexOf(main).coerceAtLeast(0)
        val hasActiveOrUpcoming = current != null || next != null || unknownTime != null
        val upcomingList = if (hasActiveOrUpcoming) {
            snapshot.courses.drop(mainIndex + 1)
        } else {
            snapshot.courses.dropLast(1)
        }

        if (layout.showSidePanel && upcomingList.isNotEmpty()) {
            views.setViewVisibility(R.id.widget_timetable_side_panel, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_timetable_side_header,
                context.getString(
                    if (hasActiveOrUpcoming) {
                        R.string.widget_timetable_upcoming_header
                    } else {
                        R.string.widget_timetable_earlier_header
                    },
                ),
            )
            views.setColorStateList(R.id.widget_timetable_side_header, "setTextColor", secondary)
            val maxItems = layout.maxSideCourses.coerceIn(1, 3)
            val overflow = (upcomingList.size - maxItems).coerceAtLeast(0)
            val visibleCount = if (overflow > 0) (maxItems - 1).coerceAtLeast(1) else upcomingList.size.coerceAtMost(maxItems)
            val slots = listOf(
                Triple(R.id.widget_timetable_upcoming_1, R.id.widget_timetable_upcoming_name_1, R.id.widget_timetable_upcoming_meta_1),
                Triple(R.id.widget_timetable_upcoming_2, R.id.widget_timetable_upcoming_name_2, R.id.widget_timetable_upcoming_meta_2),
                Triple(R.id.widget_timetable_upcoming_3, R.id.widget_timetable_upcoming_name_3, R.id.widget_timetable_upcoming_meta_3),
            )
            upcomingList.take(visibleCount).forEachIndexed { index, course ->
                val (containerId, nameId, metaId) = slots[index]
                val courseSlot = course.colorSlot ?: coursePaletteIndex(course.name)
                val tile = widgetCourseTileColors(courseSlot, dark)
                views.setViewVisibility(containerId, View.VISIBLE)
                views.setInt(containerId, "setBackgroundResource", tile.backgroundDrawableRes)
                views.setTextViewText(nameId, course.name)
                views.setTextColor(nameId, tile.titleArgb)
                val timePart = course.startMinute?.let(::clock) ?: course.periodLabel
                val locPart = course.location?.trim().orEmpty()
                val meta = if (locPart.isNotEmpty()) "$timePart · $locPart" else (course.timeLabel ?: course.periodLabel)
                views.setTextViewText(metaId, meta)
                views.setTextColor(metaId, tile.subtitleArgb)
            }
            val remainingCount = upcomingList.size - visibleCount
            if (remainingCount > 0) {
                views.setViewVisibility(R.id.widget_timetable_upcoming_more, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_timetable_upcoming_more,
                    context.getString(R.string.widget_timetable_upcoming_more, remainingCount),
                )
                views.setColorStateList(R.id.widget_timetable_upcoming_more, "setTextColor", tertiary)
            }
        } else {
            val secondaryCourse = if (hasActiveOrUpcoming) upcomingList.firstOrNull() else null
            if (layout.showSecondary && secondaryCourse != null) {
                views.setViewVisibility(R.id.widget_timetable_secondary, View.VISIBLE)
                // 2×2 只有一行：用开始时间 + 课程名，给名称多留几个字；宽卡按完整起止显示。
                val secondaryTime = if (layout.compact) {
                    secondaryCourse.startMinute?.let(::clock) ?: secondaryCourse.periodLabel
                } else {
                    secondaryCourse.timeLabel ?: secondaryCourse.periodLabel
                }
                views.setTextViewText(
                    R.id.widget_timetable_secondary_text,
                    listOf(secondaryTime, secondaryCourse.name).joinToString(" · "),
                )
                val secondarySlot = secondaryCourse.colorSlot
                    ?: coursePaletteIndex(secondaryCourse.name)
                val secondaryTile = widgetCourseTileColors(secondarySlot, dark)
                views.setInt(
                    R.id.widget_timetable_secondary,
                    "setBackgroundResource",
                    secondaryTile.backgroundDrawableRes,
                )
                views.setTextColor(R.id.widget_timetable_secondary_text, secondaryTile.titleArgb)
            }
        }
        return views
    }

    private fun showState(
        views: RemoteViews,
        headline: String,
        hint: String,
        hintColor: Int,
        footer: String?,
        footerColor: Int,
        primary: Int,
        layout: TimetableWidgetLayout,
    ) {
        views.setTextViewText(R.id.widget_timetable_course, headline)
        views.setColorStateList(R.id.widget_timetable_course, "setTextColor", primary)
        if (hint.isNotBlank()) {
            views.setTextViewText(R.id.widget_timetable_time, hint)
            views.setColorStateList(R.id.widget_timetable_time, "setTextColor", hintColor)
            views.setViewVisibility(R.id.widget_timetable_time, View.VISIBLE)
        }
        if (footer != null && layout.showFooter) {
            views.setTextViewText(R.id.widget_timetable_footer, footer)
            views.setColorStateList(R.id.widget_timetable_footer, "setTextColor", footerColor)
            views.setViewVisibility(R.id.widget_timetable_footer, View.VISIBLE)
        }
    }

    private fun showMeta(
        context: Context,
        views: RemoteViews,
        layout: TimetableWidgetLayout,
        dateLabel: String,
        statusRes: Int,
        statusColor: Int,
    ) {
        if (!layout.showDate) return
        views.setViewVisibility(R.id.widget_timetable_meta_row, View.VISIBLE)
        views.setTextViewText(R.id.widget_timetable_date, dateLabel)
        views.setViewVisibility(R.id.widget_timetable_date, View.VISIBLE)
        views.setTextViewText(R.id.widget_timetable_status, context.getString(statusRes))
        views.setColorStateList(R.id.widget_timetable_status, "setTextColor", statusColor)
        views.setViewVisibility(R.id.widget_timetable_status, View.VISIBLE)
    }

    private fun footerText(
        context: Context,
        snapshot: TimetableWidgetSnapshot,
        layout: TimetableWidgetLayout,
        refreshing: Boolean,
        failed: Boolean,
    ): String? {
        if (!layout.showFooter) return null
        val fetchedAt = snapshot.fetchedAtEpochMillis
        return when {
            refreshing -> context.getString(DesignSystemR.string.widget_refreshing)
            failed && fetchedAt == null ->
                context.getString(DesignSystemR.string.widget_refresh_failed)
            fetchedAt == null -> null
            else -> WidgetRenderSupport.metaText(
                context = context,
                fetchedAt = fetchedAt,
                refreshing = false,
                failed = failed,
                zone = ZONE,
            )
        }
    }

    private fun footerColor(
        context: Context,
        refreshing: Boolean,
        failed: Boolean,
        appearance: WidgetAppearance,
    ): Int = appearance.textColorResource(WidgetRenderSupport.metaColor(refreshing, failed))

    private fun formatDate(date: LocalDate): String =
        "${date.monthValue}月${date.dayOfMonth}日 ${weekday(date.dayOfWeek.value)}"

    private fun clock(minute: Int): String =
        "%02d:%02d".format((minute / 60) % 24, minute % 60)

    private fun weekday(iso: Int): String = when (iso) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        7 -> "周日"
        else -> ""
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
