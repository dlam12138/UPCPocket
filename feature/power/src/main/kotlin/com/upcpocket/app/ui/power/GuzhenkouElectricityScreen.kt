package com.upcpocket.app.ui.power

import androidx.compose.foundation.LocalIndication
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.data.power.GuzhenkouElectricityProtocol
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.platform.RefreshInvalidatedException
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.power.GuzhenkouPowerInput
import com.upcpocket.app.power.PowerService
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.GlassRadioButton as RadioButton
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.components.glassPressHighlight
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 古镇口西区本科生宿舍剩余电量（原生只读）。
 *
 * 与唐岛湾页面保持同一套交互节奏：选楼号 → 选楼层 → 选房间 → 查询结果，
 * 无需输入学号或登录。上次选择的房间持久化保存，支持首页概览与桌面组件刷新；
 * 如需缴费充值，底部仍保留学校官方页面交接入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuzhenkouElectricityScreen(service: PowerService, onBack: () -> Unit) {
    val pageScope = rememberCoroutineScope()
    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = {
                    Text(
                        "古镇口电费",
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
            GuzhenkouElectricityContent(service, persistenceScope = pageScope)
        }
    }
}

private enum class GuzhenkouPickerKind {
    BUILDING,
    FLOOR,
    ROOM,
}

