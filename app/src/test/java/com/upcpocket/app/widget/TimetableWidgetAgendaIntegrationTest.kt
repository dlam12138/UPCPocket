package com.upcpocket.app.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.os.Bundle
import android.os.Looper
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.feature.timetable.R
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Real Room, active plugin capabilities, widget publication and private completion receiver; no campus requests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class TimetableWidgetAgendaIntegrationTest {
    @Test fun `two selected weeks remain independent and todo completion redraws without activity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        AppGraph.init(context)
        AppGraph.startPlugins()
        AppGraph.notifyPluginsCreated()
        val store = requireNotNull(AppGraph.todoStoreOrNull)
        val schedules = requireNotNull(AppGraph.personalScheduleStoreOrNull)
        val shadow = Shadows.shadowOf(AppWidgetManager.getInstance(context))
        val provider = ComponentName(context, TimetableWeekWidgetProvider::class.java)
        val glassProvider = ComponentName(context, TimetableWeekGlassWidgetProvider::class.java)
        shadow.addBoundWidget(801, AppWidgetProviderInfo().apply { this.provider = provider })
        shadow.addBoundWidget(802, AppWidgetProviderInfo().apply { this.provider = glassProvider })
        shadow.addBoundWidget(803, AppWidgetProviderInfo().apply { this.provider = ComponentName(context, TodoWidgetProvider::class.java) })
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 400)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 400)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 360)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 360)
        }
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(801, options)
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(802, options)
        TimetableWeekOffsetStore.shift(context, 802, 1)
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.now(zone)
        fun instant(date: LocalDate, hour: Int): Long = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val a = schedules.add("合成甲", instant(today, 8), instant(today, 9), null, null)
        val b = schedules.add("合成乙", instant(today.plusWeeks(1), 8), instant(today.plusWeeks(1), 9), null, null)
        val task = store.add("合成待办", null, instant(today, 10))
        val ids = intArrayOf(R.id.widget_timetable_week_agenda_0, R.id.widget_timetable_week_agenda_1,
            R.id.widget_timetable_week_agenda_2, R.id.widget_timetable_week_agenda_3,
            R.id.widget_timetable_week_agenda_4, R.id.widget_timetable_week_agenda_5, R.id.widget_timetable_week_agenda_6)
        val column = today.dayOfWeek.value % 7
        fun label(id: Int): String = runCatching {
            shadow.getViewFor(id).findViewById<TextView>(ids[column]).text.toString()
        }.getOrDefault("")
        suspend fun await(condition: () -> Boolean) {
            repeat(100) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (condition()) return
                delay(50)
            }
            assertTrue("widget publication timed out", condition())
        }
        try {
            WidgetUpdates.requestTimetableAgenda(context)
            await { label(801).contains("日程 2") && label(802).contains("合成乙") }
            assertTrue(label(801).contains("合成甲"))
            assertFalse(label(801).contains("合成乙"))
            assertFalse(label(802).contains("合成甲"))
            val intent = WidgetIntents.todoCompletionIntent(context, 803, task.id, task.revision)
                .putExtra(RemoteViews.EXTRA_CHECKED, true)
            context.sendBroadcast(intent)
            await { label(801).contains("日程 1") && label(802).contains("合成乙") }
            assertNotNull(store.tasks)
            assertFalse(label(801).contains("合成待办"))
        } finally {
            store.delete(task.id)
            schedules.delete(a.id, a.revision)
            schedules.delete(b.id, b.revision)
            TimetableWeekOffsetStore.remove(context, intArrayOf(801, 802))
        }
    }
}
