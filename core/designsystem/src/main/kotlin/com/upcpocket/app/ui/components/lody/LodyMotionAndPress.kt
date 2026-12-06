/*
 * Adapted from LodyAI/lody-android LodyDimens.kt, LodyControls.kt, and LodyTheme.kt
 * (commit ead28b8d33bd47b739afb109adb8090352d6f0d3, MIT).
 * Spring & press physics synced from afk-surf/comma (AGPL-3.0-only).
 * See assets/third-party/lody-android/NOTICE.md and assets/licenses/AGPL-3.0.txt.
 */
package com.upcpocket.app.ui.components.lody

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/** Opacity / menu transition timings matching Lody & `afk-surf/comma`. */
object LodyMotion {
    const val baseMillis: Int = 220
    const val menuEnterMillis: Int = 120
    const val menuExitMillis: Int = 80

    val smoothOut: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val softInOut: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
}

/** Springs matching Lody's iOS & `afk-surf/comma` physics. */
object LodySpring {
    fun <T> smooth(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 246.7f)
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = 0.88f, stiffness = 438.6f)
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.7f, stiffness = 157.9f)
    fun <T> spatial(): SpringSpec<T> = spring(dampingRatio = 0.90f, stiffness = 275f)
    fun <T> size(): SpringSpec<T> = spring(dampingRatio = 0.96f, stiffness = 273f)
    fun <T> scale(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 600f)

    fun glassPressRise(): SpringSpec<Float> = spring(dampingRatio = 0.90f, stiffness = 500f, visibilityThreshold = 0.002f)
    fun glassPressRebound(): SpringSpec<Float> = spring(dampingRatio = 0.40f, stiffness = 900f, visibilityThreshold = 0.002f)

    fun menuMorphOpenTall(): SpringSpec<Float> = spring(dampingRatio = 0.92f, stiffness = 1600f, visibilityThreshold = 0.002f)
    fun menuMorphOpenWide(): SpringSpec<Float> = spring(dampingRatio = 0.95f, stiffness = 1200f, visibilityThreshold = 0.002f)
    fun menuMorphCloseWide(): SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 1500f, visibilityThreshold = 0.002f)
    fun menuMorphCloseTall(): SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 1100f, visibilityThreshold = 0.002f)
}

internal const val LodyGlassPressGrowth = 0.22f

internal fun lodyGlassPressScale(width: Float, height: Float, growth: Float = LodyGlassPressGrowth): Float {
    if (width <= 0f || height <= 0f) return 1f
    return 1f + growth * min(1f, min(width, height) / max(width, height))
}

@Stable
class LodyGlassPressState internal constructor(private val amount: Animatable<Float, AnimationVector1D>) {
    /** Raw spring progress (may rebound slightly below 0 on release). */
    val raw: Float get() = amount.value

    /** Clamped 0..1 glass whitening amount for [lodyFloatingSurface] / [lodyFloatingCapsule]. */
    val press: Float get() = amount.value.coerceIn(0f, 1f)
}

/**
 * Drives interactive Liquid Glass press physics: rises with [LodySpring.glassPressRise] and
 * rebounds with [LodySpring.glassPressRebound], honouring reduced motion.
 */
@Composable
fun rememberLodyGlassPress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): LodyGlassPressState {
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberCampusReducedMotion()
    val amount = remember { Animatable(0f) }
    LaunchedEffect(pressed, enabled, reducedMotion) {
        if (reducedMotion) {
            amount.snapTo(0f)
            return@LaunchedEffect
        }
        if (pressed && enabled) {
            amount.animateTo(1f, LodySpring.glassPressRise())
        } else if (amount.value != 0f || amount.targetValue != 0f) {
            amount.animateTo(0f, LodySpring.glassPressRebound())
        }
    }
    return remember(amount) { LodyGlassPressState(amount) }
}

/** Applies glass swell & jelly rebound in the graphics layer without recomposition. */
fun Modifier.lodyGlassPress(state: LodyGlassPressState, growth: Float = LodyGlassPressGrowth): Modifier =
    graphicsLayer {
        val a = state.raw
        if (a != 0f) {
            val s = 1f + (lodyGlassPressScale(size.width, size.height, growth) - 1f) * a
            scaleX = s
            scaleY = s
        }
    }

/** Tactile spring shrink press matching Lody controls. */
@Composable
fun Modifier.lodyTactilePress(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberCampusReducedMotion()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(pressed, pressedScale, enabled, reducedMotion) {
        val target = if (pressed && enabled && !reducedMotion) pressedScale else 1f
        if (reducedMotion) {
            scale.snapTo(target)
        } else {
            scale.animateTo(target, LodySpring.scale())
        }
    }
    return graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Flat instant pressed-ink highlight (6% primary text ink): paints while a press is active and
 * clears immediately on release without Material's expanding wave.
 */
internal data class LodyPressIndication(val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        LodyPressIndicationNode(interactionSource, color)
}

private class LodyPressIndicationNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
) : Modifier.Node(), DrawModifierNode {
    private var pressed = false

    override fun onAttach() {
        coroutineScope.launch {
            var activePresses = 0
            interactionSource.interactions.collect { interaction ->
                val wasPressed = activePresses > 0
                when (interaction) {
                    is PressInteraction.Press -> activePresses++
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        activePresses = (activePresses - 1).coerceAtLeast(0)
                    }
                }
                val nowPressed = activePresses > 0
                if (nowPressed != wasPressed) {
                    pressed = nowPressed
                    invalidateDraw()
                }
            }
        }
    }

    override fun onDetach() {
        pressed = false
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (pressed) {
            drawRect(color = color)
        }
    }
}
