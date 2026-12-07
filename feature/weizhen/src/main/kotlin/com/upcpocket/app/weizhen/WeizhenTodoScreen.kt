package com.upcpocket.app.weizhen

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusDateTimePickerTab
import com.upcpocket.app.ui.components.CampusDateTimePillRow
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.CampusWheelDateTimePickerDialog
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeizhenTodoScreen(
    repository: WeizhenTodoRepository,
    openSync: suspend (SchoolAccountReference, () -> Boolean) -> WeizhenCourseSync?,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
) {
    val account by repository.account.accountReference.collectAsStateWithLifecycle()
    val accountState by repository.account.state.collectAsStateWithLifecycle()
    val owner = account?.takeIf { repository.isCurrent(it) }

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = { Text("惟真学堂待办") },
                navigationIcon = {
                    GlassIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (owner == null) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (accountState.blocksPersonalSessions) {
                        Text("正在恢复或清理学校账号，请稍后重试。")
                        CampusTextButton(onClick = onOpenAccount) { Text("学校账号") }
                    } else {
                        Text("保存学校账号后，可查看该账号的课程进度和本地待办。")
                        CampusButton(onClick = onOpenAccount) { Text("保存学校账号") }
                    }
                    OfficialPageButton()
                }
            } else {
                key(owner.accountId.value, owner.credentialGeneration.value) {
                    WeizhenTodos(owner, accountState.maskedAccount, repository, openSync)
                }
            }
        }
    }
}

