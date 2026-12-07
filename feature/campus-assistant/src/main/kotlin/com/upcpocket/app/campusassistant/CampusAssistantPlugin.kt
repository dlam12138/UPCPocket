package com.upcpocket.app.campusassistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.api.*
import com.upcpocket.app.plugin.ui.*
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*

data class CampusMeterSelection(val campus: String, val building: String, val room: String, val roomId: String, val buildingId: String = "", val floor: String = "")
data class CampusMeterOption(val id: String, val label: String)
interface CampusMeterDirectory {
    suspend fun buildings(): List<CampusMeterOption>
    suspend fun floors(buildingId: String): List<CampusMeterOption>
    suspend fun rooms(buildingId: String, floor: String): List<CampusMeterOption>
}

private class AssistantCards {
    var results by mutableStateOf<Map<Int, Pair<ToolCall, ToolResult<JsonObject>>>>(emptyMap())
}

class CampusAssistantPlugin(
    private val store: CampusAssistantConfigStore,
    private val registry: ToolRegistry,
    private val scheduler: ToolScheduler,
    private val accountChanges: StateFlow<Any?>,
    private val onConfirmMeter: (CampusMeterSelection) -> Unit = {},
    private val meterDirectory: CampusMeterDirectory? = null,
    private val onClearMeter: () -> Unit = {},
) : Plugin, PluginUiContributor {
    private val cards = AssistantCards()
    override val descriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id
    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            AssistantScreen(store, this.registry, scheduler, accountChanges, host, onConfirmMeter, onClearMeter, meterDirectory, cards)
        })
        registry.addEntry(PluginEntry(UiEntryId.parse(ROUTE.value), pluginId, UiSurface.SERVICE_DIRECTORY,
            20, "AI 百事通", "一句话查询校园信息", UiIcon.APPS, ROUTE, UiCategory.GENERAL, "AI 百事通 校园查询"))
    }
    companion object {
        val DESCRIPTOR = PluginDescriptor(id = PluginId.parse("baitong"), version = "1.0.0")
        val ROUTE = PluginRouteId.parse("baitong.home")
    }
}

@Composable
fun CampusAssistantConfigSection(store: CampusAssistantConfigStore) {
    var endpoint by remember { mutableStateOf("https://api.deepseek.com/chat/completions") }
    var model by remember { mutableStateOf("deepseek-chat") }
    var key by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if (store.isConfigured()) "已保存模型配置" else "尚未配置") }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { key = "" } }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("AI 模型与 API Key", style = MaterialTheme.typography.titleMedium)
        Text("提问会发送给所选模型服务商；查询结果留在本机。")
        OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS 地址") }, singleLine = true)
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("模型 ID") }, singleLine = true)
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        Text(status)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val target = endpoint; val selectedModel = model; val secret = key
                key = ""
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { store.save(target, selectedModel, secret,
                        if (target == "https://api.deepseek.com/chat/completions") "deepseek_official" else "custom_openai_compatible") }.isSuccess }
                    key = ""; status = if (ok) "已保存模型配置" else "保存失败，请检查 HTTPS 地址和输入"
                }
            }) { Text("保存模型配置") }
            TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { store.remove() }; key = ""; status = "已移除 API Key" } }) { Text("移除 API Key") }
        }
    }
}