@Composable
internal fun GuzhenkouElectricityContent(
    service: PowerService,
    persistenceScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val pageActive = LocalPluginPageActive.current
    val handoff = rememberGuzhenkouPowerHandoff(pageActive)
    val snapshot by service.snapshot.collectAsStateWithLifecycle(initialValue = null)
    val savedInput by service.guzhenkouSavedInput.collectAsStateWithLifecycle(initialValue = null)

    var hydrated by rememberSaveable { mutableStateOf(false) }
    var buildingId by rememberSaveable { mutableStateOf("") }
    var buildingName by rememberSaveable { mutableStateOf("") }
    var floor by rememberSaveable { mutableStateOf("") }
    var floorName by rememberSaveable { mutableStateOf("") }
    var roomId by rememberSaveable { mutableStateOf("") }
    var roomName by rememberSaveable { mutableStateOf("") }

    var buildings by remember { mutableStateOf<List<GuzhenkouElectricityProtocol.Building>>(emptyList()) }
    var buildingsLoading by remember { mutableStateOf(false) }
    var buildingsError by remember { mutableStateOf<String?>(null) }

    var floors by remember { mutableStateOf<List<GuzhenkouElectricityProtocol.Floor>>(emptyList()) }
    var floorsLoading by remember { mutableStateOf(false) }
    var floorsError by remember { mutableStateOf<String?>(null) }
    var floorsLoadedForBuilding by remember { mutableStateOf("") }

    var rooms by remember { mutableStateOf<List<GuzhenkouElectricityProtocol.Room>>(emptyList()) }
    var roomsLoading by remember { mutableStateOf(false) }
    var roomsError by remember { mutableStateOf<String?>(null) }
    var roomsLoadedForKey by remember { mutableStateOf("") }

    var activePicker by remember { mutableStateOf<GuzhenkouPickerKind?>(null) }
    var roomFilter by remember { mutableStateOf("") }

    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var liveReadings by remember { mutableStateOf<List<GuzhenkouElectricityProtocol.ElectricReading>>(emptyList()) }
    var requestId by remember { mutableIntStateOf(0) }

    fun persist(
        bId: String = buildingId,
        bName: String = buildingName,
        fVal: String = floor,
        fName: String = floorName,
        rId: String = roomId,
        rName: String = roomName,
    ) {
        persistenceScope.launch {
            service.saveGuzhenkouInput(
                GuzhenkouPowerInput(
                    buildingId = bId,
                    buildingName = bName,
                    floor = fVal,
                    floorName = fName,
                    roomId = rId,
                    roomName = rName,
                ),
            )
        }
    }

    fun invalidateResult() {
        requestId++
        error = null
        liveReadings = emptyList()
    }

    fun loadBuildings() {
        if (buildingsLoading) return
        buildingsLoading = true
        buildingsError = null
        scope.launch {
            try {
                buildings = service.guzhenkouBuildings()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                buildingsError = failure.message?.takeIf { it.isNotBlank() } ?: "无法加载楼号，请重试"
            } finally {
                buildingsLoading = false
            }
        }
    }

    fun loadFloors(targetBuildingId: String) {
        if (targetBuildingId.isBlank() || floorsLoading) return
        floorsLoading = true
        floorsError = null
        scope.launch {
            try {
                val loaded = service.guzhenkouFloors(targetBuildingId)
                if (buildingId == targetBuildingId) {
                    floors = loaded
                    floorsLoadedForBuilding = targetBuildingId
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (buildingId == targetBuildingId) {
                    floorsError = failure.message?.takeIf { it.isNotBlank() } ?: "无法加载楼层，请重试"
                }
            } finally {
                floorsLoading = false
            }
        }
    }

    fun loadRooms(targetBuildingId: String, targetFloor: String) {
        if (targetBuildingId.isBlank() || targetFloor.isBlank() || roomsLoading) return
        val key = "$targetBuildingId:$targetFloor"
        roomsLoading = true
        roomsError = null
        scope.launch {
            try {
                val loaded = service.guzhenkouRooms(targetBuildingId, targetFloor)
                if (buildingId == targetBuildingId && floor == targetFloor) {
                    rooms = loaded
                    roomsLoadedForKey = key
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (buildingId == targetBuildingId && floor == targetFloor) {
                    roomsError = failure.message?.takeIf { it.isNotBlank() } ?: "无法加载房间，请重试"
                }
            } finally {
                roomsLoading = false
            }
        }
    }

    fun selectBuilding(option: GuzhenkouElectricityProtocol.Building) {
        activePicker = null
        if (option.id == buildingId && option.name == buildingName) return
        buildingId = option.id
        buildingName = option.name
        floor = ""
        floorName = ""
        roomId = ""
        roomName = ""
        floors = emptyList()
        floorsError = null
        floorsLoadedForBuilding = ""
        rooms = emptyList()
        roomsError = null
        roomsLoadedForKey = ""
        invalidateResult()
        persist(bId = option.id, bName = option.name, fVal = "", fName = "", rId = "", rName = "")
        loadFloors(option.id)
    }

    fun selectFloor(option: GuzhenkouElectricityProtocol.Floor) {
        activePicker = null
        if (option.value == floor && option.name == floorName) return
        floor = option.value
        floorName = option.name
        roomId = ""
        roomName = ""
        rooms = emptyList()
        roomsError = null
        roomsLoadedForKey = ""
        invalidateResult()
        persist(fVal = option.value, fName = option.name, rId = "", rName = "")
        loadRooms(buildingId, option.value)
    }

    fun selectRoom(option: GuzhenkouElectricityProtocol.Room) {
        activePicker = null
        roomFilter = ""
        if (option.id == roomId && option.name == roomName) return
        roomId = option.id
        roomName = option.name
        invalidateResult()
        persist(rId = option.id, rName = option.name)
    }

    fun clearInput() {
        buildingId = ""
        buildingName = ""
        floor = ""
        floorName = ""
        roomId = ""
        roomName = ""
        floors = emptyList()
        floorsError = null
        floorsLoadedForBuilding = ""
        rooms = emptyList()
        roomsError = null
        roomsLoadedForKey = ""
        activePicker = null
        roomFilter = ""
        invalidateResult()
        persistenceScope.launch {
            service.clearGuzhenkou()
        }
    }

    fun runQuery() {
        if (loading) return
        val targetBuildingName = buildingName.trim()
        val targetRoomId = roomId.trim()
        val targetRoomName = roomName.trim()
        if (targetRoomId.isBlank() || targetBuildingName.isBlank() || targetRoomName.isBlank()) {
            error = "请先选择楼号、楼层和房间"
            return
        }
        val id = ++requestId
        loading = true
        error = null
        scope.launch {
            try {
                val readings = service.queryGuzhenkou(
                    buildingName = targetBuildingName,
                    roomName = targetRoomName,
                    roomId = targetRoomId,
                )
                if (id == requestId && roomId.trim() == targetRoomId) {
                    liveReadings = readings
                }
            } catch (_: RefreshInvalidatedException) {
                // 查询途中记录被清除：静默丢弃。
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (id == requestId && roomId.trim() == targetRoomId) {
                    error = e.message ?: "查询古镇口电费失败，请稍后重试"
                }
            } finally {
                if (id == requestId) loading = false
            }
        }
    }

    // 首次进入：优先回填持久选择；没有时若上次快照属于古镇口则回填房间信息。
    LaunchedEffect(savedInput, snapshot) {
        if (hydrated || buildingId.isNotBlank() || roomId.isNotBlank()) return@LaunchedEffect
        val saved = savedInput
        if (saved != null && !saved.isEmpty) {
            buildingId = saved.buildingId
            buildingName = saved.buildingName
            floor = saved.floor
            floorName = saved.floorName
            roomId = saved.roomId
            roomName = saved.roomName
            hydrated = true
            return@LaunchedEffect
        }
        val last = snapshot?.takeIf { it.campus == PowerCampus.GUZHENKOU } ?: return@LaunchedEffect
        buildingName = last.building
        roomName = last.room
        roomId = last.roomId
        hydrated = true
    }

    var attemptedInitialBuildingsLoad by remember { mutableStateOf(false) }
    LaunchedEffect(pageActive) {
        if (pageActive && !attemptedInitialBuildingsLoad) {
            attemptedInitialBuildingsLoad = true
            if (buildings.isEmpty() && !buildingsLoading) loadBuildings()
        }
    }

    var cacheLoaded by remember(service) { mutableStateOf(false) }
    LaunchedEffect(service, pageActive) {
        if (pageActive && !cacheLoaded) {
            service.cached()
            cacheLoaded = true
        }
    }

    CampusRetainedWindow(activePicker) { picker, visible ->
        when (picker) {
            GuzhenkouPickerKind.BUILDING -> CampusAlertDialog(
                visible = visible,
                onDismissRequest = { activePicker = null },
                title = { Text("选择楼号（古镇口西区）") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp)) {
                        when {
                            buildingsLoading -> PickerLoadingRow("正在加载楼号…")
                            buildingsError != null -> PickerErrorColumn(
                                message = buildingsError ?: "楼号加载失败，请重试。",
                                onRetry = ::loadBuildings,
                            )
                            buildings.isEmpty() -> PickerErrorColumn(
                                message = "没有返回楼号列表。",
                                onRetry = ::loadBuildings,
                            )
                            else -> LazyColumn {
                                items(buildings, key = { it.id }, contentType = { "building" }) { option ->
                                    PickerOptionRow(
                                        label = option.name,
                                        selected = buildingId == option.id,
                                        onClick = { selectBuilding(option) },
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    CampusTextButton(onClick = { activePicker = null }) { Text("关闭") }
                },
            )

            GuzhenkouPickerKind.FLOOR -> CampusAlertDialog(
                visible = visible,
                onDismissRequest = { activePicker = null },
                title = { Text("选择楼层") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp)) {
                        when {
                            floorsLoading -> PickerLoadingRow("正在加载楼层…")
                            floorsError != null -> PickerErrorColumn(
                                message = floorsError ?: "楼层加载失败，请重试。",
                                onRetry = { loadFloors(buildingId) },
                            )
                            floors.isEmpty() -> PickerErrorColumn(
                                message = "没有返回楼层列表。",
                                onRetry = { loadFloors(buildingId) },
                            )
                            else -> LazyColumn {
                                items(floors, key = { it.value }, contentType = { "floor" }) { option ->
                                    PickerOptionRow(
                                        label = option.name,
                                        selected = floor == option.value,
                                        onClick = { selectFloor(option) },
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    CampusTextButton(onClick = { activePicker = null }) { Text("关闭") }
                },
            )

            GuzhenkouPickerKind.ROOM -> {
                val filteredRooms = remember(rooms, roomFilter) {
                    val query = roomFilter.trim()
                    if (query.isEmpty()) rooms else rooms.filter { it.name.contains(query, ignoreCase = true) }
                }
                CampusAlertDialog(
                    visible = visible,
                    onDismissRequest = {
                        activePicker = null
                        roomFilter = ""
                    },
                    title = { Text("选择房间") },
                    text = {
                        Column(
                            modifier = Modifier.heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when {
                                roomsLoading -> PickerLoadingRow("正在加载房间…")
                                roomsError != null -> PickerErrorColumn(
                                    message = roomsError ?: "房间加载失败，请重试。",
                                    onRetry = { loadRooms(buildingId, floor) },
                                )
                                rooms.isEmpty() -> PickerErrorColumn(
                                    message = "没有返回房间列表。",
                                    onRetry = { loadRooms(buildingId, floor) },
                                )
                                else -> {
                                    OutlinedTextField(
                                        value = roomFilter,
                                        onValueChange = { roomFilter = it },
                                        label = { Text("筛选房间号") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (filteredRooms.isEmpty()) {
                                        Text(
                                            "没有匹配的房间",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 12.dp),
                                        )
                                    } else {
                                        LazyColumn {
                                            items(filteredRooms, key = { it.id }, contentType = { "room" }) { option ->
                                                PickerOptionRow(
                                                    label = option.name,
                                                    selected = roomId == option.id,
                                                    onClick = { selectRoom(option) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        CampusTextButton(
                            onClick = {
                                activePicker = null
                                roomFilter = ""
                            },
                        ) { Text("关闭") }
                    },
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. 楼号
        Column {
            CampusOutlinedButton(
                onClick = {
                    if (buildings.isEmpty() && !buildingsLoading) loadBuildings()
                    activePicker = GuzhenkouPickerKind.BUILDING
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        buildingName.isNotBlank() -> "楼号 $buildingName"
                        buildingsLoading -> "正在加载楼号…"
                        else -> "选择楼号（西区本科生）"
                    },
                    maxLines = 1,
                )
            }
            when {
                buildingsLoading -> Text(
                    "正在加载楼号…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                buildingsError != null -> {
                    Text(
                        buildingsError ?: "楼号加载失败，请重试。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                }
                else -> Unit
            }
        }

        // 2. 楼层
        Column {
            CampusOutlinedButton(
                onClick = {
                    if (buildingId.isNotBlank() && floorsLoadedForBuilding != buildingId && !floorsLoading) {
                        loadFloors(buildingId)
                    }
                    activePicker = GuzhenkouPickerKind.FLOOR
                },
                enabled = !loading && buildingId.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        floorName.isNotBlank() -> "楼层 $floorName"
                        floorsLoading -> "正在加载楼层…"
                        else -> "选择楼层"
                    },
                    maxLines = 1,
                )
            }
            if (floorsError != null && buildingId.isNotBlank()) {
                Text(
                    floorsError ?: "楼层加载失败，请重试。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                CampusTextButton(onClick = { loadFloors(buildingId) }) { Text("重试") }
            }
        }

        // 3. 房间
        Column {
            val roomKey = "$buildingId:$floor"
            CampusOutlinedButton(
                onClick = {
                    if (buildingId.isNotBlank() && floor.isNotBlank() && roomsLoadedForKey != roomKey && !roomsLoading) {
                        loadRooms(buildingId, floor)
                    }
                    roomFilter = ""
                    activePicker = GuzhenkouPickerKind.ROOM
                },
                enabled = !loading && buildingId.isNotBlank() && floor.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        roomName.isNotBlank() -> "房间 $roomName"
                        roomsLoading -> "正在加载房间…"
                        else -> "选择房间"
                    },
                    maxLines = 1,
                )
            }
            if (roomsError != null && buildingId.isNotBlank() && floor.isNotBlank()) {
                Text(
                    roomsError ?: "房间加载失败，请重试。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                CampusTextButton(onClick = { loadRooms(buildingId, floor) }) { Text("重试") }
            }
        }

        // 4. 查询按钮
        CampusButton(
            onClick = ::runQuery,
            enabled = !loading && roomId.isNotBlank() && buildingName.isNotBlank() && roomName.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(if (loading) "正在查询…" else "查询")
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (buildingId.isNotBlank() || buildingName.isNotBlank() || roomId.isNotBlank()) {
                CampusTextButton(onClick = ::clearInput, enabled = !loading) {
                    Text("清除记录")
                }
            }
            CampusTextButton(onClick = handoff::open, enabled = !loading) {
                Text("学校缴费页面")
            }
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        snapshot?.takeIf { it.matchesGuzhenkou(roomId) }?.let { value ->
            val primaryDetail = liveReadings.firstOrNull()
            CampusPanel(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ) {
                val resultContent = MaterialTheme.colorScheme.onPrimaryContainer
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when {
                            loading -> "更新中 · 保留上次结果"
                            error != null -> "更新失败 · 上次读取"
                            else -> "读取于 " + DateTimeFormatter.ofPattern("MM-dd HH:mm")
                                .withZone(ZoneId.systemDefault())
                                .format(Instant.ofEpochMilli(value.fetchedAt))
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
                    Text(
                        text = listOf(value.building, value.room)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = resultContent.copy(alpha = 0.85f),
                    )
                    primaryDetail?.let { detail ->
                        val meta = buildList {
                            if (detail.surplusGiveKwh.compareTo(BigDecimal.ZERO) != 0) {
                                add("购电 ${GuzhenkouElectricityProtocol.formatDecimal(detail.surplusBuyKwh)} 度")
                                add("赠送 ${GuzhenkouElectricityProtocol.formatDecimal(detail.surplusGiveKwh)} 度")
                            }
                            detail.arrearsYuan?.takeIf { it.compareTo(BigDecimal.ZERO) > 0 }?.let { arrears ->
                                add("欠费 ¥${GuzhenkouElectricityProtocol.formatDecimal(arrears)}")
                            }
                            if (detail.collectTime.isNotBlank()) {
                                add("抄表 ${detail.collectTime}")
                            }
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = resultContent.copy(alpha = 0.78f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerLoadingRow(label: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.padding(end = 12.dp))
        Text(label)
    }
}

@Composable
private fun PickerErrorColumn(message: String, onRetry: () -> Unit) {
    Column {
        Text(message, color = MaterialTheme.colorScheme.error)
        CampusTextButton(onClick = onRetry) { Text("重试") }
    }
}

@Composable
private fun PickerOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val optionInteractions = remember(label) { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .glassPressHighlight(MaterialTheme.shapes.medium, optionInteractions)
            .clickable(
                interactionSource = optionInteractions,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            interactionSource = optionInteractions,
        )
        Text(label)
    }
}
