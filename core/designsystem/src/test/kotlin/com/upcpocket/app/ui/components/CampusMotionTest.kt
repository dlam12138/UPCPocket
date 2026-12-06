package com.upcpocket.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CampusMotionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reducedAlphaUsesFrameClockEvenWhenSystemScaleIsZeroAndReverses() {
        val clock = BroadcastFrameClock()
        runBlocking(clock + TestMotionScale(0f)) {
            val alpha = Animatable(0f)
            val entering = launch(start = CoroutineStart.UNDISPATCHED) {
                CampusMotion.animateReducedAlphaTo(alpha, 1f)
            }
            clock.sendFrame(0L)
            yield()
            assertEquals(0f, alpha.value, 0.001f)
            clock.sendFrame(75_000_000L)
            yield()
            assertEquals(0.5f, alpha.value, 0.001f)

            entering.cancelAndJoin()
            val leaving = launch(start = CoroutineStart.UNDISPATCHED) {
                CampusMotion.animateReducedAlphaTo(alpha, 0f)
            }
            clock.sendFrame(80_000_000L)
            yield()
            assertEquals(0.5f, alpha.value, 0.001f)
            clock.sendFrame(155_000_000L)
            yield()
            assertEquals(0.25f, alpha.value, 0.001f)
            clock.sendFrame(230_000_000L)
            withTimeout(3_000) { leaving.join() }
            assertEquals(0f, alpha.value, 0.001f)
        }
    }

    @Test
    fun ordinaryTweenStillHonorsZeroScale() {
        val clock = BroadcastFrameClock()
        runBlocking(clock + TestMotionScale(0f)) {
            val alpha = Animatable(0f)
            val entering = launch(start = CoroutineStart.UNDISPATCHED) {
                alpha.animateTo(1f, tween(CampusMotion.REDUCED_FADE_MS))
            }
            clock.sendFrame(0L)
            withTimeout(3_000) { entering.join() }
            assertEquals(1f, alpha.value, 0.001f)
        }
    }

    @Test
    fun glassButtonKeepsNativeButtonSemanticsAndClickBehavior() {
        var clickCount = 0
        val interactions = MutableInteractionSource()

        composeRule.setContent {
            MaterialTheme {
                GlassButton(
                    onClick = { clickCount++ },
                    interactionSource = interactions,
                ) {
                    Text("Continue")
                }
            }
        }

        composeRule.onNodeWithText("Continue")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHasClickAction()
            .performClick()
        composeRule.runOnIdle { assertEquals(1, clickCount) }
    }

    @Test
    fun dialogContainerRetainsContentUntilExitTransitionCompletes() {
        val visible = mutableStateOf(true)
        var clickCount = 0
        var disposeCount = 0
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            MaterialTheme {
                CampusDialogContainer(visible = visible.value) { dialogModifier ->
                    DisposableEffect(Unit) {
                        onDispose { disposeCount++ }
                    }
                    Box(
                        dialogModifier
                            .fillMaxSize()
                            .clickable { clickCount++ },
                    ) {
                        Text("Dialog content")
                    }
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.onNodeWithText("Dialog content").assertExists()
        composeRule.onRoot().performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(1, clickCount) }

        composeRule.runOnIdle { visible.value = false }
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.onNodeWithText("Dialog content").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, disposeCount) }
        composeRule.onRoot().performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(1, clickCount) }

        composeRule.mainClock.advanceTimeBy(CampusMotion.EXIT_MS.toLong() + 48L)
        composeRule.onNodeWithText("Dialog content").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, disposeCount) }
    }

    @Test
    fun dialogDismissRequestIsDispatchedOncePerVisibleCycle() {
        val visible = mutableStateOf(true)
        var dismissCount = 0

        composeRule.setContent {
            MaterialTheme {
                val dismiss = rememberSingleDialogDismissRequest(visible.value) {
                    dismissCount++
                    visible.value = false
                }
                androidx.compose.material3.Button(onClick = dismiss) { Text("Dismiss") }
            }
        }

        composeRule.onNodeWithText("Dismiss").performClick()
        composeRule.onNodeWithText("Dismiss").performClick()
        composeRule.runOnIdle { assertEquals(1, dismissCount) }

        composeRule.runOnIdle { visible.value = true }
        composeRule.onNodeWithText("Dismiss").performClick()
        composeRule.runOnIdle { assertEquals(2, dismissCount) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h640dp")
class CampusMotionScaleTest {
    private val scale = TestMotionScale(0f)

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = scale)

    @Test
    fun scaleChangesAndRetainedWindowReopensWithoutDisposing() {
        val visible = mutableStateOf(true)
        var disposed = 0
        var reduced = false
        composeRule.setContent {
            val current = rememberCampusReducedMotion()
            SideEffect { reduced = current }
            CampusRetainedWindow(if (visible.value) "window" else null) { _, active ->
                DisposableEffect(Unit) { onDispose { disposed++ } }
                Text(if (active) "active" else "exiting")
            }
        }
        composeRule.onNodeWithText("active").assertExists()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            assertTrue(reduced)
            visible.value = false
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(3)
        composeRule.onNodeWithText("exiting").assertExists()
        composeRule.runOnIdle {
            assertEquals(0, disposed)
            visible.value = true
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(3)
        composeRule.onNodeWithText("active").assertExists()
        composeRule.runOnIdle {
            assertEquals(0, disposed)
            scale.value.floatValue = 1f
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(3)
        composeRule.runOnIdle {
            assertFalse(reduced)
            visible.value = false
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(3)
        composeRule.runOnIdle { assertEquals(1, disposed) }
    }

    @Test
    fun reducedExitDoesNotReplayItsPayloadAfterTheHostStops() {
        val visible = mutableStateOf(true)
        composeRule.setContent {
            CampusRetainedWindow(Unit.takeIf { visible.value }) { _, active ->
                Text(if (active) "Active window" else "Closing window")
            }
        }
        composeRule.onNodeWithText("Active window").assertExists()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            visible.value = false
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(3)
        composeRule.onNodeWithText("Closing window").assertExists()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        advanceFrames(3)
        composeRule.onNodeWithText("Closing window").assertDoesNotExist()
    }

    @Test
    fun reducedDialogKeepsBoundsAndDropsInputThroughoutExit() {
        val visible = mutableStateOf(true)
        lateinit var coordinates: LayoutCoordinates
        var disposals = 0
        var clicks = 0
        composeRule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CampusDialogContainer(visible.value) { modifier ->
                    DisposableEffect(Unit) { onDispose { disposals++ } }
                    Box(
                        modifier.size(width = 160.dp, height = 72.dp)
                            .onGloballyPositioned { coordinates = it }
                            .clickable { clicks++ },
                    ) { Text("Dialog") }
                }
            }
        }
        composeRule.onNodeWithText("Dialog").assertExists()
        val bounds = composeRule.runOnIdle { coordinates.boundsInRoot() }
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            visible.value = false
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(4)
        composeRule.onNodeWithText("Dialog").assertDoesNotExist()
        composeRule.onRoot().performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(0, clicks)
            assertEquals(0, disposals)
            assertEquals(bounds, coordinates.boundsInRoot())
        }
        advanceFrames(10)
        composeRule.runOnIdle { assertEquals(1, disposals) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun reducedSheetKeepsItsHalfAnchorAndHonorsTheDismissGuard() {
        val visible = mutableStateOf(true)
        val canDismiss = mutableStateOf(false)
        lateinit var coordinates: LayoutCoordinates
        var disposals = 0
        var dismissals = 0
        composeRule.setContent {
            MaterialTheme {
                GlassModalBottomSheet(
                    onDismissRequest = {
                        dismissals++
                        visible.value = false
                    },
                    visible = visible.value,
                    canDismiss = { canDismiss.value },
                    dragHandle = null,
                    contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                ) {
                    DisposableEffect(Unit) { onDispose { disposals++ } }
                    Box(
                        Modifier.fillMaxWidth().height(480.dp)
                            .onGloballyPositioned { coordinates = it },
                    ) { Text("Sheet content") }
                }
            }
        }
        composeRule.onNodeWithText("Sheet content").assertExists()
        composeRule.onNodeWithContentDescription("关闭面板").assertDoesNotExist()
        val bounds = composeRule.runOnIdle {
            coordinates.boundsInRoot().also {
                assertEquals(coordinates.findRootCoordinates().size.height / 2f, it.top, 1f)
            }
        }

        composeRule.runOnIdle { canDismiss.value = true }
        composeRule.onNodeWithContentDescription("关闭面板").assertHasClickAction()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("关闭面板").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.runOnIdle {
            assertEquals(1, dismissals)
            Snapshot.sendApplyNotifications()
        }
        advanceFrames(4)
        composeRule.onNodeWithText("Sheet content").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("关闭面板").assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(0, disposals)
            assertEquals(bounds, coordinates.boundsInRoot())
        }
        advanceFrames(10)
        composeRule.runOnIdle { assertEquals(1, disposals) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun reducedSheetChangesAnchorsAfterFadingOut() {
        lateinit var coordinates: LayoutCoordinates
        composeRule.setContent {
            MaterialTheme {
                GlassModalBottomSheet(
                    onDismissRequest = {},
                    dragHandle = { Spacer(Modifier.height(16.dp)) },
                    contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(480.dp)
                            .onGloballyPositioned { coordinates = it },
                    ) { Text("Sheet panel") }
                }
            }
        }
        val expand = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
        expand.assertExists()
        val halfTop = composeRule.runOnIdle { coordinates.boundsInRoot().top }
        composeRule.mainClock.autoAdvance = false
        expand.performSemanticsAction(SemanticsActions.Expand)
        advanceFrames(3)
        composeRule.runOnIdle { assertEquals(halfTop, coordinates.boundsInRoot().top, 0.1f) }
        advanceFrames(10)
        composeRule.runOnIdle { assertTrue(coordinates.boundsInRoot().top < halfTop) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun modalSheetReservesTopInsetsBeforeAnchorsWithoutFeedbackCrawl() {
        lateinit var coordinates: LayoutCoordinates
        composeRule.setContent {
            val density = LocalDensity.current
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    GlassModalBottomSheet(
                        onDismissRequest = {},
                        skipPartiallyExpanded = true,
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        dragHandle = null,
                        contentWindowInsets = { WindowInsets(top = 120) },
                    ) {
                        val contentHeight = with(density) { (700f).toDp() }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(contentHeight)
                                .onGloballyPositioned { coordinates = it },
                        ) { Text("Modal sheet content") }
                    }
                }
            }
        }
        composeRule.onNodeWithText("Modal sheet content").assertExists()
        composeRule.runOnIdle {
            val rootHeight = coordinates.findRootCoordinates().size.height.toFloat()
            val top = coordinates.boundsInRoot().top
            assertTrue("Expected sheet top >= 120f but was $top (rootHeight=$rootHeight)", top >= 120f)
        }
    }

    private fun advanceFrames(count: Int) {
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
    }
}

private class TestMotionScale(initial: Float) : MotionDurationScale {
    val value = mutableFloatStateOf(initial)
    override val scaleFactor: Float get() = value.floatValue
}
