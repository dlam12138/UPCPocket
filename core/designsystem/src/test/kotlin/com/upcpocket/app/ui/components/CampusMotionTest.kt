package com.upcpocket.app.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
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
