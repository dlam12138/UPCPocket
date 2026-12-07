package com.upcpocket.app.timetable

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import com.upcpocket.app.feature.timetable.R

/**
 * 桌面课表组件圆角课程块配色。
 *
 * 直接复用应用内课表（[courseToneColors]）的 20 色调色板，保证同一门课在
 * 应用内周课表、本周课表组件、今明课表组件和今日课表组件中颜色完全一致。
 *
 * RemoteViews 在跨进程应用到桌面 Launcher 时会共享同资源 Drawable 的 ConstantState，
 * 对同一 drawable 调用 setBackgroundTintList 会导致后渲染的课程覆盖整张组件。
 * 因此每个色槽绑定独立的静态 shape drawable，运行时通过 setBackgroundResource 切换。
 */
internal data class WidgetTileColor(
    val backgroundArgb: Int,
    @param:DrawableRes val backgroundDrawableRes: Int,
    val titleArgb: Int,
    val subtitleArgb: Int,
)

private val COURSE_TILE_DRAWABLES = intArrayOf(
    R.drawable.widget_timetable_course_tile_0,
    R.drawable.widget_timetable_course_tile_1,
    R.drawable.widget_timetable_course_tile_2,
    R.drawable.widget_timetable_course_tile_3,
    R.drawable.widget_timetable_course_tile_4,
    R.drawable.widget_timetable_course_tile_5,
    R.drawable.widget_timetable_course_tile_6,
    R.drawable.widget_timetable_course_tile_7,
    R.drawable.widget_timetable_course_tile_8,
    R.drawable.widget_timetable_course_tile_9,
    R.drawable.widget_timetable_course_tile_10,
    R.drawable.widget_timetable_course_tile_11,
    R.drawable.widget_timetable_course_tile_12,
    R.drawable.widget_timetable_course_tile_13,
    R.drawable.widget_timetable_course_tile_14,
    R.drawable.widget_timetable_course_tile_15,
    R.drawable.widget_timetable_course_tile_16,
    R.drawable.widget_timetable_course_tile_17,
    R.drawable.widget_timetable_course_tile_18,
    R.drawable.widget_timetable_course_tile_19,
)

internal fun widgetCourseTileColors(colorSlot: Int, dark: Boolean): WidgetTileColor {
    val index = Math.floorMod(colorSlot, COURSE_TILE_DRAWABLES.size)
    val tone = courseToneColors(index, dark = dark)
    val titleArgb = tone.content.toArgb()
    val subtitleAlpha = if (dark) 0xDD else 0xCC
    val subtitleArgb = (titleArgb and 0x00FFFFFF) or (subtitleAlpha shl 24)
    return WidgetTileColor(
        backgroundArgb = tone.container.toArgb(),
        backgroundDrawableRes = COURSE_TILE_DRAWABLES[index],
        titleArgb = titleArgb,
        subtitleArgb = subtitleArgb,
    )
}

@DrawableRes
internal fun widgetStatusTileDrawable(dark: Boolean): Int =
    if (dark) {
        R.drawable.widget_timetable_status_tile_dark
    } else {
        R.drawable.widget_timetable_status_tile_light
    }
