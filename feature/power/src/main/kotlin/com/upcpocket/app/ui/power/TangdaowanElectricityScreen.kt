package com.upcpocket.app.ui.power

import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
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
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.GlassRadioButton as RadioButton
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
import com.upcpocket.app.ui.components.glassPressHighlight
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.data.power.ElectricityProtocol
import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.platform.RefreshInvalidatedException
import com.upcpocket.app.power.PowerService
import com.upcpocket.app.ui.components.campusSharedContent
import com.upcpocket.app.ui.components.campusSharedSurface
import com.upcpocket.app.ui.components.campusSharedTitle
import com.upcpocket.app.ui.components.campusSharedTitleFocus
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 唐岛湾宿舍剩余电量（原生只读）。
 *
 * 流程只有一件事：选楼号 → 填房间号 → 查询结果。
 *
 * 输入（楼号＋房间号）通过 [PowerService] 持久保存，进入页面和进程重启
 * 都会回填；保存与查询成功无关，查询失败或断网不会清空。用户改动输入时旧结果立即隐藏，
 * 结果卡片也自带楼号/房间号，不会把旧房间的电量挂到新输入下面。
 *
 * 楼号只来自学校页面下发的列表；加载失败时保留已保存的楼号，并提供“重新加载楼号”，
 * 不编造静态楼号，也不把选择器做成无法恢复的禁用按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TangdaowanElectricityScreen(service: PowerService, onBack: () -> Unit) {
    val pageScope = rememberCoroutineScope()
    Scaffold(
        modifier = Modifier.campusSharedSurface(),
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Text(
                        "唐岛湾电费",
                        modifier = Modifier
                            .campusSharedTitle("唐岛湾电费")
                            .campusSharedTitleFocus(active = LocalPluginPageActive.current),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.campusSharedContent()) {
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
                .campusSharedContent()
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
 * 输入保存与清除使用 [persistenceScope]（页面根作用域），切到古镇口离开组合后仍能完成；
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
    val snapshot by service.snapshot.collectAsStateWithLifecycle(initialValue = null)
    val savedInput by service.savedInput
        .collectAsStateWithLifecycle(initialValue = null)

    var hydrated by rememberSaveable { mutableStateOf(false) }
    var building by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableStateOf("") }
    var buildings by remember { mutableStateOf<List<String>>(emptyList()) }
    var buildingsLoading by remember { mutableStateOf(false) }
    var buildingsError by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }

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
        if (value == building) {
            showPicker = false
            return
        }
        building = value
        showPicker = false
        invalidateResult()
        persist(buildingValue = value, roomValue = room)
    }

    fun changeRoom(value: String) {
        room = value
        invalidateResult()
        persist(buildingValue = building, roomValue = value)
    }

    fun clearInput() {
        building = ""
        room = ""
        showPicker = false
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
        val last = snapshot ?: return@LaunchedEffect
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

    com.upcpocket.app.ui.components.CampusRetainedWindow(Unit.takeIf { showPicker }) { _, visible ->
        com.upcpocket.app.ui.components.CampusAlertDialog(
            visible = visible,
            onDismissRequest = { showPicker = false },
            title = { Text("选择楼号") },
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
                            com.upcpocket.app.ui.components.CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                        }
                        buildings.isEmpty() -> Column {
                            Text("没有返回楼号列表。")
                            com.upcpocket.app.ui.components.CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                        }
                        else -> LazyColumn {
                            items(
                                items = buildings,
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
                com.upcpocket.app.ui.components.CampusTextButton(onClick = { showPicker = false }) { Text("关闭") }
            },
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            com.upcpocket.app.ui.components.CampusOutlinedButton(
                onClick = { showPicker = true },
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
                buildingsLoading -> Text(
                    "正在加载楼号…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                buildingsError != null -> {
                    Text(
                        "楼号加载失败，请重试。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                }
                buildings.isEmpty() -> {
                    Text(
                        "尚未加载楼号。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = ::loadBuildings) { Text("重试") }
                }
                else -> Unit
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

        OutlinedTextField(
            value = room,
            onValueChange = ::changeRoom,
            label = { Text("房间号") },
            singleLine = true,
            enabled = !loading,
            modifier = Modifier.fillMaxWidth(),
        )

        com.upcpocket.app.ui.components.CampusButton(
            onClick = ::runQuery,
            enabled = !loading && building.isNotBlank() && room.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(if (loading) "正在查询…" else "查询")
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (building.isNotBlank() || room.isNotBlank()) {
            com.upcpocket.app.ui.components.CampusTextButton(onClick = ::clearInput, enabled = !loading) {
                Text("清除记录")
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
            com.upcpocket.app.ui.components.CampusPanel(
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
                }
            }
        }

        if (candidates.isNotEmpty()) {
            Text(
                text = "该房间号对应多个房间，请选择：",
                style = MaterialTheme.typography.bodyMedium,
            )
            candidates.forEach { candidate ->
                com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(candidate.room, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${candidate.building} · 编号 ${candidate.systemNo}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        com.upcpocket.app.ui.components.CampusTextButton(onClick = {
                            changeRoom(candidate.room)
                            candidates = emptyList()
                        }) { Text("选择") }
                    }
                }
            }
        }
    }
}
