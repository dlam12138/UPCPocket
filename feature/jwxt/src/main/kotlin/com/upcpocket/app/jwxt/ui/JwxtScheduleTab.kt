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
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.jwxt.data.JwxtScheduleData
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.StatusPill

@Composable
internal fun JwxtScheduleTab(
    state: JwxtScheduleData,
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
    var selectedDayIndex by rememberSaveable { mutableIntStateOf(0) }

    val pageActive = LocalPluginPageActive.current
    LaunchedEffect(tabIndex, pageActive) {
        if (!pageActive) return@LaunchedEffect
        when (tabIndex) {
            0 -> if (state.timetable is JwxtLoadState.Idle) service.loadTimetable()
            1 -> if (state.calendar is JwxtLoadState.Idle) service.loadCalendar()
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
            tabs = listOf("学期理论课表", "教学周历"),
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
                val loaded = (state.timetable as? JwxtLoadState.Loaded)?.data
                    ?: (state.timetable as? JwxtLoadState.Failed)?.retained
                if (loaded != null) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            JwxtAdaptiveOptionFilter(
                                label = "学年学期",
                                options = loaded.terms,
                                selectedValue = loaded.selectedTerm,
                                onSelect = { term -> service.loadTimetable(term = term, week = loaded.selectedWeek) },
                            )
                            JwxtAdaptiveOptionFilter(
                                label = "教学周",
                                options = loaded.weeks,
                                selectedValue = loaded.selectedWeek,
                                onSelect = { week -> service.loadTimetable(term = loaded.selectedTerm, week = week) },
                            )
                        }
                    }
                }
                JwxtLoadStateHost(
                    state = state.timetable,
                    emptyTitle = "当前学期/周次无排课",
                    onRetry = { service.loadTimetable(loaded?.selectedTerm, loaded?.selectedWeek) },
                    onOpenAccountSettings = onOpenAccountSettings,
                    onOpenOfficialPage = onOpenOfficialPage,
                    isEmpty = { it.isExplicitEmpty },
                ) { timetable ->
                    val headers = timetable.weekdayHeaders
                    val clampedDay = selectedDayIndex.coerceIn(0, (headers.size - 1).coerceAtLeast(0))
                    JwxtWeekdaySelector(
                        headers = headers,
                        selectedIndex = clampedDay,
                        onSelect = { selectedDayIndex = it },
                    )

                    val dayEntries = timetable.gridRows.mapNotNull { row ->
                        val blocks = row.dayCells.getOrNull(clampedDay).orEmpty()
                        if (blocks.isEmpty()) null else row.sectionLabel to blocks
                    }
                    if (dayEntries.isEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "${headers.getOrNull(clampedDay).orEmpty()} 暂无课程块",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        dayEntries.forEach { (sectionLabel, blocks) ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusPill(text = sectionLabel)
                                    blocks.forEach { block ->
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = block.courseName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (block.isExperiment) StatusPill(text = "实验")
                                            }
                                            if (block.weeksAndSections.isNotBlank()) {
                                                Text(block.weeksAndSections, style = MaterialTheme.typography.bodySmall)
                                            }
                                            if (block.classroom.isNotBlank() || block.teacher.isNotBlank()) {
                                                Text(
                                                    text = listOf(block.classroom, block.teacher)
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
                        }
                    }

                    if (timetable.unscheduledCourses.isNotEmpty()) {
                        SectionHeader(title = "无课表课程（${timetable.unscheduledCourses.size}）")
                        timetable.unscheduledCourses.forEach { item ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(item.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        listOf(item.courseCode, item.teacher, item.className, item.courseNature)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (timetable.scheduledCourses.isNotEmpty()) {
                        SectionHeader(title = "有课表课程明细（${timetable.scheduledCourses.size}）")
                        timetable.scheduledCourses.forEach { item ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(item.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        listOf(item.courseCode, item.teacher, item.className, item.enrollmentInfo)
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
            } else {
                val loadedCal = (state.calendar as? JwxtLoadState.Loaded)?.data
                    ?: (state.calendar as? JwxtLoadState.Failed)?.retained
                if (loadedCal != null) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            JwxtAdaptiveOptionFilter(
                                label = "学年学期",
                                options = loadedCal.terms,
                                selectedValue = loadedCal.selectedTerm,
                                onSelect = { term -> service.loadCalendar(term) },
                            )
                        }
                    }
                }
                JwxtLoadStateHost(
                    state = state.calendar,
                    emptyTitle = "暂无教学周历",
                    onRetry = { service.loadCalendar(loadedCal?.selectedTerm) },
                    onOpenAccountSettings = onOpenAccountSettings,
                    onOpenOfficialPage = onOpenOfficialPage,
                    isEmpty = { it.isExplicitEmpty || it.rows.isEmpty() },
                ) { calendar ->
                    calendar.rows.forEach { row ->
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
                                        text = "第 ${row.weekNumber} 周",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (row.isCurrentWeek) StatusPill(text = "当前教学周")
                                }
                                val rangeText = "${row.dayDates.firstOrNull().orEmpty()} ~ ${row.dayDates.lastOrNull().orEmpty()}"
                                Text(
                                    text = "周日–周六：$rangeText",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = calendar.weekdayHeaders.zip(row.dayDates) { h, d -> "$h:$d" }.joinToString("  "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (row.remark.isNotBlank()) {
                                    Text(
                                        text = "备注：${row.remark}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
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
