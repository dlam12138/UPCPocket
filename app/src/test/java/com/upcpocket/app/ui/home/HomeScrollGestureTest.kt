package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.ui.nav.isPagerPageActive
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 从首页顶部或底部继续向外拖动，再反向滑回时，列表应继续滚动。
 * Robolectric 不渲染 Android 12+ 的硬件拉伸，
 * 这里只跟踪 ScrollState 的语义滚动范围，不冒充真机伸展验收。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class HomeScrollGestureTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `reverse scroll moves away from either home boundary`() {
        val entries = (1..24).map { index ->
            PluginEntry(
                entryId = UiEntryId.parse("power.service$index"),
                pluginId = PluginId.parse("power"),
                surface = UiSurface.HOME_SERVICES,
                order = index,
                title = "快捷入口 $index",
                subtitle = "离线测试",
                icon = UiIcon.ELECTRICITY,
                route = null,
                category = UiCategory.LIFE,
            )
        }
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalDockClearance provides 0.dp) {
                    HomeScreen(
                        serviceEntries = entries,
                        timetableSections = emptyList(),
                        cardSections = emptyList(),
                        todoSections = emptyList(),
                        sectionHost = object : PluginSectionHost {
                            override fun openSchoolAccountSettings() = Unit
                        },
                        onOpenRoute = {},
                        onOpenSettings = {},
                        onOpenOfficialWeb = {},
                        pinnedServiceIds = entries.map { it.entryId.value }.toSet(),
                    )
                }
            }
        }

        val scrollNode = rule.onNode(hasScrollAction())
        fun scrollRange() = scrollNode.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        fun scrollValue() = scrollRange().value()

        assertEquals(0f, scrollValue(), 0.5f)

        scrollNode.performTouchInput {
            swipeUp(startY = bottom - 8f, endY = top + 8f, durationMillis = 120)
        }
        rule.waitForIdle()
        assertTrue("普通上滑应能滚动首页", scrollValue() > 0f)

        scrollNode.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -2_000f) }
        rule.waitForIdle()
        assertEquals(0f, scrollValue(), 0.5f)

        scrollNode.performTouchInput {
            swipeDown(startY = top + 8f, endY = bottom - 8f, durationMillis = 40)
        }
        scrollNode.performTouchInput {
            swipeUp(startY = bottom - 8f, endY = top + 8f, durationMillis = 120)
        }
        rule.waitForIdle()
        assertTrue("顶部快速下拉后反向上滑应恢复滚动", scrollValue() > 0f)

        val scrollEnd = scrollRange().maxValue()
        scrollNode.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scrollEnd) }
        rule.waitForIdle()
        assertEquals(scrollEnd, scrollValue(), 0.5f)

        scrollNode.performTouchInput {
            swipeUp(startY = bottom - 8f, endY = top + 8f, durationMillis = 40)
        }
        scrollNode.performTouchInput {
            swipeDown(startY = top + 8f, endY = bottom - 8f, durationMillis = 120)
        }
        rule.waitForIdle()
        assertTrue("底部快速上滑后反向下滑应恢复滚动", scrollValue() < scrollEnd)
    }

    @Test
    fun `angled home scroll inside pager keeps home active and preloaded page inactive`() {
        val entries = (1..24).map { index ->
            PluginEntry(
                entryId = UiEntryId.parse("power.service$index"),
                pluginId = PluginId.parse("power"),
                surface = UiSurface.HOME_SERVICES,
                order = index,
                title = "快捷入口 $index",
                subtitle = "离线测试",
                icon = UiIcon.ELECTRICITY,
                route = null,
                category = UiCategory.LIFE,
            )
        }
        val homeActiveTransitions = mutableListOf<Boolean>()
        val secondPageActiveTransitions = mutableListOf<Boolean>()

        rule.setContent {
            UpcPocketTheme {
                val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
                CompositionLocalProvider(LocalDockClearance provides 0.dp) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize().testTag("home_pager"),
                        beyondViewportPageCount = 1,
                        overscrollEffect = null,
                    ) { page ->
                        val active by remember(pagerState, page) {
                            derivedStateOf { isPagerPageActive(pagerState, page) }
                        }
                        if (page == 0) {
                            if (homeActiveTransitions.lastOrNull() != active) {
                                homeActiveTransitions += active
                            }
                        } else {
                            if (secondPageActiveTransitions.lastOrNull() != active) {
                                secondPageActiveTransitions += active
                            }
                        }
                        CompositionLocalProvider(LocalPluginPageActive provides active) {
                            if (page == 0) {
                                HomeScreen(
                                    serviceEntries = entries,
                                    timetableSections = emptyList(),
                                    cardSections = emptyList(),
                                    todoSections = emptyList(),
                                    sectionHost = object : PluginSectionHost {
                                        override fun openSchoolAccountSettings() = Unit
                                    },
                                    onOpenRoute = {},
                                    onOpenSettings = {},
                                    onOpenOfficialWeb = {},
                                    pinnedServiceIds = entries.map { it.entryId.value }.toSet(),
                                )
                            } else {
                                Box(Modifier.fillMaxSize()) {
                                    Text("第二页")
                                }
                            }
                        }
                    }
                }
            }
        }

        rule.waitForIdle()
        assertEquals(listOf(true), homeActiveTransitions)
        assertEquals(listOf(false), secondPageActiveTransitions)

        // 模拟拇指带轻微横向角度的下滑/上滑与回弹，首页不应短暂失活。
        rule.onNodeWithTag("home_pager").performTouchInput {
            swipe(
                start = Offset(centerX, bottom - 40f),
                end = Offset(centerX - 36f, top + 80f),
                durationMillis = 180,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithTag("home_pager").performTouchInput {
            swipe(
                start = Offset(centerX, centerY),
                end = Offset(centerX + 48f, centerY + 240f),
                durationMillis = 180,
            )
        }
        rule.waitForIdle()
        assertEquals("首页未切页时不应闪断活动态", listOf(true), homeActiveTransitions)
        assertEquals("预加载页未落页前应保持非活动", listOf(false), secondPageActiveTransitions)

        // 真正左滑切到第二页并稳定落页后，活动态才切换。
        rule.onNodeWithTag("home_pager").performTouchInput {
            swipeLeft(startX = right - 12f, endX = left + 12f, durationMillis = 160)
        }
        rule.waitForIdle()
        assertFalse(homeActiveTransitions.last())
        assertTrue(secondPageActiveTransitions.last())
    }
}
