package com.upcpocket.app.timetable

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class TimetableCustomCourseScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val term = UpcBuiltInTimetableTerms.DEFAULT.first()
    private val secondTerm = UpcBuiltInTimetableTerms.DEFAULT[1]
    private val dates = termWeekDates(term, 8)

    @Test
    fun customCourseSheetValidatesAndSubmitsDraft() {
        var saved: CustomTimetableCourseDraft? = null
        rule.setContent {
            MaterialTheme {
                TimetableCustomCourseSheet(
                    visible = true,
                    editing = null,
                    availableTerms = listOf(term, secondTerm),
                    // 故意传入第二学期，确认新建时仍显示 today 所在的真实学期且不可切换。
                    initialTerm = secondTerm,
                    initialWeek = 8,
                    today = LocalDate.parse("2026-12-27"),
                    onSave = { saved = it },
                    onDismiss = {},
                )
            }
        }
        val expandSheet = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        if (rule.onAllNodes(expandSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(expandSheet, useUnmergedTree = true).performSemanticsAction(SemanticsActions.Expand)
        }
        rule.onNodeWithText("添加自定义课程 / 考试").assertIsDisplayed()
        rule.onNodeWithTag("custom_course_term_readonly").assertIsDisplayed()
        rule.onNodeWithText("${term.label}（共 ${term.totalWeeks} 周）").assertIsDisplayed()
        rule.onNodeWithText("1–2").assertDoesNotExist()
        rule.onNodeWithText("3–4").assertDoesNotExist()

        // 周次网格默认折叠，展开后每个数字方块宽度应一致，且可仅选第 19 周。
        rule.onNodeWithTag("custom_course_weeks_grid").assertDoesNotExist()
        rule.onNodeWithText("自选周次").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("custom_course_weeks_toggle")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("custom_course_weeks_grid").assertExists()

        val w1 = rule.onNodeWithTag("custom_course_week_1").performScrollTo().getBoundsInRoot()
        val w10 = rule.onNodeWithTag("custom_course_week_10").performScrollTo().getBoundsInRoot()
        val w19 = rule.onNodeWithTag("custom_course_week_19").performScrollTo().getBoundsInRoot()
        val width1 = (w1.right - w1.left).value
        val width10 = (w10.right - w10.left).value
        val width19 = (w19.right - w19.left).value
        assertTrue("expected equal widths: $width1 vs $width10", abs(width1 - width10) <= 1f)
        assertTrue("expected equal widths: $width1 vs $width19", abs(width1 - width19) <= 1f)

        // 先切到「仅第 17 周」再取消 17 周、只勾选第 19 周。
        rule.onNodeWithText("仅第 17 周").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("custom_course_week_17").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("custom_course_week_19").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        rule.onNodeWithTag("custom_course_weeks_toggle")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("custom_course_weeks_grid").assertDoesNotExist()

        rule.onNodeWithTag("custom_course_name_input").performScrollTo().performTextInput("科研方法论")
        rule.onNodeWithTag("custom_course_location_input").performScrollTo().performTextInput("南教 205")
        rule.waitForIdle()
        rule.onNodeWithTag("custom_course_save_button")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)

        rule.runOnIdle {
            assertEquals("科研方法论", saved?.courseName)
            assertEquals("南教 205", saved?.location)
            assertEquals(term.year, saved?.termYear)
            assertEquals(term.term, saved?.term)
            assertEquals(listOf(19), saved?.weeks)
        }
    }

    @Test
    fun resolveRealCurrentTermHandlesInTermVacationAndPastTerms() {
        val terms = UpcBuiltInTimetableTerms.DEFAULT
        assertEquals("1", resolveRealCurrentTerm(LocalDate.parse("2026-12-27"), terms)?.term)
        assertEquals("2", resolveRealCurrentTerm(LocalDate.parse("2027-02-01"), terms)?.term)
        assertEquals("3", resolveRealCurrentTerm(LocalDate.parse("2027-08-10"), terms)?.term)
    }

    @Test
    fun homeWeekPanelDisplaysHomeworkAndOpensEdit() {
        val anchor = LocalDate.parse("2026-12-27")
        val dueAt = ZonedDateTime.of(2026, 12, 27, 20, 0, 0, 0, TIMETABLE_ZONE)
            .toInstant()
            .toEpochMilli()
        var openedId: String? = null
        val hw = TimetableHomeworkEntry(
            id = "hw-1",
            platformLabel = "课堂派",
            title = "习题三",
            course = "高等数学",
            dueAt = dueAt,
            completed = false,
        )
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = null,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = TimetableAgendaState.Ready(emptyList()),
                    liveNowMinute = 18 * 60,
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                    homework = TimetableHomeworkState.Ready(listOf(hw)),
                    onHomeworkClick = { openedId = it },
                )
            }
        }
        rule.onNodeWithText("习题三").assertIsDisplayed()
        rule.onNodeWithText("作业").assertIsDisplayed()
        rule.onNodeWithTag("home_timetable_homework_hw-1").performClick()
        assertEquals("hw-1", openedId)
    }

    @Test
    fun conflictBannerInvokesDeleteRemoveWeekAndKeepBoth() {
        val conflict = TimetableCourseConflict(
            customCourseId = "c-1",
            customCourseName = "高数补课",
            officialCourseName = "高等数学",
            date = dates[1],
            week = 8,
            weekday = 1,
            startPeriod = 1,
            endPeriod = 2,
            officialStartPeriod = 1,
            officialEndPeriod = 2,
            kind = TimetableConflictKind.DUPLICATE,
            signature = "DUPLICATE|8|1|1-2|高等数学",
        )
        var deletedId: String? = null
        var removed: Pair<String, Int>? = null
        var kept: Pair<String, String>? = null

        rule.setContent {
            MaterialTheme {
                CustomCourseConflictBanner(
                    conflicts = listOf(conflict),
                    onDeleteCourse = { deletedId = it },
                    onRemoveWeek = { id, week -> removed = id to week },
                    onKeepBoth = { id, sig -> kept = id to sig },
                )
            }
        }
        rule.onNodeWithText("疑似重复").assertIsDisplayed()
        rule.onNodeWithText("删除自定义课程").performClick()
        rule.onNodeWithText("仅移除第 8 周").performClick()
        rule.onNodeWithText("保留两者").performClick()

        assertEquals("c-1", deletedId)
        assertEquals("c-1" to 8, removed)
        assertEquals("c-1" to conflict.signature, kept)
    }

    @Test
    fun customOnlyWeekPanelRendersGridWithCustomBadge() {
        val customMeeting = TimetableMeeting(
            courseName = "自建研讨课",
            weekday = 3,
            startPeriod = 1,
            endPeriod = 2,
            periods = listOf(1, 2),
            sourcePeriods = listOf(1, 2),
            weeks = listOf(8),
            weekLabel = "8",
            location = "东廊 101",
            sectionsSource = "custom:c-1",
            date = LocalDate.parse("2026-10-28"),
        )
        val state = TimetableUiState(
            accountSavedUnverified = false,
            connection = TimetableConnection.NOT_CONFIGURED,
            builtInTerms = listOf(term),
            selectedYear = term.year,
            selectedTerm = term.term,
            selectedWeek = 8,
            weekDates = dates,
            meetings = listOf(customMeeting),
            weekState = TimetableWeekState.NOT_QUERIED,
            weekFetchedAtEpochMillis = null,
            hasCustomOnlyWeek = true,
        )
        rule.setContent {
            MaterialTheme {
                WeekPanel(state = state, onCourseClick = {})
            }
        }
        rule.onNodeWithText("仅自定义").assertIsDisplayed()
        rule.onNodeWithText("自建研讨课").assertExists()
    }

    @Test
    fun createChoiceSheetShowsUnifiedOptionsAndDispatchesEachAction() {
        val picked = mutableListOf<String>()
        rule.setContent {
            MaterialTheme {
                TimetableCreateChoiceSheet(
                    visible = true,
                    showTodo = true,
                    showHomework = true,
                    onCustomCourse = { picked += "custom" },
                    onPersonalAgenda = { picked += "agenda" },
                    onTodo = { picked += "todo" },
                    onHomework = { picked += "homework" },
                    onDismiss = { picked += "cancel" },
                )
            }
        }
        val expandSheet = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        if (rule.onAllNodes(expandSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(expandSheet, useUnmergedTree = true).performSemanticsAction(SemanticsActions.Expand)
        }
        rule.onNodeWithText("自定义课程 / 考试").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("个人日程").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("待办事项").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("作业").performScrollTo().assertIsDisplayed()

        rule.onNodeWithTag("timetable_create_custom_course").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("timetable_create_personal_agenda").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("timetable_create_todo").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("timetable_create_homework").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("timetable_create_cancel").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("custom", "agenda", "todo", "homework", "cancel"), picked)
    }

    @Test
    fun createChoiceSheetHidesUnavailableTodoAndHomeworkAndCardOmitsAddWhenNull() {
        rule.setContent {
            MaterialTheme {
                TimetableCreateChoiceSheet(
                    visible = true,
                    showTodo = false,
                    showHomework = false,
                    onCustomCourse = {},
                    onPersonalAgenda = {},
                    onTodo = {},
                    onHomework = {},
                    onDismiss = {},
                )
                TimetablePersonalAgendaCard(
                    state = TimetableAgendaState.Ready(emptyList()),
                    selectedDate = LocalDate.parse("2026-12-27"),
                    nowMinute = null,
                    showShanghaiTime = false,
                    onSelectDate = {},
                    onCreate = null,
                    onEdit = {},
                )
            }
        }
        rule.onNodeWithTag("timetable_create_custom_course").assertExists()
        rule.onNodeWithTag("timetable_create_personal_agenda").assertExists()
        rule.onNodeWithTag("timetable_create_todo").assertDoesNotExist()
        rule.onNodeWithTag("timetable_create_homework").assertDoesNotExist()
        rule.onNodeWithTag("timetable_agenda_add").assertDoesNotExist()
    }
}
