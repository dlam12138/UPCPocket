package com.upcpocket.app.ui.about

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.BuildConfig
import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassSurface as Surface
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.GlassAlertDialog
import com.upcpocket.app.ui.components.CampusSwitch
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.update.DownloadUiState
import com.upcpocket.app.update.InstallAction
import com.upcpocket.app.update.InstallUnavailable
import com.upcpocket.app.update.UpdateController
import com.upcpocket.app.update.UpdateDownloadFailure
import com.upcpocket.app.update.UpdatePromptSource
import com.upcpocket.app.update.UpdateSources
import com.upcpocket.app.update.UpdateInstallation
import com.upcpocket.app.update.UpdateInstallStatus
import com.upcpocket.app.update.UpdateStatus
import com.upcpocket.app.update.UpdateUiState
import com.upcpocket.app.update.VerifiedUpdate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val RELEASES_URL = "https://github.com/dlam12138/UPCPocket/releases"

/** 关于页唯一的手动更新入口；自动提示由 AppNav 中唯一的全局宿主按场景门控。 */
@Composable
fun UpdateSection(
    onFeedback: ((message: String, actionLabel: String?, onAction: (() -> Unit)?) -> Unit)? = null,
) {
    if (BuildConfig.DEBUG && UpdateSources.debugTestSource() == null) {
        GlassCard(Modifier.fillMaxWidth()) {
            Text("调试版未配置更新测试源", modifier = Modifier.padding(16.dp))
        }
        return
    }
    val controller = AppGraph.updates
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    fun toast(message: String) {
        if (onFeedback != null) onFeedback(message, null, null)
        else Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun onCheckOrView() {
        if (state.available != null) controller.openDialog() else controller.checkNow()
    }

    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            Surface(
                onClick = controller::checkNow,
                modifier = Modifier.fillMaxWidth(),
                color = androidx.compose.ui.graphics.Color.Transparent,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = null,
                        size = 38.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("检查更新", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = updateSubtitle(state),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.installation?.let {
                            val statusText = installationText(it.status, it.requiresCleanup)
                            val cleanupText = if (it.requiresCleanup) " · 系统安装会话仍需处理" else ""
                            Text("版本 ${it.versionCode}：$statusText$cleanupText", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.checking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        CampusTextButton(onClick = ::onCheckOrView) {
                            Text(if (state.available != null) "查看" else "检查")
                        }
                    }
                }
            }

            state.installation?.takeIf { it.canCancel }?.let {
                CancelInstallationButton(controller, it, Modifier.padding(start = 8.dp, bottom = 4.dp), onFeedback = onFeedback)
            }

            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("前台自动检查", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "每次打开或回到前台检查版本，不自动下载。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CampusSwitch(
                    checked = state.autoCheckEnabled,
                    onCheckedChange = { controller.setAutoCheckEnabled(it) },
                )
            }

            if (state.status == UpdateStatus.FAILED || state.status == UpdateStatus.UNSUPPORTED) {
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = {
                        runCatching { uriHandler.openUri(RELEASES_URL) }
                            .onFailure { toast("无法打开发布页。") }
                    },
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                ) {
                    Icon(
                        Icons.Outlined.Public,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("打开发布页")
                }
            }
        }
    }
}

/**
 * 由 AppNav 挂载一次的更新弹窗宿主。
 * 自动提示和手动查看分别由安全首页门控、关于页门控控制；更新状态仍由 AppGraph 持有。
 */
