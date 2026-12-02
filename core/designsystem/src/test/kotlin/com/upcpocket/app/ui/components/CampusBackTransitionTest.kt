package com.upcpocket.app.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class CampusBackTransitionTest {
    @Test fun geometryHasExactEndpointsAndRespectsInsets() {
        assertEquals(BackGeometry(1f, 0f), backGeometry(0f, 1f, 1000f, false, 0f, 0f))
        val phone = backGeometry(1f, 1f, 1000f, false, 0f, 20f)
        assertEquals(0.84f, phone.scale, 0.0001f)
        assertEquals(60f, phone.translation, 0.001f)
        val wide = backGeometry(1f, -1f, 1000f, true, 20f, 0f)
        assertEquals(0.90f, wide.scale, 0.0001f)
        assertEquals(-30f, wide.translation, 0.001f)
        assertEquals(0f, backGeometry(1f, 1f, 100f, false, 0f, 40f).translation, 0f)
        assertEquals(0f, backGeometry(1f, 0f, 1000f, false, 0f, 0f).translation, 0f)
        assertEquals(BackSafeArea(20f, 10f, 970f, 460f), backSafeArea(1000f, 500f, 20f, 10f, 30f, 40f))
        assertEquals(BackSafeArea(100f, 50f, 100f, 50f), backSafeArea(100f, 50f, 200f, 80f, 30f, 40f))
    }

    @Test fun emptyAndReducedFlowsCommitWithoutPreviewOnlyOnce() = runBlocking {
        val empty = CampusBackTransition(this, true)
        val calls = mutableListOf<Boolean>()
        empty.track(emptyFlow<Float>(), { it }, { 1 }) { calls.add(it) }
        empty.track(emptyFlow<Float>(), { it }, { 1 }) { calls.add(it) }
        assertEquals(listOf(false), calls)
        assertFalse(empty.showPreview)
        val reduced = CampusBackTransition(this, false)
        reduced.track(flowOf(0.7f), { it }, { 1 }) { calls.add(it) }
        assertEquals(listOf(false, false), calls)
        assertEquals(0f, reduced.position, 0f)
        assertFalse(reduced.showPreview)
    }
    @Test fun oldHandlerDoesNotCancelSuspendedCommit() = runBlocking {
        val transition = CampusBackTransition(this, true)
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var calls = 0
        val first = launch {
            transition.track(emptyFlow<Float>(), { it }, { 1 }) {
                calls++
                entered.complete(Unit)
                finish.await()
            }
        }
        entered.await()
        transition.track(emptyFlow<Float>(), { it }, { 1 }) { calls++ }
        yield()
        assertFalse(first.isCancelled)
        finish.complete(Unit)
        first.join()
        assertEquals(1, calls)
    }
    @Test fun interruptStartsNewCycleAndOldFlowCannotCommit() = runBlocking {
        val transition = CampusBackTransition(this, true)
        val staleEvents = Channel<Float>(Channel.UNLIMITED)
        var calls = 0
        val stale = launch {
            transition.track(staleEvents.receiveAsFlow(), { it }, { 1 }) { calls++ }
        }
        yield()
        transition.interrupt()
        transition.track(emptyFlow<Float>(), { it }, { 1 }) { calls++ }
        assertEquals(1, calls)
        transition.interrupt()
        transition.track(emptyFlow<Float>(), { it }, { 1 }) { calls++ }
        staleEvents.close()
        stale.join()
        assertEquals(2, calls)
    }

    @Test fun disabledTransitionConsumesFlowWithoutCommit() = runBlocking {
        val transition = CampusBackTransition(this, true)
        transition.enabled = false
        var consumed = false
        var committed = false
        transition.track(flow { emit(0.5f); consumed = true }, { it }, { 0 }) { committed = true }
        assertEquals(true, consumed)
        assertFalse(committed)
        assertFalse(transition.showPreview)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CampusBackTransitionComposeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun cancelledGestureReboundsAndCanBeTakenOverWithoutJump() {
        lateinit var scope: CoroutineScope
        lateinit var transition: CampusBackTransition
        lateinit var gesture: Job
        var takeoverPosition = 0f
        val events = Channel<Float>(Channel.UNLIMITED)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            scope = rememberCoroutineScope()
            transition = remember { CampusBackTransition(scope, true) }
        }
        rule.runOnIdle {
            gesture = scope.launch {
                transition.track(events.receiveAsFlow(), { it }, { 1 }) { }
            }
            events.trySend(0.6f)
        }
        rule.waitForIdle()
        rule.runOnIdle { gesture.cancel() }
        rule.mainClock.advanceTimeBy(80)
        rule.runOnIdle {
            takeoverPosition = transition.position
            assertTrue(takeoverPosition > 0f && takeoverPosition < 0.6f)
            val next = Channel<Float>(Channel.UNLIMITED)
            scope.launch { transition.track(next.receiveAsFlow(), { it }, { -1 }) { } }
            next.trySend(0.1f)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(takeoverPosition, transition.position, 0.001f)
            assertEquals(1f, transition.direction, 0.001f)
        }
    }

    @Test
    fun releaseCommitsOnceAndFadesForeground() {
        lateinit var scope: CoroutineScope
        lateinit var transition: CampusBackTransition
        var count = 0
        rule.mainClock.autoAdvance = false
        rule.setContent {
            scope = rememberCoroutineScope()
            transition = remember { CampusBackTransition(scope, true) }
        }
        rule.runOnIdle {
            scope.launch { transition.track(kotlinx.coroutines.flow.flowOf(0.5f), { it }, { 1 }) { count++ } }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.runOnIdle {
            assertEquals(1, count)
            assertEquals(0f, transition.foregroundAlpha, 0.001f)
            transition.press { count++ }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.runOnIdle { assertEquals(1, count) }
    }

    @Test
    fun sizeChangeInterruptsExistingPreview() {
        val width = mutableStateOf(100.dp)
        lateinit var scope: CoroutineScope
        lateinit var transition: CampusBackTransition
        val events = Channel<Float>(Channel.UNLIMITED)
        rule.setContent {
            scope = rememberCoroutineScope()
            transition = remember { CampusBackTransition(scope, true) }
            Box(Modifier.size(width.value).campusBackForeground(transition, wide = false))
        }
        rule.runOnIdle {
            scope.launch { transition.track(events.receiveAsFlow(), { it }, { 1 }) { } }
            events.trySend(0.5f)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertTrue(transition.showPreview)
            width.value = 120.dp
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(transition.showPreview)
            assertEquals(0f, transition.position, 0f)
        }
    }

    @Test
    fun previewWithSameKeyDoesNotConsumeFocusRequest() {
        val showCurrent = mutableStateOf(false)
        lateinit var focus: CampusBackFocus
        rule.setContent {
            focus = rememberCampusBackFocus()
            CampusBackPreview {
                Box(
                    Modifier
                        .campusBackFocus(focus, "same")
                        .size(48.dp)
                        .focusable(),
                )
            }
            if (showCurrent.value) {
                Box(
                    Modifier
                        .campusBackFocus(focus, "same")
                        .size(48.dp)
                        .focusable()
                        .testTag("current focus target")
                        .semantics { contentDescription = "current target" },
                )
            }
        }
        rule.runOnIdle { focus.request("same") }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals("same", focus.pending)
            showCurrent.value = true
        }
        rule.onNode(hasContentDescription("current target") and hasTestTag("current focus target")).assertIsFocused()
        rule.runOnIdle { assertNull(focus.pending) }
    }

    @Test
    fun previewHidesSemanticsAndCannotTakeFocus() {
        lateinit var requester: FocusRequester
        rule.setContent {
            requester = remember { FocusRequester() }
            CampusBackPreview {
                Box(
                    Modifier
                        .focusRequester(requester)
                        .size(48.dp)
                        .focusable()
                        .semantics { contentDescription = "preview target" },
                )
            }
        }
        rule.onNodeWithContentDescription("preview target").assertDoesNotExist()
        rule.runOnIdle { assertFalse(requester.requestFocus()) }
    }
}