@Composable
private fun WeizhenTodos(
    owner: SchoolAccountReference,
    maskedAccount: String?,
    repository: WeizhenTodoRepository,
    openSync: suspend (SchoolAccountReference, () -> Boolean) -> WeizhenCourseSync?,
) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pageActive = LocalPluginPageActive.current
    val currentPageActive by rememberUpdatedState(pageActive)
    var snapshot by remember { mutableStateOf<WeizhenTodoSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var startGeneration by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var reloadCount by remember { mutableStateOf(0) }
    var session by remember { mutableStateOf<WeizhenCourseSync?>(null) }
    val currentSession = session
    val phase = currentSession?.state?.collectAsStateWithLifecycle()?.value
    fun activeNow() =
        currentPageActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    fun deactivate() {
        startGeneration++
        session?.stop()
    }

    LaunchedEffect(reloadCount) {
        loading = true
        snapshot = repository.load(owner)
        loading = false
    }
    LaunchedEffect(currentSession) {
        currentSession ?: return@LaunchedEffect
        if (activeNow()) currentSession.run() else currentSession.stop()
    }
    DisposableEffect(currentSession) { onDispose { currentSession?.stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { deactivate() }
    LaunchedEffect(pageActive) { if (!pageActive) deactivate() }
    LaunchedEffect(phase) {
        if (phase is WeizhenSyncPhase.Finished) {
            reloadCount++
            message = phase.message
            if (currentSession === session) session = null
        }
    }

    if (currentSession != null && phase != null) {
        BackHandler { currentSession.stop() }
        ProtectLoginWindow()
        WeizhenSyncContent(currentSession, phase, maskedAccount)
        return
    }

    fun edit(change: suspend () -> Boolean, saved: () -> Unit = {}) {
        if (editing || loading || starting) return
        editing = true
        saveFailed = false
        scope.launch {
            try {
                if (change() && repository.isCurrent(owner)) {
                    snapshot = repository.load(owner)
                    message = null
                    saved()
                } else {
                    if (adding) saveFailed = true else message = "未能保存，请重试。"
                }
            } finally {
                editing = false
            }
        }
    }

    val current = snapshot
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("actions") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CampusButton(
                    enabled = !editing && !starting && !loading,
                    onClick = {
                        if (starting || !activeNow()) return@CampusButton
                        val generation = ++startGeneration
                        val canOpen = {
                            generation == startGeneration && activeNow() && repository.isCurrent(owner)
                        }
                        starting = true
                        scope.launch {
                            try {
                                val opened = openSync(owner, canOpen)
                                if (opened != null && canOpen()) {
                                    message = null
                                    session = opened
                                } else {
                                    opened?.stop()
                                    if (canOpen()) message = "暂时无法启动安全网页，可重试或打开官网。"
                                }
                            } finally {
                                starting = false
                            }
                        }
                    },
                ) { Text(if (starting) "正在准备…" else "同步课程进度") }
                OfficialPageButton()
                message?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!loading && current == null) {
                    Text("无法读取本机记录。")
                    CampusTextButton(onClick = { reloadCount++ }) { Text("重试") }
                }
            }
        }
        if (current != null) {
            item("manual_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("本地待办", style = MaterialTheme.typography.titleMedium)
                    CampusTextButton(
                        onClick = { adding = true },
                        enabled = current.manual != null && !editing && !starting,
                    ) { Text("新增待办") }
                }
            }
            if (current.manual == null) item("manual_unavailable") { Text("无法读取本地待办") }
            else if (current.manual.isEmpty()) item("manual_empty") { Text("暂无本地待办") }
            items(current.manual.orEmpty(), key = { "manual:${it.id}" }, contentType = { "manual" }) { todo ->
                TodoRow(
                    title = todo.title,
                    detail = todo.dueAt?.let { "截止 ${formatTime(it)}" },
                    action = "删除",
                    enabled = !editing && !starting,
                    onAction = { edit({ repository.remove(owner, todo.id) }) },
                )
            }
            item("course_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("课程进度", style = MaterialTheme.typography.titleMedium)
                    if (!current.progress?.hidden.isNullOrEmpty()) {
                        CampusTextButton(
                            enabled = !editing && !starting,
                            onClick = { edit({ repository.restoreHidden(owner) }) },
                        ) { Text("恢复隐藏") }
                    }
                }
            }
            if (current.progress == null) item("courses_unavailable") { Text("无法读取已保存的课程进度") }
            else if (current.progress.courses.isEmpty()) item("no_courses") { Text("尚无已读取的课程进度") }
            items(current.progress?.visible.orEmpty(), key = { "course:${it.summary.courseId}" }, contentType = { "course" }) { row ->
                val progress = row.summary
                val total = progress.observedTotal
                val detail = if (total != null) {
                    "已完成 ${total - progress.unfinished} / $total · 剩余 ${progress.unfinished}"
                } else {
                    "当前可见知识点中，${progress.unfinished} 个未完成"
                }
                TodoRow(
                    title = progress.title,
                    detail = "$detail\n读取于 ${formatTime(row.observedAt)}",
                    action = "隐藏",
                    enabled = !editing && !starting,
                    onAction = { edit({ repository.hide(owner, progress.courseId) }) },
                    progress = total?.let { (it - progress.unfinished).toFloat() / it },
                )
            }
            item("privacy") {
                Text(
                    "登录在官网完成。课程进度和待办按账号保存在本机，排除在系统备份外。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    if (adding && current?.manual != null) {
        ManualTodoDialog(
            saving = editing,
            failed = saveFailed,
            onDismiss = {
                if (!editing) {
                    saveFailed = false
                    adding = false
                }
            },
            onAdd = { title, deadline ->
                edit({ repository.add(owner, title, deadline) }) { adding = false }
            },
        )
    }
}

