package com.upcpocket.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val AREA_CHART_CONTENT_INSET = 8.dp

/** One time series observation. Labels are supplied by the owning feature. */
data class AreaTrendChartPoint(
    val label: String,
    val value: Double,
)

/**
 * A small theme-aware area chart with a three-line value axis.
 *
 * The chart accepts taps and horizontal drags. A separate slider can be paired with it
 * when the surrounding screen needs a larger selection target.
 */
@Composable
fun AreaTrendChart(
    points: List<AreaTrendChartPoint>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.tertiary,
    chartHeight: Dp = 144.dp,
    sharedPlot: Boolean = false,
    onSelect: ((Int) -> Unit)? = null,
) {
    val values = remember(points) { points.map { it.value }.filter { it.isFinite() } }
    val bounds = remember(values) { areaChartBounds(values) }
    val ticks = remember(bounds) {
        listOf(bounds.second, (bounds.first + bounds.second) / 2.0, bounds.first)
    }
    val currentOnSelect by rememberUpdatedState(onSelect)
    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val contentInsetPx = with(LocalDensity.current) { AREA_CHART_CONTENT_INSET.toPx() }
    val currentCanvasWidthPx by rememberUpdatedState(canvasWidthPx)
    val currentContentInsetPx by rememberUpdatedState(contentInsetPx)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val safeSelectedIndex = selectedIndex.coerceIn(0, points.lastIndex.coerceAtLeast(0))
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    val summarySource = currentCampusSummarySourceId()
    val summaryPoints = remember(points, bounds, canvasSize, contentInsetPx) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0 || points.isEmpty() || points.any { !it.value.isFinite() }) {
            emptyList()
        } else {
            val width = canvasSize.width.toFloat()
            val height = canvasSize.height.toFloat()
            val left = contentInsetPx
            val right = (width - contentInsetPx).coerceAtLeast(left)
            val top = contentInsetPx
            val bottom = (height - contentInsetPx).coerceAtLeast(top)
            val span = (bounds.second - bounds.first).takeIf { it > 0.0 } ?: 1.0
            fun y(value: Double) = (top + (bottom - top) * ((bounds.second - value) / span).toFloat().coerceIn(0f, 1f)) / height
            if (points.size == 1) listOf(Offset(left / width, y(points[0].value)), Offset(right / width, y(points[0].value)))
            else points.mapIndexed { index, point ->
                Offset((left + (right - left) * index / points.lastIndex) / width, y(point.value))
            }
        }
    }

    val plotEnabled = sharedPlot && summarySource == "home:metric:balance" && summaryPoints.isNotEmpty()
    val originalAlpha = campusSummaryOriginalAlpha(plotEnabled)
    val chromeAlpha = campusSummaryChromeAlpha(plotEnabled)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .width(42.dp)
                .height(chartHeight)
                .campusSummaryChrome(plotEnabled)
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            ticks.forEach { value ->
                Text(
                    text = formatAreaAxisValue(value),
                    style = MaterialTheme.typography.labelSmall,
                    color = axisColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.End,
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Box {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight)
                        .onSizeChanged { canvasSize = it; canvasWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .semantics {
                            contentDescription = "余额曲线图，共 ${points.size} 个采样点"
                        }
                        .then(
                            if (onSelect == null) {
                                Modifier
                            } else {
                                Modifier
                                    .pointerInput(points.size) {
                                        detectTapGestures { offset ->
                                            currentOnSelect?.invoke(
                                                areaChartIndexAt(
                                                    offset.x,
                                                    currentCanvasWidthPx,
                                                    points.size,
                                                    currentContentInsetPx,
                                                ),
                                            )
                                        }
                                    }
                                    .pointerInput(points.size) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                currentOnSelect?.invoke(
                                                    areaChartIndexAt(
                                                        offset.x,
                                                        currentCanvasWidthPx,
                                                        points.size,
                                                        currentContentInsetPx,
                                                    ),
                                                )
                                            },
                                            onHorizontalDrag = { change, _ ->
                                                change.consume()
                                                currentOnSelect?.invoke(
                                                    areaChartIndexAt(
                                                        change.position.x,
                                                        currentCanvasWidthPx,
                                                        points.size,
                                                        currentContentInsetPx,
                                                    ),
                                                )
                                            },
                                        )
                                    }
                            },
                        ),
                ) {
                    val inset = AREA_CHART_CONTENT_INSET.toPx()
                    val left = inset
                    val right = (size.width - inset).coerceAtLeast(left)
                    val top = inset
                    val bottom = (size.height - inset).coerceAtLeast(top)
                    val middle = (top + bottom) / 2f
                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                    listOf(top, middle, bottom).forEach { y ->
                        drawLine(
                            color = gridColor,
                            start = Offset(left, y),
                            end = Offset(right, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash,
                            alpha = chromeAlpha(),
                        )
                    }

                    val validPoints = points.mapIndexedNotNull { index, point ->
                        point.value.takeIf { it.isFinite() }?.let { index to it }
                    }
                    if (validPoints.isNotEmpty()) {
                        val span = (bounds.second - bounds.first).takeIf { it > 0.0 } ?: 1.0
                        fun xFor(index: Int): Float = if (points.size <= 1) {
                            right
                        } else {
                            left + (right - left) * index / points.lastIndex.toFloat()
                        }
                        fun yFor(value: Double): Float {
                            val fraction = ((bounds.second - value) / span).toFloat().coerceIn(0f, 1f)
                            return top + (bottom - top) * fraction
                        }

                        val line = Path()
                        validPoints.forEachIndexed { position, (index, value) ->
                            val x = xFor(index)
                            val y = yFor(value)
                            if (position == 0) line.moveTo(x, y) else line.lineTo(x, y)
                        }
                        if (points.size == 1 && validPoints.size == 1) {
                            val y = yFor(validPoints.single().second)
                            line.reset()
                            line.moveTo(left, y)
                            line.lineTo(right, y)
                        }

                        if (validPoints.size > 1) {
                            val area = Path().apply {
                                moveTo(xFor(validPoints.first().first), bottom)
                                validPoints.forEach { (index, value) -> lineTo(xFor(index), yFor(value)) }
                                lineTo(xFor(validPoints.last().first), bottom)
                                close()
                            }
                            drawPath(
                                path = area,
                                brush = Brush.verticalGradient(
                                    colors = listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.015f)),
                                    startY = top,
                                    endY = bottom,
                                ),
                                alpha = chromeAlpha(),
                            )
                        } else {
                            val y = yFor(validPoints.single().second)
                            drawLine(
                                color = lineColor.copy(alpha = 0.12f),
                                start = Offset(left, y),
                                end = Offset(right, y),
                                strokeWidth = 8.dp.toPx(),
                                cap = StrokeCap.Round,
                                alpha = chromeAlpha(),
                            )
                        }

                        drawPath(
                            path = line,
                            color = lineColor,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                            alpha = originalAlpha(),
                        )

                        val selected = validPoints.firstOrNull { it.first == safeSelectedIndex }
                        if (selected != null) {
                            val point = Offset(xFor(selected.first), yFor(selected.second))
                            drawLine(
                                color = lineColor.copy(alpha = 0.64f),
                                start = Offset(point.x, top),
                                end = Offset(point.x, bottom),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dash,
                                alpha = chromeAlpha(),
                            )
                            drawCircle(
                                color = lineColor.copy(alpha = 0.20f),
                                radius = 10.dp.toPx(),
                                center = point,
                                alpha = chromeAlpha(),
                            )
                            drawCircle(
                                color = lineColor,
                                radius = 5.dp.toPx(),
                                center = point,
                                alpha = chromeAlpha(),
                            )
                            drawCircle(
                                color = surfaceColor,
                                radius = 2.dp.toPx(),
                                center = point,
                                alpha = chromeAlpha(),
                            )
                        }
                    }
                }
                Box(Modifier.matchParentSize().campusSummaryPlotTarget(sharedPlot && summarySource == "home:metric:balance", summaryPoints, lineColor))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .campusSummaryChrome(plotEnabled)
                    .padding(top = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                when (points.size) {
                    0 -> {
                        Spacer(Modifier.weight(1f))
                        Text(text = " ", style = MaterialTheme.typography.labelSmall)
                    }
                    1 -> Text(
                        text = points.first().label,
                        style = MaterialTheme.typography.labelSmall,
                        color = axisColor,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End,
                    )
                    else -> {
                        Text(
                            text = points.first().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = axisColor,
                            maxLines = 1,
                        )
                        Text(
                            text = points.last().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = axisColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun areaChartBounds(values: List<Double>): Pair<Double, Double> {
    if (values.isEmpty()) return 0.0 to 1.0
    val minimum = values.minOrNull() ?: return 0.0 to 1.0
    val maximum = values.maxOrNull() ?: return 0.0 to 1.0
    if (minimum == maximum) {
        val padding = maxOf(abs(minimum) * 0.1, 0.5)
        return (minimum - padding) to (maximum + padding)
    }
    val padding = (maximum - minimum) * 0.10
    return (minimum - padding) to (maximum + padding)
}

private fun formatAreaAxisValue(value: Double): String {
    val pattern = when {
        abs(value) >= 1000 -> "%.0f"
        abs(value) >= 100 -> "%.0f"
        abs(value) >= 10 -> "%.1f"
        else -> "%.2f"
    }
    return String.format(Locale.US, pattern, value)
}

private fun areaChartIndexAt(x: Float, width: Float, count: Int, inset: Float): Int {
    val left = inset.coerceIn(0f, width / 2f)
    val right = (width - inset).coerceAtLeast(left)
    val contentWidth = right - left
    if (count <= 1 || contentWidth <= 0f) return 0
    return (((x.coerceIn(left, right) - left) / contentWidth) * (count - 1))
        .roundToInt()
        .coerceIn(0, count - 1)
}
