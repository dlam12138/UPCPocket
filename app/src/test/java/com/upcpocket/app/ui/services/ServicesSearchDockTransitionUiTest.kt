package com.upcpocket.app.ui.services

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.theme.UpcPocketTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class ServicesSearchDockTransitionUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `search field renders immediately before page becomes active and activates cleanly`() {
        var pageActive by mutableStateOf(false)

        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(
                    LocalDockClearance provides 0.dp,
                    LocalPluginPageActive provides pageActive,
                ) {
                    ServicesScreen(
                        entries = emptyList(),
                        pinnedServiceIds = emptySet(),
                        onTogglePin = {},
                        onOpenRoute = {},
                        onOpenOfficialWeb = {},
                    )
                }
            }
        }

        rule.waitForIdle()
        rule.onNodeWithText("搜索服务").assertIsDisplayed()
        val fieldBounds = rule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        assertTrue(
            "Expected unclipped search field width even while inactive, got ${fieldBounds.right - fieldBounds.left}",
            fieldBounds.right - fieldBounds.left >= 180.dp,
        )

        rule.runOnIdle { pageActive = true }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("取消").assertIsDisplayed()
    }

    @Test
    fun `search field is already positioned at full width while HorizontalPager slides to Services`() {
        var startSlide: (() -> Unit)? = null
        var pagerSettledOnServices = true

        rule.setContent {
            UpcPocketTheme {
                val pagerState = rememberPagerState(initialPage = 0) { 2 }
                val scope = rememberCoroutineScope()
                startSlide = {
                    scope.launch {
                        pagerState.animateScrollToPage(1)
                    }
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                ) { page ->
                    val active by remember(pagerState, page) {
                        derivedStateOf { pagerState.settledPage == page }
                    }
                    if (page == 1) {
                        pagerSettledOnServices = active
                    }
                    CompositionLocalProvider(
                        LocalDockClearance provides 0.dp,
                        LocalPluginPageActive provides active,
                    ) {
                        if (page == 0) {
                            Box(Modifier.fillMaxSize())
                        } else {
                            ServicesScreen(
                                entries = emptyList(),
                                pinnedServiceIds = emptySet(),
                                onTogglePin = {},
                                onOpenRoute = {},
                                onOpenOfficialWeb = {},
                            )
                        }
                    }
                }
            }
        }

        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { startSlide?.invoke() }
        rule.mainClock.advanceTimeBy(120L)

        assertFalse("Services page should still be mid-transition before settling", pagerSettledOnServices)
        val fieldBounds = rule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        assertTrue(
            "Expected full-width search field mid-slide, got ${fieldBounds.right - fieldBounds.left}",
            fieldBounds.right - fieldBounds.left >= 180.dp,
        )

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(pagerSettledOnServices)
        rule.onNodeWithText("搜索服务").assertIsDisplayed()
    }
}
