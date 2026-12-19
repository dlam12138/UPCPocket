package com.upcpocket.app.campusassistant

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.tabularNums
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private val LocalAssistantPulse = staticCompositionLocalOf<State<Float>?> { null }
private const val CURVE_SAMPLES = 96

internal enum class AssistantAgentIndicatorState {
    Thinking,
    Working,
    Waiting,
    Done,
    Error,
}

@Composable
internal fun AssistantWorkingMotion(active: Boolean, content: @Composable () -> Unit) {
    val reduced = rememberCampusReducedMotion()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, reduced, lifecycle) {
        if (active && !reduced) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val start = withFrameNanos { it }
            while (isActive) withFrameNanos { now ->
                phase.floatValue = ((now - start) % 1_600_000_000L) / 1_600_000_000f
            }
        }
    }
    CompositionLocalProvider(LocalAssistantPulse provides phase.takeIf { active && !reduced }, content = content)
}

@Composable
internal fun Modifier.assistantWorkingShimmer(running: Boolean): Modifier {
    val phase = LocalAssistantPulse.current
    if (!running || phase == null) return this
    return graphicsLayer {
        alpha = (0.91 + 0.09 * cos(phase.value * 2 * PI)).toFloat()
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

internal fun assistantReceivingLabel(stage: ReceivingStage?): String = when (stage) {
    ReceivingStage.THINKING -> "正在思考"
    ReceivingStage.BODY -> "正在生成回复"
    null -> "等待模型回复"
}

/**
 * Rose-family unified agent state indicator (`031 Agent loaders`): reuses the single page-level
 * [LocalAssistantPulse] clock, draws opaque surface-mixed tones so trail segments never darken
 * into beads, and settles into stroke-written tick/cross marks for [Done] and [Error].
 */
@Composable
internal fun AssistantAgentIndicator(
    state: AssistantAgentIndicatorState,
    modifier: Modifier = Modifier,
) {
    val phase = LocalAssistantPulse.current
    val reduced = rememberCampusReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val ink = if (state == AssistantAgentIndicatorState.Error) scheme.error else scheme.primary
    val surface = scheme.surface
    val guideColor = lerp(surface, ink, if (state == AssistantAgentIndicatorState.Waiting) 0.12f else 0.18f)
    val markProgress = remember(state, reduced) { Animatable(if (reduced) 1f else 0f) }

    LaunchedEffect(state, reduced) {
        if (state == AssistantAgentIndicatorState.Done || state == AssistantAgentIndicatorState.Error) {
            if (reduced) {
                markProgress.snapTo(1f)
            } else {
                markProgress.snapTo(0f)
                markProgress.animateTo(1f, tween(if (state == AssistantAgentIndicatorState.Error) 480 else 360))
            }
        }
    }

    Box(
        modifier = modifier
            .size(16.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val center = Offset(w * 0.5f, h * 0.5f)
                val radius = size.minDimension * 0.40f
                val guideStroke = Stroke(width = size.minDimension * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val markStroke = Stroke(width = size.minDimension * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val roseK = when (state) {
                    AssistantAgentIndicatorState.Thinking -> 3.0
                    AssistantAgentIndicatorState.Working -> 5.0
                    AssistantAgentIndicatorState.Waiting -> 0.0
                    AssistantAgentIndicatorState.Done, AssistantAgentIndicatorState.Error -> 0.0
                }
                val guidePath = Path()
                val xs = FloatArray(CURVE_SAMPLES + 1)
                val ys = FloatArray(CURVE_SAMPLES + 1)
                if (state == AssistantAgentIndicatorState.Thinking ||
                    state == AssistantAgentIndicatorState.Working ||
                    state == AssistantAgentIndicatorState.Waiting
                ) {
                    for (i in 0..CURVE_SAMPLES) {
                        val theta = (2.0 * PI * i) / CURVE_SAMPLES
                        val r = if (roseK == 0.0) {
                            radius * 0.88f
                        } else {
                            radius * (0.42f + 0.58f * cos(roseK * theta).toFloat())
                        }
                        val px = center.x + (r * cos(theta)).toFloat()
                        val py = center.y + (r * sin(theta)).toFloat()
                        xs[i] = px
                        ys[i] = py
                        if (i == 0) guidePath.moveTo(px, py) else guidePath.lineTo(px, py)
                    }
                    guidePath.close()
                }
                val trailSegments = 18
                val trailRatio = when (state) {
                    AssistantAgentIndicatorState.Thinking -> 0.28f
                    AssistantAgentIndicatorState.Working -> 0.24f
                    AssistantAgentIndicatorState.Waiting -> 0.40f
                    AssistantAgentIndicatorState.Done, AssistantAgentIndicatorState.Error -> 0f
                }

                onDrawBehind {
                    when (state) {
                        AssistantAgentIndicatorState.Done -> {
                            val p = markProgress.value.coerceIn(0f, 1f)
                            val p1 = Offset(w * 0.22f, h * 0.52f)
                            val p2 = Offset(w * 0.42f, h * 0.72f)
                            val p3 = Offset(w * 0.80f, h * 0.30f)
                            val tick = Path().apply {
                                moveTo(p1.x, p1.y)
                                val firstSeg = (p / 0.42f).coerceIn(0f, 1f)
                                lineTo(p1.x + (p2.x - p1.x) * firstSeg, p1.y + (p2.y - p1.y) * firstSeg)
                                if (p > 0.42f) {
                                    val secondSeg = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
                                    lineTo(p2.x + (p3.x - p2.x) * secondSeg, p2.y + (p3.y - p2.y) * secondSeg)
                                }
                            }
                            drawPath(tick, color = ink, style = markStroke)
                        }

                        AssistantAgentIndicatorState.Error -> {
                            val p = markProgress.value.coerceIn(0f, 1f)
                            val shakeT = ((p - 0.65f) / 0.35f).coerceIn(0f, 1f)
                            val shakeX = if (!reduced && shakeT > 0f && shakeT < 1f) {
                                (size.minDimension * 0.08f * sin(2.0 * PI * 3.0 * shakeT) * exp(-4.5 * shakeT)).toFloat()
                            } else 0f
                            val a1 = Offset(w * 0.28f + shakeX, h * 0.28f)
                            val a2 = Offset(w * 0.72f + shakeX, h * 0.72f)
                            val b1 = Offset(w * 0.72f + shakeX, h * 0.28f)
                            val b2 = Offset(w * 0.28f + shakeX, h * 0.72f)
                            val s1 = (p / 0.35f).coerceIn(0f, 1f)
                            drawLine(
                                color = ink,
                                start = a1,
                                end = Offset(a1.x + (a2.x - a1.x) * s1, a1.y + (a2.y - a1.y) * s1),
                                strokeWidth = markStroke.width,
                                cap = StrokeCap.Round,
                            )
                            if (p > 0.32f) {
                                val s2 = ((p - 0.32f) / 0.33f).coerceIn(0f, 1f)
                                drawLine(
                                    color = ink,
                                    start = b1,
                                    end = Offset(b1.x + (b2.x - b1.x) * s2, b1.y + (b2.y - b1.y) * s2),
                                    strokeWidth = markStroke.width,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }

                        AssistantAgentIndicatorState.Thinking,
                        AssistantAgentIndicatorState.Working,
                        AssistantAgentIndicatorState.Waiting,
                        -> {
                            drawPath(guidePath, color = guideColor, style = guideStroke)
                            val headFraction = phase?.value?.let { raw ->
                                when (state) {
                                    AssistantAgentIndicatorState.Working -> (raw * 1.45f) % 1f
                                    AssistantAgentIndicatorState.Waiting -> (raw * 0.45f) % 1f
                                    else -> raw
                                }
                            } ?: 0.15f
                            val headIndex = headFraction * CURVE_SAMPLES
                            for (seg in 0 until trailSegments) {
                                val s0 = seg.toFloat() / trailSegments
                                val s1 = (seg + 1).toFloat() / trailSegments
                                val idx0 = ((headIndex - trailRatio * CURVE_SAMPLES * (1f - s0)) % CURVE_SAMPLES + CURVE_SAMPLES) % CURVE_SAMPLES
                                val idx1 = ((headIndex - trailRatio * CURVE_SAMPLES * (1f - s1)) % CURVE_SAMPLES + CURVE_SAMPLES) % CURVE_SAMPLES
                                val i0 = idx0.toInt().coerceIn(0, CURVE_SAMPLES)
                                val i1 = idx1.toInt().coerceIn(0, CURVE_SAMPLES)
                                val tone = lerp(surface, ink, 0.18f + 0.82f * s1 * s1)
                                drawLine(
                                    color = tone,
                                    start = Offset(xs[i0], ys[i0]),
                                    end = Offset(xs[i1], ys[i1]),
                                    strokeWidth = size.minDimension * (0.085f + 0.08f * s1),
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                }
            },
    )
}

@Composable
internal fun AssistantLiveStatus(stage: ReceivingStage?, startedAt: Long, visible: Boolean = true) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var seconds by remember(startedAt) {
        mutableLongStateOf((SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L) / 1000L)
    }
    LaunchedEffect(startedAt, lifecycle, visible) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                seconds = elapsed / 1000L
                delay(1000L - elapsed % 1000L)
            }
        }
    }
    val indicatorState = if (stage == ReceivingStage.BODY) {
        AssistantAgentIndicatorState.Working
    } else {
        AssistantAgentIndicatorState.Thinking
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistantAgentIndicator(indicatorState)
        val style = MaterialTheme.typography.bodySmall
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        Text(
            assistantReceivingLabel(stage),
            Modifier.assistantWorkingShimmer(running = true)
                .semantics { liveRegion = LiveRegionMode.Polite },
            style = style,
            color = labelColor,
        )
        Text("${seconds} 秒", style = style.tabularNums(), color = labelColor)
    }
}
