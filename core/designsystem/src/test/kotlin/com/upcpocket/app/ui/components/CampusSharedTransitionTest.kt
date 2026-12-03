package com.upcpocket.app.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class CampusSharedTransitionTest {
    @Test fun seekFractionInvertsDrawerEasing() {
        listOf(0f, .25f, .5f, .75f, 1f).forEach { position ->
            assertEquals(position, CampusMotion.EaseDrawer.transform(campusBackSeekFraction(position)), .001f)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CampusTitleFocusTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun reactivatingTheTitleLeavesFocusOnTheCurrentControl() {
        val active = mutableStateOf(true)
        lateinit var control: FocusRequester
        rule.setContent {
            control = remember { FocusRequester() }
            Column {
                Box(Modifier.size(48.dp).testTag("title").campusTitleFocus(active.value))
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
}
