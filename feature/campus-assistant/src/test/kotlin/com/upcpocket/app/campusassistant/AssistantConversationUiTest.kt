package com.upcpocket.app.campusassistant

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalClipboardManager
import org.junit.Assert.assertEquals
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h640dp")
class AssistantConversationUiTest {
    private val reduced = object : MotionDurationScale { override val scaleFactor = 0f }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = reduced)

    @Test fun receivingPhaseChangesWithoutExposingModelContent() {
        val stage = mutableStateOf<ReceivingStage?>(null)
        compose.setContent { MaterialTheme { AssistantReceivingIndicator(true, stage.value) } }
        compose.onNodeWithText("等待模型回复").assertExists()
        compose.runOnIdle { stage.value = ReceivingStage.THINKING }
        compose.onNodeWithText("正在思考").assertExists()
        compose.runOnIdle { stage.value = ReceivingStage.BODY }
        compose.onNodeWithText("正在生成回复").assertExists()
    }

    @Test fun reducedMotionShowsValidatedReplyImmediately() {
        var finished = false
        compose.setContent {
            MaterialTheme {
                AssistantAnimatedInline(AnnotatedString("你好 👩‍💻"), MaterialTheme.typography.bodyMedium,
                    reveal = true, following = true, flushRevision = 0, onRevealFinished = { finished = true })
            }
        }
        compose.onNodeWithContentDescription("你好 👩‍💻").assertExists()
        compose.runOnIdle { assertTrue(finished) }
    }

    @Test fun actionButtonHasOneCurrentActionAndDispatchesIt() {
        val pending = mutableStateOf(false)
        val revealing = mutableStateOf(false)
        val calls = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                AssistantActionButton(true, pending.value, revealing.value, true,
                    onConfigure = { calls += "configure" }, onStop = { calls += "stop" },
                    onShowFull = { calls += "full" }, onSend = { calls += "send" })
            }
        }
        compose.onNodeWithContentDescription("发送").performClick()
        compose.runOnIdle { pending.value = true }
        compose.onNodeWithContentDescription("发送").assertDoesNotExist()
        compose.onNodeWithContentDescription("停止生成").performClick()
        compose.runOnIdle { pending.value = false; revealing.value = true }
        compose.onNodeWithContentDescription("停止生成").assertDoesNotExist()
        compose.onNodeWithContentDescription("显示全文").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf("send", "stop", "full"), calls) }
    }
    @Test fun disclosureKeepsTurnStateAfterLeavingAndReturning() {
        val turn = ConversationTurn("assistant", "已校验")
        val shown = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (shown.value) {
                    AssistantDisclosureButton(turn.toolsExpanded, onToggle = { turn.toolsExpanded = !turn.toolsExpanded }) { Text("工具详情") }
                    if (turn.toolsExpanded) Text("可继续操作")
                }
            }
        }
        compose.onNodeWithText("工具详情").performClick()
        compose.onNodeWithText("可继续操作").assertExists()
        compose.runOnIdle { shown.value = false }
        compose.runOnIdle { shown.value = true }
        compose.onNodeWithText("可继续操作").assertExists()
    }

    @Test fun codeCopyKeepsTheOriginalLineEndings() {
        val block = prepareAssistantMarkdown("```text\r\none\r\ntwo\r\n```").blocks.single()
        var clipboard: androidx.compose.ui.platform.ClipboardManager? = null
        compose.setContent {
            clipboard = LocalClipboardManager.current
            MaterialTheme { AssistantMarkdownBlock(block) }
        }
        compose.onNodeWithText("复制代码").performClick()
        compose.runOnIdle { assertEquals("one\r\ntwo\r\n", clipboard?.getText()?.text) }
    }

    @Test fun historyReentryDoesNotReplayConsumedEntry() {
        val shown = mutableStateOf(true)
        val turn = ConversationTurn("user", "历史消息").also { it.entryPending = true }
        var consumed = 0
        compose.setContent {
            MaterialTheme {
                if (shown.value) AssistantEntryMotion(turn.entryPending, onConsumed = { turn.entryPending = false; consumed++ }) { Text(turn.text) }
            }
        }
        compose.onNodeWithText("历史消息").assertExists()
        compose.runOnIdle { assertEquals(1, consumed); shown.value = false }
        compose.runOnIdle { shown.value = true }
        compose.onNodeWithText("历史消息").assertExists()
        compose.runOnIdle { assertEquals(1, consumed) }
    }

}
