package com.upcpocket.app.widget

import android.content.Context

/**
 * 「本周课表」小组件的本地周偏移存储（仅存 appWidgetId -> -20..20 偏移，不含任何账号或课程信息）。
 */
internal object TimetableWeekOffsetStore {

    private const val PREFS_NAME = "timetable_week_widget_offsets"
    private const val KEY_PREFIX = "week_offset_"
    private const val MIN_OFFSET = -20
    private const val MAX_OFFSET = 20

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(context: Context, widgetId: Int): Int {
        if (widgetId <= 0) return 0
        return prefs(context).getInt(KEY_PREFIX + widgetId, 0).coerceIn(MIN_OFFSET, MAX_OFFSET)
    }

    fun shift(context: Context, widgetId: Int, delta: Int): Int {
        if (widgetId <= 0) return 0
        val next = (get(context, widgetId) + delta).coerceIn(MIN_OFFSET, MAX_OFFSET)
        prefs(context).edit().putInt(KEY_PREFIX + widgetId, next).apply()
        return next
    }

    fun reset(context: Context, widgetId: Int) {
        if (widgetId <= 0) return
        prefs(context).edit().remove(KEY_PREFIX + widgetId).apply()
    }

    fun remove(context: Context, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val editor = prefs(context).edit()
        widgetIds.forEach { id -> editor.remove(KEY_PREFIX + id) }
        editor.apply()
    }

    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
