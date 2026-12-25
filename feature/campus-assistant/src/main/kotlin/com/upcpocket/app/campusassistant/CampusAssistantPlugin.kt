package com.upcpocket.app.campusassistant

import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.lody.LodyMotion
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.upcpocket.app.ui.components.GlassCard as Card
import com.upcpocket.app.ui.components.GlassDropdownMenu as DropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem as DropdownMenuItem
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.CampusAlertDialog as AlertDialog
import com.upcpocket.app.ui.components.CampusButton as Button
import com.upcpocket.app.ui.components.CampusFilterChip as FilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton as OutlinedButton
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.CampusSwitch as Switch
import com.upcpocket.app.ui.components.CampusTextButton as TextButton
import com.upcpocket.app.ui.components.horizontalScrollEdgeFade
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.lody.lodyHeaderFade
import com.upcpocket.app.ui.components.lody.lodyBottomFade
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.api.*
import com.upcpocket.app.plugin.ui.*
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*

internal fun assistantDrawerWidth(width: Dp, height: Dp): Dp =
    if (width < 600.dp && height >= width) width / 2
    else (width / 2).coerceIn(280.dp, 420.dp).coerceAtMost(width)

@Composable
internal fun AssistantHistoryRow(title: String, onOpen: () -> Unit, onDelete: () -> Unit, selected: Boolean = false) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen),
            contentAlignment = Alignment.CenterStart) {
            Text(title, Modifier.fillMaxWidth().padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Start,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp).semantics { contentDescription = "删除此对话" }) {
            Icon(remember { assistantIcon(AssistantIcon.Delete) }, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

data class CampusMeterSelection(val campus: String, val building: String, val room: String, val roomId: String, val buildingId: String = "", val floor: String = "", val meterKind: String = "ROOM")

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserMessageBubble(text: String) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    Column(horizontalAlignment = Alignment.End) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(20.dp)).excludesKeyboardTapDismiss().combinedClickable(
                onClick = {}, onLongClickLabel = "复制消息", onLongClick = {
                    clipboard.setText(AnnotatedString(text))
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    copied = true
                })) {
            Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        if (copied) Text("已复制", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
data class CampusMeterOption(val id: String, val label: String)
interface CampusMeterDirectory {
    suspend fun tangdaowanBuildings(kind: String): List<CampusMeterOption>
    suspend fun buildings(): List<CampusMeterOption>
    suspend fun floors(buildingId: String): List<CampusMeterOption>
    suspend fun rooms(buildingId: String, floor: String): List<CampusMeterOption>
}
fun interface CampusLibraryDirectory { suspend fun libraries(): List<String> }

data class AssistantIdentity(val accountId: String?, val generation: Long, val blocked: Boolean)
internal fun personalContextChanged(previous: AssistantIdentity, current: AssistantIdentity): Boolean =
    previous.accountId != current.accountId || previous.generation != current.generation || (!previous.blocked && current.blocked)
internal fun publicResults(results: Map<Int, Pair<ToolCall, ToolResult<JsonObject>?>>): Map<Int, Pair<ToolCall, ToolResult<JsonObject>?>> =
    results.filterValues { !personalTool(it.first.id) }
internal fun assistantNeedsInteraction(result: ToolResult<JsonObject>?): Boolean =
    result is ToolResult.NeedInput || (result is ToolResult.Value && result.degradedBy in setOf(ToolError.CAMPUS_NETWORK_REQUIRED, ToolError.INTERACTION_REQUIRED)) || (result is ToolResult.Unavailable &&
        (result.recovery == RecoveryAction.OPEN_GRADES ||
            result.error in setOf(ToolError.AUTH_REQUIRED, ToolError.INTERACTION_REQUIRED, ToolError.CAMPUS_NETWORK_REQUIRED)))

class CampusAssistantPlugin(
    private val store: CampusAssistantConfigStore,
    private val registry: ToolRegistry,
    private val scheduler: ToolScheduler,
    private val accountChanges: StateFlow<AssistantIdentity>,
    private val onConfirmMeter: (CampusMeterSelection) -> Unit = {},
    private val meterDirectory: CampusMeterDirectory? = null,
    private val onClearMeter: () -> Unit = {},
    private val onResetMeter: () -> Unit = onClearMeter,
    private val libraryDirectory: CampusLibraryDirectory? = null,
    private val isIdentityCurrent: (AssistantIdentity) -> Boolean = { true },
) : Plugin, PluginUiContributor {
    private val cards = AssistantCards()
    override val descriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id
    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            AssistantScreen(store, this.registry, scheduler, accountChanges, host, onConfirmMeter, onClearMeter, onResetMeter, meterDirectory, cards, libraryDirectory, isIdentityCurrent)
        })
        registry.addEntry(PluginEntry(UiEntryId.parse(ROUTE.value), pluginId, UiSurface.SERVICE_DIRECTORY,
            20, "小石子", "一句话查询校园信息", UiIcon.ASSISTANT, ROUTE, UiCategory.GENERAL, "小石子 AI 百事通 助手 校园查询"))
    }
    companion object {
        val DESCRIPTOR = PluginDescriptor(id = PluginId.parse("baitong"), version = "1.0.0")
        val ROUTE = PluginRouteId.parse("baitong.home")
    }
}

