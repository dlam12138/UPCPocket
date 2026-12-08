package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.ui.services.ServicesScreen
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "w360dp-h800dp", application = Application::class)
class CalendarEntryUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun `existing calendar pin and services entry open native calendar`() {
        var showHome by mutableStateOf(true)
        var calendarOpened = 0
        var directoryOpened = 0
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalDockClearance provides 0.dp) {
                    if (showHome) HomeScreen(
                        serviceEntries = emptyList(), timetableSections = emptyList(), cardSections = emptyList(),
                        todoSections = emptyList(), sectionHost = object : PluginSectionHost {
                            override fun openSchoolAccountSettings() = Unit
                        }, onOpenRoute = {}, onOpenSettings = {}, onOpenOfficialWeb = { directoryOpened++ },
                        onOpenCalendar = { calendarOpened++ }, pinnedServiceIds = setOf("official.calendar"),
                    ) else ServicesScreen(
                        entries = emptyList(), pinnedServiceIds = setOf("official.calendar"), preferredCampus = null,
                        onTogglePin = {}, onOpenRoute = {}, onOpenOfficialWeb = { directoryOpened++ },
                        onOpenCalendar = { calendarOpened++ },
                    )
                }
            }
        }
        rule.onNodeWithText("校历").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(1, calendarOpened); assertEquals(0, directoryOpened); showHome = false }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextReplacement("校历")
        rule.waitForIdle()
        rule.onNode(hasText("校历") and hasClickAction() and !hasSetTextAction()).assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(2, calendarOpened); assertEquals(0, directoryOpened) }
    }
}
