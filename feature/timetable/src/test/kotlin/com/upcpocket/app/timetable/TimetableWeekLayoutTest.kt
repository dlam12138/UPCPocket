package com.upcpocket.app.timetable

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.plugin.ui.LocalDockClearance
import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class TimetableWeekLayoutTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `portrait week panel keeps monday through sunday on screen without horizontal drag`() {
        val today = LocalDate.now(TIMETABLE_ZONE)
        val weekStart = today.minusDays((today.dayOfWeek.value % 7).toLong())
        val term = TimetableTerm(
            year = "2026-2027",
            term = "1",
            startDay = weekStart.minusWeeks(9),
            totalWeeks = 19,
            label = "2026-2027 秋季",
        )
        val dates = (0..6).map { weekStart.plusDays(it.toLong()) }
        val state = TimetableUiState(
            accountSavedUnverified = true,
            connection = TimetableConnection.CONNECTED,
            terms = listOf(term),
            selectedYear = term.year,
            selectedTerm = term.term,
            selectedWeek = 10,
            weekDates = dates,
            meetings = emptyList(),
            weekState = TimetableWeekState.READY,
        )

        rule.setContent {
            MaterialTheme {
                Column(
                    Modifier
                        .width(360.dp)
                        .padding(horizontal = 16.dp),
                ) {
                    TermAndWeekHeader(state, onSelectTerm = {}, onSelectWeek = {})
                    WeekPanel(state = state, onCourseClick = {})
                }
            }
        }

        listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六").forEach { label ->
            rule.onNodeWithText(label).assertIsDisplayed()
        }
        rule.onNodeWithText("${today.monthValue}/${today.dayOfMonth}").assertIsDisplayed()
        val sundayLeft = rule.onNodeWithText("周日").fetchSemanticsNode().boundsInRoot.left
        val mondayLeft = rule.onNodeWithText("周一").fetchSemanticsNode().boundsInRoot.left
        assertTrue("周日必须排在周一左侧", sundayLeft < mondayLeft)
        val saturdayRight = rule.onNodeWithText("周六").fetchSemanticsNode().boundsInRoot.right
        val displayDensity = rule.activity.resources.displayMetrics.density
        assertTrue(
            "360dp 默认字号时周六须在左右留白内显示，实际右侧 ${saturdayRight / displayDensity}dp",
            saturdayRight <= 344f * displayDensity + 1f,
        )
        val termBounds = rule.onNodeWithTag("timetable_term_label", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val weekBounds = rule.onNodeWithText("第 10 周", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "360dp 默认字号时学期与选周须处于同一行",
            termBounds.bottom > weekBounds.top && weekBounds.bottom > termBounds.top,
        )
        val slotGridHeight = rule.onNodeWithTag("timetable_day_slots_$weekStart")
            .fetchSemanticsNode()
            .boundsInRoot
            .height
        val headerHeight = rule.onNodeWithTag("timetable_day_header_$weekStart")
            .fetchSemanticsNode()
            .boundsInRoot
            .height
        assertTrue(
            "14 个常规节次应为 14 × 44dp，实际 ${slotGridHeight / displayDensity}dp",
            kotlin.math.abs(slotGridHeight / displayDensity - 14f * 44f) <= 1f,
        )
        assertTrue(
            "星期表头应为 40dp，实际 ${headerHeight / displayDensity}dp",
            kotlin.math.abs(headerHeight / displayDensity - 40f) <= 1f,
        )
        rule.onNodeWithText("1").assertExists()
        rule.onNodeWithText("14").assertExists()
        rule.onNodeWithText("08:00").assertExists()
        rule.onNodeWithText("08:45").assertExists()
        rule.onAllNodesWithText("待确认").assertCountEquals(2)
    }

    @Test
    fun `321dp at fractional density keeps saturday column and course inside viewport`() {
        val weekStart = LocalDate.of(2026, 11, 15)
        val saturday = weekStart.plusDays(6)
        val course = meeting("周六课程", saturday, 1, 2, "东环301")
        val lastCourse = meeting("末节课程", saturday, 14, 14, "东环301")
        val state = weekState(weekStart, listOf(course, lastCourse))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.1f, 1f)) {
                MaterialTheme {
                    Column(Modifier.width(321.dp).padding(horizontal = 16.dp)) {
                        WeekPanel(state = state, onCourseClick = {})
                    }
                }
            }
        }
        assertSaturdayFits(saturday, course)
        val time = assertNoVisualOverflow(courseTag(course, "time"))
        assertTrue("周六课程时间应分两行显示", time.lineCount == 2)
        assertNoVisualOverflow(courseTag(course, "location"))
        val firstWidth = rule.onNodeWithTag("timetable_day_slots_$weekStart").getUnclippedBoundsInRoot().let { it.right - it.left }
        val lastWidth = rule.onNodeWithTag("timetable_day_slots_$saturday").getUnclippedBoundsInRoot().let { it.right - it.left }
        assertTrue("非整除像素预算应分配余数", firstWidth > lastWidth)
        val lastPeriod = rule.onNodeWithTag("timetable_period_14").getUnclippedBoundsInRoot()
        val slots = rule.onNodeWithTag("timetable_day_slots_$saturday").getUnclippedBoundsInRoot()
        val lastCard = rule.onNodeWithContentDescription(cardDescription(lastCourse)).getUnclippedBoundsInRoot()
        assertTrue("末节左轴和网格底部应对齐", kotlin.math.abs((lastPeriod.bottom - slots.bottom).value) <= 0.5f)
        assertTrue("末节课卡应位于末节内", lastCard.top >= lastPeriod.top && lastCard.bottom <= lastPeriod.bottom)
        assertTrue("末节课卡应接近节次边缘", (lastCard.top - lastPeriod.top) <= 2.dp && (lastPeriod.bottom - lastCard.bottom) <= 2.dp)
    }

    @Test
    fun `300dp with smaller text retains saturday course details`() {
        val weekStart = LocalDate.of(2026, 11, 15)
        val saturday = weekStart.plusDays(6)
        val course = meeting("周六课程", saturday, 1, 2, "东环301")
        val state = weekState(weekStart, listOf(course))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.1f, 0.85f)) {
                MaterialTheme {
                    Column(Modifier.width(300.dp).padding(horizontal = 16.dp)) {
                        WeekPanel(state = state, onCourseClick = {})
                    }
                }
            }
        }
        assertSaturdayFits(saturday, course)
        assertTrue("课程时间应分两行显示", assertNoVisualOverflow(courseTag(course, "time")).lineCount == 2)
        assertNoVisualOverflow(courseTag(course, "location"))
    }

    private fun assertSaturdayFits(date: LocalDate, course: TimetableMeeting) {
        val grid = rule.onNodeWithTag("timetable_week_grid")
        val viewport = grid.getUnclippedBoundsInRoot()
        val header = rule.onNodeWithTag("timetable_day_header_$date").getUnclippedBoundsInRoot()
        val slots = rule.onNodeWithTag("timetable_day_slots_$date").getUnclippedBoundsInRoot()
        val card = rule.onNodeWithContentDescription(cardDescription(course)).getUnclippedBoundsInRoot()
        assertFalse("完整同屏时网格不应横向滚动", grid.fetchSemanticsNode().config.contains(SemanticsProperties.HorizontalScrollAxisRange))
        rule.onNodeWithText("左右滑动查看完整课表").assertDoesNotExist()
        rule.onNodeWithText("周六").assertIsDisplayed()
        assertTrue("周六完整列应处于视口内", slots.right <= viewport.right + 0.5.dp && slots.left >= viewport.left)
        assertTrue("周六表头应完整处于视口内", header.left >= viewport.left && header.right <= viewport.right + 0.5.dp)
        assertTrue("周六课卡应完整处于视口内", card.left >= viewport.left && card.right <= viewport.right + 0.5.dp)
        assertTrue("表头和网格列应对齐", kotlin.math.abs((header.left - slots.left).value) <= 0.5f && kotlin.math.abs((header.right - slots.right).value) <= 0.5f)
        assertTrue("周六课卡应处于对应列内", card.left >= slots.left && card.right <= slots.right)
    }

    @Test
    fun `regular phone shows full term and readable course details through the last period`() {
        val weekStart = LocalDate.of(2026, 11, 15)
        val longCourseName = "计算机组成原理实验"
        val shortCourse = meeting(
            name = "物理",
            date = weekStart,
            startPeriod = 3,
            endPeriod = 4,
            location = "东环301",
        )
        val longCourse = meeting(
            name = longCourseName,
            date = weekStart.plusDays(1),
            startPeriod = 3,
            endPeriod = 4,
            location = "东环301",
        )
        val lastCourse = meeting(
            name = "末节课程",
            date = weekStart.plusDays(6),
            startPeriod = 14,
            endPeriod = 14,
            location = "东环301",
        )
        val state = weekState(weekStart, listOf(shortCourse, longCourse, lastCourse))
        var selected by mutableStateOf<TimetableMeeting?>(null)

        rule.setContent {
            CompositionLocalProvider(LocalDockClearance provides 64.dp) {
                MaterialTheme {
                    val dockClearance = LocalDockClearance.current
                    Column(
                        Modifier
                            .width(360.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 6.dp,
                                bottom = 24.dp + dockClearance,
                            ),
                    ) {
                        TermAndWeekHeader(state, onSelectTerm = {}, onSelectWeek = {})
                        WeekPanel(state = state, onCourseClick = { selected = it })
                    }
                    selected?.let {
                        CourseDetailBottomSheet(meeting = it, onDismiss = { selected = null })
                    }
                }
            }
        }

        val term = assertNoVisualOverflow("timetable_term_label")
        assertTrue(term.lineCount <= 2)

        listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六").forEach {
            rule.onNodeWithText(it).assertIsDisplayed()
        }
        val shortTitle = assertNoVisualOverflow(courseTag(shortCourse, "title"))
        assertTrue("短课程名应完整显示", shortTitle.layoutInput.text.text == "物理")
        val longTitle = textLayout(courseTag(longCourse, "title"))
        val titleDiagnostics = layoutDiagnostics(courseTag(longCourse, "title"), longTitle)
        assertTrue("长标题应按行数明确省略：$titleDiagnostics", longTitle.hasVisualOverflow)
        assertTrue(
            "省略必须由实际布局结果报告：$titleDiagnostics",
            longTitle.didOverflowWidth || longTitle.didOverflowHeight,
        )
        assertTrue(
            "最后一行必须标记为省略：$titleDiagnostics",
            longTitle.isLineEllipsized(longTitle.lineCount - 1),
        )
        assertNoVisualOverflow(courseTag(longCourse, "time"))
        assertNoVisualOverflow(courseTag(longCourse, "location"))
        rule.onNodeWithContentDescription(
            "课程详情 物理，第3节、第4节，上课时间 09:55–11:30，地点 东环301",
        ).assertExists()
        rule.onNodeWithContentDescription(
            "课程详情 $longCourseName，第3节、第4节，上课时间 09:55–11:30，地点 东环301",
        ).performClick()
        rule.onAllNodesWithText(longCourseName, useUnmergedTree = true).assertCountEquals(2)
        rule.onNodeWithText("关闭").performClick()

        rule.onNodeWithContentDescription(
            "课程详情 末节课程，第14节，上课时间 时间待确认，地点 东环301",
        ).performScrollTo().performClick()
        rule.onAllNodesWithText("末节课程").assertCountEquals(2)
        rule.onNodeWithText("第14节").assertIsDisplayed()
        rule.onNodeWithText("时间待确认").assertIsDisplayed()
    }

    @Test
    fun `larger text keeps seven dates available through horizontal fallback`() {
        val weekStart = LocalDate.of(2026, 11, 15)
        val longCourseName = "超长课程标题用于验证窄屏摘要明确省略"
        val longCourse = meeting(
            name = longCourseName,
            date = weekStart,
            startPeriod = 3,
            endPeriod = 4,
            location = "文理楼A203",
        )
        val state = weekState(weekStart, listOf(longCourse))
        rule.setContent {
            val systemDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(systemDensity.density, 1.5f)) {
                MaterialTheme {
                    Column(
                        Modifier
                            .width(360.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    ) {
                        TermAndWeekHeader(state, onSelectTerm = {}, onSelectWeek = {})
                        WeekPanel(state = state, onCourseClick = {})
                    }
                }
            }
        }

        assertNoVisualOverflow("timetable_term_label")
        val title = textLayout(courseTag(longCourse, "title"))
        val titleDiagnostics = layoutDiagnostics(courseTag(longCourse, "title"), title)
        assertTrue("较大字体下长标题摘要需明确显示省略号：$titleDiagnostics", title.hasVisualOverflow)
        assertTrue(
            "溢出必须由实际布局结果报告：$titleDiagnostics",
            title.didOverflowWidth || title.didOverflowHeight,
        )
        assertTrue(
            "最后一行必须标记为省略：$titleDiagnostics",
            title.isLineEllipsized(title.lineCount - 1),
        )
        assertNoVisualOverflow(courseTag(longCourse, "time"))
        assertNoVisualOverflow(courseTag(longCourse, "location"))
        rule.onNodeWithContentDescription(
            "课程详情 $longCourseName，第3节、第4节，上课时间 09:55–11:30，地点 文理楼A203",
        ).assertExists()
        rule.onNodeWithText("左右滑动查看完整课表").assertIsDisplayed()
        rule.onNodeWithText("周六").assertIsNotDisplayed()
        rule.onNodeWithTag("timetable_week_grid").performTouchInput { swipeLeft() }
        rule.onNodeWithText("周六").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w363dp-h800dp")
    fun `report device keeps independent courses full width and overlapping cards in lanes`() {
        val weekStart = LocalDate.of(2026, 11, 15)
        val monday = weekStart.plusDays(1)
        val first = meeting("高等数学", monday, 1, 2, "东环301")
        val second = meeting("大学物理", monday, 3, 4, "南教101")
        val overlapLeft = meeting("数据结构", monday, 6, 7, "文理楼A203")
        val overlapRight = meeting("计算机网络", monday, 6, 7, "文理楼A204")
        val nestedOuter = meeting("信号与系统", monday, 9, 11, "南教201")
        val nestedInner = meeting("概率论", monday, 10, 10, "南教202")
        val saturday = weekStart.plusDays(6)
        val saturdayCourse = meeting("周六课程", saturday, 1, 2, "东环301")
        val state = weekState(
            weekStart,
            listOf(first, second, overlapLeft, overlapRight, nestedOuter, nestedInner, saturdayCourse),
        )
        var selected by mutableStateOf<TimetableMeeting?>(null)

        rule.setContent {
            val systemDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(systemDensity.density, 1.15f)) {
                MaterialTheme {
                    Column(
                        Modifier
                            .width(363.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    ) {
                        TermAndWeekHeader(state, onSelectTerm = {}, onSelectWeek = {})
                        WeekPanel(state = state, onCourseClick = { selected = it })
                    }
                    selected?.let {
                        CourseDetailBottomSheet(meeting = it, onDismiss = { selected = null })
                    }
                }
            }
        }

        assertSaturdayFits(saturday, saturdayCourse)
        val density = rule.activity.resources.displayMetrics.density
        val dayWidth = rule.onNodeWithTag("timetable_day_slots_$monday")
            .fetchSemanticsNode()
            .boundsInRoot
            .width

        val firstBounds = cardBounds(first)
        val secondBounds = cardBounds(second)
        assertTrue(
            "孤立课应占满日列：课卡 ${firstBounds.width / density}dp，日列 ${dayWidth / density}dp",
            firstBounds.width >= dayWidth * 0.9f,
        )
        assertTrue(
            "相邻但不共节次的孤立课卡不应被压成半宽",
            secondBounds.width >= dayWidth * 0.9f,
        )

        val leftBounds = cardBounds(overlapLeft)
        val rightBounds = cardBounds(overlapRight)
        assertTrue(
            "重叠课卡应各占半列，实际 ${leftBounds.width / density}dp",
            leftBounds.width <= dayWidth * 0.6f && leftBounds.width >= dayWidth * 0.35f,
        )
        assertTrue(
            "同一时段卡片应等宽，实际 ${leftBounds.width}px / ${rightBounds.width}px",
            kotlin.math.abs(leftBounds.width - rightBounds.width) <= 1f,
        )
        assertTrue(
            "重叠课卡不能互相遮挡",
            leftBounds.right <= rightBounds.left + 1f || rightBounds.right <= leftBounds.left + 1f,
        )
        rule.onNodeWithContentDescription(cardDescription(overlapLeft)).assertHasClickAction()
        rule.onNodeWithContentDescription(cardDescription(overlapRight)).assertHasClickAction()

        val outerBounds = cardBounds(nestedOuter)
        val innerBounds = cardBounds(nestedInner)
        assertTrue(
            "嵌套课卡不能互相遮挡",
            outerBounds.right <= innerBounds.left + 1f || innerBounds.right <= outerBounds.left + 1f,
        )
        rule.onNodeWithContentDescription(cardDescription(nestedOuter)).assertHasClickAction()
        rule.onNodeWithContentDescription(cardDescription(nestedInner)).assertHasClickAction()

        val card = firstBounds
        val titleBounds = rule.onNodeWithTag(courseTag(first, "title"), useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val timeBounds = rule.onNodeWithTag(courseTag(first, "time"), useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val locationBounds = rule.onNodeWithTag(courseTag(first, "location"), useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val third = card.height / 3f
        assertTrue("课名应在第一区域居中", titleBounds.center.y in card.top..(card.top + third))
        assertTrue(
            "时间应在第二区域居中",
            timeBounds.center.y in (card.top + third)..(card.top + 2 * third),
        )
        assertTrue("地点应在第三区域居中", locationBounds.center.y in (card.top + 2 * third)..card.bottom)
        listOf(titleBounds, timeBounds, locationBounds).forEach { bounds ->
            assertTrue(
                "三段文字应水平居中，实际 ${bounds.center.x} 与 ${card.center.x}",
                kotlin.math.abs(bounds.center.x - card.center.x) <= 2f * density,
            )
        }
        val title = assertNoVisualOverflow(courseTag(first, "title"))
        assertTrue("独立课卡应显示完整短课名", title.layoutInput.text.text == "高等数学")

        rule.onNodeWithContentDescription(cardDescription(overlapLeft)).performClick()
        rule.onAllNodesWithText("数据结构", useUnmergedTree = true).assertCountEquals(2)
        rule.onNodeWithText("关闭").performClick()
        rule.onNodeWithContentDescription(cardDescription(overlapRight)).performClick()
        rule.onAllNodesWithText("计算机网络", useUnmergedTree = true).assertCountEquals(2)
        rule.onNodeWithText("关闭").performClick()
    }

    private fun cardDescription(meeting: TimetableMeeting): String = listOfNotNull(
        "课程详情 ${meeting.courseName}",
        meeting.sourcePeriodsLabel(),
        "上课时间 ${UpcTimetableSchedule.label(meeting) ?: "时间待确认"}",
        meeting.location?.let { "地点 $it" },
    ).joinToString("，")

    private fun cardBounds(meeting: TimetableMeeting) =
        rule.onNodeWithContentDescription(cardDescription(meeting))
            .fetchSemanticsNode()
            .boundsInRoot

    private fun textLayout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag(tag, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getResult ->
                assertTrue("TextLayoutResult should be available for $tag", getResult(results))
            }
        return results.single()
    }

    private fun assertNoVisualOverflow(tag: String): TextLayoutResult {
        val result = textLayout(tag)
        val diagnostics = layoutDiagnostics(tag, result)
        assertFalse("$tag must not overflow its width: $diagnostics", result.didOverflowWidth)
        assertFalse("$tag must not overflow its height: $diagnostics", result.didOverflowHeight)
        assertFalse("$tag must not have clipped or ellipsized text: $diagnostics", result.hasVisualOverflow)
        return result
    }

    private fun layoutDiagnostics(tag: String, result: TextLayoutResult): String {
        val bounds = rule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val sourceText = result.layoutInput.text.text
        val lines = (0 until result.lineCount).joinToString(prefix = "[", postfix = "]") { index ->
            val start = result.getLineStart(index).coerceIn(0, sourceText.length)
            val end = result.getLineEnd(index, visibleEnd = true)
                .coerceIn(start, sourceText.length)
            val lineText = sourceText.substring(start, end)
            val ellipsis = if (result.isLineEllipsized(index)) " ellipsized" else ""
            "$index:'$lineText' ${result.getLineRight(index) - result.getLineLeft(index)}px$ellipsis"
        }
        return "bounds=${bounds.width}x${bounds.height}px, layout=${result.size}, " +
            "overflowWidth=${result.didOverflowWidth}, overflowHeight=${result.didOverflowHeight}, " +
            "visualOverflow=${result.hasVisualOverflow}, lines=$lines"
    }

    private fun courseTag(meeting: TimetableMeeting, part: String): String =
        "timetable_course_${meeting.date}_${meeting.startPeriod}_0_$part"

    private fun meeting(
        name: String,
        date: LocalDate,
        startPeriod: Int,
        endPeriod: Int,
        location: String,
    ) = TimetableMeeting(
        courseName = name,
        weekday = date.dayOfWeek.value,
        startPeriod = startPeriod,
        endPeriod = endPeriod,
        periods = (startPeriod..endPeriod).toList(),
        sourcePeriods = (startPeriod..endPeriod).toList(),
        weeks = listOf(1, 2),
        weekLabel = "1–16",
        location = location,
        sectionsSource = "test",
        date = date,
    )

    private fun weekState(weekStart: LocalDate, meetings: List<TimetableMeeting>) =
        TimetableUiState(
            accountSavedUnverified = true,
            connection = TimetableConnection.CONNECTED,
            terms = listOf(
                TimetableTerm(
                    year = "2026-2027",
                    term = "2",
                    startDay = weekStart.minusWeeks(9),
                    totalWeeks = 19,
                    label = "2026-2027 第二学期",
                ),
            ),
            selectedYear = "2026-2027",
            selectedTerm = "2",
            selectedWeek = 10,
            weekDates = (0..6).map { weekStart.plusDays(it.toLong()) },
            meetings = meetings,
            weekState = TimetableWeekState.READY,
        )
}
