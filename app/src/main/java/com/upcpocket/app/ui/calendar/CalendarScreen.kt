package com.upcpocket.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.CampusFilterChip as FilterChip
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.horizontalScrollEdgeFade
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.rememberGlassSnackbarBackdrop
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

private val firstMonth = YearMonth.of(2026, 9)
private val lastMonth = YearMonth.of(2027, 8)
private const val OFFICIAL_ARTICLE = "https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm"
private const val OFFICIAL_LIST = "https://jwc.upc.edu.cn/603/list.htm"
private val weekdays = listOf("日", "一", "二", "三", "四", "五", "六")
private fun pageOf(date: LocalDate) = ChronoUnit.MONTHS.between(firstMonth, YearMonth.from(date)).toInt().coerceIn(0, 11)
private fun termName(data: CalendarData, date: LocalDate): String = data.term(date)?.let { term ->
    "${term.title} · 第 ${term.week(date)} 周"
} ?: "不在校历阶段内"
private fun eventStatus(event: CalendarEvent, today: LocalDate): String = when {
    today < event.start -> "还有 ${ChronoUnit.DAYS.between(today, event.start)} 天"
    today <= event.end -> "进行中"
    else -> "已结束"
}

/** The bundled official calendar is available even when the assistant plugin is disabled. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val data = remember(context) { runCatching { loadCalendar(context.applicationContext) }.getOrNull() }
    val uri = LocalUriHandler.current
    val snackbar = remember { SnackbarHostState() }
    val snackbarBackdrop = rememberGlassSnackbarBackdrop()
    val scope = rememberCoroutineScope()
    fun showMessage(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }
    fun openOfficial(url: String) {
        try { uri.openUri(url) } catch (_: Exception) { showMessage("无法打开浏览器，请稍后重试") }
    }
    val today = remember { LocalDate.now(ZoneId.of("Asia/Shanghai")) }
    var selected by rememberSaveable { mutableStateOf(today.coerceIn(firstMonth.atDay(1), lastMonth.atEndOfMonth()).toString()) }
    val selectedDate = LocalDate.parse(selected)
    val pager = rememberPagerState(initialPage = pageOf(selectedDate), pageCount = { 12 })
    var group by rememberSaveable { mutableStateOf(when { today < LocalDate.of(2026, 12, 1) -> "first"; today <= LocalDate.of(2027, 6, 26) -> "second"; else -> "all" }) }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    var scheduleOpen by rememberSaveable { mutableStateOf(false) }
    fun goTo(date: LocalDate) {
        val target = date.coerceIn(firstMonth.atDay(1), lastMonth.atEndOfMonth())
        selected = target.toString()
        scope.launch { pager.animateScrollToPage(pageOf(target)) }
    }
    LodyGlassScaffold(
        snackbarHost = { GlassSnackbarHost(snackbar, backdrop = snackbarBackdrop) },
        topBar = {
        CampusTopAppBar(title = { Text("校历") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
        }, actions = {
            TextButton(onClick = { if (today in firstMonth.atDay(1)..lastMonth.atEndOfMonth()) goTo(today) else showMessage("今天不在本学年校历范围内") }) { Text("今") }
            TextButton(onClick = { openOfficial(OFFICIAL_ARTICLE) }) { Text("官方原文") }
        })
    }) { padding ->
        if (data == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("校历数据暂不可用") }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                        val month = firstMonth.plusMonths(pager.currentPage.toLong())
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${month.year}年 ${month.monthValue}月", style = MaterialTheme.typography.headlineMedium)
                                val monthTerm = data.term(month.atDay(1)) ?: data.terms.firstOrNull { YearMonth.from(it.start) == month }
                                Text("${data.academicYear} · ${monthTerm?.title ?: "校历"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } }, enabled = pager.currentPage > 0) { Text("‹ 上月") }
                            TextButton(onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(11)) } }, enabled = pager.currentPage < 11) { Text("下月 ›") }
                        }
                        if (today !in firstMonth.atDay(1)..lastMonth.atEndOfMonth()) Text("今天不在本学年校历范围内，显示最近的校历月份。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val termRowScroll = rememberScrollState()
                        Row(
                            Modifier.fillMaxWidth().horizontalScrollEdgeFade(termRowScroll).horizontalScroll(termRowScroll),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            data.terms.forEach { term -> FilterChip(selected = selectedDate in term.start..term.end, onClick = { goTo(term.start) }, label = { Text(term.shortTitle) }) }
                        }
                        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { page ->
                            val pageMonth = firstMonth.plusMonths(page.toLong())
                            MonthGrid(data, pageMonth, selectedDate, today, onDate = { date -> goTo(date) })
                        }
                        LaunchedEffect(pager.settledPage) {
                            val visibleMonth = firstMonth.plusMonths(pager.settledPage.toLong())
                            if (YearMonth.from(LocalDate.parse(selected)) != visibleMonth) selected = visibleMonth.atDay(1).toString()
                        }
                    }
                }
                item { GlassCard(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 · 星期${weekdays[selectedDate.dayOfWeek.value % 7]}", style = MaterialTheme.typography.titleLarge)
                    Text(termName(data, selectedDate), color = MaterialTheme.colorScheme.primary)
                    val events = data.events(selectedDate).filter { it.category != "term" }
                    if (events.isEmpty()) Text(when (data.term(selectedDate)?.kind) {
                        "vacation" -> "假期阶段，具体安排以学校通知为准"
                        "short_term" -> "夏季小学期（个人安排以学校通知为准）"
                        "semester" -> "正常教学周（个人排课以课表和学校通知为准）"
                        else -> "该日期不在校历阶段内，请以学校通知为准"
                    }) else events.forEach { event ->
                        val eventTerm = data.terms.firstOrNull { it.id == event.termId }
                        val differentTerm = eventTerm != null && eventTerm.id != data.term(selectedDate)?.id
                        val details = listOfNotNull(
                            event.audience.takeIf { it.isNotBlank() },
                            eventTerm?.takeIf { differentTerm }?.let { "所属${it.title}" },
                        ).joinToString(" · ")
                        CalendarEventBox(event, details)
                    }
                    data.events.filter { it.milestone && it.start > selectedDate }.minByOrNull { it.start }?.let {
                        Text("距${it.title}还有 ${ChronoUnit.DAYS.between(selectedDate, it.start)} 天", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } } }
                item { GlassCard(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { Column(
                    Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("新学期关键时间节点", style = MaterialTheme.typography.titleMedium)
                    if (group == "second" && today >= LocalDate.of(2026, 12, 1) && today < LocalDate.of(2027, 1, 17)) {
                        data.milestones("first").filter { it.start >= today }.takeLast(2).forEach { event ->
                            CalendarEventBox(
                                event = event,
                                details = "${event.start} · ${eventStatus(event, today)}",
                                title = "即将到来：${event.title}",
                                onClick = { goTo(event.start) },
                            )
                        }
                    }
                    val groupRowScroll = rememberScrollState()
                    Row(
                        Modifier.horizontalScrollEdgeFade(groupRowScroll).horizontalScroll(groupRowScroll),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("second" to "新学期（第二学期）", "first" to "第一学期", "all" to "全学年").forEach { (id, label) -> FilterChip(selected = group == id, onClick = { group = id }, label = { Text(label) }) }
                    }
                    val nodes = (data.milestones(group) + if (group == "second" && today >= LocalDate.of(2026, 12, 1) && today <= LocalDate.of(2027, 2, 20)) data.milestones("winter").filter { it.end >= today } else emptyList()).distinct().sortedBy { it.start }
                    nodes.forEach { event ->
                        val eventTerm = data.terms.firstOrNull { it.id == event.termId }
                        val actualTerm = data.term(event.start)
                        val week = termName(data, event.start)
                        val timing = if (eventTerm != null && eventTerm.id != actualTerm?.id) {
                            "所属${eventTerm.title} · 实际$week"
                        } else week
                        val range = if (event.end != event.start) "${event.start} ～ ${event.end}" else event.start.toString()
                        CalendarEventBox(event, "$range · $timing · ${eventStatus(event, today)}", onClick = { goTo(event.start) })
                    }
                } } }
                item { GlassCard(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    TextButton(onClick = { detailsOpen = !detailsOpen }) { Text("官方注意事项 ${if (detailsOpen) "▾" else "▸"}") }
                    if (detailsOpen) data.notes.forEach { Text(it.text, Modifier.padding(vertical = 4.dp)) }
                    TextButton(onClick = { scheduleOpen = !scheduleOpen }) { Text("上课作息时间表 ${if (scheduleOpen) "▾" else "▸"}") }
                    if (scheduleOpen) data.schedule.forEach { Text("${it.session} · 第 ${it.period} 节  ${it.start}～${it.end}") }
                    Text("来源：教务处，发布于 ${data.publishedAt}。个人排课以课表和学校通知为准。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { openOfficial(OFFICIAL_ARTICLE) }) { Text("教务处 2026–2027 原文") }
                        TextButton(onClick = { openOfficial(OFFICIAL_LIST) }) { Text("历年校历栏目") }
                    }
                } } }
            }
        }
    }
}

@Composable
private fun calendarEventColors(event: CalendarEvent?) = with(MaterialTheme.colorScheme) {
    when {
        event?.category == "exam" -> tertiaryContainer to onTertiaryContainer
        event?.suspendClasses == true -> errorContainer to onErrorContainer
        event == null || event.category in setOf("holiday", "vacation") -> secondaryContainer to onSecondaryContainer
        event.category in setOf("orientation", "training", "short_term") -> tertiaryContainer to onTertiaryContainer
        else -> primaryContainer to onPrimaryContainer
    }
}

@Composable
private fun CalendarEventBox(
    event: CalendarEvent,
    details: String,
    title: String = event.title,
    onClick: (() -> Unit)? = null,
) {
    val (background, foreground) = calendarEventColors(event)
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.semantics(mergeDescendants = true) {},
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title + if (event.suspendClasses) " · 全校停课" else "", style = MaterialTheme.typography.titleSmall, color = foreground)
        if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall, color = foreground)
    }
}

@Composable
private fun MonthGrid(data: CalendarData, month: YearMonth, selected: LocalDate, today: LocalDate, onDate: (LocalDate) -> Unit) {
    val first = month.atDay(1)
    val firstColumn = first.dayOfWeek.value % 7
    val gridStart = first.minusDays(firstColumn.toLong())
    val rows = (firstColumn + month.lengthOfMonth() + 6) / 7
    val typography = MaterialTheme.typography
    val columnGap = 2.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val weekWidth = with(density) { (typography.labelSmall.fontSize.toDp() * 2.5f + 4.dp).coerceAtLeast(36.dp) }
        val dayWidth = (maxWidth - weekWidth - columnGap * 7) / 7
        val showMarkerLabel = with(density) {
            dayWidth >= typography.bodyMedium.lineHeight.toDp() + typography.labelSmall.lineHeight.toDp() + 2.dp
        }
        val markerHeight = if (showMarkerLabel) with(density) { typography.labelSmall.lineHeight.toDp() } else 5.dp

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(columnGap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(columnGap), verticalAlignment = Alignment.CenterVertically) {
                Text("周", Modifier.width(weekWidth), textAlign = TextAlign.Center, style = typography.labelSmall)
                weekdays.forEachIndexed { index, name ->
                    Text(
                        name, Modifier.weight(1f), textAlign = TextAlign.Center,
                        color = if (index == 0 || index == 6) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        style = typography.labelMedium,
                    )
                }
            }
            repeat(rows) { row ->
                val weekStart = gridStart.plusDays((row * 7).toLong())
                val week = calendarWeekLabel(data.term(weekStart), weekStart, data.events(weekStart).any { it.category == "exam" })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(columnGap), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        week, Modifier.width(weekWidth), textAlign = TextAlign.Center, style = typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    repeat(7) { day ->
                        val date = weekStart.plusDays(day.toLong())
                        CalendarDayCell(
                            date = date,
                            selected = date == selected,
                            today = date == today,
                            inMonth = YearMonth.from(date) == month,
                            term = data.term(date),
                            events = data.events(date).filter { it.category != "term" },
                            showMarkerLabel = showMarkerLabel,
                            markerHeight = markerHeight,
                            onDate = { onDate(date) },
                            modifier = Modifier.weight(1f).aspectRatio(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    selected: Boolean,
    today: Boolean,
    inMonth: Boolean,
    term: CalendarTerm?,
    events: List<CalendarEvent>,
    showMarkerLabel: Boolean,
    markerHeight: Dp,
    onDate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val marker = events.firstOrNull { it.category == "exam" }
        ?: events.firstOrNull { it.category == "holiday" || it.category == "sports" }
        ?: events.firstOrNull { it.start == date && it.shortLabel.isNotBlank() }
    val markerLabel = marker?.let { it.shortLabel.ifBlank { it.title } }
        ?: if (term?.kind == "vacation") "假" else null
    val (markerBackground, markerForeground) = calendarEventColors(marker)
    val background = when {
        today -> colors.primary
        selected -> colors.primaryContainer
        !inMonth -> colors.surfaceContainerLowest
        else -> colors.surfaceContainer
    }
    val foreground = when {
        today -> colors.onPrimary
        selected -> colors.onPrimaryContainer
        !inMonth -> colors.onSurfaceVariant
        date.dayOfWeek.value % 7 in listOf(0, 6) -> colors.primary
        else -> colors.onSurface
    }
    val description = buildList {
        add("${date.year}年${date.monthValue}月${date.dayOfMonth}日")
        if (today) add("今天")
        events.forEach { add(it.title + if (it.suspendClasses) " · 全校停课" else "") }
        if (events.isEmpty() && term?.kind == "vacation") add(term.title)
    }.joinToString("，")
    Column(
        modifier
            .clip(shape)
            .background(background)
            .then(if (selected && !today) Modifier.border(1.dp, colors.primary, shape) else Modifier)
            .selectable(selected = selected, role = Role.Button, onClick = onDate)
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            date.dayOfMonth.toString(), Modifier.clearAndSetSemantics {},
            color = foreground, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
        )
        Box(
            Modifier.fillMaxWidth().height(markerHeight).padding(horizontal = 2.dp).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (markerLabel != null) {
                if (showMarkerLabel) {
                    val markerShape = RoundedCornerShape(4.dp)
                    Text(
                        markerLabel,
                        Modifier.background(markerBackground, markerShape)
                            .border(1.dp, markerForeground.copy(alpha = .30f), markerShape)
                            .padding(horizontal = 3.dp),
                        color = markerForeground, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Box(Modifier.size(4.dp).background(markerForeground, RoundedCornerShape(50)))
                }
            }
        }
    }
}
