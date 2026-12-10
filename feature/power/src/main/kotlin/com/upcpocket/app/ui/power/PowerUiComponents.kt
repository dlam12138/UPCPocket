package com.upcpocket.app.ui.power

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.GlassRadioButton as RadioButton
import com.upcpocket.app.ui.components.glassPressHighlight
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val QUERY_TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

@Composable
internal fun PickerLoadingRow(label: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.padding(end = 12.dp))
        Text(label)
    }
}

@Composable
internal fun PickerErrorColumn(message: String, onRetry: () -> Unit) {
    Column {
        Text(message, color = MaterialTheme.colorScheme.error)
        CampusTextButton(onClick = onRetry) { Text("重试") }
    }
}

@Composable
internal fun PickerOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val optionInteractions = remember(label) { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .glassPressHighlight(MaterialTheme.shapes.medium, optionInteractions)
            .clickable(
                interactionSource = optionInteractions,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            interactionSource = optionInteractions,
        )
        Text(label)
    }
}

@Composable
internal fun MeterSummaryTile(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    selected: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.medium
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    val panelModifier = modifier
        .clip(shape)
        .border(BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor), shape)
    val interactiveModifier = if (onClick != null) {
        val interactions = remember(title) { MutableInteractionSource() }
        panelModifier
            .glassPressHighlight(shape, interactions)
            .clickable(
                interactionSource = interactions,
                indication = LocalIndication.current,
                onClick = onClick,
            )
    } else {
        panelModifier
    }
    CampusPanel(
        modifier = interactiveModifier,
        shape = shape,
        containerColor = containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = contentColor.copy(alpha = if (selected) 1f else 0.8f),
                )
                if (selected && onClick != null) {
                    Text(
                        text = "当前",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun PowerResultCard(
    snapshot: PowerSnapshot,
    loading: Boolean,
    error: String?,
    modifier: Modifier = Modifier,
    metaText: String? = null,
    meterLabel: String? = null,
    deltaSummary: String? = null,
) {
    CampusPanel(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
    ) {
        val resultContent = MaterialTheme.colorScheme.onPrimaryContainer
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val status = when {
                loading -> "更新中 · 保留上次结果"
                error != null -> "更新失败 · 上次读取"
                else -> "查询于 " + QUERY_TIME_FORMAT.withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(snapshot.fetchedAt))
            }
            Text(
                text = if (meterLabel == null) status else "$meterLabel · $status",
                style = MaterialTheme.typography.labelSmall,
                color = resultContent.copy(alpha = 0.8f),
            )
            Text(
                text = snapshot.kwh + " 度",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = resultContent,
            )
            if (deltaSummary != null) {
                Text(
                    text = deltaSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = resultContent.copy(alpha = 0.9f),
                )
            }
            Text(
                text = listOf(snapshot.building, snapshot.room)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = resultContent.copy(alpha = 0.85f),
            )
            if (!metaText.isNullOrBlank()) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = resultContent.copy(alpha = 0.78f),
                )
            }
        }
    }
}
