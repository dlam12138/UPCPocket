package com.upcpocket.app.campusassistant

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos

private val LocalAssistantPulse = staticCompositionLocalOf<State<Float>?> { null }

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
    val phase = LocalAssistantPulse.current
    val color = MaterialTheme.colorScheme.primary
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.size(16.dp)) {
            val step = size.minDimension / 3
            for (row in 0..2) for (column in 0..2) {
                val pulse = phase?.value?.let { cos(2 * PI * (it - (row + column) * .12)) }
                drawCircle(
                    color = color,
                    radius = step * .28f,
                    center = Offset((column + .5f) * step, (row + .5f) * step),
                    alpha = pulse?.let { (.6 + .36 * it).toFloat() } ?: .75f,
                )
            }
        }
        val style = MaterialTheme.typography.bodySmall
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        Text(assistantReceivingLabel(stage), Modifier.assistantWorkingShimmer(running = true)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = style, color = labelColor)
        Text("${seconds} 秒", style = style.copy(fontFeatureSettings = "tnum"), color = labelColor)
    }
}
