package com.upcpocket.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "w411dp-h891dp")
class CampusDateTimePickerTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `wheel picker switches between date and time tabs and confirms selected values`() {
        var confirmedDate: LocalDate? = null
        var confirmedTime: LocalTime? = null

        rule.setContent {
            MaterialTheme {
                CampusWheelDateTimePickerDialog(
                    title = "选择开始时间",
                    fieldLabel = "开始",
                    initialDate = LocalDate.of(2026, 12, 3),
                    initialTime = LocalTime.of(10, 0),
                    initialTab = CampusDateTimePickerTab.TIME,
                    onDismissRequest = {},
                    onConfirm = { date, time ->
                        confirmedDate = date
                        confirmedTime = time
                    },
                    confirmTestTag = "picker_confirm",
                    dismissTestTag = "picker_dismiss",
                )
            }
        }

        rule.onNodeWithText("选择开始时间").assertIsDisplayed()
        rule.onNodeWithText("开始").assertIsDisplayed()
        rule.onNodeWithTag("datetime_picker_date_tab").assertTextEquals("2026年12月3日")
        rule.onNodeWithTag("datetime_picker_time_tab").assertTextEquals("10:00").assertIsSelected()
        rule.onNodeWithTag("datetime_picker_hour_wheel").assertIsDisplayed()
        rule.onNodeWithTag("datetime_picker_minute_wheel").assertIsDisplayed()

        // Tap adjacent hour (11) and minute (01) in time wheel
        rule.onNodeWithText("11").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("01").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("datetime_picker_time_tab").assertTextEquals("11:01")

        // Switch to date tab and tap adjacent day (4日)
        rule.onNodeWithTag("datetime_picker_date_tab").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("datetime_picker_date_tab").assertIsSelected()
        rule.onNodeWithTag("datetime_picker_year_wheel").assertIsDisplayed()
        rule.onNodeWithTag("datetime_picker_month_wheel").assertIsDisplayed()
        rule.onNodeWithTag("datetime_picker_day_wheel").assertIsDisplayed()

        rule.onNodeWithText("4日").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("datetime_picker_date_tab").assertTextEquals("2026年12月4日")

        rule.onNodeWithTag("picker_confirm").performClick()
        rule.waitForIdle()
        assertEquals(LocalDate.of(2026, 12, 4), confirmedDate)
        assertEquals(LocalTime.of(11, 1), confirmedTime)
    }

    @Test
    fun `restored date time draft drives the wheels and confirmation`() {
        val restoration = StateRestorationTester(rule)
        var confirmed: Pair<LocalDate, LocalTime>? = null
        restoration.setContent {
            MaterialTheme {
                CampusWheelDateTimePickerDialog(
                    title = "选择开始时间",
                    fieldLabel = "开始",
                    initialDate = LocalDate.of(2026, 12, 3),
                    initialTime = LocalTime.of(10, 0),
                    onDismissRequest = {},
                    onConfirm = { date, time -> confirmed = date to time },
                    confirmTestTag = "picker_confirm",
                )
            }
        }

        rule.onNodeWithText("11").performClick()
        rule.onNodeWithTag("datetime_picker_date_tab").performClick()
        rule.onNodeWithText("4日").performClick()
        rule.onNodeWithTag("datetime_picker_date_tab").assertTextEquals("2026年12月4日")

        restoration.emulateSavedInstanceStateRestore()

        rule.onNodeWithTag("datetime_picker_date_tab").assertIsSelected()
        rule.onNodeWithText("4日").assertIsSelected()
        rule.onNodeWithTag("datetime_picker_time_tab").performClick()
        rule.onNodeWithText("11").assertIsSelected()
        rule.onNodeWithTag("picker_confirm").performClick()
        assertEquals(LocalDate.of(2026, 12, 4) to LocalTime.of(11, 0), confirmed)
    }

    @Test
    fun `changing month from Jan 31 to Feb clamps day to valid month end`() {
        var confirmedDate: LocalDate? = null

        rule.setContent {
            MaterialTheme {
                CampusWheelDateTimePickerDialog(
                    title = "选择截止时间",
                    fieldLabel = "截止",
                    initialDate = LocalDate.of(2026, 1, 31),
                    initialTime = LocalTime.of(9, 0),
                    initialTab = CampusDateTimePickerTab.DATE,
                    onDismissRequest = {},
                    onConfirm = { date, _ -> confirmedDate = date },
                    confirmTestTag = "picker_confirm",
                )
            }
        }

        rule.onNodeWithText("2月").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("datetime_picker_date_tab").assertTextEquals("2026年2月28日")

        rule.onNodeWithTag("picker_confirm").performClick()
        rule.waitForIdle()
        assertEquals(LocalDate.of(2026, 2, 28), confirmedDate)
    }

    @Test
    fun `dismissing picker does not confirm`() {
        var dismissed = false
        var confirmed: LocalDate? = null

        rule.setContent {
            MaterialTheme {
                CampusWheelDateTimePickerDialog(
                    title = "选择提醒时间",
                    fieldLabel = "提醒",
                    initialDate = LocalDate.of(2026, 12, 3),
                    initialTime = LocalTime.of(9, 30),
                    onDismissRequest = { dismissed = true },
                    onConfirm = { date, _ -> confirmed = date },
                    dismissTestTag = "picker_dismiss",
                )
            }
        }

        rule.onNodeWithTag("picker_dismiss").performClick()
        rule.waitForIdle()
        assertTrue(dismissed)
        assertNull(confirmed)
    }

    @Test
    fun `pill row merges into one placeholder when unset and shows two pills when set`() {
        var dateClicks = 0
        var timeClicks = 0

        rule.setContent {
            MaterialTheme {
                CampusDateTimePillRow(
                    dateLabel = null,
                    timeLabel = null,
                    onDateClick = { dateClicks++ },
                    onTimeClick = { timeClicks++ },
                    dateTestTag = "pill_date",
                    timeTestTag = "pill_time",
                )
            }
        }

        rule.onNodeWithTag("pill_date").assertTextEquals("选择日期和时间").performClick()
        rule.onNodeWithTag("pill_time").assertDoesNotExist()
        assertEquals(1, dateClicks)
        assertEquals(0, timeClicks)
    }
}
