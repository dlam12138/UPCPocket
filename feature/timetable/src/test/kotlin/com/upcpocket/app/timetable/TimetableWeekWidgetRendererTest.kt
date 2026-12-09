package com.upcpocket.app.timetable

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.designsystem.R as DesignSystemR
import com.upcpocket.app.designsystem.WidgetAppearance
import com.upcpocket.app.feature.timetable.R
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31])
class TimetableWeekWidgetRendererTest {
    @Test
    fun `course tile foregrounds are opaque and meet contrast in both themes`() {
        fun luminance(color: Int): Double {
            fun component(shift: Int): Double {
                val c = ((color ushr shift) and 255) / 255.0
                return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * component(16) + 0.7152 * component(8) + 0.0722 * component(0)
        }
        for (dark in listOf(false, true)) for (slot in 0 until 20) {
            val tile = widgetCourseTileColors(slot, dark)
            for (text in listOf(tile.titleArgb, tile.subtitleArgb)) {
                assertEquals(255, text ushr 24)
                val a = luminance(tile.backgroundArgb)
                val b = luminance(text)
                assertTrue("slot=$slot dark=$dark", (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05) >= 4.5)
            }
        }
    }


    @Test
    fun `week agenda is aligned to selected date even without an account`() {
        val agenda = TimetableWidgetAgenda(TimetableAgendaStatus.READY, listOf(
            TimetableWidgetAgendaEntry(weekStart.plusDays(3), TimetableAgendaKind.SCHEDULE, "09:00", "样例日程"),
        ))
        val state = TimetableWeekWidgetSnapshot(TimetableWeekWidgetStatus.NO_ACCOUNT, weekStart, today)
        val views = TimetableWeekWidgetRenderer.render(context, state,
            actions = TimetableWeekWidgetActions(openApp = open), now = testNow, agenda = agenda)
        val root = views.apply(context, FrameLayout(context))
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_timetable_week_agenda_row).visibility)
        assertTrue(root.findViewById<TextView>(R.id.widget_timetable_week_agenda_3).text.toString().contains("日程"))
        assertEquals("", root.findViewById<TextView>(R.id.widget_timetable_week_agenda_2).text.toString())
    }

    @Test
    fun `theme resource colors are resolved again when the host reapplies`() {
        for (appearance in listOf(WidgetAppearance.SOLID, WidgetAppearance.FROSTED_GLASS)) {
        val views = rendered(appearance = appearance)
        val day = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        })
        val night = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        })
        val originalConfig = Configuration(day.resources.configuration)
            val root = views.apply(day, FrameLayout(day))
        assertEquals(day.getColor(DesignSystemR.color.widget_primary), root.findViewById<TextView>(R.id.widget_timetable_week_title).currentTextColor)
        day.resources.updateConfiguration(night.resources.configuration, day.resources.displayMetrics)
            views.reapply(day, root)
        assertEquals(night.getColor(DesignSystemR.color.widget_primary), root.findViewById<TextView>(R.id.widget_timetable_week_title).currentTextColor)
        day.resources.updateConfiguration(originalConfig, day.resources.displayMetrics)
        views.reapply(day, root)
        assertEquals(day.getColor(DesignSystemR.color.widget_primary), root.findViewById<TextView>(R.id.widget_timetable_week_title).currentTextColor)
        }
    }

    @Test
    fun `status tile background resolves using launcher theme rather than producer theme`() {
        assertEquals(widgetStatusTileDrawable(false), widgetStatusTileDrawable(true))
        for (night in listOf(false, true)) {
            val config = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val host = context.createConfigurationContext(config)
            val drawable = host.getDrawable(widgetStatusTileDrawable(!night)) as GradientDrawable
            assertEquals(host.getColor(R.color.widget_timetable_status_surface), drawable.color?.defaultColor)
        }
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val weekStart = LocalDate.parse("2026-10-25")
    private val today = LocalDate.parse("2026-10-28")
    private val testNow: ZonedDateTime = today.atTime(12, 0).atZone(zone)
    private val open = PendingIntent.getActivity(
        context,
        1,
        Intent(context, Activity::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun course(
        name: String,
        start: Int,
        end: Int,
        location: String? = "南教204",
        colorSlot: Int = 0,
    ) = TimetableWeekWidgetCourse(
        name = name,
        startPeriod = start,
        endPeriod = end,
        location = location,
        colorSlot = colorSlot,
    )

    private fun day(
        offset: Int,
        state: TimetableWeekWidgetDayState,
        vararg courses: TimetableWeekWidgetCourse,
    ) = TimetableWeekWidgetDay(
        date = weekStart.plusDays(offset.toLong()),
        state = state,
        courses = courses.toList(),
    )

    private fun partialSnapshot() = TimetableWeekWidgetSnapshot(
        status = TimetableWeekWidgetStatus.PARTIAL,
        weekStart = weekStart,
        today = today,
        weekNumber = 9,
        weekOffset = 0,
        days = listOf(
            day(0, TimetableWeekWidgetDayState.EMPTY),
            day(1, TimetableWeekWidgetDayState.COURSES, course("操作系统", 1, 2, "南教204", 0)),
            day(
                2,
                TimetableWeekWidgetDayState.COURSES,
                course("文本解读", 3, 4, "南教401", 1),
                course("编译原理", 5, 6, "南教202", 3),
            ),
            day(
                3,
                TimetableWeekWidgetDayState.COURSES,
                course("软件工程", 5, 6, "南教202", 2),
                course("重叠实验", 5, 6, "南教301", 4),
            ),
            day(4, TimetableWeekWidgetDayState.UNSYNCED),
            day(5, TimetableWeekWidgetDayState.OUTSIDE_TERM),
            day(6, TimetableWeekWidgetDayState.EMPTY),
        ),
        fetchedAtEpochMillis = 1_700_000_000_000,
    )

    private fun rendered(
        snapshot: TimetableWeekWidgetSnapshot = partialSnapshot(),
        layout: TimetableWeekWidgetLayout = TimetableWeekWidgetLayout.forSize(300, 320, 1f),
        appearance: WidgetAppearance = WidgetAppearance.SOLID,
        now: ZonedDateTime = testNow,
    ): RemoteViews = TimetableWeekWidgetRenderer.render(
        context = context,
        snapshot = snapshot,
        layout = layout,
        openIntent = open,
        appearance = appearance,
        now = now,
    )

    private fun applied(
        views: RemoteViews,
        widthDp: Int = 300,
        heightDp: Int = 320,
        fontScale: Float = 1f,
    ): View {
        val configuration = Configuration(context.resources.configuration).apply {
            this.fontScale = fontScale
        }
        val ctx = context.createConfigurationContext(configuration)
        val root = views.apply(ctx, FrameLayout(ctx))
        val width = (widthDp * ctx.resources.displayMetrics.density).toInt()
        val height = (heightDp * ctx.resources.displayMetrics.density).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, width, height)
        return root
    }

    private fun slotRow(root: View, slotIndex: Int): View {
        val grid = root.findViewById<ViewGroup>(R.id.widget_timetable_week_days)
        return grid.getChildAt(slotIndex)
    }

    private fun tileId(col: Int) = when (col) {
        0 -> R.id.widget_timetable_week_tile_0
        1 -> R.id.widget_timetable_week_tile_1
        2 -> R.id.widget_timetable_week_tile_2
        3 -> R.id.widget_timetable_week_tile_3
        4 -> R.id.widget_timetable_week_tile_4
        5 -> R.id.widget_timetable_week_tile_5
        else -> R.id.widget_timetable_week_tile_6
    }

    private fun nameId(col: Int) = when (col) {
        0 -> R.id.widget_timetable_week_name_0
        1 -> R.id.widget_timetable_week_name_1
        2 -> R.id.widget_timetable_week_name_2
        3 -> R.id.widget_timetable_week_name_3
        4 -> R.id.widget_timetable_week_name_4
        5 -> R.id.widget_timetable_week_name_5
        else -> R.id.widget_timetable_week_name_6
    }

    private fun locId(col: Int) = when (col) {
        0 -> R.id.widget_timetable_week_loc_0
        1 -> R.id.widget_timetable_week_loc_1
        2 -> R.id.widget_timetable_week_loc_2
        3 -> R.id.widget_timetable_week_loc_3
        4 -> R.id.widget_timetable_week_loc_4
        5 -> R.id.widget_timetable_week_loc_5
        else -> R.id.widget_timetable_week_loc_6
    }

    @Test
    fun `renders 7 columns and 5 period slots with today circle badge and course tiles`() {
        val root = applied(rendered())

        assertEquals("10月", root.findViewById<TextView>(R.id.widget_timetable_week_title).text.toString())
        assertEquals("第 9 周 · 本周", root.findViewById<TextView>(R.id.widget_timetable_week_range).text.toString())
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_timetable_week_days).visibility)
        assertEquals(5, root.findViewById<ViewGroup>(R.id.widget_timetable_week_days).childCount)

        // 周三 (index 3, 2026-10-28) 有今日实心圆背景
        assertNotNull(root.findViewById<TextView>(R.id.widget_timetable_week_col_date_3).background)
        assertNull(root.findViewById<TextView>(R.id.widget_timetable_week_col_date_1).background)

        // Slot 0 (1-2节), Col 1 (周一): 操作系统 + 南教204
        val slot0 = slotRow(root, 0)
        assertEquals(View.VISIBLE, slot0.findViewById<View>(tileId(1)).visibility)
        assertEquals("操作系统", slot0.findViewById<TextView>(nameId(1)).text.toString())
        assertEquals("南教204", slot0.findViewById<TextView>(locId(1)).text.toString())

        // Slot 2 (5-6节), Col 3 (周三): 重叠课程显示 +1
        val slot2 = slotRow(root, 2)
        assertEquals("软件工程", slot2.findViewById<TextView>(nameId(3)).text.toString())
        assertEquals("南教202 · +1", slot2.findViewById<TextView>(locId(3)).text.toString())

        // 未同步列与学期外列在 Slot 0 明确标注
        assertEquals("未同步", slot0.findViewById<TextView>(nameId(4)).text.toString())
        assertEquals("学期外", slot0.findViewById<TextView>(nameId(5)).text.toString())
    }

    @Test
    fun `cross month week formats month range and week offset labels`() {
        val crossMonthStart = LocalDate.parse("2026-11-29")
        val nextWeekSnapshot = TimetableWeekWidgetSnapshot(
            status = TimetableWeekWidgetStatus.EMPTY,
            weekStart = crossMonthStart,
            today = LocalDate.parse("2026-11-25"),
            weekNumber = 13,
            weekOffset = 1,
            days = (0..6).map { offset ->
                TimetableWeekWidgetDay(crossMonthStart.plusDays(offset.toLong()), TimetableWeekWidgetDayState.EMPTY)
            },
        )
        val root = applied(rendered(snapshot = nextWeekSnapshot))
        assertEquals("11月 - 12月", root.findViewById<TextView>(R.id.widget_timetable_week_title).text.toString())
        assertEquals("第 13 周 · 下周", root.findViewById<TextView>(R.id.widget_timetable_week_range).text.toString())
        assertEquals("全周无课 · 已同步", root.findViewById<TextView>(R.id.widget_timetable_week_footer).text.toString())
    }

    @Test
    fun `state screens hide grid and preserve header navigation`() {
        val snapshot = TimetableWeekWidgetSnapshot(
            status = TimetableWeekWidgetStatus.NEEDS_SYNC,
            weekStart = weekStart,
            today = today,
        )
        val root = applied(rendered(snapshot = snapshot))
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_timetable_week_header).visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget_timetable_week_days).visibility)
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_timetable_week_state).visibility)
        assertEquals(
            context.getString(R.string.widget_timetable_week_state_needs_sync),
            root.findViewById<TextView>(R.id.widget_timetable_week_state_title).text.toString(),
        )
    }

    @Test
    fun `frosted glass appearance renders cleanly without crashing`() {
        val root = applied(rendered(appearance = WidgetAppearance.FROSTED_GLASS))
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_timetable_week_days).visibility)
    }

    @Test
    fun `course tiles use distinct per-slot drawables without overwriting each other`() {
        val root = applied(rendered())

        val slot0 = slotRow(root, 0)
        val slot1 = slotRow(root, 1)
        val slot2 = slotRow(root, 2)

        val tileSlot0 = slot0.findViewById<View>(tileId(1)).background as GradientDrawable
        val tileSlot1 = slot1.findViewById<View>(tileId(2)).background as GradientDrawable
        val tileSlot2 = slot2.findViewById<View>(tileId(3)).background as GradientDrawable

        assertEquals(courseToneColors(0, dark = false).container.toArgb(), tileSlot0.color?.defaultColor)
        assertEquals(courseToneColors(1, dark = false).container.toArgb(), tileSlot1.color?.defaultColor)
        assertEquals(courseToneColors(2, dark = false).container.toArgb(), tileSlot2.color?.defaultColor)
    }

    @Test
    fun `all 20 palette slots map to matching course tile drawables`() {
        for (slot in 0 until COURSE_COLOR_CAPACITY) {
            val tileColor = widgetCourseTileColors(slot, dark = false)
            val drawable = context.getDrawable(tileColor.backgroundDrawableRes) as GradientDrawable
            assertEquals(
                "Slot $slot drawable color mismatch",
                courseToneColors(slot, dark = false).container.toArgb(),
                drawable.color?.defaultColor,
            )
        }
    }

    @Test
    fun `header keeps prev and next buttons without top-left or top-right icons`() {
        val root = applied(rendered())
        val header = root.findViewById<ViewGroup>(R.id.widget_timetable_week_header)
        assertEquals(3, header.childCount)
        assertNotNull(root.findViewById<View>(R.id.widget_timetable_week_btn_prev))
        assertNotNull(root.findViewById<View>(R.id.widget_timetable_week_title_box))
        assertNotNull(root.findViewById<View>(R.id.widget_timetable_week_btn_next))
    }
}
