package com.upcpocket.app.ui.about

import com.upcpocket.app.ui.icons.CampusIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.GlassSurface as Surface
import com.upcpocket.app.ui.components.GlassSwitch as Switch
import androidx.compose.material3.Text
import com.upcpocket.app.ui.components.GlassTextButton as TextButton
import com.upcpocket.app.ui.components.GlassTopAppBar as TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.upcpocket.app.BuildConfig
import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.diagnostics.DiagnosticExportResult
import com.upcpocket.app.diagnostics.DiagnosticShare
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.IcpFilingFooter
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.NavigationRow
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.guide.GuideEdition
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 原开源项目仓库（AGPL-3.0-only） */
private const val PROJECT_REPO = "https://github.com/dlam12138/UPCPocket"

/** 上游项目（本项目的 Android 参考底座，MIT） */
private const val UPSTREAM_REPO = "https://github.com/3beuml/ZZUPocket"

/**
 * 「关于」页：这个 App 是什么、数据从哪来、怎么用你的数据、开源与边界。
 *
 * M5 不再把页面当作功能清单的“第二首页”；只保留用户需要理解数据归属和责任边界
 * 的事实，避免出现“已接入统一认证”这类超出实际验证的表述。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenUserGuide: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val rootView = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val diagnosticState by AppGraph.diagnosticSettings.state.collectAsState()
    var exporting by remember { mutableStateOf(false) }

    fun showFeedback(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }

    fun toast(message: String) = showFeedback(message)

    fun exportDiagnostics() {
        if (exporting) return
        exporting = true
        scope.launch {
            try {
                val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
                val widthDp = if (rootView.width > 0) {
                    (rootView.width / density).roundToInt()
                } else {
                    0
                }
                val heightDp = if (rootView.height > 0) {
                    (rootView.height / density).roundToInt()
                } else {
                    0
                }
                when (val result = AppGraph.diagnostics.export(
                    AppGraph.diagnostics.deviceInfo(widthDp, heightDp),
                )) {
                    DiagnosticExportResult.NoRecords -> toast("还没有诊断记录。")
                    is DiagnosticExportResult.Failure -> toast("导出失败，请稍后重试。")
                    is DiagnosticExportResult.Success -> {
                        val started = runCatching {
                            context.startActivity(DiagnosticShare.chooser(context, result.uri))
                            true
                        }.getOrDefault(false)
                        toast(
                            if (started) "已生成报告，请选择应用分享。"
                            else "没有可用的分享应用。",
                        )
                    }
                }
            } finally {
                exporting = false
            }
        }
    }


    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        snackbarHost = { GlassSnackbarHost(snackbarHostState) },
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = { Text("关于") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            com.upcpocket.app.ui.components.CampusPanel(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ) {
                val heroContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconBadge(
                        icon = CampusIcons.Outlined.Info,
                        contentDescription = null,
                        containerColor = heroContentColor.copy(alpha = 0.12f),
                        contentColor = heroContentColor,
                        size = 44.dp,
                    )
                    Text(
                        "UPC Pocket",
                        style = MaterialTheme.typography.headlineSmall,
                        color = heroContentColor,
                    )
                    Text(
                        "中国石油大学（华东）的校园日常工具。非学校官方应用。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = heroContentColor,
                    )
                    Text(
                        "版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = heroContentColor.copy(alpha = 0.8f),
                    )
                }
            }

            SectionHeader(
                title = "更新",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            UpdateSection(onFeedback = ::showFeedback)

            CommunitySupportSection(onFeedback = ::showFeedback)

            SectionHeader(
                title = "使用指南",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column {
                    NavigationRow(
                        title = "使用说明书",
                        subtitle = "按场景查阅全部功能与常见问题",
                        icon = CampusIcons.Filled.NotebookText,
                        onClick = onOpenUserGuide,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 66.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    NavigationRow(
                        title = "版本更新亮点",
                        subtitle = "查看 ${GuideEdition.currentRelease.versionLabel} 新变化",
                        icon = CampusIcons.Filled.Sparkles,
                        onClick = onOpenWhatsNew,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 66.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    NavigationRow(
                        title = "重新查看新手引导",
                        subtitle = "调整常用校区与界面风格",
                        icon = CampusIcons.Outlined.School,
                        onClick = onOpenOnboarding,
                    )
                }
            }

            AboutCard("现在能用") {
                AboutEdition.available.forEach { Bullet(it) }
            }

            SectionHeader(
                title = "数据与隐私",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AboutEdition.privacy.forEach { Bullet(it) }
                }
            }

            SectionHeader(
                title = "诊断",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("本机诊断记录", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "只记录固定状态码，保存在本机，由你选择是否分享。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        com.upcpocket.app.ui.components.CampusSwitch(
                            checked = diagnosticState.enabled,
                            enabled = !diagnosticState.busy && !exporting &&
                                !diagnosticState.pendingDisableSave && !diagnosticState.pendingDisableClear,
                            onCheckedChange = { AppGraph.diagnosticSettings.setEnabled(it) },
                        )
                    }
                    diagnosticState.message?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        com.upcpocket.app.ui.components.CampusTextButton(
                            onClick = { exportDiagnostics() },
                            enabled = !exporting && !diagnosticState.busy,
                        ) {
                            Text(if (exporting) "正在生成…" else "导出诊断报告")
                        }
                        com.upcpocket.app.ui.components.CampusTextButton(
                            onClick = { AppGraph.diagnosticSettings.clear() },
                            enabled = !exporting && !diagnosticState.busy,
                        ) {
                            Text(when {
                                diagnosticState.busy -> "正在处理…"
                                diagnosticState.pendingDisableSave -> "重试关闭并清除"
                                else -> "清除诊断记录"
                            })
                        }
                    }
                }
            }

            SectionHeader(
                title = "数据来源",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AboutEdition.data.forEach { Bullet(it) }
                }
            }

            SectionHeader(
                title = "使用边界",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AboutEdition.limits.forEach { Bullet(it) }
                }
            }

            SectionHeader(
                title = "开源与致谢",
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Copyright © UPCPocket 开发团队。本项目以 AGPL-3.0-only 协议开源，分发及网络交互场景下的修改版须按协议保留版权与许可通知、提供对应源代码；具体义务以 LICENSE 原文为准；部分校内接口及地图导航数据已按学校安全要求闭源。参考 MIT 许可的上游 ZZUPocket；液态玻璃参考 Comma（AGPL-3.0-only）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = { uriHandler.openUri(PROJECT_REPO) }) {
                        Text("原项目仓库 dlam12138/UPCPocket（AGPL-3.0-only）")
                    }
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = { uriHandler.openUri(UPSTREAM_REPO) }) {
                        Text("上游项目 3beuml/ZZUPocket（MIT）")
                    }
                }
            }

            IcpFilingFooter(showLabel = true)
        }
    }
}

@Composable
private fun AboutCard(title: String, content: @Composable () -> Unit) {
    SectionHeader(
        title = title,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
    )
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            content()
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Text(
        text = "· $text",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
