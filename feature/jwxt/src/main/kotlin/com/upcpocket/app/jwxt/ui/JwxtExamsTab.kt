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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.jwxt.data.JwxtExamsData
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.StatusPill

@Composable
internal fun JwxtExamsTab(
    state: JwxtExamsData,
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
    val tabs = listOf("考试安排", "随堂考试", "等级考试", "缓考记录")

    val pageActive = LocalPluginPageActive.current
    LaunchedEffect(tabIndex, pageActive) {
        if (!pageActive) return@LaunchedEffect
        when (tabIndex) {
            0 -> if (state.arrangements is JwxtLoadState.Idle) service.loadExamArrangements()
            1 -> if (state.inClassExams is JwxtLoadState.Idle) service.loadInClassExams()
            2 -> if (state.levelExams is JwxtLoadState.Idle) service.loadLevelExams()
            3 -> if (state.deferredExams is JwxtLoadState.Idle) service.loadDeferredExams()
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
                    if (state.terms.isNotEmpty() || state.examCategories.isNotEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                JwxtAdaptiveOptionFilter(
                                    label = "学年学期",
                                    options = state.terms,
                                    selectedValue = state.selectedTerm,
                                    onSelect = { service.loadExamArrangements(term = it, category = state.selectedCategory) },
                                )
                                JwxtAdaptiveOptionFilter(
                                    label = "考试类别",
                                    options = state.examCategories,
                                    selectedValue = state.selectedCategory,
                                    onSelect = { service.loadExamArrangements(term = state.selectedTerm, category = it) },
                                )
                            }
                        }
                    }
                    JwxtLoadStateHost(
                        state = state.arrangements,
                        emptyTitle = "暂无考试安排",
                        emptySubtitle = "教务系统返回明确空表（未查询到数据）",
                        onRetry = { service.loadExamArrangements(state.selectedTerm, state.selectedCategory) },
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
                                        Text(
                                            text = item.courseName.ifBlank { item.courseCode },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        )
                                        if (item.seatNo.isNotBlank()) StatusPill(text = "座号 ${item.seatNo}")
                                    }
                                    JwxtKeyValueRow("考试时间", item.examTime)
                                    JwxtKeyValueRow("考场", listOf(item.examCampus, item.room).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("准考证号", item.ticketNo)
                                    JwxtKeyValueRow("场次 / 教师", listOf(item.sessionName, item.teacher).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("备注", item.remark)
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (state.inClassTerms.isNotEmpty() || state.inClassCategories.isNotEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                JwxtAdaptiveOptionFilter(
                                    label = "学年学期",
                                    options = state.inClassTerms,
                                    selectedValue = state.selectedInClassTerm,
                                    onSelect = { service.loadInClassExams(term = it, category = state.selectedInClassCategory) },
                                )
                                JwxtAdaptiveOptionFilter(
                                    label = "考试类别",
                                    options = state.inClassCategories,
                                    selectedValue = state.selectedInClassCategory,
                                    onSelect = { service.loadInClassExams(term = state.selectedInClassTerm, category = it) },
                                )
                            }
                        }
                    }
                    JwxtLoadStateHost(
                        state = state.inClassExams,
                        emptyTitle = "暂无随堂考试",
                        onRetry = { service.loadInClassExams(state.selectedInClassTerm, state.selectedInClassCategory) },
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
                                    Text(
                                        text = item.courseName.ifBlank { item.courseCode },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    JwxtKeyValueRow("考试时间", item.examTime)
                                    JwxtKeyValueRow("周次 / 节次", listOf(item.examWeek, item.weekday, item.section).filter { it.isNotBlank() }.joinToString(" "))
                                    JwxtKeyValueRow("教室", item.room)
                                    JwxtKeyValueRow("监考 / 主考", item.invigilator)
                                    JwxtKeyValueRow("类型", item.examType)
                                }
                            }
                        }
                    }
                }
                2 -> {
                    JwxtLoadStateHost(
                        state = state.levelExams,
                        emptyTitle = "暂无等级考试成绩",
                        onRetry = service::loadLevelExams,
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
                                        Text(
                                            text = item.examCourse,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        )
                                        val badge = item.totalScore.ifBlank {
                                            item.numericScore.ifBlank { item.gradeScore }
                                        }
                                        if (badge.isNotBlank()) StatusPill(text = badge)
                                    }
                                    JwxtKeyValueRow("分数类 / 等级类", listOf(item.numericScore, item.gradeScore).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("笔试 / 机试", listOf(item.writtenScore, item.machineScore).filter { it.isNotBlank() }.joinToString(" / "))
                                    JwxtKeyValueRow("非百分制成绩", item.nonNumericScore)
                                    JwxtKeyValueRow("时间范围", listOf(item.startTime, item.endTime).filter { it.isNotBlank() }.joinToString(" ~ "))
                                    JwxtKeyValueRow("审核状态", item.auditStatus)
                                }
                            }
                        }
                    }
                }
                else -> {
                    state.makeupStatusMessage?.let { msg ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("补考报名状态（只读）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (state.deferredTerms.isNotEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                JwxtAdaptiveOptionFilter(
                                    label = "学年学期",
                                    options = state.deferredTerms,
                                    selectedValue = state.selectedDeferredTerm,
                                    onSelect = { service.loadDeferredExams(it) },
                                )
                            }
                        }
                    }
                    JwxtLoadStateHost(
                        state = state.deferredExams,
                        emptyTitle = "暂无缓考申请记录",
                        onRetry = { service.loadDeferredExams(state.selectedDeferredTerm) },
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
                                        Text(item.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        if (item.auditStatus.isNotBlank()) StatusPill(text = item.auditStatus)
                                    }
                                    JwxtKeyValueRow("学期", item.term)
                                    JwxtKeyValueRow("学分 / 学时", "${item.credits} / ${item.hours}")
                                    JwxtKeyValueRow("缓考原因", item.reason)
                                    JwxtKeyValueRow("申请时间", item.applyTime)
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
