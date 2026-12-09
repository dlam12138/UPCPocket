package com.upcpocket.app.campusassistant

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import org.junit.Assert.assertEquals
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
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

    @Test fun circleButtonHasSeparateAccessibleTargetSurfaceAndIcon() {
        var count = 0
        compose.setContent { MaterialTheme { AssistantCircleButton(AssistantIcon.Back, "返回", { count++ }) } }
        compose.onNodeWithContentDescription("返回").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp).performClick()
        compose.onNodeWithTag("assistant-circle", useUnmergedTree = true).assertWidthIsEqualTo(29.dp).assertHeightIsEqualTo(29.dp)
        compose.onNodeWithTag("assistant-icon", useUnmergedTree = true).assertWidthIsEqualTo(16.dp).assertHeightIsEqualTo(16.dp)
        compose.runOnIdle { assertEquals(1, count) }
    }

    @Test fun drawerWidthUsesFullWindowAndHistoryDeleteIsIndependent() {
        assertEquals(180.dp, assistantDrawerWidth(360.dp, 720.dp))
        assertEquals(400.dp, assistantDrawerWidth(800.dp, 600.dp))
        assertEquals(420.dp, assistantDrawerWidth(1200.dp, 800.dp))
        var opened = 0
        var deleted = 0
        val title = "用于测试的较长会话标题"
        compose.setContent { MaterialTheme { AssistantHistoryRow(title, { opened++ }, { deleted++ }) } }
        compose.onNodeWithContentDescription("删除此对话").performClick()
        compose.runOnIdle { assertEquals(0, opened); assertEquals(1, deleted) }
        compose.onNodeWithText(title).performClick()
        compose.runOnIdle { assertEquals(1, opened); assertEquals(1, deleted) }
    }

    @Test fun portraitDrawerIsHalfWidthAndSystemBackOnlyClosesIt() {
        var isOpen = true
        compose.setContent {
            val drawer = rememberDrawerState(DrawerValue.Open)
            isOpen = drawer.isOpen
            MaterialTheme {
                ModalNavigationDrawer(drawerState = drawer, drawerContent = {
                    ModalDrawerSheet(drawerState = drawer,
                        modifier = Modifier.width(assistantDrawerWidth(360.dp, 640.dp)).testTag("history-sheet")) {
                        Column { AssistantHistoryRow("短标题", {}, {}); AssistantHistoryRow("另一条很长的会话标题用于验证截断", {}, {}) }
                    }
                }) { Text("对话内容") }
            }
        }
        compose.onNodeWithTag("history-sheet", useUnmergedTree = true).assertWidthIsEqualTo(180.dp)
        val shortLeft = compose.onNodeWithText("短标题", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        val longLeft = compose.onNodeWithText("另一条很长的会话标题用于验证截断", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        assertEquals(shortLeft.value, longLeft.value, 0.1f)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(!isOpen) }
        compose.onNodeWithText("对话内容").assertExists()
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
