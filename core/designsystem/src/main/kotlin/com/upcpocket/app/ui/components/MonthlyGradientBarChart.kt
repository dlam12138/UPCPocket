package com.upcpocket.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A reported monthly value is non-null; null leaves an outlined slot instead of implying zero. */
data class MonthlyGradientBarItem(
    val label: String,
    val value: Float?,
    val contentDescription: String = label,
)

/** Selectable monthly bars with a coral gradient and an explicit visual for missing values. */
@Composable
fun MonthlyGradientBarChart(
    items: List<MonthlyGradientBarItem>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 98.dp,
    barColor: Color = MaterialTheme.colorScheme.tertiary,
    sharedPlot: Boolean = false,
    onSelect: ((Int) -> Unit)? = null,
) {
    val selected = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    val maximum = items.mapNotNull { it.value?.takeIf { value -> value.isFinite() } }
        .filter { it > 0f }
        .maxOrNull()
        ?: 1f
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    val outlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.76f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val summarySource = currentCampusSummarySourceId()
    val collectPlot = sharedPlot && summarySource == "home:metric:monthly_expense" && items.isNotEmpty() &&
        items.any { it.value != null } && items.all { it.value == null || it.value.isFinite() }
    var rowBounds by remember(items, summarySource) { mutableStateOf<Rect?>(null) }
    val canvasBounds = remember(items, summarySource) { mutableStateMapOf<Int, Rect>() }
    val density = LocalDensity.current
    val inset = with(density) { 2.dp.toPx() }
    val radius = with(density) { 5.dp.toPx() }
    val contours = remember(items, rowBounds, canvasBounds.toMap(), maximum, inset, radius) {
        val row = rowBounds
        if (row == null || canvasBounds.size != items.size) emptyList() else items.mapIndexedNotNull { index, item ->
            val canvas = canvasBounds[index] ?: return@mapIndexedNotNull null
            val value = item.value ?: return@mapIndexedNotNull null
            val width = (canvas.width - 2f * inset).coerceAtLeast(1f)
            val bottom = canvas.bottom - inset
            val fullHeight = (canvas.height - 2f * inset).coerceAtLeast(1f)
            val barHeight = if (value <= 0f) inset.coerceAtMost(fullHeight)
                else (fullHeight * (value / maximum).coerceIn(0.06f, 1f)).coerceIn(inset, fullHeight)
            val left = canvas.left + (canvas.width - width) / 2f
            campusSummaryBarContour(Rect(left, bottom - barHeight, left + width, bottom), row, radius, radius)
        }
    }

    val presentItems = items.withIndex().filter { it.value.value != null }
    val plotEnabled = collectPlot && contours.size == presentItems.size && contours.all { it.isNotEmpty() }
    val originalAlpha = campusSummaryOriginalAlpha(plotEnabled)
    val chromeAlpha = campusSummaryChromeAlpha(plotEnabled)
    val colors = presentItems.map { barColor.copy(alpha = if (it.index == selected) 1f else 0.86f) }
    val endColors = presentItems.map { barColor.copy(alpha = 0.48f) }
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .onGloballyPositioned { if (collectPlot) { val bounds = it.monthlyUnclippedBounds(); if (rowBounds != bounds) rowBounds = bounds } },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = onSelect != null) { onSelect?.invoke(index) }
                        .semantics { contentDescription = item.contentDescription }
                        .padding(horizontal = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(chartHeight),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Canvas(Modifier.fillMaxSize().onGloballyPositioned {
                            if (collectPlot) { val bounds = it.monthlyUnclippedBounds(); if (canvasBounds[index] != bounds) canvasBounds[index] = bounds }
                        }) {
                            val inset = 2.dp.toPx()
                            val barWidth = (size.width - 2 * inset).coerceAtLeast(1f)
                            val left = (size.width - barWidth) / 2f
                            val top = inset
                            val bottom = (size.height - inset).coerceAtLeast(top)
                            val fullSize = Size(barWidth, (bottom - top).coerceAtLeast(1f))
                            val radius = 5.dp.toPx()
                            drawRoundRect(
                                alpha = chromeAlpha(),
                                color = trackColor,
                                topLeft = Offset(left, top),
                                size = fullSize,
                                cornerRadius = CornerRadius(radius, radius),
                            )

                            val value = item.value?.takeIf { it.isFinite() }
                            if (value == null) {
                                drawRoundRect(
                                    alpha = chromeAlpha(),
                                    color = outlineColor,
                                    topLeft = Offset(left, top),
                                    size = fullSize,
                                    cornerRadius = CornerRadius(radius, radius),
                                    style = Stroke(
                                        width = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                                        ),
                                    ),
                                )
                            } else {
                                val barHeight = if (value <= 0f) {
                                    2.dp.toPx().coerceAtMost(fullSize.height)
                                } else {
                                    val fraction = (value / maximum).coerceIn(0.06f, 1f)
                                    (fullSize.height * fraction).coerceIn(2.dp.toPx(), fullSize.height)
                                }
                                val barTop = bottom - barHeight
                                drawRoundRect(
                                    alpha = originalAlpha(),
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            barColor.copy(alpha = if (isSelected) 1f else 0.86f),
                                            barColor.copy(alpha = 0.48f),
                                        ),
                                        startY = barTop,
                                        endY = bottom,
                                    ),
                                    topLeft = Offset(left, barTop),
                                    size = Size(barWidth, barHeight),
                                    cornerRadius = CornerRadius(radius, radius),
                                )
                            }
                        }
                    }
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.campusSummaryChrome(plotEnabled).padding(top = 6.dp),
                    )
                    Box(
                        modifier = Modifier
                            .campusSummaryChrome(plotEnabled)
                            .padding(top = 3.dp, bottom = 1.dp)
                            .height(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                                drawCircle(
                                    color = barColor,
                                    radius = 2.dp.toPx(),
                                    center = Offset(size.width / 2f, size.height / 2f),
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.matchParentSize().campusSummaryBarsTarget(collectPlot, contours, barColor, colors, endColors))
    }
}

private fun LayoutCoordinates.monthlyUnclippedBounds(): Rect {
    val origin = localToRoot(Offset.Zero)
    return Rect(origin.x, origin.y, origin.x + size.width, origin.y + size.height)
}
