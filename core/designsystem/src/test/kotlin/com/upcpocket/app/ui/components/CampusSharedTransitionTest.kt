package com.upcpocket.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class CampusSharedTransitionTest {
    @Test fun originsTrackIndependentEntries() {
        val origins = CampusSharedOrigins()
        val first = Any()
        val second = Any()
        origins.update(first, "home", true)
        origins.update(second, "home", true)
        origins.remove(first)
        assertTrue(origins.isVisible("home"))
        origins.update(second, "home", false)
        assertFalse(origins.isVisible("home"))
    }

    @Test fun durationIsPositiveForBothWindowSizes() {
        assertEquals(480, CampusSharedMotion.durationMillis(false))
        assertEquals(320, CampusSharedMotion.durationMillis(true))
    }

    @Test fun contentHandoffHasDistinctExitAndEnterWindows() {
        assertEquals(0f, campusSharedEnterAlpha(.5f), .0001f)
        assertEquals(1f, campusSharedEnterAlpha(1f), .0001f)
        assertEquals(0f, campusSharedExitAlpha(.7f), .0001f)
        assertEquals(1f, campusSharedExitAlpha(1f), .0001f)
    }

    @Test fun seekFractionInvertsDrawerEasing() {
        listOf(0f, .25f, .5f, .75f, 1f).forEach { position ->
            assertEquals(position, CampusMotion.EaseDrawer.transform(campusSharedSeekFraction(position)), .001f)
        }
    }

    @Test fun titleScaleIsUniformAndFitsBothBounds() {
        assertEquals(.5f, campusSharedTitleScale(200, 40, 100, 30), .0001f)
        assertEquals(.5f, campusSharedTitleScale(100, 40, 100, 20), .0001f)
        assertEquals(1f, campusSharedTitleScale(0, 40, 100, 20), .0001f)
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CampusSharedTransitionLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun reactivatingTheTitleLeavesFocusOnTheCurrentControl() {
        val active = mutableStateOf(true)
        lateinit var control: FocusRequester
        rule.setContent {
            control = remember { FocusRequester() }
            Column {
                Box(Modifier.size(48.dp).testTag("title").campusSharedTitleFocus(active.value))
                Box(Modifier.size(48.dp).testTag("control").focusRequester(control).focusable())
            }
        }
        rule.onNodeWithTag("title").assertIsFocused()
        rule.runOnIdle {
            assertTrue(control.requestFocus())
            active.value = false
        }
        rule.waitForIdle()
        rule.runOnIdle { active.value = true }
        rule.onNodeWithTag("control").assertIsFocused()
    }

    @Test
    fun matchedSurfaceMovesWhileAnUnmatchedSurfaceUsesItsFinalBounds() {
        val open = mutableStateOf(false)
        val pair = CampusSharedKey("source", "card", "detail")
        var matchedTop = 0f
        var unmatchedTop = 0f
        rule.setContent {
            CampusSharedLayout(Modifier.size(300.dp, 400.dp)) {
                AnimatedContent(
                    targetState = open.value,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = { (fadeIn(tween(150)) togetherWith fadeOut(tween(150))) using null },
                ) { isOpen ->
                    CampusSharedScene(pair, this, destination = isOpen) {
                        Box(Modifier.fillMaxSize()) {
                            if (isOpen) {
                                Box(
                                    Modifier.align(Alignment.BottomStart).size(120.dp, 80.dp)
                                        .campusSharedSurface().onGloballyPositioned { matchedTop = it.positionInRoot().y },
                                )
                                Box(
                                    Modifier.align(Alignment.BottomEnd).size(120.dp, 80.dp)
                                        .onGloballyPositioned { unmatchedTop = it.positionInRoot().y },
                                )
                            } else {
                                Box(Modifier.size(120.dp, 48.dp).campusSharedSurface("card"))
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { open.value = true }
        repeat(6) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
        rule.runOnIdle {
            assertTrue("The matched shell must still be moving: matchedTop=$matchedTop unmatchedTop=$unmatchedTop", matchedTop > 0f && matchedTop < unmatchedTop)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(unmatchedTop, matchedTop, 1f) }
    }
}