@Composable
private fun WeizhenSyncContent(session: WeizhenCourseSync, phase: WeizhenSyncPhase, maskedAccount: String?) {
    val progress = phase as? WeizhenSyncPhase.Reading
    val status = when (phase) {
        WeizhenSyncPhase.OpeningDirectory -> "正在打开惟真学堂课程目录…"
        WeizhenSyncPhase.Login -> "请在官网完成惟真学堂登录。"
        WeizhenSyncPhase.SignInLanding -> "登录完成后可点「登录后继续」。"
        WeizhenSyncPhase.ReturningToDirectory -> "正在返回课程目录…"
        WeizhenSyncPhase.ConfirmAccount -> "请核对官网账号与 UPC Pocket 中保存的学校账号。"
        WeizhenSyncPhase.Saving -> "正在保存课程进度…"
        WeizhenSyncPhase.ClosingBrowser -> "正在清理本次网页登录资料…"
        is WeizhenSyncPhase.Reading -> if (phase.total > 0) {
            "已处理 ${phase.processed}/${phase.total} · 读取 ${phase.read} · 跳过 ${phase.processed - phase.read}"
        } else "正在读取课程目录…"
        is WeizhenSyncPhase.Finished -> phase.message
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (phase == WeizhenSyncPhase.ConfirmAccount && !maskedAccount.isNullOrBlank()) {
                Text("本机保存的学校账号 $maskedAccount", style = MaterialTheme.typography.bodySmall)
            }
            if (!phase.showsBrowser && phase !is WeizhenSyncPhase.Finished) {
                if (progress != null && progress.total > 0) {
                    LinearProgressIndicator(
                        progress = { progress.processed.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (phase == WeizhenSyncPhase.ConfirmAccount) {
                    CampusButton(onClick = { session.confirmAccount(true) }) { Text("确认是本人") }
                    CampusTextButton(onClick = { session.confirmAccount(false) }) { Text("取消") }
                } else {
                    if (phase == WeizhenSyncPhase.Login || phase == WeizhenSyncPhase.SignInLanding ||
                        phase == WeizhenSyncPhase.ReturningToDirectory
                    ) {
                        CampusButton(onClick = session::continueAfterLogin) { Text("登录后继续") }
                    }
                    if (phase != WeizhenSyncPhase.ClosingBrowser && phase !is WeizhenSyncPhase.Finished) {
                        CampusTextButton(onClick = session::stop) { Text("停止") }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(factory = { session.browserView }, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun OfficialPageButton() {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    CampusTextButton(onClick = {
        failed = try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(WEIZHEN_OFFICIAL_HOME)).addCategory(Intent.CATEGORY_BROWSABLE),
            )
            false
        } catch (_: ActivityNotFoundException) {
            true
        } catch (_: SecurityException) {
            true
        }
    }) { Text("打开惟真学堂官网") }
    if (failed) Text("找不到可打开官网的浏览器。")
}

@Composable
private fun ProtectLoginWindow() {
    val window = LocalContext.current.activity()?.window ?: return
    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val alreadySecure = window.attributes.flags and flag != 0
        window.addFlags(flag)
        onDispose { if (!alreadySecure) window.clearFlags(flag) }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
private fun TodoRow(
    title: String,
    detail: String?,
    action: String,
    enabled: Boolean,
    onAction: () -> Unit,
    progress: Float? = null,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                detail?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            CampusTextButton(onClick = onAction, enabled = enabled) { Text(action) }
        }
    }
}

@Composable
private fun ManualTodoDialog(
    saving: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, Long?) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    var title by rememberSaveable { mutableStateOf("") }
    var dueAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var tab by rememberSaveable { mutableStateOf<CampusDateTimePickerTab?>(null) }
    val due = dueAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
    CampusAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增待办") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassOutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= MAX_TITLE_LENGTH) title = it },
                    label = { Text("待办标题") },
                    enabled = !saving,
                    isError = failed,
                    supportingText = if (failed) ({ Text("未能保存，请重试。") }) else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                CampusDateTimePillRow(
                    dateLabel = due?.toLocalDate()?.toString(),
                    timeLabel = due?.format(TIME_ONLY),
                    onDateClick = { tab = CampusDateTimePickerTab.DATE },
                    onTimeClick = { tab = CampusDateTimePickerTab.TIME },
                    placeholderLabel = "截止时间（可选）",
                    enabled = !saving,
                )
                if (due != null) {
                    CampusTextButton(onClick = { dueAt = null }, enabled = !saving) { Text("清除时间") }
                }
            }
        },
        confirmButton = {
            CampusTextButton(enabled = !saving && title.isNotBlank(), onClick = { onAdd(title, dueAt) }) {
                Text("保存")
            }
        },
        dismissButton = { CampusTextButton(onClick = onDismiss, enabled = !saving) { Text("取消") } },
    )
    tab?.let {
        val initial = remember(dueAt, zone) { due?.toLocalDateTime() ?: LocalDateTime.now(zone) }
        CampusWheelDateTimePickerDialog(
            title = "选择截止时间",
            fieldLabel = "截止时间",
            initialDate = initial.toLocalDate(),
            initialTime = initial.toLocalTime(),
            initialTab = it,
            onDismissRequest = { tab = null },
            onConfirm = { date, time ->
                dueAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                tab = null
            },
        )
    }
}

private fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DATE_TIME)

private const val WEIZHEN_OFFICIAL_HOME = "https://upcwzedu.zhihuishu.com/"
private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val TIME_ONLY = DateTimeFormatter.ofPattern("HH:mm")
