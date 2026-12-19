package com.upcpocket.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.theme.isDarkTheme
import kotlinx.coroutines.delay

private const val SKELETON_SWEEP_MS = 1200

/**
 * Delays showing a loader so fast waits (< [delayMillis]) do not flicker, and keeps it visible
 * for at least [minDisplayMillis] once shown.
 */
@Composable
fun rememberDelayedLoading(
    loading: Boolean,
    delayMillis: Long = 200L,
    minDisplayMillis: Long = 500L,
): Boolean {
    var visible by remember { mutableStateOf(false) }
    var shownAtMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(loading, delayMillis, minDisplayMillis) {
        if (loading) {
            if (!visible) {
                delay(delayMillis.coerceAtLeast(0L))
                shownAtMs = SystemClock.elapsedRealtime()
                visible = true
            }
        } else if (visible) {
            val elapsed = (SystemClock.elapsedRealtime() - shownAtMs).coerceAtLeast(0L)
            val remaining = (minDisplayMillis - elapsed).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            visible = false
        }
    }
    return visible
}

@Composable
private fun rememberSkeletonPhase(reduced: Boolean): State<Float>? {
    if (reduced) return null
    val transition = rememberInfiniteTransition(label = "CampusSkeleton")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SKELETON_SWEEP_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "CampusSkeletonPhase",
    )
}

/**
 * Theme-aware skeleton placeholder block. Animates purely in the Draw phase and stays static when
 * system reduced motion is enabled.
 */
@Composable
fun CampusSkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
    phaseProvider: (() -> Float)? = null,
) {
    val reduced = rememberCampusReducedMotion()
    val ownPhase = if (phaseProvider == null) rememberSkeletonPhase(reduced) else null
    val activePhaseProvider: (() -> Float)? = phaseProvider ?: ownPhase?.let { state -> { state.value } }
    val dark = isDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val baseColor = if (dark) {
        scheme.onSurface.copy(alpha = 0.08f)
    } else {
        scheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }
    val highlightColor = if (dark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.65f)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val bandWidth = (size.width * 0.6f).coerceAtLeast(64.dp.toPx())
                val travel = size.width + bandWidth * 2f
                val shimmerBrush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, highlightColor, Color.Transparent),
                    start = Offset.Zero,
                    end = Offset(bandWidth, size.height * 0.25f),
                )
                onDrawBehind {
                    drawRect(baseColor)
                    val progress = activePhaseProvider?.invoke()
                    if (!reduced && progress != null && size.width > 0f && size.height > 0f) {
                        val left = -bandWidth + travel * progress
                        translate(left = left) {
                            drawRect(
                                brush = shimmerBrush,
                                topLeft = Offset.Zero,
                                size = Size(bandWidth, size.height),
                            )
                        }
                    }
                }
            },
    )
}

/** Layout-matched skeleton list matching standard `GlassCard` list items. */
@Composable
fun CampusSkeletonCardList(
    itemCount: Int = 4,
    modifier: Modifier = Modifier,
    showIconPlaceholder: Boolean = false,
    contentDescription: String = "正在加载列表",
) {
    val reduced = rememberCampusReducedMotion()
    val phase = rememberSkeletonPhase(reduced)
    val provider: (() -> Float)? = phase?.let { state -> { state.value } }
    val titleFractions = remember { listOf(0.58f, 0.72f, 0.50f, 0.66f) }
    val subFractions = remember { listOf(0.84f, 0.62f, 0.78f, 0.54f) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { this.contentDescription = contentDescription },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(itemCount.coerceAtLeast(1)) { index ->
            GlassCard(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (showIconPlaceholder) {
                        CampusSkeletonBlock(
                            modifier = Modifier.size(38.dp),
                            shape = CircleShape,
                            phaseProvider = provider,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CampusSkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(titleFractions[index % titleFractions.size])
                                .height(16.dp),
                            phaseProvider = provider,
                        )
                        CampusSkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(subFractions[index % subFractions.size])
                                .height(12.dp),
                            phaseProvider = provider,
                        )
                    }
                }
            }
        }
    }
}

/** 2×2 metric skeleton grid matching `GradesMetricGrid` and `HomeCampusOverview`. */
@Composable
fun CampusSkeletonMetricGrid(
    modifier: Modifier = Modifier,
    contentDescription: String = "正在加载概览数据",
) {
    val reduced = rememberCampusReducedMotion()
    val phase = rememberSkeletonPhase(reduced)
    val provider: (() -> Float)? = phase?.let { state -> { state.value } }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { this.contentDescription = contentDescription },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(2) {
                    GlassCard(Modifier.weight(1f)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CampusSkeletonBlock(
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(22.dp),
                                phaseProvider = provider,
                            )
                            CampusSkeletonBlock(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .height(12.dp),
                                phaseProvider = provider,
                            )
                            Spacer(Modifier.height(2.dp))
                            CampusSkeletonBlock(
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .height(10.dp),
                                phaseProvider = provider,
                            )
                        }
                    }
                }
            }
        }
    }
}
