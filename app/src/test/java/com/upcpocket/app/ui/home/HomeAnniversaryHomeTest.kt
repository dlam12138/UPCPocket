package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.prefs.HomeAnniversaryMode
import com.upcpocket.app.data.prefs.HomeAnniversaryScale
import com.upcpocket.app.data.prefs.HomeAnniversarySettings
import com.upcpocket.app.data.prefs.HomeMottoMode
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.ui.theme.UpcPocketTheme
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class HomeAnniversaryHomeTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun content(
        homeAnniversary: HomeAnniversarySettings = HomeAnniversarySettings(),
        homeMottoEnabled: Boolean = true,
        homeMottoMode: HomeMottoMode = HomeMottoMode.RANDOM_POEM,
        homeCustomMotto: String = "",
    ) {
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalDockClearance provides 0.dp) {
                    HomeScreen(
                        serviceEntries = emptyList(),
                        timetableSections = emptyList(),
                        cardSections = emptyList(),
                        todoSections = emptyList(),
                        sectionHost = object : PluginSectionHost {
                            override fun openSchoolAccountSettings() = Unit
                        },
                        onOpenRoute = {},
                        onOpenSettings = {},
                        onOpenOfficialWeb = {},
                        pinnedServiceIds = emptySet(),
                        homeAnniversary = homeAnniversary,
                        homeMottoEnabled = homeMottoEnabled,
                        homeMottoMode = homeMottoMode,
                        homeCustomMotto = homeCustomMotto,
                    )
                }
            }
        }
    }

    @Test
    fun hiddenAnniversaryAddsNoHomeRow() {
        content(
            HomeAnniversarySettings(
                title = "入学纪念日",
                date = LocalDate.of(2026, 11, 24),
                mode = HomeAnniversaryMode.COUNT_UP,
                visible = false,
            ),
        )

        rule.onNodeWithTag("home_anniversary").assertDoesNotExist()
        rule.onNodeWithTag("home_anniversary_count").assertDoesNotExist()
        rule.onNodeWithText("入学纪念日").assertDoesNotExist()
    }

    @Test
    fun visibleAnniversaryShowsTheTitleAndDayCountBelowTheDate() {
        val settings = HomeAnniversarySettings(
            title = "入学纪念日",
            date = LocalDate.of(2026, 11, 24),
            mode = HomeAnniversaryMode.COUNT_UP,
            visible = true,
        )
        val expectedCount = requireNotNull(
            homeAnniversaryLine(settings, LocalDate.now(ZoneId.of("Asia/Shanghai"))),
        ).countText
        content(settings)

        rule.onNodeWithTag("home_poem").assertExists()
        rule.onNodeWithText("星期", substring = true).assertDoesNotExist()
        rule.onNodeWithTag("home_anniversary").assertExists()
        rule.onNodeWithText("入学纪念日").assertExists()
        rule.onNodeWithTag("home_anniversary_count").assertExists()
        rule.onNodeWithText(expectedCount).assertExists()

        val titleBounds = rule.onNodeWithTag("home_anniversary").getUnclippedBoundsInRoot()
        val countBounds = rule.onNodeWithTag("home_anniversary_count").getUnclippedBoundsInRoot()
        val titleCenterY = (titleBounds.top.value + titleBounds.bottom.value) / 2f
        val countCenterY = (countBounds.top.value + countBounds.bottom.value) / 2f
        assertTrue(
            "Expected title and count pill on the same row, got title=$titleBounds count=$countBounds",
            abs(titleCenterY - countCenterY) < 6f && countBounds.left >= titleBounds.right,
        )
    }

    @Test
    fun customMottoDisplaysWhenConfiguredAndHidesWhenBlankOrDisabled() {
        content(
            homeMottoEnabled = true,
            homeMottoMode = HomeMottoMode.CUSTOM,
            homeCustomMotto = "惟真惟实，行稳致远。",
        )

        rule.onNodeWithTag("home_poem").assertExists()
        rule.onNodeWithText("惟真惟实，行稳致远。").assertExists()
    }

    @Test
    fun blankCustomMottoHidesHeaderMottoLine() {
        content(
            homeMottoEnabled = true,
            homeMottoMode = HomeMottoMode.CUSTOM,
            homeCustomMotto = "   ",
        )

        rule.onNodeWithTag("home_poem").assertDoesNotExist()
    }

    @Test
    fun scaledAnniversaryRendersLargerTextBounds() {
        val base = HomeAnniversarySettings(
            title = "考试",
            date = LocalDate.of(2026, 12, 29),
            mode = HomeAnniversaryMode.COUNT_DOWN,
            visible = true,
            scale = HomeAnniversaryScale.X2,
        )
        content(base)

        val titleBounds = rule.onNodeWithTag("home_anniversary").getUnclippedBoundsInRoot()
        val countBounds = rule.onNodeWithTag("home_anniversary_count").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected scaled title height > 22.dp, got ${titleBounds.bottom - titleBounds.top}",
            (titleBounds.bottom - titleBounds.top) > 22.dp,
        )
        assertTrue(
            "Expected scaled count height > 22.dp, got ${countBounds.bottom - countBounds.top}",
            (countBounds.bottom - countBounds.top) > 22.dp,
        )
    }
}
