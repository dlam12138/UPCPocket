package com.upcpocket.app.campusassistant

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.click
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import org.junit.Assert.assertEquals
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.mcp.AccessDecision
import com.upcpocket.app.mcp.AccessGuard
import com.upcpocket.app.mcp.ToolDefinition
import com.upcpocket.app.mcp.ToolRegistry
import com.upcpocket.app.mcp.ToolScheduler
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginPageHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import android.util.AtomicFile
import org.junit.rules.TemporaryFolder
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
    @get:Rule val temp = TemporaryFolder()

    private fun renderPrivacyScreen(conversations: ConversationStore, crypto: ByteCrypto,
        identity: MutableStateFlow<AssistantIdentity> = MutableStateFlow(AssistantIdentity(null, 0, false)),
        onPersonalShown: () -> Unit = {}) {
        val model = CampusAssistantConfigStore(File(temp.root, "missing-model"), crypto)
        val registry = ToolRegistry(emptyList())
        val guard = object : AccessGuard {
            override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
            override suspend fun isCurrent(proof: Any) = true
        }
        val scheduler = ToolScheduler(registry, guard)
        val cards = AssistantCards()
        val host = object : PluginPageHost { override fun open(route: PluginRouteId) = Unit; override fun back() = Unit }
        compose.setContent { MaterialTheme {
            androidx.compose.runtime.LaunchedEffect(cards) {
                androidx.compose.runtime.snapshotFlow { cards.turns.any { it.personal } }.collect { if (it) onPersonalShown() }
            }
            AssistantScreen(model, registry, scheduler, identity, host, {}, {}, {}, null, cards, null, { true }, conversationStoreOverride = conversations)
        } }
    }

    @Test fun corruptRuntimePreferencesKeepPersonalHistoryLocalAndDisableSending() {
        val file = File(temp.root, "corrupt/conversations.enc")
        file.parentFile.mkdirs()
        File(file.parentFile, "runtime-v1.enc").writeBytes(byteArrayOf(1))
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.copyOf()
            override fun decrypt(stored: ByteArray): ByteArray = error("synthetic decrypt failure")
        }
        renderPrivacyScreen(ConversationStore(file, crypto), crypto)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("本机隐私偏好读取失败，个人数据仅在本机保留").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("模型 · 思考关 · 仅本机").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test fun runtimePreferenceWriteFailureLocksPrivacyAndStopsFurtherRequests() {
        val file = File(temp.root, "unwritable/conversations.enc")
        val runtime = object : AtomicFile(File(file.parentFile, "runtime-v1.enc")) {
            override fun startWrite(): FileOutputStream = throw java.io.IOException("synthetic write failure")
        }
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.copyOf()
            override fun decrypt(stored: ByteArray) = stored.copyOf()
        }
        renderPrivacyScreen(ConversationStore(file, crypto, runtimeFile = runtime), crypto)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("模型 · 思考关").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("模型 · 思考关").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(isToggleable()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("本机隐私偏好保存失败，已停止请求").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test fun accountChangeWithPreferenceDecryptFailureLocksPrivacy() {
        val file = File(temp.root, "identity/conversations.enc")
        val decryptsRemaining = java.util.concurrent.atomic.AtomicInteger(Int.MAX_VALUE)
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.copyOf()
            override fun decrypt(stored: ByteArray): ByteArray {
                check(decryptsRemaining.getAndDecrement() > 0) { "synthetic decrypt failure" }
                return stored.copyOf()
            }
        }
        fun atomic(path: File) = object : AtomicFile(path) {
            override fun finishWrite(stream: FileOutputStream?) {
                requireNotNull(stream).apply { fd.sync(); close() }
                Files.move(File(path.path + ".new").toPath(), path.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        val store = ConversationStore(file, crypto, atomic(file), atomic(File(file.parentFile, "runtime-v1.enc")))
        assertTrue(store.saveRuntimePreferences(AssistantRuntimePreferences(), store.revision()))
        val identity = MutableStateFlow(AssistantIdentity("synthetic-account", 1, false))
        renderPrivacyScreen(store, crypto, identity)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("模型 · 思考关").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { decryptsRemaining.set(1); identity.value = AssistantIdentity(null, 2, true) }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("本机隐私偏好读取失败，已停止请求").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("模型 · 思考关 · 仅本机").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test fun accountChangeCleanupFailureHidesOldPersonalHistoryAndBlocksSending() {
        val file = File(temp.root, "identity-cleanup/conversations.enc")
        val failDecrypt = java.util.concurrent.atomic.AtomicBoolean(false)
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.copyOf()
            override fun decrypt(stored: ByteArray): ByteArray {
                check(!failDecrypt.get()) { "synthetic decrypt failure" }
                return stored.copyOf()
            }
        }
        val store = ConversationStore(file, crypto)
        assertTrue(store.save(ChatConversation("p", "合成个人会话", listOf(ChatMessage("user", "合成")), true), store.revision()))
        val identity = MutableStateFlow(AssistantIdentity("synthetic-account", 1, false))
        renderPrivacyScreen(store, crypto, identity)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("模型 · 思考关").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { failDecrypt.set(true); identity.value = AssistantIdentity("other-synthetic", 2, false) }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("个人会话清理未完成，已停止请求").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("历史对话").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("合成个人会话").assertDoesNotExist()
        compose.onNodeWithText("模型 · 思考关 · 仅本机").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test fun accountChangeDuringInitialHistoryReadNeverRestoresOldPersonalConversation() {
        val file = File(temp.root, "startup-race/conversations.enc")
        val started = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val blockNextHistory = java.util.concurrent.atomic.AtomicBoolean(false)
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.copyOf()
            override fun decrypt(stored: ByteArray): ByteArray {
                if (stored.toString(Charsets.UTF_8).contains("\"conversations\"") && blockNextHistory.compareAndSet(true, false)) {
                    started.countDown()
                    check(release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                }
                return stored.copyOf()
            }
        }
        fun atomic(path: File) = object : AtomicFile(path) {
            override fun finishWrite(stream: FileOutputStream?) {
                requireNotNull(stream).apply { fd.sync(); close() }
                Files.move(File(path.path + ".new").toPath(), path.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        val store = ConversationStore(file, crypto, atomic(file), atomic(File(file.parentFile, "runtime-v1.enc")))
        assertTrue(store.save(ChatConversation("old", "合成个人", listOf(ChatMessage("user", "合成内容")), true), store.revision()))
        assertTrue(store.saveRuntimePreferences(AssistantRuntimePreferences(activeId = "old"), store.revision()))
        val identity = MutableStateFlow(AssistantIdentity("synthetic-old", 1, false))
        val shown = java.util.concurrent.atomic.AtomicBoolean(false)
        blockNextHistory.set(true)
        renderPrivacyScreen(store, crypto, identity) { shown.set(true) }
        assertTrue(started.await(10, java.util.concurrent.TimeUnit.SECONDS))
        compose.waitUntil(10_000) { identity.subscriptionCount.value > 0 }
        identity.value = AssistantIdentity("synthetic-new", 2, false)
        release.countDown()
        compose.waitUntil(10_000) { runCatching { store.load().isEmpty() }.getOrDefault(false) }
        compose.waitForIdle()
        assertTrue(!shown.get())
        compose.onNodeWithText("合成内容").assertDoesNotExist()
    }


    @Test fun conversationRuntimeChoicesSurviveSwitchAndScreenRecreation() {
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
            override fun decrypt(stored: ByteArray) = encrypt(stored)
        }
        val file = File(temp.root, "session/conversations.enc")
        fun atomic(path: File) = object : AtomicFile(path) {
            override fun finishWrite(stream: FileOutputStream?) {
                requireNotNull(stream).apply { fd.sync(); close() }
                Files.move(File(path.path + ".new").toPath(), path.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        fun conversations() = ConversationStore(file, crypto, atomic(file), atomic(File(file.parentFile, "runtime-v1.enc")))
        val initial = conversations()
        assertTrue(initial.save(ChatConversation("a", "会话A", listOf(ChatMessage("user", "合成问题 A"))), initial.revision()))
        assertTrue(initial.save(ChatConversation("b", "会话B", listOf(ChatMessage("user", "合成问题 B"))), initial.revision()))
        assertTrue(initial.saveRuntimePreferences(AssistantRuntimePreferences(localOnly = true, activeId = "a", choices = mapOf(
            "a" to AssistantRuntimeChoice("model-a", "LOW"), "b" to AssistantRuntimeChoice("model-b", "HIGH"))), initial.revision()))
        val model = CampusAssistantConfigStore(File(temp.root, "missing-model"), crypto)
        val registry = ToolRegistry(emptyList())
        val guard = object : AccessGuard {
            override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
            override suspend fun isCurrent(proof: Any) = true
        }
        val scheduler = ToolScheduler(registry, guard)
        val identity = MutableStateFlow(AssistantIdentity(null, 0, false))
        val host = object : PluginPageHost { override fun open(route: PluginRouteId) = Unit; override fun back() = Unit }
        val show = mutableStateOf(true)
        lateinit var drawer: androidx.compose.material3.DrawerState
        compose.setContent {
            if (show.value) {
                val cards = androidx.compose.runtime.remember { AssistantCards() }
                val reopened = androidx.compose.runtime.remember { conversations() }
                drawer = rememberDrawerState(DrawerValue.Closed)
                MaterialTheme { AssistantScreen(model, registry, scheduler, identity, host, {}, {}, {}, null, cards, null, { true }, conversationStoreOverride = reopened, drawer = drawer) }
            }
        }
        fun waitText(text: String) {
            try { compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
            catch (failure: Throwable) { throw AssertionError("Missing $text", failure) }
        }
        fun waitVisible(text: String) = compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText(text).assertIsDisplayed() }.isSuccess
        }
        waitText("model-a · 思考低 · 仅本机")
        compose.onNodeWithContentDescription("历史对话").performClick()
        compose.waitUntil(10_000) { drawer.isOpen }
        waitVisible("会话B")
        compose.onNodeWithText("会话B").performSemanticsAction(SemanticsActions.OnClick)
        waitText("model-b · 思考高 · 仅本机")
        compose.onNodeWithText("model-b · 思考高 · 仅本机").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("中").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitText("model-b · 思考中 · 仅本机")
        compose.onNodeWithContentDescription("历史对话").performClick()
        compose.waitUntil(10_000) { drawer.isOpen }
        waitVisible("会话A")
        compose.onNodeWithText("会话A").performSemanticsAction(SemanticsActions.OnClick)
        waitText("model-a · 思考低 · 仅本机")
        compose.onNodeWithContentDescription("历史对话").performClick()
        compose.waitUntil(10_000) { drawer.isOpen }
        waitVisible("会话B")
        compose.onNodeWithText("会话B").performSemanticsAction(SemanticsActions.OnClick)
        waitText("model-b · 思考中 · 仅本机")
        compose.waitUntil(10_000) { conversations().runtimePreferences().activeId == "b" && conversations().runtimePreferences().choices["b"]?.thinkingLevel == "MEDIUM" }
        compose.runOnIdle { show.value = false }
        compose.runOnIdle { show.value = true }
        waitText("model-b · 思考中 · 仅本机")
    }

    @Test fun productionTranscriptDoesNotJumpAfterDragAndNewReply() {
        val cards = AssistantCards().apply {
            repeat(40) { turns.add(ConversationTurn("user", "合成消息 $it\n第二行\n第三行")) }
        }
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = plain.copyOf()
            override fun decrypt(stored: ByteArray) = stored.copyOf()
        }
        val store = CampusAssistantConfigStore(File(compose.activity.cacheDir, "test-model-config-missing"), crypto)
        val registry = ToolRegistry(emptyList())
        val guard = object : AccessGuard {
            override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
            override suspend fun isCurrent(proof: Any) = true
        }
        val host = object : PluginPageHost {
            override fun open(route: PluginRouteId) = Unit
            override fun back() = Unit
        }
        val identity = MutableStateFlow(AssistantIdentity(null, 0, false))
        val scheduler = ToolScheduler(registry, guard)
        lateinit var list: LazyListState
        compose.setContent {
            list = rememberLazyListState()
            MaterialTheme {
                AssistantScreen(store, registry, scheduler,
                    identity, host, {}, {}, {}, null, cards, null, { true }, list)
            }
        }
        compose.onNodeWithTag("assistant-transcript").performTouchInput {
            swipeDown(startY = height * .25f, endY = height * .85f, durationMillis = 500)
        }
        compose.waitForIdle()
        val anchor = list.firstVisibleItemIndex
        val anchorKey = list.layoutInfo.visibleItemsInfo.first { it.index == anchor }.key
        assertTrue(anchor > 0 || list.firstVisibleItemScrollOffset > 1)
        compose.runOnIdle { cards.turns.add(ConversationTurn("assistant", "合成回复")) }
        compose.waitForIdle()
        assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 1)
        assertEquals(anchorKey, list.layoutInfo.visibleItemsInfo.first { it.index == list.firstVisibleItemIndex }.key)
        compose.onNodeWithContentDescription("回到底部").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(0, list.firstVisibleItemIndex)
    }

    @Test fun transcriptBlankTapDismissesKeyboardButProtectedContentDoesNot() {
        var dismissals = 0
        compose.setContent {
            val tapState = remember { AssistantKeyboardTap() }
            Box(Modifier.size(180.dp).testTag("tap-area").dismissesKeyboardOnTap(tapState) { dismissals++ }) {
                CompositionLocalProvider(LocalAssistantKeyboardTap provides tapState) {
                    Box(Modifier.align(Alignment.Center).size(60.dp)
                        .excludesKeyboardTapDismiss().testTag("selectable-content"))
                }
            }
        }
        compose.onNodeWithTag("selectable-content").performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(0, dismissals) }
        compose.onNodeWithTag("tap-area").performTouchInput { click(topLeft + androidx.compose.ui.geometry.Offset(12f, 12f)) }
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test fun receivingPhaseChangesWithoutExposingModelContent() {
        val stage = mutableStateOf<ReceivingStage?>(null)
        val startedAt = android.os.SystemClock.elapsedRealtime()
        compose.setContent { MaterialTheme { AssistantLiveStatus(stage.value, startedAt) } }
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
        compose.onNodeWithTag("assistant-circle", useUnmergedTree = true).assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("assistant-icon", useUnmergedTree = true).assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp)
        compose.runOnIdle { assertEquals(1, count) }
    }

    @Test fun composerButtonKeepsCompactVisualAndFullTarget() {
        compose.setContent { MaterialTheme { AssistantActionButton(true, false, false, true, {}, {}, {}, {}) } }
        compose.onNodeWithContentDescription("发送").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("assistant-circle", useUnmergedTree = true).assertWidthIsEqualTo(29.dp).assertHeightIsEqualTo(29.dp)
        compose.onNodeWithTag("assistant-icon", useUnmergedTree = true).assertWidthIsEqualTo(16.dp).assertHeightIsEqualTo(16.dp)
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
        compose.onNodeWithContentDescription("复制代码").performClick()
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
