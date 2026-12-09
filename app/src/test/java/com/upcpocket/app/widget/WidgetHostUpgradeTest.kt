package com.upcpocket.app.widget

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.feature.timetable.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class WidgetHostUpgradeTest {
    @Test fun `new root identity replaces an old reused launcher tree`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val host = AppWidgetHostView(context)
        val old = RemoteViews(context.packageName, R.layout.widget_timetable_today)
        old.setTextViewText(R.id.widget_timetable_course, "旧占位")
        host.updateAppWidget(old)
        val original = host.findViewById<TextView>(R.id.widget_timetable_course)
        val replacement = RemoteViews(context.packageName, R.layout.widget_timetable_today, R.id.widget_timetable_root)
        replacement.setTextViewText(R.id.widget_timetable_course, "新占位")
        replacement.setTextViewText(R.id.widget_timetable_time, "10:00")
        host.updateAppWidget(replacement)
        val course = host.findViewById<TextView>(R.id.widget_timetable_course)
        assertNotSame(original, course)
        assertEquals("新占位", course.text.toString())
        assertEquals("10:00", host.findViewById<TextView>(R.id.widget_timetable_time).text.toString())
    }
}
