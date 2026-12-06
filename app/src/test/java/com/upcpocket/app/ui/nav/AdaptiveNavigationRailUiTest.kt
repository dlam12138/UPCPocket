package com.upcpocket.app.ui.nav

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.ProvideAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptiveNavigationRailUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val testDestinations = listOf(
        Destination(AppRoutes.HOME, "首页", Icons.Filled.Home, Icons.Outlined.Home, 0),
        Destination("timetable.week", "课表", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, 5),
        Destination(AppRoutes.SERVICES, "服务", Icons.Filled.Apps, Icons.Outlined.Apps, 6),
        Destination("focus", "专注", Icons.Filled.Timer, Icons.Outlined.Timer, 10),
    )

    @Test
    fun tabletWidthSelectsExpandedAndSwitchesTabsViaRail() {
        var resolvedClass: WindowWidthClass? = null
        var resolvedUseRail = false
        var resolvedTwoPane = false

        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT) {
                    ProvideAdaptiveLayoutInfo(Modifier.fillMaxSize()) { adaptive ->
                        resolvedClass = adaptive.widthClass
                        resolvedUseRail = adaptive.useNavigationRail
                        resolvedTwoPane = adaptive.useTwoPaneLayout
                        val pagerState = rememberPagerState(initialPage = 0) { testDestinations.size }
                        val scope = rememberCoroutineScope()
                        Row(Modifier.fillMaxSize()) {
                            AdaptiveNavigationRail(
                                destinations = testDestinations,
                                pagerState = pagerState,
                                dockDark = false,
                                onSelect = { index ->
                                    scope.launch { pagerState.scrollToPage(index) }
                                },
                            )
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.weight(1f).fillMaxSize(),
                            ) { }
                        }
                    }
                }
            }
        }

        rule.waitForIdle()
        assertEquals(WindowWidthClass.EXPANDED, resolvedClass)
        assertTrue(resolvedUseRail)
        assertTrue(resolvedTwoPane)

        rule.onNodeWithTag("adaptive_nav_rail").assertIsDisplayed()
        val railBounds = rule.onNodeWithTag("adaptive_nav_rail").getUnclippedBoundsInRoot()
        val railWidth = railBounds.right - railBounds.left
        assertTrue("Expected compact rail width <= 64.dp, got $railWidth", railWidth <= 64.dp)

        val itemBounds = rule.onNodeWithTag("tab_${AppRoutes.HOME}").getUnclippedBoundsInRoot()
        val itemWidth = itemBounds.right - itemBounds.left
        val itemHeight = itemBounds.bottom - itemBounds.top
        assertTrue("Expected elongated vertical rail item, got ${itemWidth}x$itemHeight", itemHeight > itemWidth)

        testDestinations.forEach { destination ->
            rule.onNodeWithText(destination.label).assertDoesNotExist()
            rule.onNodeWithContentDescription(destination.label).assertExists()
        }

        rule.onNodeWithTag("tab_${AppRoutes.HOME}").assertIsSelected()
        rule.onNodeWithTag("tab_${AppRoutes.SERVICES}").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tab_${AppRoutes.SERVICES}").assertIsSelected()
    }
}
