package com.upcpocket.app.timetable

import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.upcpocket.app.feature.timetable.R

internal data class WidgetCourseTileColors(
    @param:ColorRes val fill: Int,
    @param:ColorRes val text: Int,
    @param:ColorRes val error: Int,
)

private val COURSE_TILE_FILLS = intArrayOf(
    R.color.widget_timetable_course_fill_0,
    R.color.widget_timetable_course_fill_1,
    R.color.widget_timetable_course_fill_2,
    R.color.widget_timetable_course_fill_3,
    R.color.widget_timetable_course_fill_4,
    R.color.widget_timetable_course_fill_5,
    R.color.widget_timetable_course_fill_6,
    R.color.widget_timetable_course_fill_7,
    R.color.widget_timetable_course_fill_8,
    R.color.widget_timetable_course_fill_9,
    R.color.widget_timetable_course_fill_10,
    R.color.widget_timetable_course_fill_11,
    R.color.widget_timetable_course_fill_12,
    R.color.widget_timetable_course_fill_13,
    R.color.widget_timetable_course_fill_14,
    R.color.widget_timetable_course_fill_15,
    R.color.widget_timetable_course_fill_16,
    R.color.widget_timetable_course_fill_17,
    R.color.widget_timetable_course_fill_18,
    R.color.widget_timetable_course_fill_19,
)

internal fun widgetCourseTileColors(colorSlot: Int): WidgetCourseTileColors {
    val slot = Math.floorMod(colorSlot, COURSE_TILE_FILLS.size)
    // These four original day fills already need light text. All night fills use light text.
    val deepDayFill = slot == 12 || slot == 13 || slot == 16 || slot == 17
    return WidgetCourseTileColors(
        fill = COURSE_TILE_FILLS[slot],
        text = if (deepDayFill) {
            R.color.widget_timetable_course_text_on_deep_fill
        } else {
            R.color.widget_timetable_course_text
        },
        error = if (deepDayFill) {
            R.color.widget_timetable_course_error_on_deep_fill
        } else {
            R.color.widget_timetable_course_error
        },
    )
}

internal fun RemoteViews.setCourseTileBackground(viewId: Int, @ColorRes fill: Int) {
    // Resolve the fill in the launcher on every apply/reapply, including on a reused View.
    // A per-view ColorDrawable avoids tinting a shape shared by multiple course tiles.
    setColor(viewId, "setBackgroundColor", fill)
    setViewOutlinePreferredRadius(viewId, 9f, TypedValue.COMPLEX_UNIT_DIP)
    setBoolean(viewId, "setClipToOutline", true)
}

@DrawableRes
internal fun widgetStatusTileDrawable(@Suppress("UNUSED_PARAMETER") dark: Boolean): Int =
    R.drawable.widget_timetable_status_tile
