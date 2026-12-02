package com.upcpocket.app.jwxt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.jwxt.data.JwxtSelectionData
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion

@Composable
internal fun JwxtSelectionTab(
    state: JwxtSelectionData,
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
    val tabs = listOf("选课结果", "学生预选", "教学进度")

    val pageActive = LocalPluginPageActive.current
    LaunchedEffect(tabIndex, pageActive) {
        if (!pageActive) return@LaunchedEffect
        when (tabIndex) {
            0 -> if (state.selectionResults is JwxtLoadState.Idle) service.loadCourseSelections()
            1 -> if (state.preSelectionResults is JwxtLoadState.Idle) service.loadPreSelections()
            2 -> if (state.teachingProgress is JwxtLoadState.Idle) service.loadTeachingProgress()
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
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "此处学分为课程标称学分，实际取得学分以成绩记录与培养方案为准（选课确认等写操作请使用学校教务网页）。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            JwxtAdaptiveOptionFilter(
                                label = "学年学期",
                                options = state.selectionTerms,
                                selectedValue = state.selectedSelectionTerm,
                                onSelect = { service.loadCourseSelections(it) },
                            )
                        }
                    }
                    JwxtLoadStateHost(
                        state = state.selectionResults,
                        emptyTitle = "暂无选课结果",
                        onRetry = { service.loadCourseSelections(state.selectedSelectionTerm.ifEmpty { null }) },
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
                                    Text(item.courseName.ifBlank { item.courseCode }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        listOf(item.courseCode, item.className, item.teacher, "学分 ${item.credits}", "学时 ${item.totalHours}")
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    JwxtTagRow(listOf(item.courseAttribute, item.courseNature))
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (state.preSelectionTerms.isNotEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                JwxtAdaptiveOptionFilter(
                                    label = "学年学期",
                                    options = state.preSelectionTerms,
                                    selectedValue = state.selectedPreSelectionTerm,
                                    onSelect = { service.loadPreSelections(it) },
                                )
                            }
                        }
                    }
                    JwxtLoadStateHost(
                        state = state.preSelectionResults,
                        emptyTitle = "暂无学生预选记录",
                        onRetry = { service.loadPreSelections(state.selectedPreSelectionTerm.ifEmpty { null }) },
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
                                    Text(item.courseName.ifBlank { item.courseCode }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    JwxtKeyValueRow("课程组 / 学分要求", listOf(item.courseGroup, item.creditRequirement).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("开课单位", item.department)
                                    JwxtKeyValueRow("已选人数 / 学分 / 学时", "${item.selectedCount} / ${item.credits} / ${item.totalHours}")
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (state.progressTerms.isNotEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                JwxtAdaptiveOptionFilter(
                                    label = "学年学期",
                                    options = state.progressTerms,
                                    selectedValue = state.selectedProgressTerm,
                                    onSelect = { service.loadTeachingProgress(it) },
                                )
                            }
                        }
                    }
                    JwxtLoadStateHost(
                        state = state.teachingProgress,
                        emptyTitle = "暂无教学进度数据",
                        onRetry = { service.loadTeachingProgress(state.selectedProgressTerm.ifEmpty { null }) },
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
                                    Text(item.courseName.ifBlank { item.courseCode }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    JwxtKeyValueRow("教师 / 上课班级", listOf(item.teacher, item.className).filter { it.isNotBlank() }.joinToString(" · "))
                                    JwxtKeyValueRow("开课单位", item.department)
                                    JwxtKeyValueRow("人数 / 总学时 / 分组", listOf(item.studentCount, item.totalHours, item.groupName).filter { it.isNotBlank() }.joinToString(" · "))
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