@Composable
fun CampusAssistantConfigSection(store: CampusAssistantConfigStore) {
    var provider by remember { mutableStateOf(LlmPresets.DEEPSEEK.id) }
    var endpoint by remember { mutableStateOf(LlmPresets.DEEPSEEK.endpoint) }
    var model by remember { mutableStateOf(LlmPresets.DEEPSEEK.defaultModel) }
    var key by remember { mutableStateOf("") }
    var modelOptions by remember { mutableStateOf(LlmPresets.models(LlmPresets.DEEPSEEK.id)) }
    var modelExpanded by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val catalog = remember(store) { LlmModelCatalog(store) }
    var status by remember { mutableStateOf(if (store.isConfigured()) "已保存模型配置" else "尚未配置") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) {
        val saved = withContext(Dispatchers.IO) { runCatching { store.metadata() }.getOrNull() }
        if (saved != null) { provider = saved.providerId; endpoint = saved.endpoint; model = saved.model; modelOptions = LlmPresets.models(provider); status = if (saved.hasApiKey) "已保存 API Key" else "尚未配置" }
    }
    DisposableEffect(Unit) { onDispose { key = "" } }
    Card(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("小石子模型与 API Key", style = MaterialTheme.typography.titleMedium)
        Text("提问、对话上下文和公开查询结果会发送给所选模型服务商；个人结果可选择仅本机显示。")
        val providerOptions = listOf(LlmPresets.DEEPSEEK to "DeepSeek", LlmPresets.ALIYUN to "通义千问", LlmPresets.CUSTOM to "自定义")
        val selectedProviderIndex = providerOptions.indexOfFirst { it.first.id == provider }.coerceAtLeast(0)
        CampusSegmentedTabs(
            tabs = providerOptions.map { it.second },
            selectedIndex = selectedProviderIndex,
            onSelect = { idx ->
                val preset = providerOptions[idx].first
                provider = preset.id
                endpoint = preset.endpoint
                model = preset.defaultModel
                modelOptions = LlmPresets.models(preset.id)
                key = ""
            },
            showSelectedIcon = false,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("校方模型：待学校提供配置", style = MaterialTheme.typography.bodySmall)
        if (provider == LlmPresets.CUSTOM.id) OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS 地址") }, singleLine = true)
        else Text("官方地址：$endpoint", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { modelExpanded = true }) { Text("当前模型：${model.ifBlank { "请选择" }}${LlmPresets.findModel(provider, model)?.contextWindow?.let { " (${it / 1024}K)" } ?: ""} ▾", maxLines = 1) }
                DropdownMenu(expanded = modelExpanded, onDismissRequest = { modelExpanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                    modelOptions.forEach { item -> DropdownMenuItem(text = { Text("${item.displayName} (${item.id})") }, onClick = { model = item.id; modelExpanded = false }) }
                }
            }
            TextButton(enabled = !refreshing, onClick = {
                val target = endpoint; val secret = key; val requestedProvider = provider
                refreshing = true
                scope.launch {
                    val outcome = catalog.fetch(target, secret.takeIf { it.isNotBlank() })
                    refreshing = false
                    if (target != endpoint || requestedProvider != provider || secret != key) return@launch
                    when (outcome) {
                        is ModelListOutcome.Success -> { modelOptions = outcome.models; status = "已刷新可用模型" }
                        ModelListOutcome.MissingKey -> status = "请先输入 API Key"
                        ModelListOutcome.InvalidEndpoint -> status = "请检查 HTTPS 地址"
                        ModelListOutcome.AuthenticationFailed -> status = "API Key 无效或无访问权限"
                        ModelListOutcome.RateLimited -> status = "请求过于频繁，请稍后重试"
                        ModelListOutcome.Unavailable -> status = "模型列表暂不可用"
                        ModelListOutcome.InvalidResponse -> status = "模型列表格式无效"
                    }
                }
            }) { Text(if (refreshing) "刷新中…" else "刷新模型") }
        }
        if (provider == LlmPresets.CUSTOM.id) OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("自定义模型 ID") }, singleLine = true)
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        Text(status)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val target = endpoint; val selectedModel = model; val secret = key; val selectedProvider = provider
                key = ""
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { store.saveSettings(target, selectedModel, secret.takeIf { it.isNotBlank() }, selectedProvider) }.isSuccess }
                    key = ""; status = if (ok) "已保存模型配置" else "保存失败，请检查 HTTPS 地址和输入"
                }
            }) { Text("保存模型配置") }
            TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { store.remove() }; key = ""; status = "已移除 API Key" } }) { Text("移除 API Key") }
        }
    } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AssistantScreen(store: CampusAssistantConfigStore, registry: ToolRegistry, scheduler: ToolScheduler,
    accountChanges: StateFlow<AssistantIdentity>, host: PluginPageHost, onConfirmMeter: (CampusMeterSelection) -> Unit,
    onClearMeter: () -> Unit, onResetMeter: () -> Unit, meterDirectory: CampusMeterDirectory?, cards: AssistantCards, libraryDirectory: CampusLibraryDirectory?,
    isIdentityCurrent: (AssistantIdentity) -> Boolean, listState: LazyListState = rememberLazyListState(),
    conversationStoreOverride: ConversationStore? = null, drawer: DrawerState = rememberDrawerState(DrawerValue.Closed)) {
    val active = LocalPluginPageActive.current
    val context = LocalContext.current
    val conversationStore = remember(context.applicationContext, conversationStoreOverride) { conversationStoreOverride ?: ConversationStore(context.applicationContext) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard = remember(focusManager, keyboardController) {
        {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            Unit
        }
    }
    val keyboardTap = remember { AssistantKeyboardTap() }
    val reducedMotion = rememberCampusReducedMotion()
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val dragging by listState.interactionSource.collectIsDraggedAsState()
    var followState by remember { mutableStateOf(AssistantFollowState.Following) }
    val followLatest = followState == AssistantFollowState.Following
    var newValidatedWhileReading by remember { mutableStateOf(false) }
    var distanceFromBottom by remember { mutableFloatStateOf(0f) }
    val jumpDistancePx = with(LocalDensity.current) { 80.dp.toPx() }
    var question by remember { mutableStateOf("") }
    var localOnly by remember { mutableStateOf(true) }
    var thinkingName by remember { mutableStateOf(ThinkingLevel.OFF.name) }
    var runtimePreferences by remember { mutableStateOf(AssistantRuntimePreferences(localOnly = true)) }
    var runtimeLoaded by remember { mutableStateOf(false) }
    val thinking = ThinkingLevel.valueOf(thinkingName)
    var showRuntimeConfig by remember { mutableStateOf(false) }
    var modelUnavailable by remember { mutableStateOf(false) }
    var confirmModel by remember { mutableStateOf<String?>(null) }
    var showUsage by remember { mutableStateOf(false) }
    var modelMetadata by remember { mutableStateOf<LlmConfigMetadata?>(null) }
    var isConfigured by remember { mutableStateOf(false) }
    var selectedModel by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var history by remember { mutableStateOf<List<ChatConversation>>(emptyList()) }
    var historyRefreshRevision by remember { mutableLongStateOf(0L) }
    var personalHistoryBlocked by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var personalRunning by remember { mutableStateOf(false) }
    var runRevision by remember { mutableLongStateOf(0L) }
    var identityRevision by remember { mutableLongStateOf(0L) }
    var selectedMeter by remember { mutableStateOf<CampusMeterSelection?>(null) }
    var meterCampus by remember { mutableStateOf("TDW") }
    var meterKind by remember { mutableStateOf("ROOM") }
    var meterBuilding by remember { mutableStateOf("") }
    var meterRoom by remember { mutableStateOf("") }
    val cardJobs = remember { mutableMapOf<Pair<ConversationTurn, Int>, Job>() }
    val cardAttempts = remember { mutableMapOf<Pair<ConversationTurn, Int>, Long>() }
    var persistStoppedTurn by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun current(identity: AssistantIdentity): Boolean =
        identity == accountChanges.value && !identity.blocked && isIdentityCurrent(identity)
    fun refreshHistory() {
        val refreshRevision = ++historyRefreshRevision
        val refreshIdentity = accountChanges.value
        val historyAllowed = !personalHistoryBlocked
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val key = runCatching { store.load()?.apiKey }.getOrNull().orEmpty()
                fun redact(value: String): String = if (sensitiveText(value, key)) "[已隐藏敏感信息]" else value
                runCatching {
                    conversationStore.load().filter { conversation ->
                        !conversation.containsPersonal || (historyAllowed && refreshIdentity.accountId != null && current(refreshIdentity))
                    }.map { conversation ->
                        conversation.copy(title = redact(conversation.title), messages = conversation.messages.map {
                            it.copy(content = redact(it.content), reasoning = redact(it.reasoning))
                        })
                    }
                }.getOrDefault(emptyList())
            }
            if (refreshRevision == historyRefreshRevision && refreshIdentity == accountChanges.value) history = loaded
        }
    }
    LaunchedEffect(cards) {
        cards.persistenceVersion.collect { refreshHistory() }
    }
    LaunchedEffect(cards) {
        cards.runtimePersistenceFailed.collect { failed ->
            if (failed) {
                localOnly = true; runtimeLoaded = false
                runRevision++; job?.cancel(); job = null; pending = false; personalRunning = false
                status = "本机隐私偏好保存失败，已停止请求"
            }
        }
    }
    fun snapshot(): ChatConversation = ChatConversation(cards.sessionId,
        cards.turns.firstOrNull { it.role == "user" }?.text?.take(80)?.ifBlank { "新对话" } ?: "新对话",
        toStoredMessages(cards.turns), cards.personal,
        updatedAtEpochMillis = System.currentTimeMillis(), modelOrigin = cards.modelOrigin)
    fun saveRuntime() {
        if (!runtimeLoaded) return
        val choice = AssistantRuntimeChoice(selectedModel, thinkingName, cards.modelOrigin)
        runtimePreferences = runtimePreferences.copy(localOnly = localOnly, activeId = cards.sessionId,
            choices = (runtimePreferences.choices - cards.sessionId).entries.toList().takeLast(50).associate { it.toPair() } + (cards.sessionId to choice))
        cards.enqueuePreferences(conversationStore, runtimePreferences, conversationStore.revision())
    }
    fun applyChoice(id: String, origin: String?) {
        val choice = runtimePreferences.choices[id]?.takeIf { it.origin == origin }
        selectedModel = choice?.modelId ?: modelMetadata?.model.orEmpty()
        thinkingName = choice?.thinkingLevel?.takeIf { name -> ThinkingLevel.entries.any { it.name == name } } ?: ThinkingLevel.OFF.name
    }
    fun persist(ticket: Long, expectedRun: Long, expectedIdentityRevision: Long) {
        if (expectedRun != runRevision || expectedIdentityRevision != identityRevision) return
        // Enqueue synchronously at the time the snapshot is made. The single consumer
        // writes in that same order using the original revision ticket.
        cards.enqueueSnapshot(conversationStore, snapshot(), ticket)
    }
    fun newConversation() {
        runRevision++
        job?.cancel(); job = null; cardJobs.values.forEach { it.cancel() }; cardJobs.clear()
        pending = false; personalRunning = false; persistStoppedTurn = null
        modelUnavailable = false; confirmModel = null
        cards.turns.clear(); cards.personal = false; cards.modelOrigin = null
        cards.sessionId = java.util.UUID.randomUUID().toString(); question = ""; status = ""; followState = AssistantFollowState.Following; newValidatedWhileReading = false
        selectedModel = modelMetadata?.model.orEmpty(); thinkingName = ThinkingLevel.OFF.name
        saveRuntime()
        onResetMeter(); selectedMeter = null
    }
    fun retry(turn: ConversationTurn, index: Int, call: ToolCall) {
        if (!active) return
        val key = turn to index
        cardJobs.remove(key)?.cancel()
        val attempt = (cardAttempts[key] ?: 0L) + 1L
        cardAttempts[key] = attempt
        val sessionId = cards.sessionId
        val identity = accountChanges.value
        val ticket = conversationStore.revision()
        val expectedRun = runRevision
        val expectedIdentityRevision = identityRevision
        turn.results = turn.results + (index to (call to null))
        turn.activeTools = turn.activeTools + index
        cardJobs[key] = scope.launch {
            try { scheduler.execute(listOf(call)) { _, result ->
                if (cardAttempts[key] == attempt && cards.sessionId == sessionId && expectedRun == runRevision && (!personalTool(call.id) || current(identity))) {
                    turn.results = turn.results + (index to (call to result))
                    persist(ticket, expectedRun, expectedIdentityRevision)
                }
            } } finally {
                if (cardAttempts[key] == attempt) turn.activeTools = turn.activeTools - index
            }
        }
    }
    fun confirmMeter(turn: ConversationTurn, index: Int, call: ToolCall, selection: CampusMeterSelection) {
        cards.turns.forEach { previous -> previous.results = previous.results.mapValues { (key, value) ->
            if (value.first.id == "power.dorm") {
                val cardKey = previous to key
                cardAttempts[cardKey] = (cardAttempts[cardKey] ?: 0L) + 1L
                cardJobs.remove(cardKey)?.cancel()
                previous.activeTools = previous.activeTools - key
                value.first to ToolResult.NeedInput(setOf(InputField.METER))
            } else value
        } }
        selectedMeter = selection; onConfirmMeter(selection); retry(turn, index, call)
    }
    LaunchedEffect(conversationStore) {
        val startupIdentity = accountChanges.value
        val startupRevision = identityRevision
        fun startupCurrent() = startupIdentity == accountChanges.value && startupRevision == identityRevision && !personalHistoryBlocked
        val loaded = withContext(Dispatchers.IO) { runCatching { conversationStore.runtimePreferences() } }
        if (!startupCurrent()) return@LaunchedEffect
        val metadata = withContext(Dispatchers.IO) { runCatching { store.metadata() }.getOrNull() }
        if (!startupCurrent()) return@LaunchedEffect
        modelMetadata = metadata
        if (loaded.isFailure) { localOnly = true; status = "本机隐私偏好读取失败，个人数据仅在本机保留"; return@LaunchedEffect }
        runtimePreferences = loaded.getOrThrow(); localOnly = runtimePreferences.localOnly
        val conversations = withContext(Dispatchers.IO) { runCatching { conversationStore.load() }.getOrDefault(emptyList()) }
        if (!startupCurrent()) return@LaunchedEffect
        val restored = conversations
            .firstOrNull { it.id == runtimePreferences.activeId && (!it.containsPersonal || (!accountChanges.value.blocked && accountChanges.value.accountId != null && isIdentityCurrent(accountChanges.value))) }
        if (cards.turns.isEmpty() && restored != null) {
            cards.sessionId = restored.id; cards.personal = restored.containsPersonal; cards.modelOrigin = restored.modelOrigin
            restored.messages.forEach { message ->
                cards.turns.add(ConversationTurn(message.role, message.content, message.reasoning, restored.containsPersonal).also { turn ->
                    turn.committed = true; turn.results = message.cards.mapNotNull(::decodeCard).toMap()
                    turn.usage = message.usage; turn.lastPrompt = message.lastPrompt; turn.lastCompletion = message.lastCompletion; turn.reasoningSeconds = message.reasoningSeconds; turn.usageModel = message.usageModel
                })
            }
        }
        applyChoice(cards.sessionId, cards.modelOrigin)
        if (!cards.runtimePersistenceFailed.value) runtimeLoaded = true
    }
    LaunchedEffect(conversationStore, active) { refreshHistory(); modelMetadata = withContext(Dispatchers.IO) { runCatching { store.metadata() }.getOrNull() }; isConfigured = withContext(Dispatchers.IO) { store.isConfigured() } }
    var userScrolling by remember { mutableStateOf(false) }
    var userFling by remember { mutableStateOf(false) }
    var autoScrollJob by remember { mutableStateOf<Job?>(null) }
    val userScrollConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    autoScrollJob?.cancel()
                    userScrolling = true
                    followState = AssistantFollowState.ReadingHistory
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput || userFling) {
                    distanceFromBottom = assistantDistanceAfterDrag(distanceFromBottom, consumed.y)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (userScrolling) userFling = true
                return Velocity.Zero
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (userFling) {
                    userFling = false
                    userScrolling = false
                    val atBottom = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 1
                    followState = assistantFollowAfterUserScroll(atBottom)
                    if (atBottom) { distanceFromBottom = 0f; newValidatedWhileReading = false }
                }
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow {
            val atBottom = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 1
            listOf(dragging, listState.isScrollInProgress, userScrolling, followState == AssistantFollowState.Following, atBottom,
                listState.layoutInfo.totalItemsCount, userFling)
        }.collect { values ->
            val dragged = values[0] as Boolean
            val scrolling = values[1] as Boolean
            val fromUser = values[2] as Boolean
            val atBottom = values[4] as Boolean
            val flinging = values[6] as Boolean
            if (dragged) {
                autoScrollJob?.cancel()
                userScrolling = true
                followState = AssistantFollowState.ReadingHistory
            } else if (fromUser && !scrolling && !flinging) {
                userScrolling = false
                followState = assistantFollowAfterUserScroll(atBottom)
                if (atBottom) { distanceFromBottom = 0f; newValidatedWhileReading = false }
            }
        }
    }
    val disclosureAnchor = rememberAssistantDisclosureAnchor(listState, cards.sessionId)
    fun goToLatest() {
        followState = AssistantFollowState.Following
        newValidatedWhileReading = false
        distanceFromBottom = 0f
        autoScrollJob?.cancel()
        autoScrollJob = scope.launch {
            if (reducedMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }
    LaunchedEffect(accountChanges) {
        var previous = accountChanges.value
        accountChanges.collect { current ->
            val changed = personalContextChanged(previous, current)
            previous = current
            if (changed) {
                identityRevision++
                personalHistoryBlocked = true
                historyRefreshRevision++
                history = history.filterNot { it.containsPersonal }
                if (personalRunning) { runRevision++; job?.cancel(); job = null; persistStoppedTurn = null; pending = false; personalRunning = false }
                cardJobs.entries.toList().forEach { (key, task) ->
                    if (key.first.results[key.second]?.first?.id?.let(::personalTool) == true) { task.cancel(); cardJobs.remove(key) }
                }
                if (cards.personal) {
                    val retained = cards.turns.mapNotNull { turn ->
                        if (!turn.personal) turn else publicResults(turn.results).takeIf { it.isNotEmpty() }?.let {
                            ConversationTurn("assistant").also { public -> public.results = it; public.committed = true }
                        }
                    }
                    cards.turns.clear(); cards.turns.addAll(retained); cards.personal = false; cards.sessionId = java.util.UUID.randomUUID().toString()
                }
                onResetMeter(); selectedMeter = null
                val cleared = withContext(Dispatchers.IO) { runCatching { conversationStore.clearPersonal() } }
                if (cleared.isFailure) {
                    localOnly = true; runtimeLoaded = false
                    runRevision++; job?.cancel(); job = null; pending = false; personalRunning = false
                    status = "个人会话清理未完成，已停止请求"
                    return@collect
                }
                val restoredPreferences = withContext(Dispatchers.IO) { runCatching { conversationStore.runtimePreferences() } }
                if (restoredPreferences.isFailure) {
                    localOnly = true; runtimeLoaded = false
                    runRevision++; job?.cancel(); job = null; pending = false; personalRunning = false
                    status = "本机隐私偏好读取失败，已停止请求"
                } else {
                    runtimePreferences = restoredPreferences.getOrThrow()
                    localOnly = runtimePreferences.localOnly
                    personalHistoryBlocked = false
                    applyChoice(cards.sessionId, cards.modelOrigin)
                    if (!cards.runtimePersistenceFailed.value) runtimeLoaded = true
                }
                refreshHistory()
            }
        }
    }
    LaunchedEffect(active) {
        if (!active) { runRevision++; job?.cancel(); job = null; persistStoppedTurn = null; cardJobs.values.forEach { it.cancel() }; cardJobs.clear(); cards.turns.forEach { it.activeTools = emptySet() }; pending = false; personalRunning = false }
    }
    DisposableEffect(Unit) { onDispose { job?.cancel(); cardJobs.values.forEach { it.cancel() } } }
    fun stopGeneration() {
        persistStoppedTurn?.invoke()
        persistStoppedTurn = null
        runRevision++
        job?.cancel(); job = null
        cards.turns.forEach { it.activeTools = emptySet() }
        pending = false; personalRunning = false
    }

    fun send(text: String, historyEnd: Int? = null) {
        if (!active || pending || text.isBlank() || !runtimeLoaded) return
        if (modelUnavailable) { status = "请先选择同一服务的其他模型并确认"; return }
        if (!isConfigured) { status = "请先设置 API Key"; return }
        val ticket = conversationStore.revision()
        val expectedRun = ++runRevision
        val expectedSession = cards.sessionId
        val expectedIdentityRevision = identityRevision
        val identity = accountChanges.value
        val requestModel = selectedModel
        val requestLocalOnly = localOnly
        val requestThinking = thinking
        val historyOrigin = cards.modelOrigin
        val continuingConversation = cards.turns.isNotEmpty()
        val submittedDraft = question
        val preceding = if (historyEnd == null) cards.turns.toList() else cards.turns.take(historyEnd)
        val user = ConversationTurn("user", text.trim())
        val answer = ConversationTurn("assistant")
        status = ""; pending = true
        val contextMessages = toModelHistory(preceding + user, requestLocalOnly)
        personalRunning = !requestLocalOnly && contextMessages.any { it.containsPersonal }
        job = scope.launch {
            var accepted = false
            var usageModel: String? = null
            var thinkingStarted: Long? = null
            var thinkingMillis = 0L
            fun finishThinking() {
                thinkingStarted?.let { thinkingMillis += (android.os.SystemClock.elapsedRealtime() - it).coerceAtLeast(0) }
                thinkingStarted = null
                answer.thinkingActive = false
                if (answer.reasoning.isNotEmpty()) answer.reasoningSeconds = thinkingMillis / 1000
            }
            persistStoppedTurn = {
                finishThinking()
                if (accepted && (!personalRunning || current(identity))) {
                    persist(ticket, expectedRun, expectedIdentityRevision)
                }
            }
            try {
                var batchBase = 0
                val outcome = OpenAiAgent(store, registry, scheduler).run(contextMessages, requestLocalOnly, requestThinking,
                    isPersonalCurrent = { current(identity) }, modelOverride = requestModel.takeIf { it.isNotBlank() },
                    historyOrigin = historyOrigin, continuingConversation = continuingConversation) { event ->
                    if (expectedRun != runRevision || expectedSession != cards.sessionId ||
                        (event !is AgentEvent.InputAccepted && cards.turns.none { it.id == answer.id && it === answer })) return@run
                    if ((personalRunning || (event is AgentEvent.ToolStarted && personalTool(event.call.id)) ||
                                (event is AgentEvent.ToolFinished && event.personal)) &&
                        !current(identity)) return@run
                    when (event) {
                        is AgentEvent.InputAccepted -> {
                            cards.modelOrigin = event.origin
                            saveRuntime()
                            usageModel = event.usageModel
                            if (personalRunning) {
                                user.personal = true; answer.personal = true; cards.personal = true
                            }
                            user.entryPending = true; answer.entryPending = true
                            cards.turns.add(user); cards.turns.add(answer)
                            if (historyEnd == null && text == submittedDraft && question == submittedDraft) {
                                question = ""
                                dismissKeyboard()
                            }
                            goToLatest()
                            accepted = true
                        }
                        AgentEvent.WaitingForReply -> {
                            answer.receivingStage = null
                            answer.receivingStartedAt = android.os.SystemClock.elapsedRealtime()
                            answer.thinkingActive = true
                            if (requestThinking != ThinkingLevel.OFF) {
                                thinkingStarted = android.os.SystemClock.elapsedRealtime()
                            }
                        }
                        is AgentEvent.Receiving -> answer.receivingStage = event.stage
                        is AgentEvent.ValidatedReply -> {
                            if (followState == AssistantFollowState.ReadingHistory && event.finalAnswer) newValidatedWhileReading = true
                            val process = if (event.finalAnswer) event.reasoning else
                                listOf(event.reasoning, event.text).filter(String::isNotBlank).joinToString("\n\n")
                            if (process.isNotBlank()) {
                                if (answer.reasoning.isNotEmpty()) answer.reasoning += "\n\n"
                                answer.reasoning += process
                            }
                            if (event.finalAnswer) { answer.flushRevision = 0; answer.revealCursor = null; answer.revealing = event.text.isNotBlank(); answer.replyEntryPending = event.text.isNotBlank(); answer.text = event.text }
                            finishThinking()
                        }
                        is AgentEvent.Usage -> { answer.usage = event.total; answer.lastPrompt = event.lastPrompt; answer.lastCompletion = event.lastCompletion; answer.usageModel = usageModel }
                        is AgentEvent.ToolStarted -> {
                            if (personalTool(event.call.id)) { personalRunning = true; cards.personal = true; user.personal = true; answer.personal = true }
                            if (event.index == 0) batchBase = (answer.results.keys.maxOrNull() ?: -1) + 1
                            answer.activeTools = answer.activeTools + (batchBase + event.index)
                            answer.results = answer.results + ((batchBase + event.index) to (event.call to null))
                        }
                        is AgentEvent.ToolFinished -> {
                            answer.activeTools = answer.activeTools - (batchBase + event.index)
                            answer.results = answer.results + ((batchBase + event.index) to (event.call to event.result))
                        }
                    }
                }
                if (expectedRun != runRevision || expectedSession != cards.sessionId || (accepted && answer !in cards.turns)) return@launch
                finishThinking()
                when (outcome) {
                    AgentOutcome.Complete -> answer.committed = true
                    AgentOutcome.MissingConfiguration -> status = "请先设置 API Key"
                    AgentOutcome.SensitiveInput -> status = "请勿发送账号、密码、验证码或 API Key"
                    AgentOutcome.ConversationOriginChanged -> status = "历史对话保留在本机。请新建对话以使用当前模型服务"
                    AgentOutcome.AuthenticationFailed -> status = "API Key 无效或无访问权限"
                    AgentOutcome.RateLimited -> status = "模型请求过于频繁，请稍后重试"
                    AgentOutcome.NetworkError -> status = "无法连接模型服务，请检查网络"
                    AgentOutcome.UnsupportedOptions -> status = "服务商不支持当前请求配置，请调整模型或思考程度"
                    AgentOutcome.ModelUnavailable -> { modelUnavailable = true; status = "当前模型不可用，请选择同一服务的其他模型并确认后重试" }
                    AgentOutcome.InvalidResponse -> { answer.text = ""; answer.reasoning = ""; status = "模型返回内容无法识别，请重试" }
                    AgentOutcome.StepLimit -> status = "已达到本次查询步骤上限"
                    AgentOutcome.ContextChanged -> status = "个人账号状态已变化，个人查询已停止"
                }
                if (accepted && outcome == AgentOutcome.Complete) {
                    persist(ticket, expectedRun, expectedIdentityRevision)
                }
            } finally {
                if (expectedRun == runRevision) {
                    finishThinking()
                    answer.activeTools = emptySet()
                    persistStoppedTurn = null; pending = false; personalRunning = false
                }
            }
        }
    }
    if (showRuntimeConfig) AssistantRuntimeSheet(onDismissRequest = { showRuntimeConfig = false }) {
        Text("运行配置", style = MaterialTheme.typography.titleLarge)
        AssistantRuntimeGroup {
            val provider = assistantProvider(modelMetadata?.providerId)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistantProviderMark(provider, Modifier.size(22.dp))
                Text("供应商 · ${provider.label}", style = MaterialTheme.typography.titleSmall)
            }
            var chooseModel by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { chooseModel = true }) { Text("模型：${selectedModel.ifBlank { "未配置" }} ▾") }
                DropdownMenu(expanded = chooseModel, onDismissRequest = { chooseModel = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                    val options = modelMetadata?.let { LlmPresets.models(it.providerId) }.orEmpty()
                    (listOf(selectedModel).filter { it.isNotBlank() } + options.map { it.id }).distinct().forEach { id ->
                        DropdownMenuItem(text = { Text(id) }, onClick = {
                            if (modelUnavailable && id != selectedModel) confirmModel = id
                            else { selectedModel = id; saveRuntime() }
                            chooseModel = false
                        })
                    }
                }
            }
            Text("思考程度", style = MaterialTheme.typography.titleSmall)
            val thinkingRowScroll = rememberScrollState()
            Row(
                Modifier.horizontalScrollEdgeFade(thinkingRowScroll).horizontalScroll(thinkingRowScroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(ThinkingLevel.OFF to "关", ThinkingLevel.LOW to "低", ThinkingLevel.MEDIUM to "中", ThinkingLevel.HIGH to "高").forEach { (level, label) ->
                    FilterChip(selected = thinking == level, onClick = { thinkingName = level.name; saveRuntime() }, label = { Text(label) })
                }
            }
        }
        AssistantRuntimeGroup {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("仅本机个人数据", Modifier.weight(1f))
                Switch(checked = localOnly, enabled = runtimeLoaded, onCheckedChange = { enabled ->
                    if (enabled && pending) stopGeneration()
                    if (enabled) {
                        cardJobs.forEach { (key, task) ->
                            cardAttempts[key] = (cardAttempts[key] ?: 0L) + 1L
                            task.cancel()
                        }
                        cardJobs.clear(); cards.turns.forEach { it.activeTools = emptySet() }
                    }
                    localOnly = enabled
                    if (enabled && runCatching { conversationStore.markPrivacyPending() }.isFailure) {
                        runtimeLoaded = false; status = "本机隐私偏好保存失败，已停止请求"
                    } else saveRuntime()
                })
            }
            Text("开启后，个人查询结果和已标记为个人内容的历史消息仅在本机显示。", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { showRuntimeConfig = false; host.openSchoolAccountSettings() }) { Text("模型与 API Key 设置") }
    }
    confirmModel?.let { choice ->
        AlertDialog(onDismissRequest = { confirmModel = null }, title = { Text("更换模型") },
            text = { Text("使用当前服务的 $choice 继续此对话？") },
            confirmButton = { TextButton(onClick = { selectedModel = choice; modelUnavailable = false; confirmModel = null; saveRuntime() }) { Text("确认") } },
            dismissButton = { TextButton(onClick = { confirmModel = null }) { Text("取消") } })
    }
    cards.turns.forEach { turn ->
        LaunchedEffect(turn.id, turn.text) {
            val source = turn.text
            val prepared = if (source.isBlank()) null else withContext(Dispatchers.Default) { prepareAssistantMarkdown(source) }
            if (turn.text == source && cards.turns.any { it === turn }) turn.preparedReply = prepared
        }
    }
    val window = com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo.current
    ModalNavigationDrawer(modifier = Modifier.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.Escape -> if (drawer.isOpen) { scope.launch { drawer.close() }; true } else false
                    Key.PageUp, Key.PageDown -> {
                        autoScrollJob?.cancel(); userScrolling = true; followState = AssistantFollowState.ReadingHistory
                        val distance = listState.layoutInfo.viewportSize.height.toFloat() * if (event.key == Key.PageUp) 1f else -1f
                        scope.launch {
                            val before = distanceFromBottom
                            val consumed = listState.scrollBy(distance)
                            if (distanceFromBottom == before) distanceFromBottom = assistantDistanceAfterDrag(before, consumed)
                            userScrolling = false
                            val atBottom = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 1
                            followState = assistantFollowAfterUserScroll(atBottom)
                            if (atBottom) { distanceFromBottom = 0f; newValidatedWhileReading = false }
                        }
                        true
                    }
                    else -> false
                }
            }, drawerState = drawer, drawerContent = {
        ModalDrawerSheet(drawerState = drawer, modifier = Modifier.width(assistantDrawerWidth(window.widthDp, window.heightDp))) { Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) { Text("历史对话", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { newConversation(); scope.launch { drawer.close() } }) { Text("＋ 新对话") }
            val today = java.time.LocalDate.now(ZoneId.of("Asia/Shanghai"))
            val groups = history.groupBy { item ->
                val date = if (item.updatedAtEpochMillis > 0) java.time.Instant.ofEpochMilli(item.updatedAtEpochMillis).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate() else null
                when { date == today -> "今天"; date == today.minusDays(1) -> "昨天"; date != null && !date.isBefore(today.minusDays(7)) -> "7 天内"; else -> "更早" }
            }
            listOf("今天", "昨天", "7 天内", "更早").forEach { group ->
              groups[group]?.let { entries ->
                Text(group, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                entries.forEach { item -> AssistantHistoryRow(title = item.title, selected = cards.sessionId == item.id, onOpen = {
                    newConversation()
                    if (item.messages.isNotEmpty()) {
                        cards.sessionId = item.id; cards.personal = item.containsPersonal; cards.modelOrigin = item.modelOrigin
                    }
                    applyChoice(cards.sessionId, cards.modelOrigin); saveRuntime()
                    item.messages.forEach { message ->
                        cards.turns.add(ConversationTurn(message.role, message.content, message.reasoning, item.containsPersonal).also { turn ->
                            turn.committed = true
                            turn.results = message.cards.mapNotNull(::decodeCard).toMap()
                            turn.usage = message.usage; turn.lastPrompt = message.lastPrompt; turn.lastCompletion = message.lastCompletion; turn.reasoningSeconds = message.reasoningSeconds; turn.usageModel = message.usageModel
                        })
                    }
                    scope.launch { drawer.close() }
                }, onDelete = {
                    if (cards.sessionId == item.id) newConversation()
                    runtimePreferences = runtimePreferences.copy(choices = runtimePreferences.choices - item.id)
                    scope.launch { withContext(Dispatchers.IO) { conversationStore.delete(item.id) }; refreshHistory(); saveRuntime() }
                }) }
              }
            }
            if (history.isNotEmpty()) TextButton(onClick = { newConversation(); runtimePreferences = runtimePreferences.copy(choices = emptyMap()); scope.launch { withContext(Dispatchers.IO) { conversationStore.clear() }; refreshHistory(); saveRuntime() } }) { Text("清空历史") }
        } }
    }) {
        val adaptive = com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo.current
        val readableWidth = when {
            adaptive.widthDp < 600.dp -> adaptive.widthDp
            adaptive.widthDp < 840.dp -> 720.dp
            else -> 760.dp
        }
        val thinkingLabel = when (thinking) {
            ThinkingLevel.OFF -> "关"
            ThinkingLevel.LOW -> "低"
            ThinkingLevel.MEDIUM -> "中"
            ThinkingLevel.HIGH -> "高"
        }
        val runtimeLabel = "${selectedModel.ifBlank { "模型" }} · 思考$thinkingLabel${if (localOnly) " · 仅本机" else ""}"
        val latestTurn = cards.turns.lastOrNull()
        val headerSubtitle = when {
            pending && latestTurn?.thinkingActive == true -> assistantReceivingLabel(latestTurn.receivingStage)
            pending && latestTurn?.activeTools?.isNotEmpty() == true -> "正在查询校园数据"
            pending -> "正在准备回复"
            selectedModel.isNotBlank() -> "$selectedModel · 思考$thinkingLabel"
            else -> "尚未配置模型"
        }
        LodyGlassScaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.align(Alignment.Center).widthIn(max = readableWidth).fillMaxWidth().lodyHeaderFade()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistantCircleButton(AssistantIcon.Back, "返回", host::back)
                        AssistantCircleButton(AssistantIcon.History, "历史对话", { scope.launch { drawer.open() } })
                        AssistantHeaderTitle(headerSubtitle, Modifier.weight(1f).padding(start = 4.dp))
                        AssistantCircleButton(AssistantIcon.New, "新建对话", ::newConversation)
                        AssistantCircleButton(AssistantIcon.Settings, "模型设置", host::openSchoolAccountSettings)
                    }
                }
            } },
            bottomBar = {
                Box(Modifier.fillMaxWidth().lodyBottomFade().navigationBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
                    AssistantComposer(
                        question = question,
                        onQuestionChange = { question = it },
                        status = status,
                        providerId = modelMetadata?.providerId,
                        runtimeLabel = runtimeLabel,
                        runtimeSelected = thinking != ThinkingLevel.OFF || localOnly,
                        configured = isConfigured,
                        pending = pending,
                        revealing = latestTurn?.revealing == true,
                        canSend = question.isNotBlank() && active,
                        onRuntimeConfig = { showRuntimeConfig = true },
                        onConfigure = host::openSchoolAccountSettings,
                        onStop = ::stopGeneration,
                        onShowFull = { latestTurn?.let { it.flushRevision++ } },
                        onSend = { send(question) },
                        inputEnabled = active && !showRuntimeConfig,
                        modifier = Modifier.widthIn(max = readableWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        usage = {
                        val effectiveModel = if (modelMetadata?.providerId == LlmPresets.DEEPSEEK.id && selectedModel in setOf("deepseek-chat", "deepseek-reasoner")) {
                            if (thinking == ThinkingLevel.OFF) "deepseek-chat" else "deepseek-reasoner"
                        } else selectedModel
                        val usageModel = "${modelMetadata?.providerId.orEmpty()}:$effectiveModel"
                        val lastUsageTurn = cards.turns.lastOrNull()?.takeIf { it.usageModel == usageModel && it.lastPrompt != null && it.lastCompletion != null }
                        val used = lastUsageTurn?.let { (it.lastPrompt ?: 0L) + (it.lastCompletion ?: 0L) }
                        val window = modelMetadata?.let { LlmPresets.findModel(it.providerId, effectiveModel)?.contextWindow }
                        if (used != null && window != null && window > 0) Box {
                            val fraction = (used.toDouble() / window).coerceIn(0.0, 1.0).toFloat()
                            IconButton(onClick = { showUsage = true }, modifier = Modifier.size(48.dp).semantics {
                                    contentDescription = "上下文已用 ${(fraction * 100).toInt()}%"
                                }) {
                                    CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                }
                            DropdownMenu(expanded = showUsage, onDismissRequest = { showUsage = false }) {
                                Column(Modifier.widthIn(min = 220.dp, max = 300.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("上下文 · ${(fraction * 100).toInt()}%")
                                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                                    Text("$used / $window tokens", style = MaterialTheme.typography.bodySmall)
                                    val input = cards.turns.mapNotNull { it.usage?.prompt }.sum()
                                    val output = cards.turns.mapNotNull { it.usage?.completion }.sum()
                                    Text("本会话：输入 $input · 输出 $output · 合计 ${input + output}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxHeight().widthIn(max = readableWidth).fillMaxWidth().padding(horizontal = 16.dp)) {
                    Box(Modifier.weight(1f).fillMaxWidth().dismissesKeyboardOnTap(keyboardTap, dismissKeyboard)) {
                        val workingKeys by remember(cards) {
                            derivedStateOf {
                                buildSet {
                                    cards.turns.forEach { turn ->
                                        if (turn.thinkingActive) {
                                            add(turn.id + ":status")
                                            add(turn.id + ":reasoning")
                                        }
                                        if (turn.activeTools.isNotEmpty()) add(turn.id + ":tools")
                                    }
                                }
                            }
                        }
                        val hasVisibleMotion by remember(listState) {
                            derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key in workingKeys } }
                        }
                        val suggestionOffsetPx = with(LocalDensity.current) { 4.dp.roundToPx() }
                        val conversationAlpha = animateFloatAsState(if (cards.turns.isEmpty()) 0f else 1f,
                            tween(if (reducedMotion) 0 else 160, easing = LodyMotion.smoothOut), label = "conversation transition")
                        val transcriptViewportHeight by remember(listState) {
                            derivedStateOf {
                                with(listState.layoutInfo) {
                                    (viewportEndOffset - viewportStartOffset - beforeContentPadding - afterContentPadding)
                                        .coerceAtLeast(0)
                                }
                            }
                        }
                        val topPadding = innerPadding.calculateTopPadding() + 16.dp
                        val bottomPadding = innerPadding.calculateBottomPadding() + 16.dp
                        CompositionLocalProvider(LocalAssistantKeyboardTap provides keyboardTap) {
                            AssistantWorkingMotion(active && hasVisibleMotion) {
                                LazyColumn(
                                    Modifier.fillMaxSize().testTag("assistant-transcript")
                                        .graphicsLayer { alpha = conversationAlpha.value }
                                        .consumeWindowInsets(innerPadding).nestedScroll(userScrollConnection)
                                        .assistantTranscriptScrollbar(listState, topPadding = topPadding, bottomPadding = bottomPadding),
                                    state = listState,
                                    reverseLayout = true,
                                    verticalArrangement = Arrangement.Top,
                                    contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
                                ) {
                        item(key = "transcript-end", contentType = "anchor") { Spacer(Modifier.height(1.dp)) }
                        cards.turns.asReversed().forEach { turn ->
                            if (turn.role == "user") {
                                item(key = turn.id, contentType = "user") {
                                    AssistantEntryMotion(turn.entryPending, onConsumed = { turn.entryPending = false }) {
                                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                                            UserMessageBubble(turn.text)
                                        }
                                    }
                                }
                            } else {
                                if (turn.text.isNotBlank()) {
                                    item(key = turn.id + ":actions", contentType = "actions") {
                                        AssistantReplyActions(
                                            text = turn.text,
                                            usage = turn.usage,
                                            onRegenerate = {
                                                val answerIndex = cards.turns.indexOf(turn)
                                                val userIndex = cards.turns.take(answerIndex.coerceAtLeast(0)).indexOfLast { it.role == "user" }
                                                if (userIndex >= 0) send(cards.turns[userIndex].text, userIndex)
                                            },
                                            regenerateEnabled = !pending,
                                        )
                                    }
                                    val prepared = turn.preparedReply?.takeIf { it.source == turn.text }
                                    val blocks = prepared?.blocks.orEmpty()
                                    blocks.asReversed().forEach { block ->
                                        item(key = turn.id + ":reply:" + block.block::class.simpleName + ":" + block.range.start,
                                            contentType = "reply:" + block.block::class.simpleName) {
                                            val tail = block === blocks.lastOrNull()
                                            LaunchedEffect(block, tail, turn.revealing) {
                                                if (tail && turn.revealing &&
                                                    block.block !is MarkdownBlock.Paragraph &&
                                                    block.block !is MarkdownBlock.ListItem &&
                                                    block.block !is MarkdownBlock.Quote
                                                ) turn.revealing = false
                                            }
                                            AssistantEntryMotion(play = tail && turn.replyEntryPending, onConsumed = { turn.replyEntryPending = false }) {
                                                AssistantMarkdownBlock(block, reveal = tail && turn.revealing, following = followLatest,
                                                    flushRevision = turn.flushRevision, initialVisible = turn.revealCursor,
                                                    viewportHeightPx = if (tail && turn.revealing) transcriptViewportHeight else 0,
                                                    onProgress = { turn.revealCursor = it }, onRevealFinished = { turn.revealing = false })
                                            }
                                        }
                                    }
                                }
                                if (turn.results.isNotEmpty()) {
                                    turn.results.toSortedMap(compareByDescending { it }).filterValues { turn.toolsExpanded || assistantNeedsInteraction(it.second) }.forEach { (index, pair) ->
                                        item(key = turn.id + ":tool:" + index, contentType = "tool") {
                                            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).excludesKeyboardTapDismiss()) { Column(Modifier.padding(12.dp)) {
                                            val toolState = when (pair.second) {
                                                null -> if (assistantToolIsRunning(turn.activeTools, index)) AssistantAgentIndicatorState.Working else null
                                                is ToolResult.Value -> AssistantAgentIndicatorState.Done
                                                is ToolResult.Empty -> AssistantAgentIndicatorState.Done
                                                is ToolResult.NeedInput -> AssistantAgentIndicatorState.Waiting
                                                is ToolResult.Unavailable -> AssistantAgentIndicatorState.Error
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (toolState != null) {
                                                    AssistantAgentIndicator(toolState)
                                                }
                                                Text(toolTitle(pair.first.id), style = MaterialTheme.typography.titleSmall)
                                            }
                                            when (val result = pair.second) {
                                                null -> if (assistantToolIsRunning(turn.activeTools, index)) {
                                                    Text("正在查询…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                } else Text("查询已停止，可重试")
                                                is ToolResult.Value -> {
                                                    StructuredResult(pair.first.id, result.data)
                                                    if (localOnly && personalTool(pair.first.id)) {
                                                        Text("已开启仅本机个人数据", style = MaterialTheme.typography.labelSmall)
                                                    }
                                                    SourceDetails(result.source, pair.first.id)
                                                    result.degradedBy?.let {
                                                        Text("当前使用旧缓存：${errorLabel(it)}")
                                                        if (it == ToolError.CAMPUS_NETWORK_REQUIRED) TextButton(onClick = { uriHandler.openUri("https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp") }) { Text("查看校园网 VPN 说明") }
                                                        if (pair.first.id == "timetable.day" && it == ToolError.INTERACTION_REQUIRED) TextButton(onClick = { host.open(PluginRouteId.parse("timetable.week")) }) { Text("打开课表") }
                                                    }
                                                }
                                                is ToolResult.Empty -> { Text("没有结果"); SourceDetails(result.source, pair.first.id) }
                                                is ToolResult.NeedInput -> {
                                                    Text("还需补充：${result.fields.joinToString { inputLabel(it) }}")
                                                    if (InputField.METER in result.fields) {
                                                        selectedMeter?.let { Text("当前所选宿舍：${meterSummary(it)}") }
                                                        CampusSegmentedTabs(
                                                            tabs = listOf("唐岛湾", "古镇口"),
                                                            selectedIndex = if (meterCampus == "GZK") 1 else 0,
                                                            onSelect = { idx -> meterCampus = if (idx == 1) "GZK" else "TDW" },
                                                            showSelectedIcon = false,
                                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                        )
                                                        if (meterCampus == "GZK") GuzhenkouMeterPicker(meterDirectory) { confirmMeter(turn, index, pair.first, it) }
                                                        else {
                                                            CampusSegmentedTabs(
                                                                tabs = listOf("寝室电量", "空调电量"),
                                                                selectedIndex = if (meterKind == "AC") 1 else 0,
                                                                onSelect = { idx -> meterKind = if (idx == 1) "AC" else "ROOM"; meterBuilding = "" },
                                                                showSelectedIcon = false,
                                                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                            )
                                                            TangdaowanBuildingPicker(meterDirectory, meterKind, meterBuilding) { meterBuilding = it }
                                                            OutlinedTextField(meterRoom, { meterRoom = it }, Modifier.fillMaxWidth(), label = { Text("房间") })
                                                            Button(onClick = { confirmMeter(turn, index, pair.first, CampusMeterSelection("TDW", meterBuilding.trim(), meterRoom.trim(), "", meterKind = meterKind)) }, enabled = meterBuilding.isNotBlank() && meterRoom.isNotBlank()) { Text("确认所选宿舍并查询") }
                                                        }
                                                    }
                                                    if (result.fields.any { it != InputField.METER }) QuickInputs(pair.first, result.fields, libraryDirectory) { retry(turn, index, it) }
                                                }
                                                is ToolResult.Unavailable -> { Text(toolErrorLabel(pair.first.id, result.error)); result.source?.let { SourceDetails(it, pair.first.id) }; when (result.recovery) {
                                                    RecoveryAction.OPEN_SCHOOL_ACCOUNT -> TextButton(onClick = host::openSchoolAccountSettings) { Text("学校账号设置") }
                                                    RecoveryAction.VERIFY_CARD -> TextButton(onClick = { host.open(PluginRouteId.parse("card.history")) }) { Text("前往校园卡核验") }
                                                    RecoveryAction.SIGN_IN_LIBSEAT -> TextButton(onClick = { host.open(PluginRouteId.parse("library.login")) }) { Text("前往图书馆登录") }
                                                    RecoveryAction.SIGN_IN_CHAOXING -> TextButton(onClick = { host.open(PluginRouteId.parse("library.chaoxing.login")) }) { Text("前往超星登录") }
                                                    RecoveryAction.OPEN_TIMETABLE -> TextButton(onClick = { host.open(PluginRouteId.parse("timetable.week")) }) { Text("打开课表") }
                                                    RecoveryAction.OPEN_GRADES -> TextButton(onClick = { host.open(PluginRouteId.parse("grades.home")) }) { Text("前往成绩与学分") }
                                                    RecoveryAction.OPEN_CAMPUS_VPN_HELP -> TextButton(onClick = { uriHandler.openUri("https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp") }) { Text("查看校园网 VPN 说明") }
                                                    else -> Unit
                                                } }
                                            }
                                            if (pair.first.id == "power.dorm" && pair.second !is ToolResult.NeedInput) { selectedMeter?.let { Text("当前所选宿舍：${meterSummary(it)}") }; TextButton(onClick = { onClearMeter(); selectedMeter = null; turn.results = turn.results + (index to (pair.first to ToolResult.NeedInput(setOf(InputField.METER)))) }) { Text("更换所选宿舍") } }
                                            if (pair.second != null || !assistantToolIsRunning(turn.activeTools, index)) TextButton(onClick = { retry(turn, index, pair.first) }) { Text("重试该项") }
                                        } }
                                        }
                                    }
                                    item(key = turn.id + ":tools", contentType = "tools-heading") {
                                        val key = turn.id + ":tools"
                                        val running = turn.activeTools.isNotEmpty()
                                        val complete = turn.results.values.count { it.second != null }
                                        AssistantDisclosureButton(
                                            turn.toolsExpanded,
                                            onToggle = {
                                                val foldableCount = turn.results.values.count { !assistantNeedsInteraction(it.second) }
                                                val insertedRows = if (turn.toolsExpanded) -foldableCount else foldableCount
                                                disclosureAnchor.toggle(key, insertedRows) { turn.toolsExpanded = !turn.toolsExpanded }
                                            },
                                        ) {
                                            Text(when {
                                                running -> "正在查询：" + assistantRunningToolIds(turn.results, turn.activeTools)
                                                    .joinToString("、", transform = ::toolTitle)
                                                complete == 0 -> "查询已停止"
                                                else -> "已查询 $complete 项校园数据"
                                            }, Modifier.assistantWorkingShimmer(running), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                if (turn.reasoning.isNotBlank()) {
                                    item(key = turn.id + ":reasoning", contentType = "reasoning") {
                                        val key = turn.id + ":reasoning"
                                        AssistantDisclosureButton(
                                            turn.reasoningExpanded,
                                            onToggle = { disclosureAnchor.toggle(key) { turn.reasoningExpanded = !turn.reasoningExpanded } },
                                        ) {
                                            Text(when {
                                                turn.thinkingActive -> "思考中…"
                                                (turn.reasoningSeconds ?: 0) >= 1 -> "已思考（用时 ${turn.reasoningSeconds} 秒）"
                                                else -> "思考过程"
                                            }, Modifier.assistantWorkingShimmer(turn.thinkingActive))
                                        }
                                        if (turn.reasoningExpanded) AssistantMarkdown(turn.reasoning, Modifier.padding(start = 12.dp))
                                    }
                                }
                                if (latestTurn === turn && active && pending && turn.thinkingActive) {
                                    item(key = turn.id + ":status", contentType = "status") {
                                        val statusKey = turn.id + ":status"
                                        val visible by remember(listState, statusKey) {
                                            derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key == statusKey } }
                                        }
                                        AssistantLiveStatus(turn.receivingStage, turn.receivingStartedAt, visible)
                                    }
                                }
                            }
                        }
                                }
                            }
                        }
                        AssistantWelcomeTransition(cards.turns.isEmpty(), reducedMotion) {
                        Column(Modifier.fillMaxSize().padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("✦", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(16.dp)); Text("嗨，我是小石子！\n今天想聊些什么？", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                            Text("请勿输入学号、密码或验证码；对话会发送给模型服务商。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(16.dp))
                            AnimatedVisibility(visible = cards.turns.isEmpty(),
                                enter = fadeIn(tween(if (reducedMotion) 0 else 120)) + slideInVertically(tween(if (reducedMotion) 0 else 120)) { suggestionOffsetPx },
                                exit = fadeOut(tween(if (reducedMotion) 0 else 80)) + slideOutVertically(tween(if (reducedMotion) 0 else 80)) { -suggestionOffsetPx }) {
                                Column { AssistantEditionPolicy.suggestions.forEach { sample ->
                                    TextButton(onClick = { send(sample) }) { Text(sample) }
                                } }
                            }
                        }
                        }
                    }
                }
                if (cards.turns.isNotEmpty()) {
                    val imeVisible = WindowInsets.isImeVisible
                    val showJump = assistantShouldShowJump(followState, newValidatedWhileReading, distanceFromBottom, jumpDistancePx) &&
                        (!imeVisible || window.heightDp - WindowInsets.ime.asPaddingValues().calculateBottomPadding() >= 500.dp)
                    Box(Modifier.align(Alignment.BottomCenter).widthIn(max = readableWidth).fillMaxWidth()
                        .padding(end = 5.dp, bottom = innerPadding.calculateBottomPadding() + 1.dp), contentAlignment = Alignment.BottomEnd) {
                        AssistantJumpToBottom(showJump, onClick = ::goToLatest)
                    }
                }
            }
        }

    }
}

@Composable
private fun AssistantRuntimeGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun AssistantWelcomeTransition(visible: Boolean, reducedMotion: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible,
        enter = fadeIn(tween(if (reducedMotion) 0 else 160, easing = LodyMotion.smoothOut)),
        exit = fadeOut(tween(if (reducedMotion) 0 else 100, easing = LodyMotion.smoothOut))) { content() }
}

@Composable private fun SourceDetails(source: ToolSource, toolId: String) {
    val handler = LocalUriHandler.current
    if (toolId in setOf("calendar.query", "curriculum.search", "curriculum.plan", "grades.read")) {
        val caption = MaterialTheme.typography.bodySmall
        Text("来源：${source.sourceId} · ${cacheLabel(source.cacheState)}", style = caption)
        source.publishedAt?.let { Text("发布于 ${sourceTime(it)}", style = caption) }
        source.fetchedAt?.let { Text("最近同步 ${formatInstant(it)}", style = caption) }
    } else {
        Text("来源：${source.sourceId} · ${source.coverage} · ${cacheLabel(source.cacheState)}")
        Text("查询时间：${formatInstant(source.queriedAt)}")
        Text("采集时间：${source.fetchedAt?.let(::formatInstant) ?: "来源未提供"}")
        Text("发布时间：${sourceTime(source.publishedAt)}；抄表时间：${sourceTime(source.measuredAt)}")
    }
    approvedToolSourceLink(toolId, source.officialLink)?.let { link ->
        TextButton(onClick = { runCatching { handler.openUri(link.toString()) } }) { Text("查看官方来源") }
    }
}
internal val OFFICIAL_SOURCE_URLS = AssistantEditionPolicy.officialSourceUrls
internal fun formatInstant(value: java.time.Instant) = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Shanghai")).format(value)
private fun sourceTime(value: SourceTime?): String = when (value) {
    is SourceTime.At -> formatInstant(value.value)
    is SourceTime.On -> value.value.toString()
    null -> "来源未提供"
}

private fun meterSummary(value: CampusMeterSelection): String = "${if (value.campus == "TDW") "唐岛湾" else "古镇口"} ${value.building} ${value.room} ${if (value.campus == "GZK") "古镇口电表" else if (value.meterKind == "AC") "空调电量" else "寝室电量"}"

internal fun toolTitle(id: String) = when (id) {
    "calendar.query" -> "校历"; "directory.search" -> "校园通讯录"; "classroom.free" -> "空闲教室"
    "card.balance" -> "校园卡余额"; "power.dorm" -> "宿舍电量"; "laundry.status" -> "洗衣房导览"
    "library.availability" -> "图书馆馆区"; "library.my_reservations" -> "我的图书馆预约"; "timetable.day" -> "当天课表"
    "curriculum.search" -> "培养方案检索"
    "curriculum.plan" -> "培养方案课程表"
    "grades.read" -> "已同步成绩"
    else -> "校园查询"
}

private fun inputLabel(value: InputField): String = when (value) {
    InputField.CAMPUS -> "校区"; InputField.DATE -> "日期"; InputField.PERIOD -> "节次"
    InputField.OFFICE -> "单位"; InputField.LIBRARY -> "馆区"; InputField.METER -> "宿舍表计"
}
private fun toolDescription(id: String): String = when (id) {
    "calendar.query" -> "查询学校校历、节次和关键时间"
    "curriculum.search" -> "检索随包公开培养方案"
    "curriculum.plan" -> "按学期、方向或课程查询培养方案"
    "grades.read" -> "查看本机已同步的本人课程成绩"
    "laundry.status" -> "查询洗衣房点位和实时状态接入情况"
    "directory.search" -> "搜索公开校园通讯录"
    "classroom.free" -> "查询教务排课显示空闲的教室"
    "card.balance" -> "查询当前本人校园卡余额"
    "power.dorm" -> "查询用户确认的宿舍表计余额"
    "library.availability" -> "查询图书馆可用时段"
    "library.my_reservations" -> "查询当前本人的图书馆预约"
    "timetable.day" -> "查看本机已同步的当天课表"
    else -> id
}
private fun errorLabel(value: ToolError): String = when (value) {
    ToolError.INVALID_ARGUMENT -> "查询条件无效"; ToolError.OUT_OF_COVERAGE -> "暂无覆盖该内容的数据"
    ToolError.NOT_INTEGRATED -> "实时状态尚未接入"; ToolError.PLUGIN_UNAVAILABLE -> "对应功能不可用"
    ToolError.AUTH_REQUIRED -> "请先完成本人核验或登录"; ToolError.INTERACTION_REQUIRED -> "需要前往业务页面完成验证"
    ToolError.ACCESS_DENIED -> AssistantEditionPolicy.accessDeniedLabel; ToolError.CONTEXT_CHANGED -> "账号状态已变化，请重新查询"
    ToolError.NOT_SYNCED -> "尚未同步"; ToolError.OFFLINE -> "网络不可用"; ToolError.CAMPUS_NETWORK_REQUIRED -> "请连接校园网或 VPN 后重试"
    ToolError.TIMEOUT -> "查询超时"; ToolError.RATE_LIMITED -> "查询过于频繁"; ToolError.UPSTREAM_UNAVAILABLE -> "学校服务暂不可用"; ToolError.RESPONSE_INVALID -> "学校服务返回内容无法识别"
}

private fun toolErrorLabel(id: String, error: ToolError): String = when {
    id == "grades.read" && error == ToolError.AUTH_REQUIRED -> "请先设置学校账号"
    id == "grades.read" && error == ToolError.RESPONSE_INVALID -> "无法读取本机成绩缓存"
    id == "grades.read" && error == ToolError.NOT_SYNCED -> "本机尚未同步成绩"
    else -> errorLabel(error)
}

private fun cacheLabel(value: CacheState) = when (value) {
    CacheState.LIVE -> "实时"; CacheState.VERSIONED_ASSET -> "离线资料"; CacheState.CACHED -> "缓存"; CacheState.STALE -> "过期缓存"
}

@Composable private fun GuzhenkouMeterPicker(directory: CampusMeterDirectory?, onConfirm: (CampusMeterSelection) -> Unit) {
    val active = LocalPluginPageActive.current
    var building by remember { mutableStateOf<CampusMeterOption?>(null) }
    var floor by remember { mutableStateOf<CampusMeterOption?>(null) }
    var room by remember { mutableStateOf<CampusMeterOption?>(null) }
    var buildings by remember { mutableStateOf<List<CampusMeterOption>>(emptyList()) }
    var floors by remember { mutableStateOf<List<CampusMeterOption>>(emptyList()) }
    var rooms by remember { mutableStateOf<List<CampusMeterOption>>(emptyList()) }
    var buildingError by remember { mutableStateOf(false) }
    var floorError by remember { mutableStateOf(false) }
    var roomError by remember { mutableStateOf(false) }
    var buildingLoading by remember { mutableStateOf(false) }
    var floorLoading by remember { mutableStateOf(false) }
    var roomLoading by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(directory, active, attempt) {
        if (!active) return@LaunchedEffect
        buildingError = false
        buildingLoading = true
        buildings = try { directory?.buildings() ?: throw IllegalStateException() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { buildingError = true; emptyList() }
        finally { buildingLoading = false }
    }
    LaunchedEffect(directory, active, building, attempt) {
        floors = emptyList(); floorError = false
        val selected = building ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        floorLoading = true
        floors = try { directory?.floors(selected.id) ?: throw IllegalStateException() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { floorError = true; emptyList() }
        finally { floorLoading = false }
    }
    LaunchedEffect(directory, active, building, floor, attempt) {
        rooms = emptyList(); roomError = false
        val selectedBuilding = building ?: return@LaunchedEffect
        val selectedFloor = floor ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        roomLoading = true
        rooms = try { directory?.rooms(selectedBuilding.id, selectedFloor.id) ?: throw IllegalStateException() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { roomError = true; emptyList() }
        finally { roomLoading = false }
    }
    Text("从学校目录选择古镇口西区本科生宿舍。")
    MeterOptionPicker("楼栋", building, buildings) { building = it; floor = null; room = null }
    if (building != null) MeterOptionPicker("楼层", floor, floors) { floor = it; room = null }
    if (floor != null) MeterOptionPicker("房间", room, rooms) { room = it }
    if (buildingError || floorError || roomError) {
        Text("电量功能不可用或网络失败")
        TextButton(onClick = { building = null; floor = null; room = null; attempt++ }) { Text("重试加载目录") }
    } else if (buildingLoading || floorLoading || roomLoading) {
        Text("正在加载学校目录…")
    } else if (buildings.isEmpty() || (building != null && floors.isEmpty()) || (floor != null && rooms.isEmpty())) {
        Text("学校目录暂无可选项")
        TextButton(onClick = { building = null; floor = null; room = null; attempt++ }) { Text("重试加载目录") }
    }
    Button(enabled = building != null && floor != null && room != null, onClick = {
        val b = building ?: return@Button
        val f = floor ?: return@Button
        val r = room ?: return@Button
        onConfirm(CampusMeterSelection("GZK", b.label, r.label, r.id, b.id, f.id))
    }) { Text("确认所选宿舍并查询") }
}

@Composable private fun MeterOptionPicker(label: String, selected: CampusMeterOption?, options: List<CampusMeterOption>, onSelect: (CampusMeterOption) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = options.isNotEmpty()) { Text("$label：${selected?.label ?: "请选择"}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; onSelect(option) }) }
        }
    }
}

@Composable private fun TangdaowanBuildingPicker(directory: CampusMeterDirectory?, kind: String, selected: String, onSelect: (String) -> Unit) {
    val active = LocalPluginPageActive.current
    var options by remember(kind) { mutableStateOf<List<CampusMeterOption>>(emptyList()) }
    var error by remember(kind) { mutableStateOf(false) }
    var loading by remember(kind) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(directory, active, kind, attempt) {
        if (!active) return@LaunchedEffect
        error = false
        loading = true
        options = try { directory?.tangdaowanBuildings(kind) ?: emptyList() }
        catch (e: CancellationException) { throw e } catch (_: Exception) { error = true; emptyList() }
        finally { loading = false }
    }
    MeterOptionPicker("楼栋", options.firstOrNull { it.id == selected }, options) { onSelect(it.id) }
    if (loading) Text("正在加载楼栋目录…")
    else if (error || options.isEmpty()) TextButton(onClick = { attempt++ }) { Text(if (error) "楼栋目录不可用，重试" else "暂无可选楼栋，重试") }
}

@Composable private fun QuickInputs(call: ToolCall, fields: Set<InputField>, libraryDirectory: CampusLibraryDirectory?, onSubmit: (ToolCall) -> Unit) {
    var campus by remember(call) { mutableStateOf("TDW") }
    var date by remember(call) { mutableStateOf("") }
    var periods by remember(call) { mutableStateOf("") }
    var office by remember(call) { mutableStateOf("") }
    var library by remember(call) { mutableStateOf("") }
    val active = LocalPluginPageActive.current
    var libraries by remember { mutableStateOf<List<String>>(emptyList()) }
    var directoryFailed by remember { mutableStateOf(false) }
    var directoryAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(active, libraryDirectory, fields, directoryAttempt) {
        if (!active || InputField.LIBRARY !in fields) return@LaunchedEffect
        directoryFailed = false
        libraries = try { libraryDirectory?.libraries().orEmpty() }
        catch (e: CancellationException) { throw e } catch (_: Exception) { directoryFailed = true; emptyList() }
    }
    if (InputField.CAMPUS in fields) Row {
        TextButton(onClick = { campus = "TDW" }) { Text(if (campus == "TDW") "✓ 唐岛湾" else "唐岛湾") }
        TextButton(onClick = { campus = "GZK" }) { Text(if (campus == "GZK") "✓ 古镇口" else "古镇口") }
    }
    if (InputField.DATE in fields) OutlinedTextField(date, { date = it }, Modifier.fillMaxWidth(), label = { Text("日期（YYYY-MM-DD）") })
    if (InputField.PERIOD in fields) OutlinedTextField(periods, { periods = it }, Modifier.fillMaxWidth(), label = { Text("连续节次（如 1,2）") })
    if (InputField.OFFICE in fields) OutlinedTextField(office, { office = it }, Modifier.fillMaxWidth(), label = { Text("单位名称") })
    if (InputField.LIBRARY in fields) {
        val choices = (listOf("古镇口东区", "求是") + libraries).distinct()
        MeterOptionPicker("馆区", choices.firstOrNull { it == library }?.let { CampusMeterOption(it, it) }, choices.map { CampusMeterOption(it, it) }) { library = it.id }
        if (directoryFailed) {
            Text("暂时无法读取唐岛湾馆区，请检查网络和图书馆登录状态。", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { directoryAttempt++ }) { Text("重试读取馆区") }
        }
    }
    val allowed = fields.all { it in setOf(InputField.CAMPUS, InputField.DATE, InputField.PERIOD, InputField.OFFICE, InputField.LIBRARY) }
    val parsed = periods.split(',', '，').map { it.trim().toIntOrNull() }
    val periodsValid = parsed.all { it != null && it in 1..13 } && parsed.filterNotNull().let { it.isNotEmpty() && it.zipWithNext().all { (a, b) -> b == a + 1 } }
    val dateValid = runCatching { java.time.LocalDate.parse(date.trim()) }.isSuccess
    if (allowed) Button(enabled = (InputField.PERIOD !in fields || periodsValid) && (InputField.DATE !in fields || dateValid) && (InputField.OFFICE !in fields || office.isNotBlank()) && (InputField.LIBRARY !in fields || library.isNotBlank()), onClick = {
        val arguments = buildJsonObject {
            call.arguments.forEach { (key, value) -> put(key, value) }
            if (InputField.CAMPUS in fields) put("campus", campus)
            if (InputField.DATE in fields) put("date", date.trim())
            if (InputField.PERIOD in fields) put("periods", JsonArray(parsed.filterNotNull().map(::JsonPrimitive)))
            if (InputField.OFFICE in fields) put("office", office.trim())
            if (InputField.LIBRARY in fields) put("library", library.trim())
        }
        onSubmit(call.copy(arguments = arguments))
    }) { Text("补充条件并查询") }
}

@Composable private fun StructuredResult(id: String, value: JsonObject) {
    when (id) {
        "classroom.free" -> {
            (value["楼栋"] as? JsonArray)?.forEach { group ->
                val data = group as? JsonObject ?: return@forEach
                Text(data["名称"]?.jsonPrimitive?.content.orEmpty(), style = MaterialTheme.typography.titleSmall)
                (data["教室"] as? JsonArray)?.forEach { Text("• ${it.jsonPrimitive.content}") }
            } ?: ResultData(value)
        }
        "timetable.day" -> {
            value["日期"]?.let { Text("日期：${it.jsonPrimitive.content}") }
            (value["课程"] as? JsonArray)?.sortedBy { (it as? JsonObject)?.get("开始节")?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }?.forEach { ResultData(it); Spacer(Modifier.height(8.dp)) } ?: ResultData(value)
        }
        "calendar.query" -> AssistantCalendarResult(value)
        "curriculum.search" -> AssistantCurriculumSearch(value)
        "curriculum.plan" -> AssistantCurriculumPlan(value)
        "grades.read" -> AssistantGradesResult(value)
        "directory.search", "library.availability", "library.my_reservations" -> {
            value.forEach { (label, section) ->
                Text(label, style = MaterialTheme.typography.titleSmall)
                ResultData(section)
                Spacer(Modifier.height(8.dp))
            }
        }
        "card.balance", "power.dorm", "laundry.status" -> ResultData(value)
        else -> ResultData(value)
    }
}

@Composable private fun ResultData(value: JsonElement) {
    when (value) {
        is JsonObject -> value.forEach { (key, child) ->
            if (child is JsonPrimitive) Text("${fieldLabel(key)}：${child.content}")
            else { Text(fieldLabel(key), style = MaterialTheme.typography.titleSmall); ResultData(child) }
        }
        is JsonArray -> value.forEach { ResultData(it); Spacer(Modifier.height(6.dp)) }
        is JsonPrimitive -> Text(value.content)
    }
}
private fun fieldLabel(value: String): String = when (value) {
    "academicYear" -> "学年"; "audience" -> "适用人群"; "events" -> "安排"; "title" -> "事项"
    "start" -> "开始"; "end" -> "结束"; "publishedAt" -> "发布时间"; "officialUrl" -> "官方原文"
    "balance" -> "余额"; "amount" -> "数值"; "name" -> "名称"; "campus" -> "校区"
    "building" -> "楼栋"; "room" -> "房间"; "date" -> "日期"; "version" -> "版本"
    else -> value
}
