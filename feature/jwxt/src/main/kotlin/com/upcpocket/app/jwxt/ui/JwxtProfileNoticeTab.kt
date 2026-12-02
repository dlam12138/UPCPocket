package com.upcpocket.app.jwxt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.jwxt.data.JwxtNoticesData
import com.upcpocket.app.jwxt.data.JwxtProfileData
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.StatusPill

@Composable
internal fun JwxtProfileTab(
    state: JwxtProfileData,
    service: JwxtService,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tabInput = rememberCampusTabInput()
    val paneMotion = rememberCampusTabPaneMotion(tabIndex, tabInput)
    val sessionState by service.state.collectAsStateWithLifecycle()
    val retentionKey = sessionState.owner.takeIf {
        sessionState.accountAvailable && !sessionState.accountBlocked && !sessionState.accountRestoring &&
            sessionState.identityVerified && sessionState.sessionStatus == JwxtSessionStatus.VERIFIED
    }
    var maskSensitive by rememberSaveable { mutableStateOf(true) }
    val tabs = listOf("学籍卡片", "毕业结论", "学籍预警", "学籍异动")

    val pageActive = LocalPluginPageActive.current
    LaunchedEffect(tabIndex, pageActive) {
        if (!pageActive) return@LaunchedEffect
        when (tabIndex) {
            0 -> if (state.profile is JwxtLoadState.Idle) service.loadProfile()
            1 -> if (state.graduation is JwxtLoadState.Idle) service.loadGraduationCourses()
            2 -> if (state.warnings is JwxtLoadState.Idle) service.loadAcademicWarnings()
            3 -> if (state.statusChanges is JwxtLoadState.Idle) service.loadStatusChanges()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JwxtSubTabBar(
            tabs = tabs,
            selectedIndex = tabIndex,
            onSelect = { tabIndex = it },
            input = tabInput,
        )

        Column(
            modifier = Modifier.fillMaxWidth()
                .campusTabViewport(paneMotion, retentionKey = retentionKey?.let { it to maskSensitive })
                .campusTabPane(paneMotion),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tabIndex) {
                0 -> {
                    JwxtLoadStateHost(
                        state = state.profile,
                        emptyTitle = "暂无学籍信息",
                        onRetry = { service.loadProfile(forceRefresh = true) },
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.fields.isEmpty() },
                    ) { profile ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "学籍卡片（只读防窥）",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    )
                                    CampusTextButton(onClick = { maskSensitive = !maskSensitive }) {
                                        Text(if (maskSensitive) "显示完整" else "隐藏数值")
                                    }
                                }
                                profile.fields.forEach { (label, rawValue) ->
                                    val value = if (maskSensitive) maskProfileValue(label, rawValue) else rawValue
                                    JwxtKeyValueRow(label, value)
                                }
                            }
                        }
                    }
                }
                1 -> {
                    JwxtLoadStateHost(
                        state = state.graduation,
                        emptyTitle = "暂无毕业结论课程",
                        onRetry = service::loadGraduationCourses,
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                    ) { table ->
                        table.items.forEach { item ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(item.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(end = 10.dp))
                                        if (item.totalScore.isNotBlank()) StatusPill(text = item.totalScore)
                                    }
                                    JwxtKeyValueRow("学期 / 课程体系", listOf(item.term, item.curriculumSystem).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtTagRow(listOf(item.courseAttribute, item.courseNature, "学分 ${item.credits}"))
                                }
                            }
                        }
                    }
                }
                2 -> {
                    JwxtLoadStateHost(
                        state = state.warnings,
                        emptyTitle = "暂无学籍预警记录",
                        onRetry = service::loadAcademicWarnings,
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                    ) { table ->
                        table.items.forEach { item ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(item.warningName.ifBlank { item.term }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    JwxtKeyValueRow("预警学期", item.term)
                                    JwxtKeyValueRow("预警条件", item.condition)
                                    JwxtKeyValueRow("处理结果", item.result)
                                    JwxtKeyValueRow("提示信息", item.prompt)
                                    JwxtKeyValueRow("对象 / 实际值", listOf(item.targetName, item.actualValue).filter { it.isNotBlank() }.joinToString(" · "))
                                }
                            }
                        }
                    }
                }
                else -> {
                    JwxtLoadStateHost(
                        state = state.statusChanges,
                        emptyTitle = "暂无学籍异动记录",
                        onRetry = service::loadStatusChanges,
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                    ) { table ->
                        table.items.forEach { item ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(item.changeType.ifBlank { "学籍异动" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(end = 10.dp))
                                        if (item.finalAuditStatus.isNotBlank()) StatusPill(text = item.finalAuditStatus)
                                    }
                                    JwxtKeyValueRow("原班级 / 原学籍", listOf(item.originalClass, item.originalStatus).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("新院系 / 专业", listOf(item.newDepartment, item.newMajor).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("新班级 / 新学籍", listOf(item.newClass, item.newStatus).filter { it.isNotBlank() }.joinToString(" · "))
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun JwxtNoticesTab(
    state: JwxtNoticesData,
    service: JwxtService,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tabInput = rememberCampusTabInput()
    val paneMotion = rememberCampusTabPaneMotion(tabIndex, tabInput)
    val sessionState by service.state.collectAsStateWithLifecycle()
    val retentionKey = sessionState.owner.takeIf {
        sessionState.accountAvailable && !sessionState.accountBlocked && !sessionState.accountRestoring &&
            sessionState.identityVerified && sessionState.sessionStatus == JwxtSessionStatus.VERIFIED
    }
    val tabs = listOf("已收公告", "消息通知", "已收留言")

    val pageActive = LocalPluginPageActive.current
    LaunchedEffect(tabIndex, pageActive) {
        if (!pageActive) return@LaunchedEffect
        when (tabIndex) {
            0 -> if (state.announcements is JwxtLoadState.Idle) service.loadAnnouncements(1)
            1 -> if (state.messages is JwxtLoadState.Idle) service.loadMessages(1)
            2 -> if (state.leaves is JwxtLoadState.Idle) service.loadLeaves(1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JwxtSubTabBar(
            tabs = tabs,
            selectedIndex = tabIndex,
            onSelect = { tabIndex = it },
            input = tabInput,
        )

        Column(
            modifier = Modifier.fillMaxWidth()
                .campusTabViewport(paneMotion, retentionKey = retentionKey)
                .campusTabPane(paneMotion),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tabIndex) {
                0 -> {
                    JwxtLoadStateHost(
                        state = state.announcements,
                        emptyTitle = "暂无已收公告",
                        onRetry = { service.loadAnnouncements(1) },
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                    ) { paged ->
                        paged.items.forEach { item ->
                            NoticeItemCard(item.title, item.category, item.sender, item.sendTime, item.status)
                        }
                        PaginationBar(
                            pageIndex = paged.pageIndex,
                            hasMore = paged.hasMore,
                            onPrev = { service.loadAnnouncements((paged.pageIndex - 1).coerceAtLeast(1)) },
                            onNext = { service.loadAnnouncements(paged.pageIndex + 1) },
                        )
                    }
                }
                1 -> {
                    JwxtLoadStateHost(
                        state = state.messages,
                        emptyTitle = "暂无消息通知",
                        onRetry = { service.loadMessages(1) },
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                    ) { paged ->
                        paged.items.forEach { item ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(item.businessName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(item.content, style = MaterialTheme.typography.bodySmall)
                                    if (item.pushTime.isNotBlank()) {
                                        Text(item.pushTime, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        PaginationBar(
                            pageIndex = paged.pageIndex,
                            hasMore = paged.hasMore,
                            onPrev = { service.loadMessages((paged.pageIndex - 1).coerceAtLeast(1)) },
                            onNext = { service.loadMessages(paged.pageIndex + 1) },
                        )
                    }
                }
                else -> {
                    JwxtLoadStateHost(
                        state = state.leaves,
                        emptyTitle = "暂无已收留言",
                        onRetry = { service.loadLeaves(1) },
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenOfficialPage = onOpenOfficialPage,
                        isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                    ) { paged ->
                        paged.items.forEach { item ->
                            NoticeItemCard(item.title, item.category, item.sender, item.sendTime, item.status)
                        }
                        PaginationBar(
                            pageIndex = paged.pageIndex,
                            hasMore = paged.hasMore,
                            onPrev = { service.loadLeaves((paged.pageIndex - 1).coerceAtLeast(1)) },
                            onNext = { service.loadLeaves(paged.pageIndex + 1) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NoticeItemCard(
    title: String,
    category: String,
    sender: String,
    sendTime: String,
    status: String,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(end = 10.dp))
                if (status.isNotBlank()) StatusPill(text = status)
            }
            Text(
                listOf(category, sender, sendTime).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PaginationBar(
    pageIndex: Int,
    hasMore: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    if (pageIndex <= 1 && !hasMore) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CampusOutlinedButton(enabled = pageIndex > 1, onClick = onPrev) {
            Text("上一页")
        }
        Text("第 $pageIndex 页", style = MaterialTheme.typography.labelMedium)
        CampusOutlinedButton(enabled = hasMore, onClick = onNext) {
            Text("下一页")
        }
    }
}

private fun maskProfileValue(label: String, value: String): String {
    if (value.isBlank()) return value
    val sensitive = listOf("学号", "姓名", "身份证", "证件", "手机", "电话", "邮箱", "地址", "出生", "银行", "卡号")
    if (sensitive.none { it in label }) return value
    return when {
        value.length <= 2 -> "*".repeat(value.length)
        value.length <= 6 -> "${value.first()}${"*".repeat(value.length - 2)}${value.last()}"
        else -> "${value.take(2)}${"*".repeat((value.length - 4).coerceAtMost(8))}${value.takeLast(2)}"
    }
}
