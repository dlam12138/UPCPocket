package com.upcpocket.app.campusassistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.GlassCard as Card
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.CampusButton as Button
import com.upcpocket.app.ui.components.CampusOutlinedButton as OutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton as TextButton
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.lody.lodyFloatingSurface
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
import com.upcpocket.app.ui.components.lody.lodyHeaderFade
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.api.*
import com.upcpocket.app.plugin.ui.*
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*

data class CampusMeterSelection(val campus: String, val building: String, val room: String, val roomId: String, val buildingId: String = "", val floor: String = "", val meterKind: String = "ROOM")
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

private data class ScrollObservation(
    val dragging: Boolean,
    val scrolling: Boolean,
    val userScrolling: Boolean,
    val followLatest: Boolean,
    val atBottom: Boolean,
    val itemCount: Int,
)

private class ConversationTurn(val role: String, text: String = "", reasoning: String = "", personal: Boolean = false) {
    val id: String = java.util.UUID.randomUUID().toString()
    var text by mutableStateOf(text)
    var reasoning by mutableStateOf(reasoning)
    var personal by mutableStateOf(personal)
    var results by mutableStateOf<Map<Int, Pair<ToolCall, ToolResult<JsonObject>?>>>(emptyMap())
}

private class AssistantCards {
    val turns = mutableStateListOf<ConversationTurn>()
    var sessionId by mutableStateOf(java.util.UUID.randomUUID().toString())
    var personal by mutableStateOf(false)
}

