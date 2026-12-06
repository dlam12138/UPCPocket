package com.upcpocket.app.ui.power

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.data.power.ElectricityProtocol
import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerCampusEntries
import com.upcpocket.app.platform.RefreshInvalidatedException
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.power.PowerService
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.campusTitleFocus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 唐岛湾宿舍剩余电量（原生只读）。
 *
 * 与古镇口页面保持同一套视觉与交互节奏：选楼号 → 填房间号 → 查询结果，
 * 输入（楼号＋房间号）通过 [PowerService] 持久保存，进入页面和进程重启都会回填；
 * 用户改动输入时旧结果立即隐藏，底部保留清除记录与学校缴费页面入口。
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

private enum class TangdaowanPickerKind {
    BUILDING,
    ROOM,
}

/**
 * 唐岛湾电量原生内容，不含 Scaffold。
 *
 * 「电费」页选择常用唐岛湾时直接嵌入本内容；独立路由再用整页 Scaffold 包裹。
 * 未渲染本内容时不会加载楼号，也不会发起任何请求。
 */
@Composable
internal fun TangdaowanElectricityContent(
    service: PowerService,
    persistenceScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val pageActive = LocalPluginPageActive.current
    val snapshot by service.snapshot.collectAsStateWithLifecycle(initialValue = null)
    val savedInput by service.savedInput.collectAsStateWithLifecycle(initialValue = null)

    var hydrated by rememberSaveable { mutableStateOf(false) }
    var building by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableStateOf("") }
    var buildings by remember { mutableStateOf<List<String>>(emptyList()) }
    var buildingsLoading by remember { mutableStateOf(false) }
    var buildingsError by remember { mutableStateOf<String?>(null) }
    var activePicker by remember { mutableStateOf<TangdaowanPickerKind?>(null) }
    var roomDraft by remember { mutableStateOf("") }

    var loading by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<ElectricityProtocol.Candidate>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableIntStateOf(0) }

    fun persist(buildingValue: String = building, roomValue: String = room) {
        persistenceScope.launch { service.saveInput(buildingValue, roomValue) }
    }

    /** 输入一变就作废旧结果，避免旧房间的电量被当成新输入的结果。 */
    fun invalidateResult() {
        requestId++
        candidates = emptyList()
        error = null
    }

    fun selectBuilding(value: String) {
        activePicker = null
        if (value == building) return
        building = value
        invalidateResult()
        persist(buildingValue = value, roomValue = room)
    }

    fun changeRoom(value: String) {
        val trimmed = value.trim()
        if (trimmed == room) return
        room = trimmed
        invalidateResult()
        persist(buildingValue = building, roomValue = trimmed)
    }

    fun clearInput() {
        building = ""
        room = ""
        roomDraft = ""
        activePicker = null
        invalidateResult()
        persistenceScope.launch {
            // 清除输入也清除“最后一次成功查询”，否则桌面组件会继续显示旧房间。
            service.clear()
        }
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

    // 第一次进入：优先回填持久输入；输入为空时用最后一次成功快照的房间，
    // 保证从桌面组件点进来能看到上次结果。用户已经改过输入时不覆盖。
    LaunchedEffect(savedInput, snapshot) {
        if (hydrated || building.isNotBlank() || room.isNotBlank()) return@LaunchedEffect
        val saved = savedInput
        if (saved != null && !saved.isEmpty) {
            building = saved.building
            room = saved.room
            hydrated = true
            return@LaunchedEffect
        }
        val last = snapshot?.takeIf { it.campus == PowerCampus.TANGDAOWAN }
            ?: return@LaunchedEffect
        building = last.building
        room = last.room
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
            // 先把上次成功快照读进共享 Flow，页面进入即可显示最近一次结果。
            service.cached()
            cacheLoaded = true
        }
    }

    fun runQuery() {
        if (loading) return
        val selected = building
        val target = room.trim()
        if (selected.isBlank()) {
            error = "请先选择楼号"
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
        scope.launch {
            try {
                val result = service.query(selected, target)
                if (id != requestId || building != selected || room.trim() != target) return@launch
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
                if (id == requestId && building == selected && room.trim() == target) {
                    error = e.message ?: "查询电费失败，请稍后重试"
                }
            } finally {
                if (id == requestId) loading = false
            }
        }
    }

    CampusRetainedWindow(activePicker) { picker, visible ->
        when (picker) {
            TangdaowanPickerKind.BUILDING -> CampusAlertDialog(
                visible = visible,
                onDismissRequest = { activePicker = null },
                title = { Text("选择楼号（唐岛湾）") },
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
                                items(buildings, key = { it }, contentType = { "building" }) { option ->
                                    PickerOptionRow(
                                        label = option,
                                        selected = building == option,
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

            TangdaowanPickerKind.ROOM -> CampusAlertDialog(
                visible = visible,
                onDismissRequest = { activePicker = null },
                title = { Text("填写房间号") },
                text = {
                    OutlinedTextField(
                        value = roomDraft,
                        onValueChange = { roomDraft = it },
                        label = { Text("房间号") },
                        placeholder = { Text("例如 101 或 1101") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    CampusTextButton(
                        onClick = {
                            changeRoom(roomDraft)
                            activePicker = null
                        },
                    ) { Text("确定") }
                },
                dismissButton = {
                    CampusTextButton(onClick = { activePicker = null }) { Text("取消") }
                },
            )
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
                    activePicker = TangdaowanPickerKind.BUILDING
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        building.isNotBlank() -> "楼号 $building"
                        buildingsLoading -> "正在加载楼号…"
                        else -> "选择楼号"
                    },
                    maxLines = 1,
                )
            }
            when {
                buildingsError != null -> {
                    Text(
                        buildingsError ?: "楼号加载失败，请重试。",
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
            }
            if (buildings.isNotEmpty() && building.isNotBlank() && building !in buildings) {
                Text(
                    "上次保存的楼号不在学校当前列表里，请重新选择。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
        }

        // 2. 房间
        CampusOutlinedButton(
            onClick = {
                roomDraft = room
                activePicker = TangdaowanPickerKind.ROOM
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(
                if (room.isNotBlank()) "房间 $room" else "填写房间号",
                maxLines = 1,
            )
        }

        // 3. 查询按钮
        CampusButton(
            onClick = ::runQuery,
            enabled = !loading && building.isNotBlank() && room.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(if (loading) "正在查询…" else "查询")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (building.isNotBlank() || room.isNotBlank()) {
                CampusTextButton(onClick = ::clearInput, enabled = !loading) {
                    Text("清除记录")
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            CampusTextButton(
                onClick = { openTangdaowanOfficialPage(context) },
                enabled = !loading,
            ) {
                Text("学校缴费页面")
            }
        }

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

        snapshot?.takeIf { it.matches(building, room) }?.let { value ->
            PowerResultCard(
                snapshot = value,
                loading = loading,
                error = error,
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

private fun openTangdaowanOfficialPage(context: Context) {
    val url = "${PowerCampusEntries.TANGDAOWAN_URL}?code=${ElectricityProtocol.NEUTRAL_CODE}"
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE),
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "没有找到可用的浏览器", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "系统未允许打开此网页", Toast.LENGTH_SHORT).show()
    }
}
