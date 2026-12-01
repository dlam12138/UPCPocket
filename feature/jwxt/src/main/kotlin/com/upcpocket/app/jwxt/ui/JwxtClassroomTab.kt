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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.jwxt.data.JwxtClassroomData
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtOption
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.StatusPill

@Composable
internal fun JwxtClassroomTab(
    state: JwxtClassroomData,
    service: JwxtService,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    var selectedWeekdayIdx by rememberSaveable { mutableIntStateOf(0) }
    var weekFilter by rememberSaveable { mutableStateOf("") }
    var sectionStart by rememberSaveable { mutableStateOf("") }
    var sectionEnd by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusPill(
                    text = "非空闲教室提示",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    text = "仅展示教务排课情况，排课网格空白不代表教室空闲；查找实时空闲教室请使用『空闲教室』功能。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (state.metaLoading) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("正在读取教室排课筛选条件…", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        } else if (state.metaFailure != null && state.meta == null) {
            JwxtFailureCard(
                failure = state.metaFailure,
                onRetry = service::loadClassroomMeta,
                onOpenAccountSettings = onOpenAccountSettings,
                onOpenOfficialPage = onOpenOfficialPage,
            )
        } else {
            val meta = state.meta
            if (meta != null) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        JwxtOptionRow(
                            label = "学年学期",
                            options = meta.terms,
                            selectedValue = meta.selectedTerm,
                            onSelect = { term ->
                                service.selectClassroomPeriodMode(term, meta.selectedPeriodMode)
                            },
                        )
                        JwxtOptionRow(
                            label = "节次模式",
                            options = meta.periodModes,
                            selectedValue = meta.selectedPeriodMode,
                            onSelect = { mode ->
                                service.selectClassroomPeriodMode(meta.selectedTerm, mode)
                            },
                        )
                        JwxtOptionRow(
                            label = "校区",
                            options = meta.campuses,
                            selectedValue = meta.selectedCampus,
                            onSelect = service::selectClassroomCampus,
                        )
                        if (state.buildingsLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        JwxtOptionRow(
                            label = "教学楼（AJAX 联动）",
                            options = meta.buildings,
                            selectedValue = meta.selectedBuilding,
                            onSelect = { building ->
                                service.queryClassroomGrid(
                                    term = meta.selectedTerm,
                                    periodMode = meta.selectedPeriodMode,
                                    campus = meta.selectedCampus,
                                    building = building,
                                    weekStart = weekFilter,
                                    weekEnd = weekFilter,
                                    sectionStart = sectionStart,
                                    sectionEnd = sectionEnd,
                                )
                            },
                        )
                        val weekOptions = listOf(JwxtOption("", "整学期")) +
                            (1..20).map { JwxtOption(it.toString(), "第${it}周") }
                        JwxtOptionRow(
                            label = "周次筛选",
                            options = weekOptions,
                            selectedValue = weekFilter,
                            onSelect = { weekFilter = it },
                        )
                        val sectionOptions = listOf(JwxtOption("", "全部节次")) +
                            (1..meta.maxSectionCount).map { JwxtOption(it.toString(), "第${it}节") }
                        JwxtOptionRow(
                            label = "起始节次",
                            options = sectionOptions,
                            selectedValue = sectionStart,
                            onSelect = {
                                sectionStart = it
                                if (sectionEnd.isEmpty() || (it.isNotEmpty() && sectionEnd.toInt() < it.toInt())) {
                                    sectionEnd = it
                                }
                            },
                        )
                        CampusButton(
                            enabled = meta.selectedBuilding.isNotBlank() && state.grid !is JwxtLoadState.Loading,
                            onClick = {
                                service.queryClassroomGrid(
                                    term = meta.selectedTerm,
                                    periodMode = meta.selectedPeriodMode,
                                    campus = meta.selectedCampus,
                                    building = meta.selectedBuilding,
                                    weekStart = weekFilter,
                                    weekEnd = weekFilter,
                                    sectionStart = sectionStart,
                                    sectionEnd = sectionEnd,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("查询教室排课表")
                        }
                    }
                }
            }
        }

        JwxtLoadStateHost(
            state = state.grid,
            emptyTitle = "当前条件下暂无排课记录",
            emptySubtitle = "请注意：未见排课不代表场地实时空闲",
            onRetry = {
                val meta = state.meta
                if (meta != null) {
                    service.queryClassroomGrid(
                        term = meta.selectedTerm,
                        periodMode = meta.selectedPeriodMode,
                        campus = meta.selectedCampus,
                        building = meta.selectedBuilding,
                        weekStart = weekFilter,
                        weekEnd = weekFilter,
                        sectionStart = sectionStart,
                        sectionEnd = sectionEnd,
                    )
                } else {
                    service.loadClassroomMeta()
                }
            },
            onOpenAccountSettings = onOpenAccountSettings,
            onOpenOfficialPage = onOpenOfficialPage,
            isEmpty = { it.isExplicitEmpty || it.rows.isEmpty() },
        ) { grid ->
            val headers = grid.weekdayHeaders
            val clampedDay = selectedWeekdayIdx.coerceIn(0, (headers.size - 1).coerceAtLeast(0))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                headers.forEachIndexed { idx, label ->
                    CampusFilterChip(
                        selected = idx == clampedDay,
                        onClick = { selectedWeekdayIdx = idx },
                        label = { Text(label.replace("星期", "周"), maxLines = 1) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            SectionHeader(title = "${headers.getOrNull(clampedDay).orEmpty()} 教室排课（${grid.rows.size} 间）")
            grid.rows.forEach { roomRow ->
                val blocks = roomRow.dayCells.getOrNull(clampedDay).orEmpty()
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
                                text = roomRow.roomName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            StatusPill(text = if (blocks.isEmpty()) "当天网格无记录" else "${blocks.size} 项排课")
                        }
                        blocks.forEach { block ->
                            Text(
                                text = listOf(block.courseName, block.weeksAndSections, block.teacher)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
