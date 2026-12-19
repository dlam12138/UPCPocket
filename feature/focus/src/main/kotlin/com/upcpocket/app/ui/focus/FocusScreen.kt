package com.upcpocket.app.ui.focus

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.GlassButton as Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.upcpocket.app.ui.components.GlassFilledTonalIconButton as FilledTonalIconButton
import com.upcpocket.app.ui.components.GlassFilterChip as FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.GlassOutlinedButton as OutlinedButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.GlassSegmentedButton as SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import com.upcpocket.app.ui.components.GlassSingleChoiceSegmentedButtonRow as SingleChoiceSegmentedButtonRow
import com.upcpocket.app.ui.components.GlassSwitch as Switch
import androidx.compose.material3.Text
import com.upcpocket.app.ui.components.GlassTextButton as TextButton
import com.upcpocket.app.ui.components.GlassTopAppBar as TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.Role
import com.upcpocket.app.ui.components.GlassCheckbox
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.rememberGlassSnackbarBackdrop
import com.upcpocket.app.ui.components.tabularNums
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.upcpocket.app.data.db.FocusTagEntity
import com.upcpocket.app.data.prefs.TimerPreset
import com.upcpocket.app.domain.FocusRecord
import com.upcpocket.app.domain.FocusStats
import com.upcpocket.app.domain.Phase
import com.upcpocket.app.domain.PomodoroClock
import com.upcpocket.app.focus.FocusService
import com.upcpocket.app.ui.components.LocalCampusFocusNavigation
import com.upcpocket.app.ui.components.campusBackFocus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 宿主装配的专注页顶部槽位。
 *
 * 与课表页的槽位相同，只承载本机日程待办等宿主注入内容；不参与计时、标签、
 * 统计或专注权限状态。槽位位于计时控制与标签之间，不会因为待办深链提前
 * 触发通知权限。
 */
