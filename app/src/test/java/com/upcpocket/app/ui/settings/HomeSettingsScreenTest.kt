package com.upcpocket.app.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.prefs.HomeModuleId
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
        var poemEnabled: Boolean? = null
        var reorderEnabled: Boolean? = null
        var openedAnniversary = false

        rule.setContent {
            UpcPocketTheme {
                HomeSettingsScreen(
                    prefs = UiPrefs(),
                    onBack = {},
                    onHomeHeroBannerChange = { bannerEnabled = it },
                    onHomePoemChange = { poemEnabled = it },
                    onHomeAnniversary = { openedAnniversary = true },
                    onModuleReorderEnabledChange = { reorderEnabled = it },
                    onModuleVisibilityChange = { module, visible ->
                        visibilityChanges.add(module to visible)
                    },
                )
            }
        }

        rule.onNodeWithTag("home_hero_banner_toggle").performScrollTo().performClick()
        rule.onNodeWithTag("home_poem_toggle").performScrollTo().performClick()
        rule.onNodeWithTag("home_module_reorder_toggle").performScrollTo().performClick()
        rule.onNodeWithText("首页纪念日").performScrollTo().assertIsDisplayed().performClick()
        HomeModuleId.entries.forEach { module ->
            rule.onNodeWithTag("home_module_visibility_${module.name.lowercase()}")
                .performScrollTo()
                .performClick()
        }
        rule.waitForIdle()

        assertEquals(false, bannerEnabled)
        assertEquals(false, poemEnabled)
        assertEquals(true, reorderEnabled)
        assertTrue(openedAnniversary)
        assertEquals(HomeModuleId.entries.map { it to false }, visibilityChanges)
    }

    @Test
    fun controlsStayDisabledUntilPreferencesAreLoaded() {
        rule.setContent {
            UpcPocketTheme {
                HomeSettingsScreen(
                    prefs = null,
                    onBack = {},
                    onHomeHeroBannerChange = {},
                    onHomePoemChange = {},
                    onHomeAnniversary = {},
                    onModuleReorderEnabledChange = {},
                    onModuleVisibilityChange = { _, _ -> },
                )
            }
        }

        listOf(
            "home_hero_banner_toggle",
            "home_poem_toggle",
            "home_module_reorder_toggle",
            "home_module_visibility_timetable",
            "home_module_visibility_todo",
            "home_module_visibility_services",
            "home_module_visibility_card",
        ).forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo().assertIsNotEnabled()
        }
    }
}
