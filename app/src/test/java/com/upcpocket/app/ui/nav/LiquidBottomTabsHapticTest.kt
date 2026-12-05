package com.upcpocket.app.ui.nav

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.upcpocket.app.ui.nav.kyant.LiquidBottomTab
import com.upcpocket.app.ui.nav.kyant.LiquidBottomTabs
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiquidBottomTabsHapticTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun dragAcrossSlotsTicksOnEachTransitionAndNavigatesOnceOnRelease() {
        val ticks = mutableListOf<HapticFeedbackType>()
        val navigations = mutableListOf<Int>()
        val haptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

        rule.setContent {
            var selected by androidx.compose.runtime.remember { mutableIntStateOf(0) }
            CompositionLocalProvider(LocalHapticFeedback provides haptic) {
                UpcPocketTheme {
                    val backdrop = rememberLayerBackdrop()
                    LiquidBottomTabs(
                        selectedIndex = { selected },
                        onTabSelected = { index -> navigations += index; selected = index },
                        backdrop = backdrop,
                        tabsCount = 3,
                        commaGlass = true,
                        modifier = Modifier.width(300.dp).height(56.dp).testTag("liquid_dock"),
                    ) {
                        repeat(3) { index ->
                            LiquidBottomTab(
                                selected = selected == index,
                                onClick = { navigations += index; selected = index },
                            ) { Text("Tab $index") }
                        }
                    }
                }
            }
        }

        val dock = rule.onNodeWithTag("liquid_dock")
        dock.performTouchInput {
            down(Offset(width / 6f, centerY))
            moveTo(Offset(width / 2f, centerY), delayMillis = 200)
            moveTo(Offset(width * 5f / 6f, centerY), delayMillis = 200)
            moveTo(Offset(width / 2f, centerY), delayMillis = 200)
        }
        rule.runOnIdle {
            assertEquals(List(3) { HapticFeedbackType.SegmentTick }, ticks)
            assertEquals(emptyList<Int>(), navigations)
        }
        dock.performTouchInput { up() }
        rule.runOnIdle {
            assertEquals(List(3) { HapticFeedbackType.SegmentTick }, ticks)
            assertEquals(listOf(1), navigations)
        }

        // A regular tap on the selected slot does not emit a drag tick.
        dock.performTouchInput { click(Offset(width / 2f, centerY)) }
        rule.runOnIdle {
            assertEquals(List(3) { HapticFeedbackType.SegmentTick }, ticks)
        }

        // Return to the first slot, then cross two slot boundaries in one move event.
        dock.performTouchInput { click(Offset(width / 6f, centerY)) }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(0, navigations.last())
            assertEquals(List(3) { HapticFeedbackType.SegmentTick }, ticks)
            ticks.clear()
            navigations.clear()
        }
        dock.performTouchInput {
            down(Offset(width / 6f, centerY))
            moveTo(Offset(width / 6f + width / 12f, centerY), delayMillis = 200)
            moveTo(Offset(width * 5f / 6f, centerY), delayMillis = 200)
        }
        rule.runOnIdle {
            assertEquals(List(2) { HapticFeedbackType.SegmentTick }, ticks)
            assertEquals(emptyList<Int>(), navigations)
        }
        dock.performTouchInput { up() }
        rule.runOnIdle {
            assertEquals(List(2) { HapticFeedbackType.SegmentTick }, ticks)
            assertEquals(listOf(2), navigations)
        }
    }
}