val LocalFocusTodoSlot = compositionLocalOf<(@Composable () -> Unit)?> { null }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(
    service: FocusService,
    onOpenStats: () -> Unit = {},
) {
    val factory = remember(service) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                FocusViewModel(service) as T
        }
    }
    val vm: FocusViewModel = viewModel(factory = factory)
    val content by vm.contentState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val active = LocalPluginPageActive.current
    val focusNavigation = LocalCampusFocusNavigation.current
    val dockClearance = LocalDockClearance.current

    var permissionAsked by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showManual by remember { mutableStateOf(false) }
    var showNewTag by remember { mutableStateOf(false) }
    var showManageTags by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarBackdrop = rememberGlassSnackbarBackdrop()
    val scope = rememberCoroutineScope()

    val deleteRecordWithUndo: (Long) -> Unit = { id ->
        scope.launch {
            val snapshot = vm.deleteRecordAndCapture(id) ?: return@launch
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "已删除专注记录",
                actionLabel = "撤销",
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                vm.restoreRecord(snapshot)
                snackbarHostState.showSnackbar(
                    message = "已恢复专注记录",
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    // Android 13+ 的通知权限。不给也能计时（时间用墙钟算），只是看不到常驻通知。
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(active) {
        if (!active || permissionAsked) return@LaunchedEffect
        permissionAsked = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LodyGlassScaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
        backdropActive = active,
        snackbarHost = {
            GlassSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = dockClearance),
                backdrop = snackbarBackdrop,
            )
        },
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = { Text("专注") },
                actions = {
                    com.upcpocket.app.ui.components.CampusIconButton(
                        onClick = {
                            if (focusNavigation == null) onOpenStats()
                            else focusNavigation.openFrom("focus:stats:toolbar", onOpenStats)
                        },
                        modifier = if (focusNavigation == null) Modifier else Modifier.campusBackFocus(
                            focusNavigation.returnFocus, "focus:stats:toolbar", active,
                        ),
                        tonal = true,
                    ) {
                        Icon(Icons.Filled.Insights, contentDescription = "学习统计")
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Tune, contentDescription = "计时设置")
                    }
                },
            )
        },
    ) { padding ->
        val adaptive = LocalAdaptiveLayoutInfo.current
        Box(
            modifier = (snackbarBackdrop?.recordContent(com.upcpocket.app.ui.theme.appScaffoldContainerColor()) ?: Modifier)
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (adaptive.useTwoPaneLayout) {
                Row(
                    modifier = Modifier
                        .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                        .fillMaxHeight()
                        .padding(horizontal = adaptive.horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = maxHeight)
                                .padding(
                                    top = 12.dp,
                                    bottom = 24.dp + dockClearance,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            FocusTimerSection(
                                content = content,
                                timerState = vm.timerState,
                                active = active,
                                vm = vm,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                top = 12.dp,
                                bottom = 24.dp + dockClearance,
                            ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // 宿主可在设置中把日程待办放到这里；槽位为空时保持原专注页布局。
                        LocalFocusTodoSlot.current?.invoke()
                        TagSection(
                            ui = content,
                            onToggle = vm::toggleTag,
                            onNew = { showNewTag = true },
                            onManage = { showManageTags = true },
                        )
                        TodayCard(content, onManual = { showManual = true }, onOpenStats = onOpenStats, active = active)
                        TodayRecords(content.todayRecords, onDelete = deleteRecordWithUndo)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .adaptiveMaxWidth(adaptive.readableMaxWidth)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = adaptive.horizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(Modifier.height(2.dp))

                    FocusTimerSection(
                        content = content,
                        timerState = vm.timerState,
                        active = active,
                        vm = vm,
                        modifier = Modifier.fillMaxWidth(),
                        spacing = 14.dp,
                    )

                    // 宿主可在设置中把日程待办放到这里；槽位为空时保持原专注页布局。
                    LocalFocusTodoSlot.current?.invoke()

                    TagSection(
                        ui = content,
                        onToggle = vm::toggleTag,
                        onNew = { showNewTag = true },
                        onManage = { showManageTags = true },
                    )

                    TodayCard(content, onManual = { showManual = true }, onOpenStats = onOpenStats, active = active)

                    TodayRecords(content.todayRecords, onDelete = deleteRecordWithUndo)

                    Spacer(Modifier.height(24.dp + dockClearance))
                }
            }
        }
    }

    CampusRetainedWindow(Unit.takeIf { showSettings }) { _, visible ->
        TimerSettingsDialog(
            ui = content,
            visible = visible,
            onDismiss = { showSettings = false },
            onPreset = vm::applyPreset,
            onSave = { f, s, l, e, ab, af ->
                vm.saveDurations(f, s, l, e)
                vm.setAutoStart(ab, af)
                showSettings = false
            },
        )
    }

    CampusRetainedWindow(Unit.takeIf { showNewTag }) { _, visible ->
        NewTagDialog(
            existing = content.tags.map { it.name },
            visible = visible,
            onDismiss = { showNewTag = false },
            onConfirm = { name ->
                vm.createTag(name)
                showNewTag = false
            },
        )
    }

    CampusRetainedWindow(Unit.takeIf { showManageTags }) { _, visible ->
        TagManageDialog(
            tags = content.tags,
            visible = visible,
            onRename = vm::renameTag,
            onDelete = vm::archiveTag,
            onDismiss = { showManageTags = false },
        )
    }

    CampusRetainedWindow(Unit.takeIf { showManual }) { _, visible ->
        ManualRecordDialog(
            visible = visible,
            onDismiss = { showManual = false },
            onConfirm = { minutes, daysBack ->
                val now = System.currentTimeMillis()
                val backdated = now - daysBack * 24L * 3600_000L - minutes * 60_000L
                vm.addManualRecord(minutes = minutes, startedAt = backdated, note = "手动补录")
                showManual = false
            },
        )
    }
}

// ── 计时圆盘 ──────────────────────────────────────────────────────────────

@Composable
private fun FocusTimerSection(
    content: FocusContentState,
    timerState: kotlinx.coroutines.flow.StateFlow<com.upcpocket.app.focus.TimerUi>,
    active: Boolean,
    vm: FocusViewModel,
    modifier: Modifier = Modifier,
    spacing: androidx.compose.ui.unit.Dp = 16.dp,
) {
    val timer by timerState.collectAsStateWithLifecycle()
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        TimerDial(timer = timer, content = content, active = active)
        Controls(timer = timer, vm = vm)
    }
}

