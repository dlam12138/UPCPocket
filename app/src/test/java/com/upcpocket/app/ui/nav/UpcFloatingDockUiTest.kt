package com.upcpocket.app.ui.nav

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class UpcFloatingDockUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val testDestinations = listOf(
        Destination(
            route = AppRoutes.HOME,
            label = "首页",
            icon = Icons.Filled.Home,
            outlinedIcon = Icons.Outlined.Home,
            order = 0,
        ),
        Destination(
            route = "timetable.week",
            label = "课表",
            icon = Icons.Filled.CalendarMonth,
            outlinedIcon = Icons.Outlined.CalendarMonth,
            order = 1,
        ),
        Destination(
            route = AppRoutes.SERVICES,
            label = "服务",
            icon = Icons.Filled.GridView,
            outlinedIcon = Icons.Outlined.GridView,
            order = 2,
        ),
        Destination(
            route = "focus",
            label = "专注",
            icon = Icons.Filled.Timer,
            outlinedIcon = Icons.Outlined.Timer,
            order = 3,
        ),
    )

    @Test
    fun `upc floating dock renders tabs switches selection and exposes accessibility descriptions`() {
        var dark by mutableStateOf(false)
        val selectedCallbacks = mutableListOf<Int>()

        rule.setContent {
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            val scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme(
                    darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT,
                    uiStyle = UiStyle.UPC,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(testDestinations[page].route)
                            }
                        }
                        FloatingDock(
                            destinations = testDestinations,
                            pagerState = pagerState,
                            dockDark = dark,
                            onSelect = { index ->
                                selectedCallbacks += index
                                scope.launch { pagerState.scrollToPage(index) }
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }

        listOf(false, true).forEach { isDark ->
            rule.runOnIdle { dark = isDark }
            rule.onNodeWithTag("floating_dock").assertIsDisplayed()

            testDestinations.forEach { destination ->
                rule.onNodeWithTag("tab_${destination.route}")
                    .assertIsDisplayed()
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                rule.onNodeWithContentDescription(destination.label).assertIsDisplayed()
            }

            selectedCallbacks.clear()
            listOf(1, 2, 3, 0).forEach { targetIndex ->
                val target = testDestinations[targetIndex]
                rule.onNodeWithTag("tab_${target.route}").performClick()
                rule.waitForIdle()

                testDestinations.forEachIndexed { index, destination ->
                    val node = rule.onNodeWithTag("tab_${destination.route}")
                    if (index == targetIndex) {
                        node.assertIsSelected()
                    } else {
                        node.assertIsNotSelected()
                    }
                }
            }
            assertEquals(listOf(1, 2, 3, 0), selectedCallbacks)
        }
    }
}
