package com.upcpocket.app.campusassistant

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h640dp")
class AssistantComposerTest {
    private val reduced = object : MotionDurationScale { override val scaleFactor = 0f }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = reduced)

    @Test fun composerExpandsForEditingAndKeepsDraftWhenOpeningRuntimeConfig() {
        val question = mutableStateOf("")
        val configOpened = mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                AssistantComposer(
                    question = question.value,
                    onQuestionChange = { question.value = it },
                    status = "",
                    runtimeLabel = "模型 · 思考关",
                    runtimeSelected = false,
                    configured = true,
                    pending = false,
                    revealing = false,
                    canSend = question.value.isNotBlank(),
                    onRuntimeConfig = { configOpened.value = true },
                    inputEnabled = !configOpened.value,
                    onConfigure = {},
                    onStop = {},
                    onShowFull = {},
                    onSend = {},
                )
            }
        }
        val field = compose.onNode(hasSetTextAction())
        val action = compose.onNodeWithTag("assistant-circle", useUnmergedTree = true)
        action.assertHeightIsEqualTo(29.dp)
        field.performClick().performTextInput("明天有课吗")
        action.assertHeightIsEqualTo(32.dp)
        compose.onNodeWithContentDescription("运行配置").performTouchInput { click() }
        compose.runOnIdle { assertTrue(configOpened.value) }
        action.assertHeightIsEqualTo(29.dp)
        compose.runOnIdle { configOpened.value = false }
        field.assertIsNotFocused()
        field.assertTextContains("明天有课吗")
    }

    @Test fun keyboardHideStartsBeforeDockedImeInsetReachesZero() {
        val awaiting = AssistantComposerKeyboard.Awaiting
        assertEquals(awaiting, awaiting.update(targetVisible = false, insetVisible = false, visible = false))
        val opened = awaiting.update(targetVisible = true, insetVisible = false, visible = true)
        assertEquals(AssistantComposerKeyboard.Docked, opened)
        val closing = opened.update(targetVisible = false, insetVisible = true, visible = true)
        assertEquals(AssistantComposerKeyboard.Closing, closing)
    }
}
