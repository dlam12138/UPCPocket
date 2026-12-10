package com.upcpocket.app.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.data.prefs.HomeMottoMode
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class HomeSettingsScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun homeSettingsRoutesAndUpdatesEveryVisiblePreference() {
        val visibilityChanges = mutableListOf<Pair<HomeModuleId, Boolean>>()
        var bannerEnabled: Boolean? = null
        var mottoEnabled: Boolean? = null
        var reorderEnabled: Boolean? = null
        var openedAnniversary = false

        rule.setContent {
            UpcPocketTheme {
                HomeSettingsScreen(
                    prefs = UiPrefs(),
                    onBack = {},
                    onHomeHeroBannerChange = { bannerEnabled = it },
                    onHomeMottoEnabledChange = { mottoEnabled = it },
                    onHomeMottoModeChange = {},
                    onHomeCustomMottoChange = {},
                    onHomeAnniversary = { openedAnniversary = true },
                    onModuleReorderEnabledChange = { reorderEnabled = it },
                    onModuleVisibilityChange = { module, visible ->
                        visibilityChanges.add(module to visible)
                    },
                )
            }
        }

        rule.onNodeWithTag("home_hero_banner_toggle").performScrollTo().performClick()
        rule.onNodeWithText("座右铭").assertIsDisplayed()
        rule.onNodeWithText("随机诗句").assertIsDisplayed()
        rule.onNodeWithText("随节日与季节变化").assertIsDisplayed()
        rule.onNodeWithText("自定义").assertIsDisplayed()
        rule.onNodeWithTag("home_motto_toggle").performScrollTo().performClick()
        rule.onNodeWithTag("home_module_reorder_toggle").performScrollTo().performClick()
        rule.onNodeWithText("首页纪念日").performScrollTo().assertIsDisplayed().performClick()
        HomeModuleId.entries.forEach { module ->
            rule.onNodeWithTag("home_module_visibility_${module.name.lowercase()}")
                .performScrollTo()
                .performClick()
        }
        rule.waitForIdle()

        assertEquals(false, bannerEnabled)
        assertEquals(false, mottoEnabled)
        assertEquals(true, reorderEnabled)
        assertTrue(openedAnniversary)
        assertEquals(HomeModuleId.entries.map { it to false }, visibilityChanges)
    }

    @Test
    fun mottoOptionsExpandWhenEnabledAndSupportCustomMottoInput() {
        var prefs by mutableStateOf(UiPrefs(homeMottoEnabled = false))
        var savedCustomMotto: String? = null

        rule.setContent {
            UpcPocketTheme {
                HomeSettingsScreen(
                    prefs = prefs,
                    onBack = {},
                    onHomeHeroBannerChange = {},
                    onHomeMottoEnabledChange = { prefs = prefs.copy(homeMottoEnabled = it) },
                    onHomeMottoModeChange = { prefs = prefs.copy(homeMottoMode = it) },
                    onHomeCustomMottoChange = {
                        savedCustomMotto = it
                        prefs = prefs.copy(homeCustomMotto = it)
                    },
                    onHomeAnniversary = {},
                    onModuleReorderEnabledChange = {},
                    onModuleVisibilityChange = { _, _ -> },
                )
            }
        }

        rule.onNodeWithTag("home_motto_mode_random_poem").assertDoesNotExist()
        rule.onNodeWithTag("home_motto_mode_custom").assertDoesNotExist()

        rule.onNodeWithTag("home_motto_toggle").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("home_motto_mode_random_poem").assertIsDisplayed().assertIsSelected()
        rule.onNodeWithText("随机诗句").assertIsDisplayed()
        rule.onNodeWithText("随节日与季节变化").assertIsDisplayed()
        rule.onNodeWithTag("home_motto_mode_custom").assertIsDisplayed()
        rule.onNodeWithTag("home_motto_custom_input").assertDoesNotExist()

        rule.onNodeWithTag("home_motto_mode_custom").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("home_motto_mode_custom").assertIsSelected()
        rule.onNodeWithTag("home_motto_custom_input")
            .performScrollTo()
            .performTextInput("  惟真惟实  ")
        rule.onNodeWithTag("home_motto_custom_save").performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(HomeMottoMode.CUSTOM, prefs.homeMottoMode)
        assertEquals("惟真惟实", savedCustomMotto)
        assertEquals("惟真惟实", prefs.homeCustomMotto)
    }

    @Test
    fun delayedMottoEchoesPreserveNewerDraftAndClosingSavesItOnce() {
        var prefs by mutableStateOf(
            UiPrefs(homeMottoEnabled = true, homeMottoMode = HomeMottoMode.CUSTOM, homeCustomMotto = "A"),
        )
        var showScreen by mutableStateOf(true)
        val submissions = mutableListOf<String>()
        rule.setContent {
            UpcPocketTheme {
                if (showScreen) {
                    HomeSettingsScreen(
                        prefs = prefs,
                        onBack = {},
                        onHomeHeroBannerChange = {},
                        onHomeMottoEnabledChange = {},
                        onHomeMottoModeChange = {},
                        onHomeCustomMottoChange = { submissions.add(it) },
                        onHomeAnniversary = {},
                        onModuleReorderEnabledChange = {},
                        onModuleVisibilityChange = { _, _ -> },
                    )
                }
            }
        }

        val input = rule.onNodeWithTag("home_motto_custom_input")
        val save = rule.onNodeWithTag("home_motto_custom_save")
        input.performScrollTo().assertTextEquals("A").performTextReplacement("B")
        save.performScrollTo().performClick()
        input.performScrollTo().performTextReplacement("C")
        rule.runOnIdle { prefs = prefs.copy(homeCustomMotto = "B") }
        input.assertTextEquals("C")
        save.performScrollTo().performClick()
        input.performScrollTo().performTextReplacement("D")
        save.performScrollTo().performClick()
        input.performScrollTo().performTextReplacement("C")
        save.performScrollTo().performClick()
        input.performScrollTo().performTextReplacement("D")
        rule.runOnIdle { prefs = prefs.copy(homeCustomMotto = "C") }
        input.assertTextEquals("D")
        rule.runOnIdle { prefs = prefs.copy(homeCustomMotto = "D") }
        rule.waitForIdle()
        rule.runOnIdle { prefs = prefs.copy(homeCustomMotto = "C") }
        input.assertTextEquals("D")
        rule.runOnIdle { showScreen = false }
        rule.waitForIdle()
        assertEquals(listOf("B", "C", "D", "C", "D"), submissions)
    }

    @Test
    fun controlsStayDisabledUntilPreferencesAreLoaded() {
        rule.setContent {
            UpcPocketTheme {
                HomeSettingsScreen(
                    prefs = null,
                    onBack = {},
                    onHomeHeroBannerChange = {},
                    onHomeMottoEnabledChange = {},
                    onHomeMottoModeChange = {},
                    onHomeCustomMottoChange = {},
                    onHomeAnniversary = {},
                    onModuleReorderEnabledChange = {},
                    onModuleVisibilityChange = { _, _ -> },
                )
            }
        }

        listOf(
            "home_hero_banner_toggle",
            "home_motto_toggle",
            "home_module_reorder_toggle",
            "home_module_visibility_timetable",
            "home_module_visibility_todo",
            "home_module_visibility_services",
            "home_module_visibility_card",
            "home_module_visibility_teaching_week",
        ).forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo().assertIsNotEnabled()
        }
        rule.onNodeWithTag("home_motto_mode_random_poem").assertDoesNotExist()
        rule.onNodeWithTag("home_motto_mode_custom").assertDoesNotExist()
    }
}
