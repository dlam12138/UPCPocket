package com.upcpocket.app.courseeval

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Jetpack Compose Canvas hexagonal radar chart for the 6 evaluation dimensions.
 * Maps [4.0, 5.0] to [0.25, 1.0] radius when [ratingPublic] is true; otherwise draws
 * only the empty grid and an honest sample-threshold notice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseEvalRadarChart(
    dimensions: SixDimensions,
    ratingPublic: Boolean,
    independentReviewerCount: Int,
    minIndependentReviews: Int,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val accentColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow

    val values = dimensions.asList()
    val hasValidData = ratingPublic && dimensions.allPresent()

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 260.dp)
                .fillMaxWidth()
                .aspectRatio(1f),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(28.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                val count = 6

                fun pointAt(index: Int, ratio: Float): Offset {
                    val angle = (-PI / 2.0) + (2.0 * PI * index / count)
                    return Offset(
                        x = center.x + (cos(angle) * maxR * ratio).toFloat(),
                        y = center.y + (sin(angle) * maxR * ratio).toFloat(),
                    )
                }

                // 4 concentric hexagonal rings (4.0, 4.33, 4.67, 5.0 scale reference)
                val rings = listOf(0.25f, 0.5f, 0.75f, 1.0f)
                rings.forEach { ringRatio ->
                    val path = Path().apply {
                        for (i in 0 until count) {
                            val pt = pointAt(i, ringRatio)
                            if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                        }
                        close()
                    }
                    drawPath(path = path, color = gridColor.copy(alpha = 0.75f), style = Stroke(width = 1.5f))
                }

                // 6 radial spokes
                for (i in 0 until count) {
                    drawLine(
                        color = gridColor.copy(alpha = 0.65f),
                        start = center,
                        end = pointAt(i, 1.0f),
                        strokeWidth = 1.2f,
                    )
                }

                if (hasValidData) {
                    val polyPath = Path().apply {
                        for (i in 0 until count) {
                            val v = (values[i] ?: 4.0).coerceIn(4.0, 5.0)
                            val ratio = (0.25 + (v - 4.0) * 0.75).toFloat()
                            val pt = pointAt(i, ratio)
                            if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                        }
                        close()
                    }
                    drawPath(path = polyPath, color = accentColor.copy(alpha = 0.24f))
                    drawPath(path = polyPath, color = accentColor, style = Stroke(width = 3.5f))

                    for (i in 0 until count) {
                        val v = (values[i] ?: 4.0).coerceIn(4.0, 5.0)
                        val ratio = (0.25 + (v - 4.0) * 0.75).toFloat()
                        drawCircle(color = accentColor, radius = 5.5f, center = pointAt(i, ratio))
                    }
                }
            }

            // Perimeter dimension labels positioned at exact hex vertices
            val labelAlignments = listOf(
                Alignment.TopCenter,
                Alignment.TopEnd,
                Alignment.BottomEnd,
                Alignment.BottomCenter,
                Alignment.BottomStart,
                Alignment.TopStart,
            )
            COURSE_EVAL_DIMENSION_SPECS.forEachIndexed { idx, spec ->
                val vText = if (hasValidData) values[idx]?.let { " ${formatEvalScore(it)}" }.orEmpty() else ""
                val extraPadding = when (idx) {
                    1, 5 -> Modifier.padding(top = 42.dp)
                    2, 4 -> Modifier.padding(bottom = 42.dp)
                    else -> Modifier
                }
                Text(
                    text = spec.shortLabel + vText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(labelAlignments[idx])
                        .then(extraPadding),
                )
            }

            if (!hasValidData) {
                Text(
                    text = "独立评价满 $minIndependentReviews 人后公开\n当前 $independentReviewerCount / $minIndependentReviews",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .background(surfaceColor.copy(alpha = 0.92f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        if (hasValidData) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                COURSE_EVAL_DIMENSION_SPECS.forEachIndexed { idx, spec ->
                    val score = values[idx] ?: 0.0
                    Text(
                        text = "${spec.title} ${formatEvalScore(score)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .background(surfaceColor, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}
