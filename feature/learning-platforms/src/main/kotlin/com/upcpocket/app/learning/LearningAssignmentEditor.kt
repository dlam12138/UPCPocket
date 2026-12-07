package com.upcpocket.app.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.CampusDateTimePickerTab
import com.upcpocket.app.ui.components.CampusDateTimePillRow
import com.upcpocket.app.ui.components.CampusWheelDateTimePickerDialog
import com.upcpocket.app.ui.components.GlassAlertDialog
import com.upcpocket.app.ui.components.GlassFilterChip
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.GlassTextButton
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LearningAssignmentEditor(
    original: LearningAssignmentDetails?,
    saving: Boolean,
    saveError: String?,
    onDismiss: () -> Unit,
    onSave: (LearningAssignmentDetails) -> Unit,
) {
    var platform by rememberSaveable { mutableStateOf(original?.platform ?: LearningAssignmentPlatform.KETANGPAI) }
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var course by rememberSaveable { mutableStateOf(original?.course.orEmpty()) }
    var dueAt by rememberSaveable { mutableStateOf(original?.dueAt) }
    var completed by rememberSaveable { mutableStateOf(original?.completed ?: false) }
    var sourceUrl by rememberSaveable(
        stateSaver = Saver(
            save = { validatedAssignmentUrl(platform, it).orEmpty() },
            restore = { it },
        ),
    ) { mutableStateOf(original?.sourceUrl.orEmpty()) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<CampusDateTimePickerTab?>(null) }

    val url = if (sourceUrl.isNotBlank()) validatedAssignmentUrl(platform, sourceUrl) else null
    val invalidLink = sourceUrl.isNotBlank() && url == null
    val details = LearningAssignmentDetails(platform, title.trim(), course.trim(), dueAt, completed, url)
    val localZone = ZoneId.systemDefault()
    val dueTime = dueAt?.let { Instant.ofEpochMilli(it).atZone(localZone).toLocalDateTime() }

    GlassAlertDialog(
        visible = picker == null,
        onDismissRequest = onDismiss,
        title = {
            Text(when {
                preview -> "预览作业"
                original != null -> "编辑作业"
                else -> "新增作业"
            })
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (preview) {
                    LearningAssignmentSummary(details)
                    if (url != null) Text("附有所填的${platform.label}链接")
                    saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LearningAssignmentPlatform.entries.forEach { option ->
                            GlassFilterChip(
                                selected = platform == option,
                                onClick = { platform = option },
                                label = { Text(option.label) },
                            )
                        }
                    }
                    GlassOutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("作业标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassOutlinedTextField(
                        value = course,
                        onValueChange = { course = it },
                        label = { Text("课程") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CampusDateTimePillRow(
                        dateLabel = dueTime?.toLocalDate()?.toString(),
                        timeLabel = dueTime?.toLocalTime()?.toString(),
                        onDateClick = { picker = CampusDateTimePickerTab.DATE },
                        onTimeClick = { picker = CampusDateTimePickerTab.TIME },
                        placeholderLabel = "设置截止时间（可选）",
                    )
                    if (dueAt != null) {
                        GlassTextButton(onClick = { dueAt = null }) { Text("清除截止时间") }
                    }
                    GlassOutlinedTextField(
                        value = sourceUrl,
                        onValueChange = { sourceUrl = it },
                        label = { Text("作业链接（可选）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = invalidLink,
                        supportingText = if (invalidLink) {
                            { Text("支持部分官方作业链接。可留空后从原平台查找作业。") }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassFilterChip(
                        selected = completed,
                        onClick = { completed = !completed },
                        label = { Text("标记本机已完成") },
                    )
                }
            }
        },
        confirmButton = {
            GlassTextButton(
                enabled = !saving && details.isValid() && !invalidLink,
                onClick = { if (preview) onSave(details) else preview = true },
            ) {
                Text(when {
                    saving -> "正在保存"
                    preview -> "保存"
                    else -> "预览"
                })
            }
        },
        dismissButton = {
            GlassTextButton(
                onClick = { if (preview) preview = false else onDismiss() },
                enabled = !saving,
            ) {
                Text(if (preview) "返回编辑" else "取消")
            }
        },
    )

    picker?.let { tab ->
        val seed = dueTime ?: LocalDateTime.now(localZone)
        CampusWheelDateTimePickerDialog(
            title = "截止时间",
            fieldLabel = "截至",
            initialDate = seed.toLocalDate(),
            initialTime = seed.toLocalTime(),
            initialTab = tab,
            onDismissRequest = { picker = null },
            onConfirm = { date, time ->
                dueAt = LocalDateTime.of(date, time).atZone(localZone).toInstant().toEpochMilli()
                picker = null
            },
        )
    }
}
