package com.upcpocket.app.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassAlertDialog
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.GlassTextButton
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LearningAssignmentsScreen(store: LearningAssignmentStore, onBack: () -> Unit) {
    val active = LocalPluginPageActive.current
    val records by store.records.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notices = remember { SnackbarHostState() }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var operationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(store, active) { if (active) store.reload() }

    fun openPlatform(platform: LearningAssignmentPlatform) {
        if (!openAssignmentPlatform(context, platform)) {
            scope.launch { notices.showSnackbar("暂时无法打开${platform.label}，请重试") }
        }
    }

    val ready = records as? LearningAssignmentRead.Ready
    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = { Text("作业清单") },
                navigationIcon = {
                    GlassIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (ready != null) {
                        GlassIconButton(onClick = {
                            editId = null
                            operationError = null
                            editing = true
                        }) {
                            Icon(Icons.Filled.Add, contentDescription = "新增作业")
                        }
                    }
                },
            )
        },
        snackbarHost = { GlassSnackbarHost(notices) },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text("手动记录", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "作业保存在本机，提交和课程通知请到原平台查看。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when (val current = records) {
                LearningAssignmentRead.Loading -> item { Text("正在读取本机作业…") }
                LearningAssignmentRead.Failed -> item {
                    Column {
                        Text("读取本机作业失败", color = MaterialTheme.colorScheme.error)
                        GlassTextButton(onClick = { scope.launch { store.reload() } }) { Text("重试") }
                    }
                }
                is LearningAssignmentRead.Ready -> {
                    if (current.assignments.isEmpty()) {
                        item { Text("还没有手动添加的作业") }
                    } else {
                        val assignments = current.assignments.sortedWith(
                            compareBy<LearningAssignment> { it.details.completed }
                                .thenBy { it.details.dueAt ?: Long.MAX_VALUE },
                        )
                        items(assignments, key = LearningAssignment::id) { assignment ->
                            val details = assignment.details
                            LearningAssignmentCard(
                                details = details,
                                onEdit = {
                                    editId = assignment.id
                                    operationError = null
                                    editing = true
                                },
                                onDelete = {
                                    operationError = null
                                    deleteId = assignment.id
                                },
                                onOpen = {
                                    if (details.sourceUrl == null) {
                                        openPlatform(details.platform)
                                    } else if (!openAssignmentSource(context, details)) {
                                        scope.launch { notices.showSnackbar("暂时无法打开所填链接") }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("原平台", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LearningAssignmentPlatform.entries.forEach { platform ->
                                GlassTextButton(onClick = { openPlatform(platform) }) { Text(platform.label) }
                            }
                        }
                        Text(
                            "微信搜索「雨课堂」官方小程序，打开「我听的课」。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    val original = ready?.assignments?.firstOrNull { it.id == editId }
    if (editing && ready != null && (editId == null || original != null)) {
        LearningAssignmentEditor(
            original = original?.details,
            saving = saving,
            saveError = operationError,
            onDismiss = { if (!saving) editing = false },
            onSave = { details ->
                if (!saving) {
                    saving = true
                    operationError = null
                    scope.launch {
                        try {
                            if (store.save(original?.id, details)) {
                                editing = false
                            } else {
                                operationError = "保存失败，请重试"
                            }
                        } finally {
                            saving = false
                        }
                    }
                }
            },
        )
    }

    ready?.assignments?.firstOrNull { it.id == deleteId }?.let { assignment ->
        GlassAlertDialog(
            onDismissRequest = { if (!saving) deleteId = null },
            title = { Text("删除这条作业？") },
            text = {
                Column {
                    Text(assignment.details.title)
                    operationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                GlassTextButton(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        operationError = null
                        scope.launch {
                            try {
                                if (store.remove(assignment.id)) {
                                    deleteId = null
                                } else {
                                    operationError = "删除失败，请重试"
                                }
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                GlassTextButton(onClick = { deleteId = null }, enabled = !saving) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LearningAssignmentCard(
    details: LearningAssignmentDetails,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LearningAssignmentSummary(details)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GlassTextButton(onClick = onOpen) {
                    Text(if (details.sourceUrl != null) "打开所填链接" else "打开${details.platform.label}")
                }
                GlassTextButton(onClick = onEdit) { Text("编辑") }
                GlassTextButton(onClick = onDelete) { Text("删除") }
            }
        }
    }
}

@Composable
internal fun LearningAssignmentSummary(details: LearningAssignmentDetails) {
    Text(details.title, style = MaterialTheme.typography.titleMedium)
    Text(
        "${details.platform.label} · ${details.course}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    details.dueAt?.let { Text("截止 ${assignmentDeadlineLabel(it)}") }
    Text(
        if (details.completed) "本机已完成" else "本机待处理",
        style = MaterialTheme.typography.labelMedium,
    )
}
