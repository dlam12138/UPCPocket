package com.upcpocket.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 「本周课表」独立 Provider。
 *
 * 与今日课表共用 [WidgetKind.TIMETABLE] 的本地缓存、账号撤下语义与调度；
 * 支持本地周切换（上一周 / 下一周 / 回到本周），零联网、不触发 CAS。
 */
open class TimetableWeekWidgetProvider : BaseWidgetProvider() {

    override val variant: WidgetProviderVariant = WidgetProviderVariant.TIMETABLE_WEEK

    override fun onReceive(context: Context, intent: Intent) {
        // 周版只响应系统组件更新、尺寸变化与本地周切换，不承接旧刷新业务操作。
        if (intent.action == WidgetKind.TIMETABLE.refreshAction) return
        val action = intent.action
        if (action == WidgetIntents.ACTION_WEEK_PREV ||
            action == WidgetIntents.ACTION_WEEK_NEXT ||
            action == WidgetIntents.ACTION_WEEK_TODAY
        ) {
            val widgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
            if (!WidgetIntents.isOwnedBy(context, variant, widgetId)) return
            when (action) {
                WidgetIntents.ACTION_WEEK_PREV -> TimetableWeekOffsetStore.shift(context, widgetId, -1)
                WidgetIntents.ACTION_WEEK_NEXT -> TimetableWeekOffsetStore.shift(context, widgetId, +1)
                WidgetIntents.ACTION_WEEK_TODAY -> TimetableWeekOffsetStore.reset(context, widgetId)
            }
            val pending = goAsync()
            val appContext = context.applicationContext
            scope.launch {
                try {
                    WidgetUpdates.refreshWeekWidgetForOffset(appContext, widgetId)
                } finally {
                    pending.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        TimetableWeekOffsetStore.remove(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
