package com.upcpocket.app.ui.power

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.data.power.ElectricityProtocol
import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.data.power.POWER_HISTORY_MAX_ENTRIES
import com.upcpocket.app.data.power.PowerHistoryEntry
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.TangdaowanMeterKind
import com.upcpocket.app.data.power.filterBuildingsForMeter
import com.upcpocket.app.data.power.inferPairedBuilding
import com.upcpocket.app.data.power.meterKindOf
import com.upcpocket.app.data.power.stripBuildingCodeSuffix
import com.upcpocket.app.platform.RefreshInvalidatedException
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.power.PowerService
import com.upcpocket.app.ui.components.AreaTrendChart
import com.upcpocket.app.ui.components.AreaTrendChartPoint
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.GlassRadioButton as RadioButton
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.components.glassPressHighlight
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private val FULL_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
private val SHORT_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val AXIS_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")
private const val HISTORY_COLLAPSED_LIST_LIMIT = 10

/**
 * 唐岛湾宿舍剩余电量（原生只读）。
 *
 * 将寝室电量与空调电量分离为两个独立槽位：各自过滤对应楼号、各自记住楼号与房间号、
 * 各自保留最近查询结果与最近 60 次查询历史（8 小时内重复查询原地更新）及电量变化折线图。
 *
 * 楼号只来自学校页面下发的列表；加载失败时保留已保存的楼号，并提供“重试”，
 * 不编造静态楼号，也不把选择器做成无法恢复的禁用按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TangdaowanElectricityScreen(service: PowerService, onBack: () -> Unit) {
    val pageScope = rememberCoroutineScope()
    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = {
                    Text(
                        "唐岛湾电费",
                        modifier = Modifier.campusTitleFocus(active = LocalPluginPageActive.current),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TangdaowanElectricityContent(service, persistenceScope = pageScope)
        }
    }
}

/**
 * 唐岛湾电量原生内容，不含 Scaffold。
 *
 * 「电费」页选择常用唐岛湾时直接嵌入本内容；独立路由再用整页 Scaffold 包裹。
 * 未渲染本内容时不会加载楼号，也不会发起任何请求。
 *
 * 输入保存与历史清理使用 [persistenceScope]（页面根作用域），切到古镇口离开组合后仍能完成；
 * 查询和楼号加载仍用内容自己的作用域，切走即取消。
 */