class CampusAssistantPlugin(
    private val store: CampusAssistantConfigStore,
    private val registry: ToolRegistry,
    private val scheduler: ToolScheduler,
    private val accountChanges: StateFlow<AssistantIdentity>,
    private val onConfirmMeter: (CampusMeterSelection) -> Unit = {},
    private val meterDirectory: CampusMeterDirectory? = null,
    private val onClearMeter: () -> Unit = {},
    private val libraryDirectory: CampusLibraryDirectory? = null,
    private val isIdentityCurrent: (AssistantIdentity) -> Boolean = { true },
) : Plugin, PluginUiContributor {
    private val cards = AssistantCards()
    override val descriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id
    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            AssistantScreen(store, this.registry, scheduler, accountChanges, host, onConfirmMeter, onClearMeter, meterDirectory, cards, libraryDirectory, isIdentityCurrent)
        })
        registry.addEntry(PluginEntry(UiEntryId.parse(ROUTE.value), pluginId, UiSurface.SERVICE_DIRECTORY,
            20, "小石子", "一句话查询校园信息", UiIcon.APPS, ROUTE, UiCategory.GENERAL, "小石子 AI 百事通 助手 校园查询"))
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
    var status by remember { mutableStateOf(if (store.isConfigured()) "已保存模型配置" else "尚未配置") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) {
        val saved = withContext(Dispatchers.IO) { runCatching { store.metadata() }.getOrNull() }
        if (saved != null) { provider = saved.providerId; endpoint = saved.endpoint; model = saved.model; status = if (saved.hasApiKey) "已保存 API Key" else "尚未配置" }
    }
    DisposableEffect(Unit) { onDispose { key = "" } }
    Card(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("小石子模型与 API Key", style = MaterialTheme.typography.titleMedium)
        Text("提问、对话上下文和公开查询结果会发送给所选模型服务商；个人结果可选择仅本机显示。")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(LlmPresets.DEEPSEEK to "DeepSeek", LlmPresets.ALIYUN to "通义千问", LlmPresets.CUSTOM to "自定义").forEach { (preset, label) ->
                TextButton(onClick = { provider = preset.id; endpoint = preset.endpoint; model = preset.defaultModel; key = "" }) { Text(if (provider == preset.id) "✓ $label" else label) }
            }
        }
        Text("校方模型：待学校提供配置", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS 地址") }, singleLine = true)
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("模型 ID") }, singleLine = true)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistantScreen(store: CampusAssistantConfigStore, registry: ToolRegistry, scheduler: ToolScheduler,
    accountChanges: StateFlow<AssistantIdentity>, host: PluginPageHost, onConfirmMeter: (CampusMeterSelection) -> Unit,
    onClearMeter: () -> Unit, meterDirectory: CampusMeterDirectory?, cards: AssistantCards, libraryDirectory: CampusLibraryDirectory?,
    isIdentityCurrent: (AssistantIdentity) -> Boolean) {
    val active = LocalPluginPageActive.current
    val context = LocalContext.current
    val conversationStore = remember(context.applicationContext) { ConversationStore(context.applicationContext) }
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()
    val dragging by listState.interactionSource.collectIsDraggedAsState()
    var followLatest by remember { mutableStateOf(true) }
    var question by rememberSaveable { mutableStateOf("") }
    var localOnly by rememberSaveable { mutableStateOf(false) }
    var deepThinking by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var history by remember { mutableStateOf<List<ChatConversation>>(emptyList()) }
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
    fun current(identity: AssistantIdentity): Boolean =
        identity == accountChanges.value && !identity.blocked && isIdentityCurrent(identity)
    fun refreshHistory() { scope.launch { history = withContext(Dispatchers.IO) { runCatching { conversationStore.load() }.getOrDefault(emptyList()) } } }
    fun snapshot(): ChatConversation = ChatConversation(cards.sessionId,
        cards.turns.firstOrNull { it.role == "user" }?.text?.take(80)?.ifBlank { "新对话" } ?: "新对话",
        cards.turns.map { turn ->
            ChatMessage(turn.role, turn.text.take(100_000), turn.reasoning.take(100_000),
                turn.results.mapNotNull { (index, pair) -> encodeCard(index, pair.first, pair.second) })
        }.takeLast(200), cards.personal,
        updatedAtEpochMillis = System.currentTimeMillis())
    fun persist(ticket: Long, expectedRun: Long, expectedIdentityRevision: Long) {
        if (expectedRun != runRevision) return
        val value = snapshot()
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { conversationStore.save(value, ticket) }.getOrDefault(false) }
            if (!saved && !value.containsPersonal && cards.sessionId == value.id &&
                expectedRun == runRevision && expectedIdentityRevision != identityRevision) {
                val freshTicket = conversationStore.revision()
                withContext(Dispatchers.IO) { runCatching { conversationStore.save(value, freshTicket) } }
            }
            refreshHistory()
        }
    }
    fun newConversation() {
        runRevision++
        job?.cancel(); job = null; cardJobs.values.forEach { it.cancel() }; cardJobs.clear()
        pending = false; personalRunning = false; cards.turns.clear(); cards.personal = false
        cards.sessionId = java.util.UUID.randomUUID().toString(); question = ""; status = ""; followLatest = true
        onClearMeter(); selectedMeter = null
    }
    fun retry(turn: ConversationTurn, index: Int, call: ToolCall) {
        if (!active) return
        val key = turn to index
        cardJobs.remove(key)?.cancel()
        val identity = accountChanges.value
        val ticket = conversationStore.revision()
        val expectedRun = runRevision
        val expectedIdentityRevision = identityRevision
        turn.results = turn.results + (index to (call to null))
        cardJobs[key] = scope.launch {
            scheduler.execute(listOf(call)) { _, result ->
                if (!personalTool(call.id) || current(identity)) {
                    turn.results = turn.results + (index to (call to result))
                    persist(ticket, expectedRun, expectedIdentityRevision)
                }
            }
        }
    }
    fun confirmMeter(turn: ConversationTurn, index: Int, call: ToolCall, selection: CampusMeterSelection) {
        cards.turns.forEach { previous -> previous.results = previous.results.mapValues { (key, value) ->
            if (value.first.id == "power.dorm") { cardJobs.remove(previous to key)?.cancel(); value.first to ToolResult.NeedInput(setOf(InputField.METER)) } else value
        } }
        selectedMeter = selection; onConfirmMeter(selection); retry(turn, index, call)
    }
    LaunchedEffect(conversationStore) { refreshHistory() }
    var userScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        var autoScroll: Job? = null
        snapshotFlow {
            val layout = listState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            // The composer overlays the viewport; its content padding defines the visible bottom.
            val visibleBottom = layout.viewportEndOffset - layout.afterContentPadding
            val atBottom = last != null && last.index == layout.totalItemsCount - 1 &&
                last.offset + last.size <= visibleBottom + 8
            ScrollObservation(dragging, listState.isScrollInProgress, userScrolling,
                followLatest, atBottom, layout.totalItemsCount)
        }.collect { observation ->
            if (observation.dragging) {
                userScrolling = true
                autoScroll?.cancel()
                followLatest = observation.atBottom
            } else if (observation.userScrolling && !observation.scrolling) {
                // Keep the user in control until the fling has completely stopped.
                userScrolling = false
                followLatest = observation.atBottom
            } else if (!observation.userScrolling && observation.followLatest &&
                !observation.atBottom && observation.itemCount > 0 && autoScroll?.isActive != true) {
                autoScroll = launch {
                    listState.scrollToItem((observation.itemCount - 1).coerceAtLeast(0))
                    listState.scrollBy(Float.MAX_VALUE)
                }
            }
        }
    }
    LaunchedEffect(accountChanges) {
        var previous = accountChanges.value
        accountChanges.collect { current ->
            val changed = personalContextChanged(previous, current)
            previous = current
            if (changed) {
                identityRevision++
                if (personalRunning) { runRevision++; job?.cancel(); job = null; pending = false; personalRunning = false }
                cardJobs.entries.toList().forEach { (key, task) ->
                    if (key.first.results[key.second]?.first?.id?.let(::personalTool) == true) { task.cancel(); cardJobs.remove(key) }
                }
                if (cards.personal) {
                    val retained = cards.turns.mapNotNull { turn ->
                        if (!turn.personal) turn else publicResults(turn.results).takeIf { it.isNotEmpty() }?.let {
                            ConversationTurn("assistant").also { public -> public.results = it }
                        }
                    }
                    cards.turns.clear(); cards.turns.addAll(retained); cards.personal = false; cards.sessionId = java.util.UUID.randomUUID().toString()
                }
                onClearMeter(); selectedMeter = null
                withContext(Dispatchers.IO) { runCatching { conversationStore.clearPersonal() } }
                refreshHistory()
            }
        }
    }
    LaunchedEffect(active) {
        if (!active) { runRevision++; job?.cancel(); job = null; cardJobs.values.forEach { it.cancel() }; cardJobs.clear(); pending = false; personalRunning = false }
    }
    DisposableEffect(Unit) { onDispose { job?.cancel(); cardJobs.values.forEach { it.cancel() } } }
    fun send(text: String, historyEnd: Int? = null) {
        if (!active || pending || text.isBlank()) return
        if (!store.isConfigured()) { status = "请先设置 API Key"; return }
        followLatest = true
        val ticket = conversationStore.revision()
        val expectedRun = ++runRevision
        val expectedIdentityRevision = identityRevision
        val identity = accountChanges.value
        val preceding = if (historyEnd == null) cards.turns.toList() else cards.turns.take(historyEnd)
        val user = ConversationTurn("user", text.trim())
        val answer = ConversationTurn("assistant")
        cards.turns.add(user); cards.turns.add(answer); question = ""; status = ""; pending = true; personalRunning = false
        val contextMessages = (preceding + user).map { AgentMessage(it.role, it.text, it.personal) }
        personalRunning = !localOnly && contextMessages.any { it.containsPersonal }
        if (personalRunning) { user.personal = true; answer.personal = true; cards.personal = true }
        job = scope.launch {
            try {
                var batchBase = 0
                val outcome = OpenAiAgent(store, registry, scheduler).run(contextMessages, localOnly, deepThinking,
                    isPersonalCurrent = { current(identity) }) { event ->
                    if (expectedRun != runRevision) return@run
                    if ((personalRunning || (event is AgentEvent.ToolStarted && personalTool(event.call.id)) ||
                                (event is AgentEvent.ToolFinished && event.personal)) &&
                        !current(identity)) return@run
                    when (event) {
                        is AgentEvent.TextDelta -> answer.text += event.text
                        is AgentEvent.ReasoningDelta -> answer.reasoning += event.text
                        is AgentEvent.ToolStarted -> {
                            if (personalTool(event.call.id)) { personalRunning = true; cards.personal = true; user.personal = true; answer.personal = true }
                            if (event.index == 0) batchBase = (answer.results.keys.maxOrNull() ?: -1) + 1
                            answer.results = answer.results + ((batchBase + event.index) to (event.call to null))
                        }
                        is AgentEvent.ToolFinished -> { answer.results = answer.results + ((batchBase + event.index) to (event.call to event.result)) }
                    }
                }
                when (outcome) {
                    AgentOutcome.Complete -> Unit
                    AgentOutcome.MissingConfiguration -> status = "请先设置 API Key"
                    AgentOutcome.SensitiveInput -> { cards.turns.remove(user); cards.turns.remove(answer); status = "请勿发送账号、密码、验证码或 API Key" }
                    AgentOutcome.AuthenticationFailed -> status = "API Key 无效或无访问权限"
                    AgentOutcome.RateLimited -> status = "模型请求过于频繁，请稍后重试"
                    AgentOutcome.NetworkError -> status = "无法连接模型服务，请检查网络"
                    AgentOutcome.InvalidResponse -> { answer.text = ""; answer.reasoning = ""; status = "模型返回内容无法识别，请重试" }
                    AgentOutcome.StepLimit -> status = "已达到本次查询步骤上限"
                    AgentOutcome.ContextChanged -> status = "个人账号状态已变化，个人查询已停止"
                }
                if (outcome != AgentOutcome.SensitiveInput && outcome != AgentOutcome.ContextChanged && outcome != AgentOutcome.InvalidResponse) persist(ticket, expectedRun, expectedIdentityRevision)
            } finally { if (expectedRun == runRevision) { pending = false; personalRunning = false } }
        }
    }
    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet { Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) { Text("历史对话", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { newConversation(); scope.launch { drawer.close() } }) { Text("＋ 新对话") }
            val today = java.time.LocalDate.now(ZoneId.of("Asia/Shanghai"))
            val groups = history.groupBy { item ->
                val date = if (item.updatedAtEpochMillis > 0) java.time.Instant.ofEpochMilli(item.updatedAtEpochMillis).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate() else null
                when { date == today -> "今天"; date == today.minusDays(1) -> "昨天"; date != null && !date.isBefore(today.minusDays(7)) -> "7 天内"; else -> "更早" }
            }
            listOf("今天", "昨天", "7 天内", "更早").forEach { group ->
              groups[group]?.let { entries ->
                Text(group, Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.labelMedium)
                entries.forEach { item -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    newConversation(); cards.sessionId = item.id; cards.personal = item.containsPersonal
                    item.messages.forEach { message ->
                        cards.turns.add(ConversationTurn(message.role, message.content, message.reasoning, item.containsPersonal).also { turn ->
                            turn.results = message.cards.mapNotNull(::decodeCard).toMap()
                        })
                    }
                    scope.launch { drawer.close() }
                }, modifier = Modifier.weight(1f)) { Text(item.title, maxLines = 1) }
                TextButton(onClick = { if (cards.sessionId == item.id) newConversation(); scope.launch { withContext(Dispatchers.IO) { conversationStore.delete(item.id) }; refreshHistory() } }) { Text("删除") }
                } }
              }
            }
            if (history.isNotEmpty()) TextButton(onClick = { newConversation(); scope.launch { withContext(Dispatchers.IO) { conversationStore.clear() }; refreshHistory() } }) { Text("清空历史") }
        } }
    }) {
        LodyGlassScaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { _ ->
            val density = LocalDensity.current
            var headerHeight by remember { mutableIntStateOf(0) }
            var composerHeight by remember { mutableIntStateOf(0) }
            val headerPadding = with(density) { headerHeight.toDp() }
            val composerPadding = with(density) { composerHeight.toDp() }
            Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxHeight().widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                    if (cards.turns.isEmpty()) {
                        Column(Modifier.weight(1f).fillMaxWidth().padding(top = headerPadding, bottom = composerPadding), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("✦", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(16.dp)); Text("嗨，我是小石子！今天想聊些什么？", style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(16.dp))
                            listOf("明天有哪些空闲教室？", "今天的校历有什么安排？", "附近图书馆有座位吗？").forEach { sample ->
                                TextButton(onClick = { send(sample) }) { Text(sample) }
                            }
                        }
                    } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = headerPadding + 16.dp, bottom = composerPadding + 16.dp)) {
                        items(cards.turns, key = { it.id }) { turn ->
                            if (turn.role == "user") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.widthIn(max = 560.dp)) { Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { Text(turn.text, color = MaterialTheme.colorScheme.onSecondaryContainer); TextButton(onClick = { clipboard.setText(AnnotatedString(turn.text)) }) { Text("复制") } } }
                            } else Column(Modifier.fillMaxWidth().padding(4.dp)) {
                                if (turn.reasoning.isNotBlank()) { var expanded by remember(turn) { mutableStateOf(false) }; TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "▾ 思考过程" else "▸ 思考过程") }; if (expanded) Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Text(turn.reasoning, Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                                if (turn.results.isNotEmpty()) { var expanded by remember(turn) { mutableStateOf(true) }; TextButton(onClick = { expanded = !expanded }) {
                                    val running = turn.results.any { (index, pair) -> pair.second == null && (pending || cardJobs[turn to index]?.isActive == true) }
                                    val complete = turn.results.values.count { it.second != null }
                                    if (running) { CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }; Text(if (running) "正在查询：" + turn.results.values.filter { it.second == null }.joinToString("、") { toolTitle(it.first.id) } else if (complete == 0) "查询已停止" else "已查询 $complete 项校园数据")
                                }
                                    if (expanded) turn.results.toSortedMap().forEach { (index, pair) ->
                                        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                                            Text(toolTitle(pair.first.id), style = MaterialTheme.typography.titleSmall)
                                            when (val result = pair.second) {
                                                null -> if (pending || cardJobs[turn to index]?.isActive == true) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text("正在查询…", Modifier.padding(start = 8.dp)) }
                                                } else Text("查询已停止，可重试")
                                                is ToolResult.Value -> { StructuredResult(pair.first.id, result.data); SourceDetails(result.source); result.degradedBy?.let { Text("当前使用旧缓存：${errorLabel(it)}"); if (it == ToolError.CAMPUS_NETWORK_REQUIRED) TextButton(onClick = { uriHandler.openUri("https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp") }) { Text("查看校园网 VPN 说明") } } }
                                                is ToolResult.Empty -> { Text("没有结果"); SourceDetails(result.source) }
                                                is ToolResult.NeedInput -> {
                                                    Text("还需补充：${result.fields.joinToString { inputLabel(it) }}")
                                                    if (InputField.METER in result.fields) {
                                                        selectedMeter?.let { Text("当前所选宿舍：${meterSummary(it)}") }
                                                        Row { TextButton(onClick = { meterCampus = "TDW" }) { Text(if (meterCampus == "TDW") "✓ 唐岛湾" else "唐岛湾") }; TextButton(onClick = { meterCampus = "GZK" }) { Text(if (meterCampus == "GZK") "✓ 古镇口" else "古镇口") } }
                                                        if (meterCampus == "GZK") GuzhenkouMeterPicker(meterDirectory) { confirmMeter(turn, index, pair.first, it) }
                                                        else { Row { TextButton(onClick = { meterKind = "ROOM"; meterBuilding = "" }) { Text(if (meterKind == "ROOM") "✓ 寝室电量" else "寝室电量") }; TextButton(onClick = { meterKind = "AC"; meterBuilding = "" }) { Text(if (meterKind == "AC") "✓ 空调电量" else "空调电量") } }; TangdaowanBuildingPicker(meterDirectory, meterKind, meterBuilding) { meterBuilding = it }; OutlinedTextField(meterRoom, { meterRoom = it }, Modifier.fillMaxWidth(), label = { Text("房间") }); Button(onClick = { confirmMeter(turn, index, pair.first, CampusMeterSelection("TDW", meterBuilding.trim(), meterRoom.trim(), "", meterKind = meterKind)) }, enabled = meterBuilding.isNotBlank() && meterRoom.isNotBlank()) { Text("确认所选宿舍并查询") } }
                                                    }
                                                    if (result.fields.any { it != InputField.METER }) QuickInputs(pair.first, result.fields, libraryDirectory) { retry(turn, index, it) }
                                                }
                                                is ToolResult.Unavailable -> { Text(errorLabel(result.error)); result.source?.let { SourceDetails(it) }; when (result.recovery) {
                                                    RecoveryAction.OPEN_SCHOOL_ACCOUNT -> TextButton(onClick = host::openSchoolAccountSettings) { Text("学校账号设置") }
                                                    RecoveryAction.VERIFY_CARD -> TextButton(onClick = { host.open(PluginRouteId.parse("card.history")) }) { Text("前往校园卡核验") }
                                                    RecoveryAction.SIGN_IN_LIBSEAT -> TextButton(onClick = { host.open(PluginRouteId.parse("library.login")) }) { Text("前往图书馆登录") }
                                                    RecoveryAction.SIGN_IN_CHAOXING -> TextButton(onClick = { host.open(PluginRouteId.parse("library.chaoxing.login")) }) { Text("前往超星登录") }
                                                    RecoveryAction.OPEN_TIMETABLE -> TextButton(onClick = { host.open(PluginRouteId.parse("timetable.week")) }) { Text("打开课表") }
                                                    RecoveryAction.OPEN_CAMPUS_VPN_HELP -> TextButton(onClick = { uriHandler.openUri("https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp") }) { Text("查看校园网 VPN 说明") }
                                                    else -> Unit
                                                } }
                                            }
                                            if (pair.first.id == "power.dorm" && pair.second !is ToolResult.NeedInput) { selectedMeter?.let { Text("当前所选宿舍：${meterSummary(it)}") }; TextButton(onClick = { onClearMeter(); selectedMeter = null; turn.results = turn.results + (index to (pair.first to ToolResult.NeedInput(setOf(InputField.METER)))) }) { Text("更换所选宿舍") } }
                                            if (pair.second != null || !pending) TextButton(onClick = { retry(turn, index, pair.first) }) { Text("重试该项") }
                                        } }
                                    }
                                }
                                if (turn.text.isNotBlank()) { AssistantMarkdown(turn.text); Row { TextButton(onClick = { clipboard.setText(AnnotatedString(turn.text)) }) { Text("复制") }; TextButton(onClick = {
                                    val answerIndex = cards.turns.indexOf(turn)
                                    val userIndex = cards.turns.take(answerIndex.coerceAtLeast(0)).indexOfLast { it.role == "user" }
                                    if (userIndex >= 0) send(cards.turns[userIndex].text, userIndex)
                                }, enabled = !pending) { Text("重新生成") } } }
                            }
                        }
                    }
                }
                // Floating chrome overlays the transcript so scrolling content can pass behind it.
                Column(Modifier.align(Alignment.TopCenter).widthIn(max = 760.dp).fillMaxWidth().lodyHeaderFade()
                    .onSizeChanged { headerHeight = it.height }.statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(onClick = host::back, modifier = Modifier.size(48.dp).lodyFloatingCapsule().semantics { contentDescription = "返回" }) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
                        IconButton(onClick = { scope.launch { drawer.open() } }, modifier = Modifier.size(48.dp).lodyFloatingCapsule().semantics { contentDescription = "历史对话" }) { Text("☰", style = MaterialTheme.typography.titleMedium) }
                        Text("小石子", Modifier.weight(1f).padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = ::newConversation, modifier = Modifier.size(48.dp).lodyFloatingCapsule().semantics { contentDescription = "新建对话" }) { Text("＋", style = MaterialTheme.typography.titleLarge) }
                        IconButton(onClick = host::openSchoolAccountSettings, modifier = Modifier.size(48.dp).lodyFloatingCapsule().semantics { contentDescription = "模型设置" }) { Text("⚙", style = MaterialTheme.typography.titleMedium) }
                    }
                }
                if (cards.turns.isNotEmpty() && !followLatest) {
                    IconButton(onClick = { followLatest = true },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = composerPadding + 8.dp).size(42.dp).lodyFloatingCapsule().semantics { contentDescription = "回到最新消息" }) { Text("↓", style = MaterialTheme.typography.titleLarge) }
                }
                Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 760.dp).fillMaxWidth()
                    .onSizeChanged { composerHeight = it.height }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (status.isNotBlank()) Text(status, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text("请勿输入学号、密码或验证码；对话会发送给模型服务商。", Modifier.padding(start = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.fillMaxWidth().lodyFloatingSurface(shape = RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                        BasicTextField(value = question, onValueChange = { question = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp, max = 150.dp).padding(vertical = 8.dp),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 5,
                            decorationBox = { inner -> Box { if (question.isEmpty()) Text("发消息…", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } })
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(selected = deepThinking, onClick = { deepThinking = !deepThinking }, label = { Text("深度思考", style = MaterialTheme.typography.labelSmall) })
                                FilterChip(selected = localOnly, onClick = { if (!localOnly && pending) { runRevision++; job?.cancel(); job = null; pending = false; personalRunning = false }; localOnly = !localOnly }, label = { Text("仅本机个人数据", style = MaterialTheme.typography.labelSmall) })
                            }
                            Spacer(Modifier.width(6.dp))
                            if (!store.isConfigured()) TextButton(onClick = host::openSchoolAccountSettings) { Text("设置") }
                            else if (pending) FilledIconButton(onClick = { runRevision++; job?.cancel(); job = null; pending = false; personalRunning = false }, modifier = Modifier.semantics { contentDescription = "停止生成" }) { Text("■") }
                            else FilledIconButton(onClick = { send(question) }, enabled = question.isNotBlank() && active, modifier = Modifier.semantics { contentDescription = "发送" }) { Text("↑", style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun SourceDetails(source: ToolSource) {
    val handler = LocalUriHandler.current
    Text("来源：${source.sourceId} · ${source.coverage} · ${cacheLabel(source.cacheState)}")
    Text("查询时间：${formatInstant(source.queriedAt)}")
    Text("采集时间：${source.fetchedAt?.let(::formatInstant) ?: "来源未提供"}")
    Text("发布时间：${sourceTime(source.publishedAt)}；抄表时间：${sourceTime(source.measuredAt)}")
    source.officialLink?.toString()?.takeIf { it in OFFICIAL_SOURCE_URLS }?.let { url ->
        TextButton(onClick = { runCatching { handler.openUri(url) } }) { Text("查看官方来源") }
    }
}
internal val OFFICIAL_SOURCE_URLS = setOf(
    "https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm", "https://www.upc.edu.cn/",
    "https://app.upc.edu.cn/freeclass/", "https://libseat.upc.edu.cn/",
    "https://office.chaoxing.com/front/third/apps/seat/index?fidEnc=e32f8fbde51f9dba&mappId=4197453",
    "https://office.chaoxing.com/front/third/apps/seatengine/index?fidEnc=e32f8fbde51f9dba&mappId=20853788&seatId=4258",
)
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
    else -> "校园查询"
}

private fun inputLabel(value: InputField): String = when (value) {
    InputField.CAMPUS -> "校区"; InputField.DATE -> "日期"; InputField.PERIOD -> "节次"
    InputField.OFFICE -> "单位"; InputField.LIBRARY -> "馆区"; InputField.METER -> "宿舍表计"
}
private fun toolDescription(id: String): String = when (id) {
    "calendar.query" -> "查询学校校历"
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
    ToolError.ACCESS_DENIED -> "当前条件不允许查询"; ToolError.CONTEXT_CHANGED -> "账号状态已变化，请重新查询"
    ToolError.NOT_SYNCED -> "尚未同步"; ToolError.OFFLINE -> "网络不可用"; ToolError.CAMPUS_NETWORK_REQUIRED -> "请连接校园网或 VPN 后重试"
    ToolError.TIMEOUT -> "查询超时"; ToolError.RATE_LIMITED -> "查询过于频繁"; ToolError.UPSTREAM_UNAVAILABLE -> "学校服务暂不可用"; ToolError.RESPONSE_INVALID -> "学校服务返回内容无法识别"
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
        "calendar.query" -> {
            value["academicYear"]?.let { Text("学年：${it.jsonPrimitive.content}") }
            value["audience"]?.let { Text("适用人群：${it.jsonPrimitive.content}") }
            (value["events"] as? JsonArray)?.forEach { ResultData(it); Spacer(Modifier.height(8.dp)) } ?: ResultData(value)
        }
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