@Composable
private fun AssistantScreen(store: CampusAssistantConfigStore, registry: ToolRegistry, scheduler: ToolScheduler,
    accountChanges: StateFlow<Any?>, host: PluginPageHost, onConfirmMeter: (CampusMeterSelection) -> Unit,
    onClearMeter: () -> Unit, meterDirectory: CampusMeterDirectory?, cards: AssistantCards) {
    val active = LocalPluginPageActive.current
    val uriHandler = LocalUriHandler.current
    var question by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(false) }
    var meterCampus by remember { mutableStateOf("TDW") }
    var meterBuilding by remember { mutableStateOf("") }
    var meterRoom by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val cardJobs = remember { mutableMapOf<Int, Job>() }
    val revisions = remember { mutableMapOf<Int, Long>() }
    var turn by remember { mutableLongStateOf(0L) }
    fun cancelAndClear() {
        turn++
        job?.cancel(); job = null
        cardJobs.values.forEach { it.cancel() }; cardJobs.clear()
        pending = false
        cards.results = cards.results.mapValues { (_, pair) ->
            pair.first.copy(arguments = JsonObject(emptyMap())) to ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
        }
    }
    fun retry(index: Int, call: ToolCall) {
        if (!active) return
        cardJobs.remove(index)?.cancel()
        val revision = (revisions[index] ?: 0L) + 1
        revisions[index] = revision
        val expectedTurn = turn
        val accountSnapshot = accountChanges.value
        cards.results = cards.results + (index to (call to ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE)))
        cardJobs[index] = scope.launch {
            scheduler.execute(listOf(call)) { _, value ->
                if (expectedTurn == turn && revisions[index] == revision && accountSnapshot == accountChanges.value) cards.results = cards.results + (index to (call to value))
            }
        }
    }
    LaunchedEffect(accountChanges) { var first = true; accountChanges.collect { if (first) first = false else cancelAndClear() } }
    LaunchedEffect(active) { if (!active) cancelAndClear() }
    DisposableEffect(Unit) { onDispose { cancelAndClear() } }
    fun runQuery() {
        if (!active || pending || question.isBlank()) return
        if (!store.isConfigured()) { message = "请先设置 API Key"; return }
        val text = question
        cancelAndClear()
        cards.results = emptyMap(); message = ""; pending = true
        val expectedTurn = turn
        val accountSnapshot = accountChanges.value
        job = scope.launch {
            try {
                val menu = registry.definitions.map { PlannerTool(it.id, toolDescription(it.id), it.inputSchema) }
                when (val plan = OpenAiPlanner(store).plan(PlannerRequest(text, menu, ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))))) {
                    is PlanOutcome.Success -> {
                        message = plan.clarification.orEmpty()
                        val calls = plan.intents.map { ToolCall(it.toolId, it.arguments) }
                        if (calls.isEmpty() && message.isBlank()) message = "未识别到可查询的内容"
                        val initialRevisions = calls.indices.associateWith { index -> (revisions[index] ?: 0L).also { revisions[index] = it } }
                        cards.results = calls.mapIndexed { index, call -> index to (call to ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE)) }.toMap()
                        scheduler.execute(calls) { index, result ->
                            if (expectedTurn == turn && revisions[index] == initialRevisions[index] && accountSnapshot == accountChanges.value) cards.results = cards.results + (index to (calls[index] to result))
                        }
                    }
                    PlanOutcome.InvalidResponse -> message = "模型返回内容无法识别，请重试"
                    PlanOutcome.Unavailable -> message = "模型不可用，请检查配置或网络"
                }
            } finally { if (expectedTurn == turn) pending = false }
        }
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = host::back) { Text("返回") }
        Text("AI 百事通", style = MaterialTheme.typography.headlineSmall)
        Text("勿在提问中输入学号、密码、验证码等敏感信息。提问会发送给模型服务商，查询结果留在本机。")
        OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), label = { Text("想查询什么？") })
        Button(onClick = { runQuery() }, enabled = !pending && active) { Text(if (pending) "查询中" else "查询") }
        if (!store.isConfigured()) TextButton(onClick = host::openSchoolAccountSettings) { Text("去设置 API Key") }
        if (message.isNotBlank()) Text(message)
        cards.results.toSortedMap().forEach { (index, pair) ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                Text(pair.first.id, style = MaterialTheme.typography.titleMedium)
                when (val result = pair.second) {
                    is ToolResult.Value -> {
                        ResultData(result.data)
                        SourceDetails(result.source)
                        result.degradedBy?.let { Text("当前使用旧缓存：${errorLabel(it)}") }
                        if (result.degradedBy == ToolError.CAMPUS_NETWORK_REQUIRED) TextButton(onClick = { uriHandler.openUri("https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp") }) { Text("查看校园网 VPN 说明") }
                    }
                    is ToolResult.Empty -> { Text("没有结果"); SourceDetails(result.source) }
                    is ToolResult.NeedInput -> {
                        Text("还需补充：${result.fields.joinToString { inputLabel(it) }}")
                        if (InputField.METER in result.fields) {
                            Row { TextButton(onClick = { meterCampus = "TDW" }) { Text(if (meterCampus == "TDW") "✓ 唐岛湾" else "唐岛湾") }
                                TextButton(onClick = { meterCampus = "GZK" }) { Text(if (meterCampus == "GZK") "✓ 古镇口" else "古镇口") } }
                            if (meterCampus == "GZK") {
                                GuzhenkouMeterPicker(meterDirectory) { selection -> onConfirmMeter(selection); retry(index, pair.first) }
                            } else {
                                OutlinedTextField(meterBuilding, { meterBuilding = it }, Modifier.fillMaxWidth(), label = { Text("楼栋") })
                                OutlinedTextField(meterRoom, { meterRoom = it }, Modifier.fillMaxWidth(), label = { Text("房间") })
                                Button(onClick = {
                                    onConfirmMeter(CampusMeterSelection("TDW", meterBuilding.trim(), meterRoom.trim(), ""))
                                    retry(index, pair.first)
                                }, enabled = meterBuilding.isNotBlank() && meterRoom.isNotBlank()) { Text("确认所选宿舍并查询") }
                            }
                        }
                        if (result.fields.any { it != InputField.METER }) {
                            QuickInputs(pair.first, result.fields) { amended ->
                                retry(index, amended)
                            }
                        }
                    }
                    is ToolResult.Unavailable -> { Text(errorLabel(result.error)); result.source?.let { SourceDetails(it) }
                        when (result.recovery) {
                            RecoveryAction.OPEN_SCHOOL_ACCOUNT -> TextButton(onClick = host::openSchoolAccountSettings) { Text("学校账号设置") }
                            RecoveryAction.VERIFY_CARD -> TextButton(onClick = { host.open(PluginRouteId.parse("card.history")) }) { Text("前往校园卡核验") }
                            RecoveryAction.SIGN_IN_LIBSEAT -> TextButton(onClick = { host.open(PluginRouteId.parse("library.login")) }) { Text("前往图书馆登录") }
                            RecoveryAction.SIGN_IN_CHAOXING -> TextButton(onClick = { host.open(PluginRouteId.parse("library.chaoxing.login")) }) { Text("前往超星登录") }
                            RecoveryAction.OPEN_TIMETABLE -> TextButton(onClick = { host.open(PluginRouteId.parse("timetable.week")) }) { Text("打开课表") }
                            RecoveryAction.OPEN_CAMPUS_VPN_HELP -> TextButton(onClick = { uriHandler.openUri("https://appnic.upc.edu.cn/_s457/2026/0107/c25391a278495/page.psp") }) { Text("查看校园网 VPN 说明") }
                            RecoveryAction.OPEN_OFFICIAL_SOURCE -> if (result.source?.officialLink?.toString() == "https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm") TextButton(onClick = { uriHandler.openUri("https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm") }) { Text("查看教务处原文") }
                            else -> Unit
                        }
                    }
                }
                if (pair.first.id == "power.dorm" && pair.second !is ToolResult.NeedInput) {
                    TextButton(onClick = {
                        onClearMeter()
                        cardJobs.remove(index)?.cancel()
                        revisions[index] = (revisions[index] ?: 0L) + 1
                        cards.results = cards.results + (index to (pair.first to ToolResult.NeedInput(setOf(InputField.METER))))
                    }) { Text("更换所选宿舍") }
                }
                TextButton(onClick = { retry(index, pair.first) }) { Text("重试该项") }
            } }
        }
    }
}

