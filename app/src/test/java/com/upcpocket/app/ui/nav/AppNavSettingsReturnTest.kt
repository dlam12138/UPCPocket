package com.upcpocket.app.ui.nav

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.ui.components.CampusSharedLayout
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.settings.SettingsScreen
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp")
class AppNavSettingsReturnTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun returningFromSettingsToHomeAnimatesPageDockAndPredictiveBack() {
        val destinations = listOf(
            Destination(
                route = AppRoutes.HOME,
                label = "首页",
                icon = Icons.Filled.Home,
                outlinedIcon = Icons.Outlined.Home,
                order = 0,
            ),
        )
        val sectionHost = object : PluginSectionHost {
            override fun openSchoolAccountSettings() = Unit
            override fun open(route: PluginRouteId) = Unit
        }
        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme {
                    GlassEnvironment {
                        val navController = rememberNavController()
                        val entry by navController.currentBackStackEntryAsState()
                        val onMain = entry?.destination?.route == "main"
                        val pagerState = rememberPagerState(pageCount = { destinations.size })
                        Box(Modifier.fillMaxSize()) {
                            CampusSharedLayout(Modifier.fillMaxSize()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = "main",
                                    modifier = Modifier.fillMaxSize(),
                                    enterTransition = { mainDefaultEnterTransition(1) },
                                    exitTransition = { mainDefaultExitTransition(1) },
                                    popEnterTransition = { mainDefaultPopEnterTransition(1) },
                                    popExitTransition = { mainDefaultPopExitTransition(1) },
                                ) {
                                    composable("main") {
                                        HorizontalPager(
                                            state = pagerState,
                                            modifier = Modifier.fillMaxSize(),
                                        ) {
                                            Box(Modifier.fillMaxSize()) {
                                                Text(
                                                    "HOME_TITLE",
                                                    modifier = Modifier.align(Alignment.Center),
                                                )
                                                androidx.compose.material3.Button(
                                                    onClick = { navController.navigate(AppRoutes.SETTINGS) },
                                                    modifier = Modifier.align(Alignment.TopEnd),
                                                ) {
                                                    Text("打开设置")
                                                }
                                            }
                                        }
                                    }
                                    composable(AppRoutes.SETTINGS) {
                                        SettingsScreen(
                                            accountState = remember { SchoolAccountState() },
                                            schoolSections = emptyList(),
                                            sectionHost = sectionHost,
                                            onBack = { navController.popBackStack() },
                                            onOpenAccount = {},
                                            onOpenAppearance = {},
                                            onOpenWidgets = {},
                                            onOpenOfficialWeb = {},
                                            onOpenAbout = {},
                                        )
                                    }
                                }
                            }
                            AnimatedVisibility(
                                visible = onMain,
                                enter = floatingDockEnterTransition(reducedMotion = false),
                                exit = floatingDockExitTransition(reducedMotion = false),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                FloatingDock(
                                    destinations = destinations,
                                    pagerState = pagerState,
                                    dockTarget = null,
                                    dockDark = false,
                                    onSelect = { _, _ -> },
                                )
                            }
                        }
                    }
                }
            }
        }

        rule.onNodeWithTag("floating_dock").assertIsDisplayed()

        // Open Settings: floating dock should animate out rather than vanishing in 0ms.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("打开设置").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        assertTrue(
            "Floating dock should still be present during its exit animation",
            rule.onAllNodesWithTag("floating_dock", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        assertTrue(
            "Floating dock should be removed after exit animation finishes",
            rule.onAllNodesWithTag("floating_dock", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        )

        // Predictive back mid-gesture should reveal Home while visibly sliding Settings right.
        val startEvent = BackEventCompat(0f, 0f, 0.1f, BackEventCompat.EDGE_LEFT)
        val midEvent = BackEventCompat(10f, 0f, 0.5f, BackEventCompat.EDGE_LEFT)
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.dispatchOnBackStarted(startEvent)
            rule.activity.onBackPressedDispatcher.dispatchOnBackProgressed(midEvent)
        }
        repeat(4) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
        val midSettingsX = rule.onAllNodesWithText("学校账号", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .firstOrNull()
            ?.boundsInRoot
            ?.left ?: Float.NaN
        assertTrue(
            "Predictive back should slide Settings visibly right from 84px, got $midSettingsX",
            midSettingsX > 130f,
        )
        assertTrue(
            "Predictive back should reveal Home underneath",
            rule.onAllNodesWithText("HOME_TITLE", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )

        // Cancel predictive back and verify Settings returns cleanly.
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled()
        }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        val restoredSettingsX = rule.onAllNodesWithText("学校账号", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .first()
            .boundsInRoot
            .left

        // Tap top-bar Back: Settings should animate out, Home should slide in, and dock should slide up.
        rule.onNodeWithContentDescription("返回").performClick()
        val settingsXs = mutableListOf<Float>()
        val homeXs = mutableListOf<Float>()
        val dockYs = mutableListOf<Float>()
        repeat(20) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            settingsXs += rule.onAllNodesWithText("学校账号", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.boundsInRoot
                ?.left ?: Float.NaN
            homeXs += rule.onAllNodesWithText("HOME_TITLE", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.boundsInRoot
                ?.left ?: Float.NaN
            dockYs += rule.onAllNodesWithTag("floating_dock", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.boundsInRoot
                ?.top ?: Float.NaN
        }

        val visibleSettingsXs = settingsXs.filter { !it.isNaN() }
        assertTrue(
            "Expected Settings popExit slide travel > 80px from $restoredSettingsX, got $settingsXs",
            visibleSettingsXs.size >= 4 && (visibleSettingsXs.max() - restoredSettingsX) > 80f,
        )
        val visibleHomeXs = homeXs.filter { !it.isNaN() }
        assertTrue(
            "Expected Home popEnter slide in from left, got $homeXs",
            visibleHomeXs.size >= 4 && visibleHomeXs.first() < visibleHomeXs.last(),
        )
        val visibleDockYs = dockYs.filter { !it.isNaN() }
        assertTrue(
            "Expected floating dock to animate upward when returning to Home, got $dockYs",
            visibleDockYs.isNotEmpty() && visibleDockYs.first() > visibleDockYs.last(),
        )

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithTag("floating_dock").assertIsDisplayed()
    }
}
