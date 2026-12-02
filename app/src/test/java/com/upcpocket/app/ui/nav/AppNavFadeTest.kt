package com.upcpocket.app.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class AppNavFadeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun swipeThresholdAndDirectionRespectBoundsAndRtl() {
        assertEquals(1, swipeTarget(1, 4, -15f, 20f, false))
        assertEquals(2, swipeTarget(1, 4, -30f, 20f, false))
        assertEquals(0, swipeTarget(1, 4, -30f, 20f, true))
        assertEquals(0, swipeTarget(0, 4, 30f, 20f, false))
    }

    @Test fun rapidSlotChangesUseLatestTarget() {
        val selected = mutableIntStateOf(0)
        var alphas = emptyList<androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>>()
        rule.mainClock.autoAdvance = false
        rule.setContent { alphas = rememberReducedSlotAlphas(selected.intValue, 3) }
        rule.mainClock.advanceTimeBy(32)
        rule.runOnIdle { selected.intValue = 1 }
        rule.mainClock.advanceTimeBy(64)
        rule.runOnIdle { selected.intValue = 2 }
        rule.mainClock.advanceTimeBy(250)
        rule.runOnIdle {
            assertTrue(alphas[0].value < 0.01f)
            assertTrue(alphas[1].value < 0.01f)
            assertTrue(alphas[2].value > 0.99f)
        }
    }

    @Test
    @Config(qualifiers = "w480dp-h800dp")
    fun sceneChangeDoesNotRetainOldSemantics() {
        val scene = mutableStateOf("first")
        var disposals = 0
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                AppNavFade(
                    scene.value, retainScene = true, enabled = true, securityKey = Unit,
                    modifier = Modifier.size(240.dp),
                ) {
                    DisposableEffect(Unit) { onDispose { disposals++ } }
                    Box(Modifier.fillMaxSize().appNavScene(scene.value)) { Text(scene.value) }
                }
            }
        }
        rule.onNodeWithText("first").assertExists()
        rule.mainClock.autoAdvance = false
        fun show(value: String) {
            rule.runOnIdle { scene.value = value }
            repeat(2) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
            }
        }
        show("second")
        rule.onNodeWithText("first").assertDoesNotExist()
        rule.onNodeWithText("second").assertExists()
        show("third")
        rule.onNodeWithText("first").assertDoesNotExist()
        rule.onNodeWithText("second").assertDoesNotExist()
        rule.onNodeWithText("third").assertExists()
        show("first")
        rule.onNodeWithText("first").assertExists()
        rule.onNodeWithText("second").assertDoesNotExist()
        rule.onNodeWithText("third").assertDoesNotExist()
        show("second")
        rule.mainClock.advanceTimeBy(250)
        rule.waitForIdle()
        rule.onNodeWithText("first").assertDoesNotExist()
        rule.onNodeWithText("second").assertExists()
        rule.runOnIdle { assertEquals(0, disposals) }
    }

    @Test fun cancelledHorizontalGestureDoesNotSelectPage() {
        var selected = 1
        rule.setContent {
            Box(Modifier.size(200.dp).testTag("pager").reducedPagerGesture(
                enabled = true, page = { selected }, count = 3, rtl = false,
                onSelect = { selected = it },
            ))
        }
        rule.onNodeWithTag("pager").performTouchInput {
            down(Offset(centerX, centerY))
            moveBy(Offset(-80f, 0f))
            cancel()
        }
        rule.runOnIdle { assertEquals(1, selected) }
    }

    @Test fun gestureUsesLatestSelectionCallback() {
        val generation = mutableIntStateOf(0)
        var called = -1
        rule.setContent {
            val current = generation.intValue
            Box(Modifier.size(200.dp).testTag("pager").reducedPagerGesture(
                enabled = true, page = { 1 }, count = 3, rtl = false,
                onSelect = { called = current },
            ))
        }
        rule.runOnIdle { generation.intValue = 1 }
        rule.onNodeWithTag("pager").performTouchInput {
            down(Offset(centerX, centerY))
            moveBy(Offset(-120f, 0f))
            up()
        }
        rule.runOnIdle { assertEquals(1, called) }
    }
}
