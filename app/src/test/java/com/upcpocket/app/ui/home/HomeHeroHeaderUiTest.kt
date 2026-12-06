package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.AdaptiveLayoutInfo
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class HomeHeroHeaderUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `photo banner is shown across all ui styles and retreats when disabled`() {
        var style by mutableStateOf(UiStyle.MATERIAL3)
        var showIllustration by mutableStateOf(true)

        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides style) {
                UpcPocketTheme(uiStyle = style) {
                    HomeHeroHeader(
                        poem = "海天一色，书声琅琅。",
                        period = HomeDayPeriod.MORNING,
                        anniversary = null,
                        showIllustration = showIllustration,
                        onOpenSettings = {},
                        preferredCampus = PreferredCampus.TANGDAOWAN,
                        today = LocalDate.of(2026, 12, 1),
                    )
                }
            }
        }

        UiStyle.entries.forEach { targetStyle ->
            rule.runOnIdle {
                style = targetStyle
                showIllustration = true
            }
            rule.onNodeWithTag("home_upc_banner").assertExists()
            rule.onNodeWithText("早上好").assertExists()
            rule.onNodeWithContentDescription("设置").assertExists()

            rule.runOnIdle {
                showIllustration = false
            }
            rule.onNodeWithTag("home_upc_banner").assertDoesNotExist()
            rule.onNodeWithText("早上好").assertExists()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1024dp-h640dp", application = Application::class)
    fun `tablet header renders full-width wide banner with non-zero height inside verticalScroll`() {
        val tabletAdaptive = AdaptiveLayoutInfo(
            widthDp = 1024.dp,
            heightDp = 640.dp,
            widthClass = WindowWidthClass.EXPANDED,
        )
        rule.setContent {
            CompositionLocalProvider(
                LocalUiStyle provides UiStyle.UPC,
                LocalAdaptiveLayoutInfo provides tabletAdaptive,
            ) {
                UpcPocketTheme(uiStyle = UiStyle.UPC) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        HomeHeroHeader(
                            poem = "海天一色，书声琅琅。",
                            period = HomeDayPeriod.NIGHT,
                            anniversary = null,
                            showIllustration = true,
                            onOpenSettings = {},
                            preferredCampus = PreferredCampus.TANGDAOWAN,
                            today = LocalDate.of(2026, 12, 1),
                        )
                    }
                }
            }
        }

        val bannerBounds = rule.onNodeWithTag("home_upc_banner").getUnclippedBoundsInRoot()
        val bannerWidth = bannerBounds.right - bannerBounds.left
        val bannerHeight = bannerBounds.bottom - bannerBounds.top
        assertTrue("Expected full-width tablet banner, got width=$bannerWidth", bannerWidth >= 1000.dp)
        assertTrue("Expected visible tablet banner height, got height=$bannerHeight", bannerHeight >= 220.dp)
        rule.onNodeWithText("晚上好").assertExists()
        rule.onNodeWithContentDescription("设置").assertExists()
    }
}
