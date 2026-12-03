package com.upcpocket.app.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.glassHighlight
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.upcpocket.app.ui.components.GlassTopAppBar as TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.upcpocket.app.domain.FocusHeatmap
import com.upcpocket.app.domain.FocusStats
import com.upcpocket.app.domain.FocusSummary
import com.upcpocket.app.domain.FocusTotals
import com.upcpocket.app.domain.TagTotal
import com.upcpocket.app.focus.FocusService
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.ChartBarItem
import com.upcpocket.app.ui.components.DailyBarChart
import com.upcpocket.app.ui.components.currentCampusSummarySourceId
import com.upcpocket.app.ui.components.campusSharedSurface
import com.upcpocket.app.ui.components.campusSharedContent
import com.upcpocket.app.ui.components.campusSharedTitle
import com.upcpocket.app.ui.components.campusSharedTitleFocus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusStatsScreen(
    service: FocusService,
    onBack: () -> Unit,
) {
    val factory = remember(service) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                FocusStatsViewModel(service) as T
        }
    }
    val vm: FocusStatsViewModel = viewModel(factory = factory)
    val records by vm.records.collectAsStateWithLifecycle()
    val today = remember { FocusStats.dayKey(System.currentTimeMillis()) }
    val summary = remember(records, today) {
        FocusStats.summarize(records, System.currentTimeMillis())
    }
    val secondsByDay = remember(records) { FocusStats.secondsByDay(records) }
    val streak = remember(secondsByDay, today) { FocusHeatmap.streak(secondsByDay, today) }

    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    val summarySource = currentCampusSummarySourceId()
    val active = LocalPluginPageActive.current

    Scaffold(
        modifier = if (summarySource == "focus:timer-ring") Modifier.campusSharedSurface(guardInput = true) else Modifier,
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Text(
                        "学习统计",
                        (if (summarySource == "focus:timer-ring") Modifier.campusSharedTitle("学习统计") else Modifier)
                            .campusSharedTitleFocus(active = active),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (summarySource == "focus:timer-ring") Modifier.campusSharedContent(guardInput = true) else Modifier)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            OverviewCard(summary, streak)

            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "打卡热力图",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    FocusHeatmap(
                        secondsByDay = secondsByDay,
                        today = today,
                        selectedDay = selectedDay,
                        onDayClick = { day ->
                            selectedDay = if (selectedDay == day) null else day
                        },
                        modifier = Modifier.padding(start = 12.dp),
                    )
                    SelectedDayLine(selectedDay, secondsByDay)
                    HeatmapLegend(Modifier.padding(horizontal = 16.dp))
                }
            }

            PeriodCard(summary)

            WeeklyTrendCard(
                secondsByDay = secondsByDay,
                today = today,
                selectedDay = selectedDay,
                onSelectDay = { day -> selectedDay = if (selectedDay == day) null else day },
            )

            TagCard(summary.perTag)

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OverviewCard(summary: FocusSummary, streak: Int) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth()) {
                BigStat(
                    label = "累计专注",
                    value = FocusStats.humanDuration(summary.allTime.seconds),
                    modifier = Modifier.weight(1f),
                )
                BigStat(
                    label = "累计番茄",
                    value = "${summary.allTime.sessions} 个",
                    modifier = Modifier.weight(1f),
                )
                BigStat(
                    label = "连续打卡",
                    value = if (streak > 0) "$streak 天" else "—",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BigStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SelectedDayLine(day: LocalDate?, secondsByDay: Map<LocalDate, Int>) {
    if (day == null) return
    val weekday = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
    val fmt = DateTimeFormatter.ofPattern("M月d日")
    val seconds = secondsByDay[day] ?: 0
    Text(
        text = "${day.format(fmt)} $weekday · ${FocusStats.humanDuration(seconds)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun PeriodCard(summary: FocusSummary) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "统计",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            PeriodRow("今天", summary.today)
            PeriodRow("本周", summary.week)
            PeriodRow("本月", summary.month)
            PeriodRow("本年", summary.year)
            PeriodRow("累计", summary.allTime)
        }
    }
}

@Composable
private fun PeriodRow(label: String, totals: FocusTotals) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(48.dp))
        Text(
            text = FocusStats.humanDuration(totals.seconds),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${totals.sessions} 个番茄",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TagCard(perTag: List<TagTotal>) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "按标签",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (perTag.isEmpty()) {
                Text(
                    text = "还没有记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            val max = perTag.maxOf { it.totals.seconds }.coerceAtLeast(1)
            perTag.forEach { tag ->
                TagRow(tag, max)
            }
        }
    }
}

@Composable
private fun TagRow(tag: TagTotal, maxSeconds: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tag.tagName,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${FocusStats.humanDuration(tag.totals.seconds)} · ${tag.totals.sessions} 个",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 用纯色条代替进度条：一眼比长短，不用读数
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .glassHighlight(RoundedCornerShape(3.dp)),
        ) {
            val ratio = tag.totals.seconds.toFloat() / maxSeconds.toFloat()
            Box(
                Modifier
                    .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .glassHighlight(RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun WeeklyTrendCard(
    secondsByDay: Map<LocalDate, Int>,
    today: LocalDate,
    selectedDay: LocalDate?,
    onSelectDay: (LocalDate) -> Unit,
) {
    val days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    val selectedIdx = selectedDay?.let { days.indexOf(it).takeIf { idx -> idx >= 0 } }
    val labelFmt = remember { DateTimeFormatter.ofPattern("M/d") }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "近 7 天趋势",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                val weekSeconds = days.sumOf { secondsByDay[it] ?: 0 }
                Text(
                    text = "7 日共 ${FocusStats.humanDuration(weekSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DailyBarChart(
                bars = days.map { day ->
                    val secs = secondsByDay[day] ?: 0
                    val mins = secs / 60
                    val valueLabel = when {
                        secs <= 0 -> "0"
                        mins >= 60 -> "${mins / 60}h"
                        else -> "${mins}m"
                    }
                    ChartBarItem(
                        label = if (day == today) "今天" else day.format(labelFmt),
                        value = secs.toFloat(),
                        valueLabel = valueLabel,
                        highlighted = day == today,
                    )
                },
                selectedIndex = selectedIdx,
                sharedPlot = days.any { (secondsByDay[it] ?: 0) > 0 },
                onSelect = { idx -> days.getOrNull(idx)?.let(onSelectDay) },
            )
        }
    }
}