@Composable private fun SourceDetails(source: ToolSource) {
    Text("来源：${source.sourceId} · ${source.coverage} · ${cacheLabel(source.cacheState)}")
    Text("查询时间：${source.queriedAt}；采集时间：${source.fetchedAt ?: "来源未提供"}")
    Text("发布时间：${sourceTime(source.publishedAt)}；抄表时间：${sourceTime(source.measuredAt)}")
}
private fun sourceTime(value: SourceTime?): String = when (value) {
    is SourceTime.At -> value.value.toString()
    is SourceTime.On -> value.value.toString()
    null -> "来源未提供"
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

@Composable private fun QuickInputs(call: ToolCall, fields: Set<InputField>, onSubmit: (ToolCall) -> Unit) {
    var campus by remember(call) { mutableStateOf("TDW") }
    var date by remember(call) { mutableStateOf("") }
    var periods by remember(call) { mutableStateOf("") }
    var office by remember(call) { mutableStateOf("") }
    var library by remember(call) { mutableStateOf("") }
    if (InputField.CAMPUS in fields) Row {
        TextButton(onClick = { campus = "TDW" }) { Text(if (campus == "TDW") "✓ 唐岛湾" else "唐岛湾") }
        TextButton(onClick = { campus = "GZK" }) { Text(if (campus == "GZK") "✓ 古镇口" else "古镇口") }
    }
    if (InputField.DATE in fields) OutlinedTextField(date, { date = it }, Modifier.fillMaxWidth(), label = { Text("日期（YYYY-MM-DD）") })
    if (InputField.PERIOD in fields) OutlinedTextField(periods, { periods = it }, Modifier.fillMaxWidth(), label = { Text("连续节次（如 1,2）") })
    if (InputField.OFFICE in fields) OutlinedTextField(office, { office = it }, Modifier.fillMaxWidth(), label = { Text("单位名称") })
    if (InputField.LIBRARY in fields) OutlinedTextField(library, { library = it }, Modifier.fillMaxWidth(), label = { Text("馆区名称") })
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