@Composable
private fun TimerDial(
    timer: com.upcpocket.app.focus.TimerUi,
    content: FocusContentState,
    active: Boolean,
) {
    val phase = timer.phase
    val total = (if (timer.idle) content.prefs.plannedSeconds(timer.phase) else timer.snapshot.plannedSeconds)
        .coerceAtLeast(1)
    val remaining = if (timer.idle) total else timer.remainingSeconds
    val progress = if (timer.idle) 0f else timer.progress

    val ringColor = when (phase) {
        Phase.FOCUS -> MaterialTheme.colorScheme.primary
        Phase.SHORT_BREAK -> MaterialTheme.colorScheme.tertiary
        Phase.LONG_BREAK -> MaterialTheme.colorScheme.secondary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(232.dp)) {
            val strokeWidth = 14.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            if (progress > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = when {
                    timer.idle -> "下一个：${phase.label}"
                    timer.paused -> "${phase.label} · 已暂停"
                    else -> phase.label
                },
                style = MaterialTheme.typography.titleSmall,
                color = ringColor,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = PomodoroClock.format(remaining),
                style = MaterialTheme.typography.displaySmall.tabularNums(),
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = content.tagName.ifBlank { "未分类" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (timer.snapshot.focusRound > 0 && content.prefs.longBreakEvery > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "本轮 ${timer.snapshot.focusRound % content.prefs.longBreakEvery}" +
                        "/${content.prefs.longBreakEvery}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── 控制按钮 ──────────────────────────────────────────────────────────────

@Composable
private fun Controls(timer: com.upcpocket.app.focus.TimerUi, vm: FocusViewModel) {
    val idle = timer.idle
    val label = when {
        idle && timer.phase == Phase.FOCUS -> "开始专注"
        idle -> "开始${timer.phase.label}"
        timer.paused -> "继续"
        else -> "暂停"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        com.upcpocket.app.ui.components.CampusButton(
            onClick = {
                when {
                    idle -> vm.start()
                    timer.paused -> vm.resume()
                    else -> vm.pause()
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(
                if (timer.running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.titleMedium)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.upcpocket.app.ui.components.CampusOutlinedButton(
                onClick = vm::skip,
                enabled = !idle,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.SkipNext, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("跳过")
            }
            com.upcpocket.app.ui.components.CampusOutlinedButton(
                onClick = { vm.extend(5) },
                enabled = !idle,
                modifier = Modifier.weight(1f),
            ) { Text("+5 分钟") }
            com.upcpocket.app.ui.components.CampusOutlinedButton(
                onClick = vm::stop,
                enabled = !idle,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("结束")
            }
        }
    }
}

// ── 标签 ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagSection(
    ui: FocusContentState,
    onToggle: (String) -> Unit,
    onNew: () -> Unit,
    onManage: () -> Unit,
) {
    val tags = ui.tags.map { it.name }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "标签",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            com.upcpocket.app.ui.components.CampusTextButton(onClick = onManage) { Text("管理") }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            tags.forEach { name ->
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = ui.tagName == name,
                    onClick = { onToggle(name) },
                    label = { Text(name) },
                )
            }
            // 选中的是课名（不在标签表里）时也画出来，否则看不出自己选了什么
            if (ui.tagName.isNotBlank() && ui.tagName !in tags) {
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = true,
                    onClick = { onToggle(ui.tagName) },
                    label = { Text(ui.tagName) },
                )
            }
            com.upcpocket.app.ui.components.CampusFilterChip(
                selected = false,
                onClick = onNew,
                label = { Text("新建") },
                leadingIcon = {
                    Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(16.dp))
                },
            )
        }
    }
}

/** 标签管理：改名 / 删除。删除是归档 —— 历史记录里的标签名照旧显示 */
@Composable
private fun TagManageDialog(
    tags: List<FocusTagEntity>,
    visible: Boolean,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingId by remember { mutableStateOf<Long?>(null) }
    var editingText by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<FocusTagEntity?>(null) }

    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text("管理标签") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (tags.isEmpty()) {
                    Text("还没有标签。", style = MaterialTheme.typography.bodyMedium)
                }
                tags.forEach { tag ->
                    if (editingId == tag.id) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedTextField(
                                value = editingText,
                                onValueChange = { editingText = it.take(16) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            com.upcpocket.app.ui.components.CampusTextButton(
                                onClick = {
                                    onRename(tag.id, editingText)
                                    editingId = null
                                },
                                enabled = editingText.trim().isNotEmpty(),
                            ) { Text("保存") }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tag.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            com.upcpocket.app.ui.components.CampusTextButton(onClick = {
                                editingId = tag.id
                                editingText = tag.name
                            }) { Text("改名") }
                            com.upcpocket.app.ui.components.CampusTextButton(
                                onClick = { pendingDelete = tag },
                                contentColor = MaterialTheme.colorScheme.error,
                            ) {
                                Text("删除")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("完成") } },
    )

    CampusRetainedWindow(pendingDelete.takeIf { visible }) { tag, deleteVisible ->
        com.upcpocket.app.ui.components.CampusAlertDialog(
            visible = deleteVisible,
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除标签「${tag.name}」？") },
            text = {
                Text(
                    text = "已记录的专注保留；仅从选择列表移除。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                com.upcpocket.app.ui.components.CampusTextButton(onClick = {
                    onDelete(tag.id)
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = {
                com.upcpocket.app.ui.components.CampusTextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

// ── 今日统计 ──────────────────────────────────────────────────────────────

@Composable
private fun TodayCard(ui: FocusContentState, onManual: () -> Unit, onOpenStats: () -> Unit, active: Boolean) {
    val focusNavigation = LocalCampusFocusNavigation.current
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("今天", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = {
                        if (focusNavigation == null) onOpenStats()
                        else focusNavigation.openFrom("focus:stats:today", onOpenStats)
                    },
                    modifier = if (focusNavigation == null) Modifier else Modifier.campusBackFocus(
                        focusNavigation.returnFocus, "focus:stats:today", active,
                    ),
                ) {
                    Icon(Icons.Filled.Insights, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("统计")
                }
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onManual) {
                    Icon(Icons.Filled.EditNote, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("补录")
                }
            }
            Row(Modifier.fillMaxWidth()) {
                StatCell("专注时长", FocusStats.humanDuration(ui.summary.today.seconds), Modifier.weight(1f))
                StatCell("番茄", "${ui.summary.today.sessions} 个", Modifier.weight(1f))
                StatCell("本周", FocusStats.humanDuration(ui.summary.week.seconds), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.titleMedium.tabularNums())
    }
}

// ── 今天的记录 ────────────────────────────────────────────────────────────

@Composable
private fun TodayRecords(records: List<FocusRecord>, onDelete: (Long) -> Unit) {
    val focusRecords = remember(records) {
        records.filter { it.phase == Phase.FOCUS }.sortedByDescending { it.startedAt }
    }
    if (focusRecords.isEmpty()) {
        Text(
            text = "今天还没有记录。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    val fmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val zone = remember { ZoneId.systemDefault() }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "今天的记录",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        focusRecords.forEach { r ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = Instant.ofEpochMilli(r.startedAt).atZone(zone).format(fmt),
                    style = MaterialTheme.typography.bodySmall.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(48.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = r.tagName.ifBlank { FocusStats.UNTAGGED },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = FocusStats.humanDuration(r.actualSeconds) +
                            if (r.completed) "" else " · 中断",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onDelete(r.id) }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "删除这条记录",
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

// ── 弹窗 ──────────────────────────────────────────────────────────────────

@Composable
private fun TimerSettingsDialog(
    ui: FocusContentState,
    visible: Boolean,
    onDismiss: () -> Unit,
    onPreset: (TimerPreset) -> Unit,
    onSave: (Int, Int, Int, Int, Boolean, Boolean) -> Unit,
) {
    var focus by remember(ui.prefs.focusMinutes) { mutableStateOf(ui.prefs.focusMinutes.toString()) }
    var short by remember(ui.prefs.shortBreakMinutes) { mutableStateOf(ui.prefs.shortBreakMinutes.toString()) }
    var long by remember(ui.prefs.longBreakMinutes) { mutableStateOf(ui.prefs.longBreakMinutes.toString()) }
    var every by remember(ui.prefs.longBreakEvery) { mutableStateOf(ui.prefs.longBreakEvery.toString()) }
    var autoBreak by remember(ui.prefs.autoStartBreak) { mutableStateOf(ui.prefs.autoStartBreak) }
    var autoFocus by remember(ui.prefs.autoStartFocus) { mutableStateOf(ui.prefs.autoStartFocus) }

    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text("计时设置") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("预设", style = MaterialTheme.typography.labelLarge)
                com.upcpocket.app.ui.components.CampusSegmentedTabs(
                    tabs = TimerPreset.entries.map { it.label.substringBefore(' ') },
                    selectedIndex = TimerPreset.entries.indexOf(ui.prefs.preset).coerceAtLeast(0),
                    onSelect = { index -> onPreset(TimerPreset.entries[index]) },
                    modifier = Modifier.fillMaxWidth(),
                    showSelectedIcon = false,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("专注", focus, Modifier.weight(1f)) { focus = it }
                    NumberField("短休", short, Modifier.weight(1f)) { short = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("长休", long, Modifier.weight(1f)) { long = it }
                    NumberField("长休间隔（个）", every, Modifier.weight(1f)) { every = it }
                }

                CheckboxRow("专注结束自动开始休息", autoBreak) { autoBreak = it }
                CheckboxRow("休息结束自动开始专注", autoFocus) { autoFocus = it }
            }
        },
        confirmButton = {
            com.upcpocket.app.ui.components.CampusTextButton(onClick = {
                onSave(
                    focus.toIntOrNull() ?: ui.prefs.focusMinutes,
                    short.toIntOrNull() ?: ui.prefs.shortBreakMinutes,
                    long.toIntOrNull() ?: ui.prefs.longBreakMinutes,
                    every.toIntOrNull() ?: ui.prefs.longBreakEvery,
                    autoBreak,
                    autoFocus,
                )
            }) { Text("保存") }
        },
        dismissButton = { com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(raw.filter(Char::isDigit).take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun CheckboxRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassCheckbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun NewTagDialog(
    existing: List<String>,
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val duplicate = name.trim().isNotEmpty() && existing.any { it.equals(name.trim(), ignoreCase = true) }

    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text("新建标签") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(16) },
                    label = { Text("标签名") },
                    singleLine = true,
                    isError = duplicate,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (duplicate) {
                    Text(
                        text = "已有同名标签。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = { onConfirm(name) },
                enabled = name.trim().isNotEmpty() && !duplicate,
            ) { Text("创建") }
        },
        dismissButton = { com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualRecordDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (minutes: Int, daysBack: Int) -> Unit,
) {
    var minutes by remember { mutableStateOf("25") }
    var daysBack by remember { mutableStateOf(0) }
    val dayLabels = listOf("今天", "昨天", "前天")
    val presets = listOf(15, 25, 45, 60, 90)

    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text("补录专注") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("哪一天", style = MaterialTheme.typography.labelLarge)
                com.upcpocket.app.ui.components.CampusSegmentedTabs(
                    tabs = dayLabels,
                    selectedIndex = daysBack,
                    onSelect = { daysBack = it },
                )

                Text("多久（分钟）", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { m ->
                        com.upcpocket.app.ui.components.CampusFilterChip(
                            selected = minutes == m.toString(),
                            onClick = { minutes = m.toString() },
                            label = { Text("$m") },
                        )
                    }
                }
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { raw -> minutes = raw.filter(Char::isDigit).take(4) },
                    label = { Text("分钟") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = { onConfirm(minutes.toIntOrNull() ?: 0, daysBack) },
                enabled = (minutes.toIntOrNull() ?: 0) > 0,
            ) { Text("补录") }
        },
        dismissButton = { com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("取消") } },
    )
}
