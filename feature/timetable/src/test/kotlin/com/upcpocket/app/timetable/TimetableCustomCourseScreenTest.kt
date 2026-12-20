package com.upcpocket.app.timetable

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.junit.Assert.assertEquals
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
    private val dates = termWeekDates(term, 8)

    @Test
    fun customCourseSheetValidatesAndSubmitsDraft() {
        var saved: CustomTimetableCourseDraft? = null
        rule.setContent {
            MaterialTheme {
                TimetableCustomCourseSheet(
                    visible = true,
                    editing = null,
                    availableTerms = listOf(term),
                    initialTerm = term,
                    initialWeek = 8,
                    onSave = { saved = it },
                    onDismiss = {},
                )
            }
        }
        val expandSheet = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        if (rule.onAllNodes(expandSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(expandSheet, useUnmergedTree = true).performSemanticsAction(SemanticsActions.Expand)
        }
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
        }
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
        rule.onNodeWithText("删除自建课").performClick()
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
        rule.onNodeWithText("仅自建").assertIsDisplayed()
        rule.onNodeWithText("自建研讨课").assertExists()
    }
}