@Composable
fun UpdateDialogHost(
    allowAutomaticPrompt: Boolean,
    allowManualPrompt: Boolean,
) {
    val controller = AppGraph.updates
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installBusy by remember { mutableStateOf(false) }
    var permissionTarget by remember { mutableStateOf<DownloadUiState.Ready?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        // 返回后按实际系统授权复核；用户拒绝时只提示，不再次跳设置，避免死循环。
        val target = permissionTarget
        permissionTarget = null
        val current = controller.state.value
        val allowed = when (current.promptSource) {
            UpdatePromptSource.AUTOMATIC -> allowAutomaticPrompt
            UpdatePromptSource.MANUAL -> allowManualPrompt
            null -> false
        }
        if (target == null || !current.dialogOpen || !allowed || current.download != target ||
            current.installation?.isInProgress == true) return@rememberLauncherForActivityResult
        if (!controller.canRequestInstallPermission()) {
            toast("未获得安装授权，更新包已保留。")
        } else {
            scope.launch {
                installBusy = true
                try {
                    when (val action = controller.prepareInstall()) {
                        InstallAction.Started -> toast("已交给系统安装，请确认。")
                        is InstallAction.NeedPermission -> toast("未获得安装授权，更新包已保留。")
                        is InstallAction.Unavailable -> toast(installUnavailableText(action.reason))
                    }
                } finally {
                    installBusy = false
                }
            }
        }
    }

    val promptAllowed = when (state.promptSource) {
        UpdatePromptSource.AUTOMATIC -> allowAutomaticPrompt
        UpdatePromptSource.MANUAL -> allowManualPrompt
        null -> false
    }
    // Keep the last rendered prompt for dismissal, scoped to the current safe destination.
    var retained by remember(allowAutomaticPrompt, allowManualPrompt) {
        mutableStateOf<UpdateUiState?>(null)
    }
    val visible = state.dialogOpen && promptAllowed
    val displayedState = when {
        visible -> state.also { SideEffect { retained = state } }
        state.dialogOpen -> {
            SideEffect { retained = null }
            null
        }
        else -> retained?.takeIf {
            it.promptSource != UpdatePromptSource.AUTOMATIC || state.autoCheckEnabled
        }
    } ?: return
    val update = displayedState.download?.update ?: displayedState.available ?: return

    fun launchInstallFlow() {
        val current = controller.state.value
        val ready = current.download as? DownloadUiState.Ready ?: return
        if (installBusy || !visible || current.installation?.isInProgress == true) return
        installBusy = true
        scope.launch {
            try {
                when (val action = controller.prepareInstall()) {
                    is InstallAction.NeedPermission -> {
                        permissionTarget = ready
                        permissionLauncher.launch(action.settingsIntent)
                    }
                    InstallAction.Started -> toast("已交给系统安装，请确认。")
                    is InstallAction.Unavailable -> toast(installUnavailableText(action.reason))
                }
            } finally {
                installBusy = false
            }
        }
    }

    UpdateDialog(
        state = displayedState,
        update = update,
        controller = controller,
        onLaunchInstall = ::launchInstallFlow,
        installBusy = installBusy,
        visible = visible,
    )
}

private fun updateSubtitle(state: UpdateUiState): String {
    val current = "当前 ${state.currentVersionName}（${state.currentVersionCode}）"
    return when (state.status) {
        UpdateStatus.CHECKING -> "正在检查… · $current"
        UpdateStatus.AVAILABLE -> {
            val version = state.available?.manifest?.versionName
            if (version != null) "可更新至 $version · $current" else "有新版本 · $current"
        }
        UpdateStatus.UP_TO_DATE -> "已是最新版本 · $current"
        UpdateStatus.UNSUPPORTED -> "此更新不支持当前系统 · $current"
        UpdateStatus.FAILED -> "检查失败 · $current"
        UpdateStatus.INSTALLED -> "更新已安装 · $current"
        UpdateStatus.IDLE -> current
    }
}

