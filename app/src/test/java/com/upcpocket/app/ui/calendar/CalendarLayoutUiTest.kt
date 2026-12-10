package com.upcpocket.app.ui.calendar

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "w360dp-h800dp", application = Application::class)
class CalendarLayoutUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun datesAreSquareAlignedWithTheirWeekAndExposeAllEvents() {
        rule.setContent { UpcPocketTheme { CalendarScreen(onBack = {}) } }

        rule.onAllNodes(hasText("第一学期") and hasClickAction()).onFirst().performClick()
        val week = rule.onNodeWithText("1周").fetchSemanticsNode().boundsInRoot
        val weekdays = listOf("日", "一", "二", "三", "四", "五", "六")
        weekdays.forEachIndexed { index, name ->
            val date = "2026年9月${6 + index}日"
            val cell = rule.onNodeWithContentDescription(date, substring = true)
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            val heading = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot
            assertEquals(cell.width, cell.height, 1f)
            assertEquals(week.center.y, cell.center.y, 1f)
            assertEquals(heading.center.x, cell.center.x, 1f)
        }

        val selected = rule.onNodeWithContentDescription("2026年9月6日", substring = true)
            .assertIsSelected().fetchSemanticsNode()
        val events = listOf("2023–2025级学生报到", "2026级本科生报到、军训", "2026级研究生报到、入学教育")
        val description = selected.config[SemanticsProperties.ContentDescription].joinToString()
        val eventBoxes = events.map { title ->
            assertTrue(title in description)
            rule.onNode(hasText(title) and !hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        eventBoxes.zipWithNext().forEach { (first, next) -> assertTrue(first.bottom < next.top) }
    }
}
