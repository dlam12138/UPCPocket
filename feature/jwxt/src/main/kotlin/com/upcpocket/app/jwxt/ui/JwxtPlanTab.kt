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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.jwxt.data.JwxtOption
import com.upcpocket.app.jwxt.data.JwxtPlanData
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.MetricTile
import com.upcpocket.app.ui.components.SectionHeader

@Composable
internal fun JwxtPlanTab(
    state: JwxtPlanData,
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
    var selectedPlanTerm by rememberSaveable { mutableStateOf("") }
    var selectedPlanNature by rememberSaveable { mutableStateOf("") }

    val pageActive = LocalPluginPageActive.current
    LaunchedEffect(tabIndex, pageActive) {
        if (!pageActive) return@LaunchedEffect
        when (tabIndex) {
            0 -> if (state.completion is JwxtLoadState.Idle) service.loadAcademicCompletion()
            1 -> if (state.executionPlan is JwxtLoadState.Idle) service.loadExecutionPlan()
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
            tabs = listOf("学业完成与通识学分", "执行计划"),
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
            if (tabIndex == 0) {
                JwxtLoadStateHost(
                    state = state.completion,
                    emptyTitle = "暂无学业进度数据",
                    onRetry = service::loadAcademicCompletion,
                    onOpenAccountSettings = onOpenAccountSettings,
                    onOpenOfficialPage = onOpenOfficialPage,
                    isEmpty = { it.isExplicitEmpty || it.sections.isEmpty() },
                ) { report ->
                    report.majorLabel?.let { label ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "本人方案：$label",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                    report.sections.forEach { section ->
                        SectionHeader(title = section.title)
                        if (section.summaryRows.isNotEmpty()) {
                            section.summaryRows.forEach { row ->
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = row.category,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            MetricTile(
                                                label = "要求学分",
                                                value = row.requiredCredits.ifBlank { "—" },
                                                modifier = Modifier.weight(1f),
                                                nested = true,
                                            )
                                            MetricTile(
                                                label = "已修学分",
                                                value = row.earnedCredits.ifBlank { "—" },
                                                modifier = Modifier.weight(1f),
                                                nested = true,
                                            )
                                        }
                                        if (row.extra.isNotBlank()) {
                                            Text(
                                                text = row.extra,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (section.courseRows.isNotEmpty()) {
                            section.courseRows.forEach { course ->
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = course.courseName.ifBlank { course.courseCode },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = listOf(course.courseCode, "学分 ${course.credits}")
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        JwxtTagRow(
                                            listOf(course.courseAttribute, course.courseNature, course.courseType, course.remark),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                JwxtLoadStateHost(
                    state = state.executionPlan,
                    emptyTitle = "暂无执行计划数据",
                    onRetry = service::loadExecutionPlan,
                    onOpenAccountSettings = onOpenAccountSettings,
                    onOpenOfficialPage = onOpenOfficialPage,
                    isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
                ) { table ->
                    val terms = listOf(JwxtOption("", "全部学期")) +
                        table.items.map { it.term }.filter { it.isNotBlank() }.distinct().map { JwxtOption(it, it) }
                    val natures = listOf(JwxtOption("", "全部性质")) +
                        table.items.map { it.courseNature }.filter { it.isNotBlank() }.distinct().map { JwxtOption(it, it) }

                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            JwxtAdaptiveOptionFilter("开课学期", terms, selectedPlanTerm, { selectedPlanTerm = it })
                            JwxtAdaptiveOptionFilter("课程性质", natures, selectedPlanNature, { selectedPlanNature = it })
                        }
                    }

                    val filtered = table.items.filter { item ->
                        (selectedPlanTerm.isEmpty() || item.term == selectedPlanTerm) &&
                            (selectedPlanNature.isEmpty() || item.courseNature == selectedPlanNature)
                    }
                    SectionHeader(title = "执行计划课程（${filtered.size} 门）")
                    filtered.forEach { item ->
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
                                Text(
                                    text = listOf(
                                        item.term,
                                        item.courseCode,
                                        "学分 ${item.credits}",
                                        "学时 ${item.totalHours}",
                                        item.department,
                                    ).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                JwxtTagRow(
                                    listOf(item.courseNature, item.courseAttribute, item.assessmentMethod, item.isExam),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