@Composable
private fun UpdateDialog(
    state: UpdateUiState,
    update: VerifiedUpdate,
    controller: UpdateController,
    onLaunchInstall: () -> Unit,
    installBusy: Boolean,
    visible: Boolean,
) {
    val installation = state.installation?.takeIf { it.versionCode == update.manifest.versionCode }
    when (val download = state.download) {
        null -> {
            GlassAlertDialog(
                visible = visible,
                onDismissRequest = controller::dismissDialog,
                title = { Text("发现新版本 ${update.manifest.versionName}") },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "大小 ${formatBytes(update.manifest.sizeBytes)} · " +
                                "当前 ${state.currentVersionName}（${state.currentVersionCode}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        update.manifest.notes.forEach { note ->
                            Text("· $note", style = MaterialTheme.typography.bodyMedium)
                        }
                        ManualDownloadOptions(update, visible)
                    }
                },
                confirmButton = {
                    CampusTextButton(
                        onClick = { controller.startDownload(update) },
                        enabled = visible,
                    ) {
                        Text("应用内下载并安装")
                    }
                },
                dismissButton = {
                    CampusTextButton(
                        onClick = { controller.skipVersionReminder(update.manifest.versionCode) },
                        enabled = visible,
                    ) {
                        Text("直到下一个版本更新再提醒")
                    }
                },
            )
        }
        is DownloadUiState.Running -> {
            val fraction = (download.downloadedBytes.toDouble() / update.manifest.sizeBytes)
                .coerceIn(0.0, 1.0)
            val source = controller.sourceLabel(download.sourceId)
            GlassAlertDialog(
                visible = visible,
                onDismissRequest = {},
                properties = DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                ),
                title = { Text("正在下载更新") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(
                            progress = { fraction.toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "${formatBytes(download.downloadedBytes)} / " +
                                "${formatBytes(update.manifest.sizeBytes)} · " +
                                "${(fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "线路：$source",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    CampusTextButton(
                        onClick = controller::switchSource,
                        enabled = visible && download.sourceIndex + 1 < download.sourceCount,
                    ) {
                        Text("切换线路")
                    }
                },
                dismissButton = {
                    CampusTextButton(onClick = controller::cancelDownload, enabled = visible) { Text("取消") }
                },
            )
        }
        is DownloadUiState.Ready -> {
            GlassAlertDialog(
                visible = visible,
                onDismissRequest = controller::dismissDialog,
                title = { Text("更新已准备好") },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("已校验完整性与签名。安装由系统确认，现有账号和本机数据会保留。", style = MaterialTheme.typography.bodyMedium)
                        installation?.let { Text(installationText(it.status, it.requiresCleanup), style = MaterialTheme.typography.bodyMedium) }
                        state.installation?.takeIf { it.isInProgress && it.versionCode != update.manifest.versionCode }?.let {
                            Text("版本 ${it.versionCode} 的安装尚未结束，请先处理该安装。", style = MaterialTheme.typography.bodyMedium)
                        }
                        state.installation?.takeIf { it.canCancel }?.let {
                            if (it.requiresCleanup) Text("系统安装会话仍需处理，请取消后重试。", style = MaterialTheme.typography.bodyMedium)
                            CancelInstallationButton(controller, it, enabled = visible && !installBusy)
                        }
                        ManualDownloadOptions(update, visible)
                    }
                },
                confirmButton = {
                    CampusTextButton(
                        onClick = onLaunchInstall,
                        enabled = visible && !installBusy && state.installation?.isInProgress != true,
                    ) {
                        Text(if (installBusy) "正在准备…" else if (installation?.status in setOf(UpdateInstallStatus.FAILED, UpdateInstallStatus.BLOCKED, UpdateInstallStatus.CANCELLED, UpdateInstallStatus.CONFIRMATION_UNAVAILABLE, UpdateInstallStatus.RESULT_UNKNOWN)) "重试安装" else "安装")
                    }
                },
                dismissButton = {
                    CampusTextButton(onClick = controller::dismissDialog, enabled = visible) { Text("关闭") }
                },
            )
        }
        is DownloadUiState.Failed -> {
            GlassAlertDialog(
                visible = visible,
                onDismissRequest = controller::dismissDialog,
                title = { Text("下载未完成") },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(downloadFailureText(download.reason), style = MaterialTheme.typography.bodyMedium)
                        ManualDownloadOptions(update, visible)
                    }
                },
                confirmButton = {
                    CampusTextButton(onClick = controller::retryDownload, enabled = visible) { Text("重试") }
                },
                dismissButton = {
                    CampusTextButton(onClick = controller::dismissDialog, enabled = visible) { Text("关闭") }
                },
            )
        }
    }
}

