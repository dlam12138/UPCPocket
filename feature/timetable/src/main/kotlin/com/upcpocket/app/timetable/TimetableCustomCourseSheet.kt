package com.upcpocket.app.timetable

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassDropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem
import com.upcpocket.app.ui.components.GlassModalBottomSheet
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.StatusPill

private val PERIOD_PRESETS = listOf(1 to 2, 3 to 4, 5 to 6, 7 to 8, 9 to 10, 11 to 12)
private val WEEKDAY_OPTIONS = listOf(1 to "周一", 2 to "周二", 3 to "周三", 4 to "周四", 5 to "周五", 6 to "周六", 7 to "周日")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TimetableCustomCourseSheet(
    visible: Boolean,
    editing: CustomTimetableCourse?,
    availableTerms: List<TimetableTerm>,
    initialTerm: TimetableTerm?,
    initialWeek: Int?,
    onSave: (CustomTimetableCourseDraft) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val terms = availableTerms.ifEmpty { UpcBuiltInTimetableTerms.DEFAULT }
    val defaultTerm = remember(editing, terms, initialTerm) {
        editing?.let { edit -> terms.firstOrNull { it.year == edit.termYear && it.term == edit.term } }
            ?: initialTerm?.takeIf { init -> terms.any { it.year == init.year && it.term == init.term } }
            ?: terms.first()
    }
    var courseName by remember(visible, editing?.id) { mutableStateOf(editing?.courseName.orEmpty()) }
    var selectedTermKey by remember(visible, editing?.id, defaultTerm) {
        mutableStateOf(defaultTerm.year to defaultTerm.term)
    }
    val selectedTerm = terms.firstOrNull { (it.year to it.term) == selectedTermKey } ?: defaultTerm
    var weekday by remember(visible, editing?.id) { mutableIntStateOf(editing?.weekday ?: 1) }
    var startPeriod by remember(visible, editing?.id) { mutableIntStateOf(editing?.startPeriod ?: 1) }
    var endPeriod by remember(visible, editing?.id) { mutableIntStateOf(editing?.endPeriod ?: 2) }
    var selectedWeeks by remember(visible, editing?.id, selectedTerm) {
        mutableStateOf(
            editing?.weeks?.filter { it in 1..selectedTerm.totalWeeks }?.toSet()
                ?: (1..selectedTerm.totalWeeks).toSet(),
        )
    }
    var teacher by remember(visible, editing?.id) { mutableStateOf(editing?.teacher.orEmpty()) }
    var location by remember(visible, editing?.id) { mutableStateOf(editing?.location.orEmpty()) }
    var note by remember(visible, editing?.id) { mutableStateOf(editing?.note.orEmpty()) }
    var nameError by remember(visible, editing?.id) { mutableStateOf<String?>(null) }
    var weeksError by remember(visible, editing?.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(visible, editing?.id) { mutableStateOf(false) }

    var termMenuOpen by remember { mutableStateOf(false) }
    var startMenuOpen by remember { mutableStateOf(false) }
    var endMenuOpen by remember { mutableStateOf(false) }

    GlassModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (editing == null) "添加自定义课程" else "编辑自定义课程",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = "本机保留",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Text(
                text = "仅保存于本机，不影响学校官方课表，换号或未同步也能查看。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            GlassOutlinedTextField(
                value = courseName,
                onValueChange = {
                    if (it.length <= 60) {
                        courseName = it
                        nameError = null
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("custom_course_name_input"),
                singleLine = true,
                label = { Text("课程名称 *") },
                isError = nameError != null,
                supportingText = nameError?.let { msg -> { Text(msg) } },
                shape = RoundedCornerShape(14.dp),
            )

            // 所属学期
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("所属学期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.fillMaxWidth()) {
                    CampusOutlinedButton(
                        onClick = { termMenuOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "${selectedTerm.label}（共 ${selectedTerm.totalWeeks} 周）",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    GlassDropdownMenu(
                        expanded = termMenuOpen,
                        onDismissRequest = { termMenuOpen = false },
                        modifier = Modifier.heightIn(max = 280.dp),
                    ) {
                        terms.forEach { term ->
                            GlassDropdownMenuItem(
                                text = {
                                    Text(
                                        "${term.label}（共 ${term.totalWeeks} 周）",
                                        fontWeight = if (term == selectedTerm) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    termMenuOpen = false
                                    selectedTermKey = term.year to term.term
                                    selectedWeeks = selectedWeeks.filter { it in 1..term.totalWeeks }
                                        .toSet()
                                        .ifEmpty { (1..term.totalWeeks).toSet() }
                                },
                            )
                        }
                    }
                }
            }

            // 星期
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("上课星期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WEEKDAY_OPTIONS.forEach { (value, label) ->
                        CampusFilterChip(
                            selected = weekday == value,
                            onClick = { weekday = value },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // 节次
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val startBell = UpcTimetableSchedule.period(startPeriod)
                val endBell = UpcTimetableSchedule.period(endPeriod)
                val bellPreview = if (startBell != null && endBell != null) {
                    "${startBell.startLabel}–${endBell.endLabel}"
                } else {
                    "时间待确认"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "上课节次",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        bellPreview,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PERIOD_PRESETS.forEach { (start, end) ->
                        CampusFilterChip(
                            selected = startPeriod == start && endPeriod == end,
                            onClick = {
                                startPeriod = start
                                endPeriod = end
                            },
                            label = { Text("$start–$end") },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        CampusOutlinedButton(
                            onClick = { startMenuOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("第 $startPeriod 节起")
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        GlassDropdownMenu(
                            expanded = startMenuOpen,
                            onDismissRequest = { startMenuOpen = false },
                            modifier = Modifier.heightIn(max = 260.dp),
                        ) {
                            (1..14).forEach { period ->
                                GlassDropdownMenuItem(
                                    text = { Text("第 $period 节") },
                                    onClick = {
                                        startMenuOpen = false
                                        startPeriod = period
                                        if (endPeriod < period) endPeriod = period
                                    },
                                )
                            }
                        }
                    }
                    Text("至", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f)) {
                        CampusOutlinedButton(
                            onClick = { endMenuOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("第 $endPeriod 节止")
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        GlassDropdownMenu(
                            expanded = endMenuOpen,
                            onDismissRequest = { endMenuOpen = false },
                            modifier = Modifier.heightIn(max = 260.dp),
                        ) {
                            (startPeriod..14).forEach { period ->
                                GlassDropdownMenuItem(
                                    text = { Text("第 $period 节") },
                                    onClick = {
                                        endMenuOpen = false
                                        endPeriod = period
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 周次
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val weeksLabel = formatCustomWeeksLabel(selectedWeeks.toList())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "上课周次 *",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (weeksLabel.isEmpty()) "未选择" else "第 $weeksLabel 周",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (weeksError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val allWeeks = (1..selectedTerm.totalWeeks).toSet()
                    val oddWeeks = allWeeks.filter { it % 2 == 1 }.toSet()
                    val evenWeeks = allWeeks.filter { it % 2 == 0 }.toSet()
                    CampusFilterChip(
                        selected = selectedWeeks == allWeeks,
                        onClick = { selectedWeeks = allWeeks; weeksError = null },
                        label = { Text("全学期") },
                    )
                    CampusFilterChip(
                        selected = oddWeeks.isNotEmpty() && selectedWeeks == oddWeeks,
                        onClick = { selectedWeeks = oddWeeks; weeksError = null },
                        label = { Text("单周") },
                    )
                    CampusFilterChip(
                        selected = evenWeeks.isNotEmpty() && selectedWeeks == evenWeeks,
                        onClick = { selectedWeeks = evenWeeks; weeksError = null },
                        label = { Text("双周") },
                    )
                    initialWeek?.takeIf { it in allWeeks }?.let { current ->
                        CampusFilterChip(
                            selected = selectedWeeks == setOf(current),
                            onClick = { selectedWeeks = setOf(current); weeksError = null },
                            label = { Text("仅第 $current 周") },
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    (1..selectedTerm.totalWeeks).forEach { week ->
                        val active = week in selectedWeeks
                        CampusFilterChip(
                            selected = active,
                            onClick = {
                                selectedWeeks = if (active) selectedWeeks - week else selectedWeeks + week
                                weeksError = null
                            },
                            label = { Text("$week", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")) },
                        )
                    }
                }
                weeksError?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }

            // 选填字段
            GlassOutlinedTextField(
                value = location,
                onValueChange = { if (it.length <= 60) location = it },
                modifier = Modifier.fillMaxWidth().testTag("custom_course_location_input"),
                singleLine = true,
                label = { Text("上课地点（选填）") },
                shape = RoundedCornerShape(14.dp),
            )
            GlassOutlinedTextField(
                value = teacher,
                onValueChange = { if (it.length <= 40) teacher = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("任课教师（选填）") },
                shape = RoundedCornerShape(14.dp),
            )
            GlassOutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 120) note = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 3,
                label = { Text("备注（选填）") },
                shape = RoundedCornerShape(14.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (editing != null && onDelete != null) {
                    CampusTextButton(
                        onClick = { confirmDelete = true },
                        contentColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("删除")
                    }
                }
                Spacer(Modifier.weight(1f))
                CampusTextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("取消") }
                CampusButton(
                    onClick = {
                        val trimmedName = courseName.trim()
                        if (trimmedName.isEmpty()) {
                            nameError = "请输入课程名称"
                            return@CampusButton
                        }
                        if (selectedWeeks.isEmpty()) {
                            weeksError = "请至少选择一个上课周次"
                            return@CampusButton
                        }
                        onSave(
                            CustomTimetableCourseDraft(
                                termYear = selectedTerm.year,
                                term = selectedTerm.term,
                                courseName = trimmedName,
                                weekday = weekday,
                                startPeriod = startPeriod,
                                endPeriod = endPeriod,
                                weeks = selectedWeeks.sorted(),
                                teacher = teacher.trim().takeIf { it.isNotEmpty() },
                                location = location.trim().takeIf { it.isNotEmpty() },
                                note = note.trim().takeIf { it.isNotEmpty() },
                            ),
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("custom_course_save_button"),
                ) {
                    Text(if (editing == null) "添加" else "保存")
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    if (confirmDelete && editing != null && onDelete != null) {
        CampusAlertDialog(
            visible = true,
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除自建课程？") },
            text = { Text("将从本机课表、首页和桌面组件移除「${editing.courseName}」，不影响学校官方课程。") },
            confirmButton = {
                CampusTextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(editing.id)
                    },
                    contentColor = MaterialTheme.colorScheme.error,
                ) { Text("删除") }
            },
            dismissButton = {
                CampusTextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
        )
    }
}

@Composable
internal fun CustomCourseConflictBanner(
    conflicts: List<TimetableCourseConflict>,
    onDeleteCourse: (String) -> Unit,
    onRemoveWeek: (String, Int) -> Unit,
    onKeepBoth: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (conflicts.isEmpty()) return
    var expanded by remember(conflicts.size) { mutableStateOf(false) }
    val shown = if (expanded) conflicts else conflicts.take(2)
    GlassCard(modifier.fillMaxWidth().testTag("timetable_custom_conflict_banner")) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "检测到 ${conflicts.size} 处自建课程冲突",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            shown.forEachIndexed { index, conflict ->
                val isDuplicate = conflict.kind == TimetableConflictKind.DUPLICATE
                val periodText = if (conflict.startPeriod == conflict.endPeriod) {
                    "第${conflict.startPeriod}节"
                } else {
                    "第${conflict.startPeriod}–${conflict.endPeriod}节"
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill(
                            text = if (isDuplicate) "疑似重复" else "时间重叠",
                            containerColor = if (isDuplicate) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                            contentColor = if (isDuplicate) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            },
                        )
                        Text(
                            "第 ${conflict.week} 周 · ${conflictWeekdayLabel(conflict.weekday)} $periodText",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (isDuplicate) {
                            "自建「${conflict.customCourseName}」与官方课「${conflict.officialCourseName}」同名且时段重叠。"
                        } else {
                            "自建「${conflict.customCourseName}」与官方课「${conflict.officialCourseName}」时段重叠，网格将并排显示。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CampusTextButton(
                            onClick = { onDeleteCourse(conflict.customCourseId) },
                            contentColor = MaterialTheme.colorScheme.error,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) { Text("删除自建课") }
                        CampusTextButton(
                            onClick = { onRemoveWeek(conflict.customCourseId, conflict.week) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) { Text("仅移除第 ${conflict.week} 周") }
                        CampusTextButton(
                            onClick = { onKeepBoth(conflict.customCourseId, conflict.signature) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) { Text("保留两者") }
                    }
                }
                if (index < shown.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
            if (conflicts.size > 2) {
                CampusTextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(if (expanded) "收起" else "展开全部 ${conflicts.size} 条冲突")
                }
            }
        }
    }
}

private fun conflictWeekdayLabel(iso: Int): String = when (iso) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    7 -> "周日"
    else -> "未知"
}