@Composable
internal fun TangdaowanElectricityContent(
    service: PowerService,
    persistenceScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val pageActive = LocalPluginPageActive.current
    val meterState by service.tangdaowanMeters.collectAsStateWithLifecycle()

    var activeKindName by rememberSaveable { mutableStateOf(TangdaowanMeterKind.ROOM.name) }
    val activeKind = TangdaowanMeterKind.entries.firstOrNull { it.name == activeKindName }
        ?: TangdaowanMeterKind.ROOM

    var roomBuilding by rememberSaveable { mutableStateOf("") }
    var roomNumber by rememberSaveable { mutableStateOf("") }
    var acBuilding by rememberSaveable { mutableStateOf("") }
    var acNumber by rememberSaveable { mutableStateOf("") }
    var roomHydrated by rememberSaveable { mutableStateOf(false) }
    var acHydrated by rememberSaveable { mutableStateOf(false) }
    var initialTabResolved by rememberSaveable { mutableStateOf(false) }

    val building = if (activeKind == TangdaowanMeterKind.ROOM) roomBuilding else acBuilding
    val room = if (activeKind == TangdaowanMeterKind.ROOM) roomNumber else acNumber

    var buildings by remember { mutableStateOf<List<String>>(emptyList()) }
    var buildingsLoading by remember { mutableStateOf(false) }
    var buildingsError by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var slotToClear by remember { mutableStateOf<TangdaowanMeterKind?>(null) }
    var pairOnSwitch by remember { mutableStateOf<TangdaowanMeterKind?>(null) }
    var autoPairedNotice by remember { mutableStateOf<String?>(null) }

    var loading by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<ElectricityProtocol.Candidate>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var storageError by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableIntStateOf(0) }

    val filteredBuildings = remember(buildings, activeKind) {
        filterBuildingsForMeter(buildings, activeKind)
    }
    val selectedBuildingAvailable = building.isNotBlank() && meterKindOf(building) == activeKind &&
        (buildings.isEmpty() || building in filteredBuildings)
    val historyEntries = remember(meterState, building, room) {
        meterState.historyFor(building, room)
    }
    var selectedHistoryIndex by remember(building, room, historyEntries.size) {
        mutableIntStateOf((historyEntries.lastIndex).coerceAtLeast(0))
    }

    fun persistSlot(kind: TangdaowanMeterKind, buildingValue: String, roomValue: String) {
        storageError = null
        persistenceScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                service.saveTangdaowanInput(kind, buildingValue, roomValue)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                storageError = "未能保存楼号与房间号，请重试"
            }
        }
    }

    fun clearRecord(failureMessage: String, action: suspend () -> Unit) {
        if (clearing) return
        clearing = true
        storageError = null
        persistenceScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                storageError = failureMessage
            } finally {
                clearing = false
            }
        }
    }

    /** 输入变化或切换表计时作废进行中的旧结果，避免旧房间读数错配到新输入。 */
    fun invalidateResult() {
        requestId++
        loading = false
        candidates = emptyList()
        error = null
    }

    fun switchKind(target: TangdaowanMeterKind) {
        if (target == activeKind || clearing) return
        activeKindName = target.name
        initialTabResolved = true
        pairOnSwitch = target
        showPicker = false
        autoPairedNotice = null
        invalidateResult()
    }

    fun selectBuilding(value: String) {
        if (value == building) {
            showPicker = false
            return
        }
        when (activeKind) {
            TangdaowanMeterKind.ROOM -> {
                roomBuilding = value
                roomHydrated = true
            }
            TangdaowanMeterKind.AC -> {
                acBuilding = value
                acHydrated = true
            }
        }
        showPicker = false
        autoPairedNotice = null
        invalidateResult()
        persistSlot(activeKind, value, room)
    }

    fun changeRoom(value: String) {
        when (activeKind) {
            TangdaowanMeterKind.ROOM -> {
                roomNumber = value
                roomHydrated = true
            }
            TangdaowanMeterKind.AC -> {
                acNumber = value
                acHydrated = true
            }
        }
        autoPairedNotice = null
        invalidateResult()
        persistSlot(activeKind, building, value)
    }

    fun loadBuildings() {
        if (buildingsLoading) return
        buildingsLoading = true
        buildingsError = null
        scope.launch {
            try {
                buildings = service.buildings()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                buildingsError = failure.message?.takeIf { it.isNotBlank() } ?: "无法加载楼号，请重试"
            } finally {
                buildingsLoading = false
            }
        }
    }

    var attemptedInitialBuildingsLoad by remember { mutableStateOf(false) }
    LaunchedEffect(pageActive) {
        if (pageActive && !attemptedInitialBuildingsLoad) {
            attemptedInitialBuildingsLoad = true
            if (buildings.isEmpty() && !buildingsLoading) loadBuildings()
        }
    }

    var cacheLoaded by remember(service) { mutableStateOf(false) }
    var cacheLoadFailed by remember(service) { mutableStateOf(false) }
    var cacheLoadAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(service, pageActive, cacheLoadAttempt) {
        if (pageActive && !cacheLoaded) {
            cacheLoadFailed = false
            try {
                service.loadTangdaowanMeters()
                cacheLoaded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                cacheLoadFailed = true
            }
        }
    }

    LaunchedEffect(cacheLoaded, meterState) {
        if (!cacheLoaded) return@LaunchedEffect
        if (!roomHydrated) {
            roomBuilding = meterState.roomInput.building
            roomNumber = meterState.roomInput.room
            roomHydrated = true
        }
        if (!acHydrated) {
            acBuilding = meterState.acInput.building
            acNumber = meterState.acInput.room
            acHydrated = true
        }
        if (!initialTabResolved) {
            if (roomBuilding.isBlank() && roomNumber.isBlank() && acBuilding.isNotBlank()) {
                activeKindName = TangdaowanMeterKind.AC.name
            }
            initialTabResolved = true
        }
    }

    // 切到未填写的另一类表时，如果学校列表里存在真实配对楼号（如 08号楼 <-> 08号楼空调），自动预填方便直接查询。
    LaunchedEffect(cacheLoaded, activeKind, buildings, pairOnSwitch) {
        if (!cacheLoaded || buildings.isEmpty() || pairOnSwitch != activeKind) return@LaunchedEffect
        pairOnSwitch = null
        when (activeKind) {
            TangdaowanMeterKind.AC -> {
                if (acBuilding.isBlank() && acNumber.isBlank() && roomBuilding.isNotBlank()) {
                    val paired = inferPairedBuilding(roomBuilding, TangdaowanMeterKind.AC, buildings)
                    if (paired != null) {
                        acBuilding = paired
                        acNumber = roomNumber
                        acHydrated = true
                        autoPairedNotice = "已根据寝室楼号自动匹配对应空调表"
                    }
                }
            }
            TangdaowanMeterKind.ROOM -> {
                if (roomBuilding.isBlank() && roomNumber.isBlank() && acBuilding.isNotBlank()) {
                    val paired = inferPairedBuilding(acBuilding, TangdaowanMeterKind.ROOM, buildings)
                    if (paired != null) {
                        roomBuilding = paired
                        roomNumber = acNumber
                        roomHydrated = true
                        autoPairedNotice = "已根据空调楼号自动匹配对应寝室表"
                    }
                }
            }
        }
    }

    fun runQuery() {
        if (loading || clearing || !cacheLoaded) return
        val kind = activeKind
        val selected = building
        val target = room.trim()
        if (!selectedBuildingAvailable) {
            error = "请先选择${kind.label}楼号"
            return
        }
        if (target.isBlank()) {
            error = "请填写房间号"
            return
        }
        val id = ++requestId
        loading = true
        error = null
        candidates = emptyList()
        autoPairedNotice = null
        scope.launch {
            try {
                val result = service.queryTangdaowan(kind, selected, target)
                if (id != requestId || activeKind != kind || building != selected || room.trim() != target) {
                    return@launch
                }
                when (result) {
                    is ElectricityResult.Success -> Unit
                    is ElectricityResult.Ambiguous -> {
                        candidates = result.candidates
                    }
                }
            } catch (_: RefreshInvalidatedException) {
                // 查询途中记录被清除：静默丢弃，不能让旧结果复活。
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (id == requestId && activeKind == kind && building == selected && room.trim() == target) {
                    error = e.message ?: "查询电费失败，请稍后重试"
                }
            } finally {
                if (id == requestId) loading = false
            }
        }
    }

    CampusRetainedWindow(Unit.takeIf { showPicker }) { _, visible ->
        CampusAlertDialog(
            visible = visible,
            onDismissRequest = { showPicker = false },
            title = {
                Text(
                    if (activeKind == TangdaowanMeterKind.ROOM) "选择寝室电量楼号" else "选择空调电量楼号",
                )
            },
            text = {
                Column(Modifier.heightIn(max = 420.dp)) {
                    when {
                        buildingsLoading -> Row(
                            Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.padding(end = 12.dp))
                            Text("正在加载楼号…")
                        }
                        buildingsError != null -> Column {
                            Text(
                                "楼号加载失败，请重试。",
                                color = MaterialTheme.colorScheme.error,
                            )
                            CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                        }
                        filteredBuildings.isEmpty() -> Column {
                            Text("学校未返回${activeKind.label}楼号。")
                            CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                        }
                        else -> LazyColumn {
                            items(
                                items = filteredBuildings,
                                key = { it },
                                contentType = { "building" },
                            ) { option ->
                                val optionInteractions = remember(option) { MutableInteractionSource() }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .glassPressHighlight(MaterialTheme.shapes.medium, optionInteractions)
                                        .clickable(
                                            interactionSource = optionInteractions,
                                            indication = LocalIndication.current,
                                        ) { selectBuilding(option) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = building == option,
                                        onClick = { selectBuilding(option) },
                                        interactionSource = optionInteractions,
                                    )
                                    Text(option)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                CampusTextButton(onClick = { showPicker = false }) { Text("关闭") }
            },
        )
    }

    CampusRetainedWindow(Unit.takeIf { showClearHistoryConfirm }) { _, visible ->
        val displayTarget = listOf(stripBuildingCodeSuffix(building), room.trim())
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        CampusAlertDialog(
            visible = visible,
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("清空历史记录") },
            text = {
                Text(
                    "仅清空 $displayTarget 的近 ${historyEntries.size} 次查询历史与折线图，保留当前楼号与房间号。",
                )
            },
            confirmButton = {
                CampusTextButton(
                    onClick = {
                        showClearHistoryConfirm = false
                        val targetBuilding = building
                        val targetRoom = room.trim()
                        clearRecord("未能清空历史，请重试") {
                            service.clearTangdaowanHistory(targetBuilding, targetRoom)
                        }
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                CampusTextButton(onClick = { showClearHistoryConfirm = false }) { Text("取消") }
            },
        )
    }

    CampusRetainedWindow(slotToClear) { kind, visible ->
        CampusAlertDialog(
            visible = visible,
            onDismissRequest = { slotToClear = null },
            title = { Text("清除${kind.label}输入与读数") },
            text = { Text("清除这块表保存的楼号、房间号和最近读数。查询历史会保留。") },
            confirmButton = {
                CampusTextButton(
                    onClick = {
                        slotToClear = null
                        clearRecord("未能完成清除，请重试") {
                            service.clearTangdaowanSlot(kind)
                            when (kind) {
                                TangdaowanMeterKind.ROOM -> {
                                    roomBuilding = ""
                                    roomNumber = ""
                                    roomHydrated = true
                                }
                                TangdaowanMeterKind.AC -> {
                                    acBuilding = ""
                                    acNumber = ""
                                    acHydrated = true
                                }
                            }
                            pairOnSwitch = null
                            autoPairedNotice = null
                            invalidateResult()
                        }
                    },
                ) { Text("清除") }
            },
            dismissButton = {
                CampusTextButton(onClick = { slotToClear = null }) { Text("取消") }
            },
        )
    }

    val slotSnapshot = meterState.snapshotFor(activeKind)
    val activeSnapshot = slotSnapshot?.takeIf { it.matches(building, room) }
    val canEdit = cacheLoaded && !loading && !clearing

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MeterSummaryTile(
                kind = TangdaowanMeterKind.ROOM,
                snapshot = meterState.roomSnapshot,
                selected = activeKind == TangdaowanMeterKind.ROOM,
                onClick = { switchKind(TangdaowanMeterKind.ROOM) },
                modifier = Modifier.weight(1f),
            )
            MeterSummaryTile(
                kind = TangdaowanMeterKind.AC,
                snapshot = meterState.acSnapshot,
                selected = activeKind == TangdaowanMeterKind.AC,
                onClick = { switchKind(TangdaowanMeterKind.AC) },
                modifier = Modifier.weight(1f),
            )
        }

        Column {
            CampusOutlinedButton(
                onClick = { showPicker = true },
                enabled = canEdit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        building.isNotBlank() -> "${activeKind.label}楼号 $building"
                        buildingsLoading -> "正在加载楼号…"
                        else -> "选择${activeKind.label}楼号"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            autoPairedNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
            when {
                buildingsError != null -> {
                    Text(
                        "楼号加载失败，请重试。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                }
                attemptedInitialBuildingsLoad && !buildingsLoading && buildings.isEmpty() -> {
                    Text(
                        "尚未加载楼号。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                }
                !buildingsLoading && buildings.isNotEmpty() && filteredBuildings.isEmpty() -> {
                    Text(
                        "学校未返回${activeKind.label}楼号。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }
                else -> Unit
            }
            if (buildings.isNotEmpty() && building.isNotBlank() && filteredBuildings.isNotEmpty() &&
                !selectedBuildingAvailable
            ) {
                Text(
                    "上次保存的楼号不在学校当前列表里，请重新选择。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
        }

        OutlinedTextField(
            value = room,
            onValueChange = ::changeRoom,
            label = { Text("房间号") },
            singleLine = true,
            enabled = canEdit,
            modifier = Modifier.fillMaxWidth(),
        )

        CampusButton(
            onClick = ::runQuery,
            enabled = canEdit && selectedBuildingAvailable && room.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(if (loading) "正在查询…" else "查询${activeKind.label}")
        }

        if (building.isNotBlank() || room.isNotBlank() || slotSnapshot != null) {
            CampusTextButton(onClick = { slotToClear = activeKind }, enabled = canEdit) {
                Text("清除本表输入与读数")
            }
        }

        if (cacheLoadFailed) {
            Text("未能加载本机电量记录", color = MaterialTheme.colorScheme.error)
            CampusTextButton(onClick = { cacheLoadAttempt++ }) { Text("重试") }
        }
        storageError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            if (it.contains("微信")) {
                Text(
                    text = "学校要求微信授权时，请稍后重试或使用学校官方入口。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        activeSnapshot?.let { value ->
            val previousEntry = if (historyEntries.size >= 2) {
                historyEntries[historyEntries.lastIndex - 1]
            } else {
                null
            }
            val latestEntry = historyEntries.lastOrNull()
            val deltaSummary = if (previousEntry != null && latestEntry != null) {
                formatDeltaSummary(previousEntry, latestEntry)
            } else {
                null
            }
            CampusPanel(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ) {
                val resultContent = MaterialTheme.colorScheme.onPrimaryContainer
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when {
                            loading -> "${activeKind.label} · 更新中（保留上次结果）"
                            error != null -> "${activeKind.label} · 更新失败（上次读取）"
                            else -> "${activeKind.label} · 查询于 " + formatPowerTime(value.fetchedAt, FULL_TIME_FORMAT)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = resultContent.copy(alpha = 0.8f),
                    )
                    Text(
                        text = value.kwh + " 度",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = resultContent,
                    )
                    deltaSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelMedium,
                            color = resultContent.copy(alpha = 0.9f),
                        )
                    }
                    Text(
                        text = listOf(value.building, value.room)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = resultContent.copy(alpha = 0.85f),
                    )
                }
            }
        }

        if (historyEntries.isNotEmpty()) {
            PowerHistoryCard(
                kind = activeKind,
                entries = historyEntries,
                selectedIndex = selectedHistoryIndex.coerceIn(0, historyEntries.lastIndex),
                onSelectIndex = { selectedHistoryIndex = it },
                clearEnabled = canEdit,
                onClearHistory = { showClearHistoryConfirm = true },
            )
        }

        if (candidates.isNotEmpty()) {
            Text(
                text = "该房间号对应多个房间，请选择：",
                style = MaterialTheme.typography.bodyMedium,
            )
            candidates.forEach { candidate ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(candidate.room, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${candidate.building} · 编号 ${candidate.systemNo}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        CampusTextButton(onClick = {
                            changeRoom(candidate.room)
                            candidates = emptyList()
                        }) { Text("选择") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeterSummaryTile(
    kind: TangdaowanMeterKind,
    snapshot: PowerSnapshot?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactions = remember(kind) { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.medium
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    CampusPanel(
        modifier = modifier
            .clip(shape)
            .border(BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor), shape)
            .glassPressHighlight(shape, interactions)
            .clickable(
                interactionSource = interactions,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        shape = shape,
        containerColor = containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = kind.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = contentColor.copy(alpha = if (selected) 1f else 0.8f),
                )
                if (selected) {
                    Text(
                        text = "当前",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = snapshot?.let { "${it.kwh} 度" } ?: "未查询",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = snapshot?.let {
                    listOf(stripBuildingCodeSuffix(it.building), it.room)
                        .filter { part -> part.isNotBlank() }
                        .joinToString(" · ")
                } ?: if (selected) "填写楼号房间查询" else "点击切换",
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PowerHistoryCard(
    kind: TangdaowanMeterKind,
    entries: List<PowerHistoryEntry>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    clearEnabled: Boolean,
    onClearHistory: () -> Unit,
) {
    val safeIndex = selectedIndex.coerceIn(0, entries.lastIndex)
    val selectedEntry = entries[safeIndex]
    val selectedPrev = entries.getOrNull(safeIndex - 1)
    var showAllEntries by remember(kind, entries.size) { mutableStateOf(false) }
    val lineColor = if (kind == TangdaowanMeterKind.AC) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.primary
    }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${kind.label}趋势（近 ${entries.size}/$POWER_HISTORY_MAX_ENTRIES 次）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "8 小时内重复查询自动更新最新记录",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CampusTextButton(onClick = onClearHistory, enabled = clearEnabled) {
                    Text("清空历史")
                }
            }

            if (entries.size >= 2) {
                val chartPoints = remember(entries) {
                    entries.map { entry ->
                        AreaTrendChartPoint(
                            label = formatPowerTime(entry.fetchedAt, AXIS_TIME_FORMAT),
                            value = entry.kwh.toDoubleOrNull() ?: Double.NaN,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatPowerTime(selectedEntry.fetchedAt, SHORT_TIME_FORMAT),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        selectedPrev?.let { prev ->
                            formatKwhDeltaShort(prev.kwh, selectedEntry.kwh)?.let { delta ->
                                Text(
                                    text = delta,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = lineColor,
                                )
                            }
                        }
                        Text(
                            text = "${selectedEntry.kwh} 度",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                AreaTrendChart(
                    points = chartPoints,
                    selectedIndex = safeIndex,
                    lineColor = lineColor,
                    chartHeight = 136.dp,
                    onSelect = onSelectIndex,
                )
            } else {
                Text(
                    text = "已记录第 1 次查询。间隔超过 8 小时再次查询后，将自动绘制电量变化折线图。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            val visibleIndices = remember(entries.size, showAllEntries) {
                val reversed = entries.indices.reversed()
                if (showAllEntries || entries.size <= HISTORY_COLLAPSED_LIST_LIMIT) {
                    reversed
                } else {
                    reversed.take(HISTORY_COLLAPSED_LIST_LIMIT)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                visibleIndices.forEach { index ->
                    val entry = entries[index]
                    val prev = entries.getOrNull(index - 1)
                    val isSelected = entries.size >= 2 && index == safeIndex
                    val deltaText = prev?.let { formatKwhDeltaShort(it.kwh, entry.kwh) } ?: "首次"
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = entries.size >= 2) { onSelectIndex(index) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatPowerTime(entry.fetchedAt, SHORT_TIME_FORMAT),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = deltaText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${entry.kwh} 度",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
                if (entries.size > HISTORY_COLLAPSED_LIST_LIMIT) {
                    CampusTextButton(
                        onClick = { showAllEntries = !showAllEntries },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(
                            if (showAllEntries) {
                                "收起至最近 $HISTORY_COLLAPSED_LIST_LIMIT 条"
                            } else {
                                "展开全部 ${entries.size} 条记录"
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun formatPowerTime(epochMillis: Long, formatter: DateTimeFormatter): String =
    formatter.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMillis))

internal fun formatKwhDeltaShort(previousKwh: String, currentKwh: String): String? {
    val prev = previousKwh.trim().toBigDecimalOrNull() ?: return null
    val curr = currentKwh.trim().toBigDecimalOrNull() ?: return null
    val diff = curr.subtract(prev).setScale(2, RoundingMode.HALF_UP)
    return when {
        diff.compareTo(BigDecimal.ZERO) == 0 -> "无变化"
        diff > BigDecimal.ZERO -> "+${diff.toPlainString()} 度"
        else -> "${diff.toPlainString()} 度"
    }
}

internal fun formatDeltaSummary(previous: PowerHistoryEntry, current: PowerHistoryEntry): String? {
    val prev = previous.kwh.trim().toBigDecimalOrNull() ?: return null
    val curr = current.kwh.trim().toBigDecimalOrNull() ?: return null
    val diff = curr.subtract(prev).setScale(2, RoundingMode.HALF_UP)
    val elapsed = (current.fetchedAt - previous.fetchedAt).coerceAtLeast(0L)
    val interval = formatElapsedCompact(elapsed)
    return when {
        diff.compareTo(BigDecimal.ZERO) == 0 -> "较上次无变化 · 间隔 $interval"
        diff > BigDecimal.ZERO -> "较上次 +${diff.toPlainString()} 度（电量增加）· 间隔 $interval"
        else -> "较上次 ${diff.toPlainString()} 度 · 间隔 $interval"
    }
}

internal fun formatElapsedCompact(elapsedMs: Long): String {
    val totalMinutes = (elapsedMs / 60_000L).coerceAtLeast(1L)
    if (totalMinutes < 60L) return "${totalMinutes} 分钟"
    val totalHours = totalMinutes / 60L
    if (totalHours < 24L) return "${totalHours} 小时"
    val days = totalHours / 24L
    val remHours = totalHours % 24L
    return if (days < 3L && remHours > 0L) "${days} 天 ${remHours} 小时" else "${days} 天"
}
