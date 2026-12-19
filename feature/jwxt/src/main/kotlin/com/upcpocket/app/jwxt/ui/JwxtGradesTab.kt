package com.upcpocket.app.jwxt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.jwxt.data.JwxtGradeItem
import com.upcpocket.app.jwxt.data.JwxtGradesResult
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtUiState
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.GlassModalBottomSheet
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.MetricTile
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.StatusPill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JwxtGradesTab(
    state: JwxtUiState,
    service: JwxtService,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    val loadedGrades = (state.grades as? JwxtLoadState.Loaded)?.data
        ?: (state.grades as? JwxtLoadState.Failed)?.retained

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (loadedGrades != null) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    JwxtAdaptiveOptionFilter(
                        label = "开课学期",
                        options = loadedGrades.terms,
                        selectedValue = loadedGrades.selectedTerm,
                        onSelect = { term -> service.loadGrades(term = term, displayMode = loadedGrades.selectedDisplayMode) },
                    )
                    JwxtAdaptiveOptionFilter(
                        label = "显示方式",
                        options = loadedGrades.displayModes,
                        selectedValue = loadedGrades.selectedDisplayMode,
                        onSelect = { mode -> service.loadGrades(term = loadedGrades.selectedTerm, displayMode = mode) },
                    )
                }
            }
        }

        JwxtLoadStateHost(
            state = state.grades,
            emptyTitle = "当前筛选无成绩记录",
            emptySubtitle = "教务系统返回明确空表（未查询到数据）",
            onRetry = {
                service.loadGrades(
                    term = loadedGrades?.selectedTerm,
                    displayMode = loadedGrades?.selectedDisplayMode,
                )
            },
            onOpenAccountSettings = onOpenAccountSettings,
            onOpenOfficialPage = onOpenOfficialPage,
            isEmpty = { it.isExplicitEmpty || it.items.isEmpty() },
        ) { result ->
            GradesOfficialSummaryCard(result)
            SectionHeader(
                title = "课程成绩（${result.items.size} 门）",
                actionLabel = "刷新",
                onAction = {
                    service.loadGrades(
                        term = result.selectedTerm,
                        displayMode = result.selectedDisplayMode,
                    )
                },
            )
            result.items.forEach { item ->
                GradeCourseCard(
                    item = item,
                    onOpenDetail = {
                        item.detailParams?.let { params ->
                            service.loadGradeDetail(item.courseName, params)
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    key(state.owner, state.identityVerified, state.accountBlocked, state.accountRestoring) {
        CampusRetainedWindow(state.gradeDetailCourseName?.let { it to state.gradeDetail }) { (courseName, detailState), visible ->
            GlassModalBottomSheet(
                onDismissRequest = service::dismissGradeDetail,
                visible = visible,
                useGlass = false,
                skipPartiallyExpanded = false,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "$courseName · 平时/期末明细",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    when (detailState) {
                        JwxtLoadState.Idle,
                        JwxtLoadState.Loading,
                        -> {
                            Text("正在读取平时成绩明细…", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is JwxtLoadState.Failed -> {
                            Text(
                                text = detailState.failure.displayMessage(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        is JwxtLoadState.Loaded -> {
                            if (detailState.data.isExplicitEmpty || detailState.data.items.isEmpty()) {
                                Text(
                                    text = "教务系统未返回该课程的平时/期中/期末拆分明细（可能为非百分制或未公开拆分项）。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                detailState.data.items.forEach { row ->
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            JwxtKeyValueRow("平时成绩", formatScoreRatio(row.usualScore, row.usualRatio))
                                            JwxtKeyValueRow("期中成绩", formatScoreRatio(row.midtermScore, row.midtermRatio))
                                            JwxtKeyValueRow("期末成绩", formatScoreRatio(row.finalScore, row.finalRatio))
                                            JwxtKeyValueRow("总成绩", row.totalScore.ifBlank { "—" })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    CampusOutlinedButton(
                        onClick = service::dismissGradeDetail,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("关闭")
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GradesOfficialSummaryCard(result: JwxtGradesResult) {
    val modeLabel = sanitizeJwxtOptionLabel(
        result.displayModes.firstOrNull { it.value == result.selectedDisplayMode }?.label
            ?: result.selectedDisplayMode,
        "显示方式",
    )
    val termLabel = sanitizeJwxtOptionLabel(
        result.terms.firstOrNull { it.value == result.selectedTerm }?.label.orEmpty(),
        "开课学期",
    )
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "学校官方统计指标",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(end = 8.dp),
                )
                StatusPill(text = "$termLabel · $modeLabel")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    label = "平均学分绩点",
                    value = result.averageGpa ?: "未返回",
                    modifier = Modifier.weight(1f),
                    nested = true,
                )
                MetricTile(
                    label = "学分绩",
                    value = result.creditWeightedScore ?: "未返回",
                    modifier = Modifier.weight(1f),
                    nested = true,
                )
            }
            Text(
                text = "数值直接读取教务当前筛选结果页返回口径，与应用内移动成绩估算各自独立。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GradeCourseCard(
    item: JwxtGradeItem,
    onOpenDetail: () -> Unit,
) {
    GlassCard(
        onClick = if (item.detailParams != null) onOpenDetail else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = item.courseName.ifBlank { item.courseCode },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = listOf(item.term, item.courseCode, "学分 ${item.credits}", "绩点 ${item.gpa.ifBlank { "—" }}")
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(text = item.score.ifBlank { "—" })
            }
            JwxtTagRow(
                tags = listOfNotNull(
                    item.courseAttribute.takeIf { it.isNotBlank() },
                    item.courseNature.takeIf { it.isNotBlank() },
                    item.examNature.takeIf { it.isNotBlank() },
                    item.scoreMark.takeIf { it.isNotBlank() },
                    item.retakeTerm.takeIf { it.isNotBlank() }?.let { "补重:$it" },
                    item.generalCategory.takeIf { it.isNotBlank() }?.let { "通选:$it" },
                    if (item.detailParams != null) "点击查平时明细" else null,
                ),
            )
        }
    }
}

private fun formatScoreRatio(score: String, ratio: String): String {
    if (score.isBlank() && ratio.isBlank()) return "无"
    if (ratio.isBlank()) return score
    return "$score（占比 $ratio）"
}