@Composable
private fun CancelInstallationButton(
    controller: UpdateController,
    installation: UpdateInstallation,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFeedback: ((message: String, actionLabel: String?, onAction: (() -> Unit)?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cancelling by remember { mutableStateOf(false) }
    CampusTextButton(
        modifier = modifier,
        enabled = enabled && !cancelling,
        onClick = {
            if (!cancelling) {
                cancelling = true
                scope.launch {
                    try {
                        val cancelled = try {
                            controller.cancelCurrentInstall(installation.session)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            false
                        }
                        if (!cancelled) {
                            val msg = "请查看当前安装状态。"
                            if (onFeedback != null) onFeedback(msg, null, null)
                            else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    } finally {
                        cancelling = false
                    }
                }
            }
        },
    ) { Text(if (cancelling) "正在取消…" else "取消版本 ${installation.versionCode} 的安装") }
}

@Composable
private fun ManualDownloadOptions(update: VerifiedUpdate, visible: Boolean) {
    val links = UpdateSources.officialReleaseLinks(update) ?: return
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    Text("手动下载后请自行核对 SHA-256。华为浏览器下载后可打开交卓易通尝试安装。", style = MaterialTheme.typography.bodySmall)
    CampusTextButton(enabled = visible, onClick = {
        runCatching { uriHandler.openUri(links.apk) }.onFailure {
            Toast.makeText(context, "无法打开下载链接。", Toast.LENGTH_SHORT).show()
        }
    }) { Text("浏览器下载 APK") }
    CampusTextButton(enabled = visible, onClick = {
        val copied = runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@runCatching false
            clipboard.setPrimaryClip(ClipData.newPlainText("APK", links.apk))
            true
        }.getOrDefault(false)
        if (!copied || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, if (copied) "下载链接已复制。" else "复制失败，请稍后重试。", Toast.LENGTH_SHORT).show()
        }
    }) { Text("复制 APK 链接") }
    CampusTextButton(enabled = visible, onClick = {
        runCatching { uriHandler.openUri(links.checksums) }.onFailure {
            Toast.makeText(context, "无法打开校验文件。", Toast.LENGTH_SHORT).show()
        }
    }) { Text("查看同版本 SHA256SUMS.txt") }
}

private fun installationText(status: UpdateInstallStatus, requiresCleanup: Boolean = false): String = when (status) {
    UpdateInstallStatus.SUBMITTED -> "已提交系统安装"
    UpdateInstallStatus.AWAITING_CONFIRMATION -> "等待系统安装确认"
    UpdateInstallStatus.CONFIRMATION_UNAVAILABLE -> if (requiresCleanup) "无法打开系统安装确认" else "无法打开系统安装确认，请重试"
    UpdateInstallStatus.CANCELLED -> "安装已取消，可重试"
    UpdateInstallStatus.BLOCKED -> "系统阻止安装，请检查设置后重试"
    UpdateInstallStatus.FAILED -> if (requiresCleanup) "安装失败" else "安装失败，可重试"
    UpdateInstallStatus.VERIFYING -> "正在核验安装结果"
    UpdateInstallStatus.INSTALLED -> "更新已安装"
    UpdateInstallStatus.RESULT_UNKNOWN -> "安装结果未知，请核对当前版本"
}

private fun downloadFailureText(reason: UpdateDownloadFailure): String = when (reason) {
    UpdateDownloadFailure.STORAGE -> "本机可用空间不足，请清理后重试。"
    UpdateDownloadFailure.TIMEOUT -> "下载超时，请稍后重试。"
    UpdateDownloadFailure.SOURCE_UNAVAILABLE -> "更新线路暂不可用，请稍后重试。"
    UpdateDownloadFailure.APK_INVALID -> "更新包校验失败，已删除，请稍后重试。"
    UpdateDownloadFailure.INTERNAL -> "下载失败，请稍后重试。"
}

private fun installUnavailableText(reason: InstallUnavailable): String = when (reason) {
    InstallUnavailable.NOT_READY,
    InstallUnavailable.FILE_MISSING,
    InstallUnavailable.FILE_OUTSIDE_UPDATE_DIR,
    -> "更新包不可用，请重新下载。"
    InstallUnavailable.INSTALL_IN_PROGRESS -> "已有安装正在进行，请等待结果。"
    InstallUnavailable.NO_INSTALLER,
    InstallUnavailable.UNTRUSTED_INSTALLER,
    -> "系统安装器不可用。"
}

private fun formatBytes(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
