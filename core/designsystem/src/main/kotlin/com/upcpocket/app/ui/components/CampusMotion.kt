package com.upcpocket.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Shared motion tokens for the campus UI. */
object CampusMotion {
    val EaseOutStrong = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    const val PRESS_MS = 140
    const val MICRO_MS = 180
    const val TRANSITION_MS = 240
    const val EXIT_MS = 180
    const val REDUCED_FADE_MS = 150

    suspend fun animateReducedAlphaTo(alpha: Animatable<Float, AnimationVector1D>, targetAlpha: Float) {
        animateReducedAlphaTo(alpha, targetAlpha, REDUCED_FADE_MS)
    }

    internal suspend fun animateReducedAlphaTo(
        alpha: Animatable<Float, AnimationVector1D>,
        targetAlpha: Float,
        durationMillis: Int,
    ) {
        withContext(object : MotionDurationScale { override val scaleFactor = 1f }) {
            alpha.animateTo(targetAlpha, tween(durationMillis, easing = LinearEasing))
        }
    }

    fun <T> snappySpring(): SpringSpec<T> = spring(dampingRatio = 0.84f, stiffness = 480f)

    fun <T> tactileSpring(): SpringSpec<T> = spring(dampingRatio = 0.74f, stiffness = 520f)
}

/** Adds an interruptible press scale while observing press state only in the draw phase. */
@Composable
fun Modifier.campusPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.98f,
): Modifier {
    val reduced = rememberCampusReducedMotion()
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reduced) pressedScale else 1f,
        animationSpec = CampusMotion.tactileSpring(),
        label = "Campus press scale",
    )
    return graphicsLayer {
        scaleX = if (reduced) 1f else scale
        scaleY = if (reduced) 1f else scale
    }
}

/**
 * Keeps dialog content composed through its exit animation. Keep this composable in the tree
 * while changing [visible]; it removes the dialog content after the transition finishes.
 *
 * The supplied modifier uses a graphics layer for alpha/scale and a layout-phase offset. Compose's
 * standard animations honor the system animation duration scale.
 */
@Composable
fun CampusDialogContainer(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val reduced = rememberCampusReducedMotion()
    val progress = remember { Animatable(0f) }
    val contentPresent = remember { mutableStateOf(visible) }
    LaunchedEffect(visible, reduced) {
        if (visible) contentPresent.value = true
        if (reduced) {
            CampusMotion.animateReducedAlphaTo(progress, if (visible) 1f else 0f)
        } else progress.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (visible) CampusMotion.TRANSITION_MS else CampusMotion.EXIT_MS,
                easing = CampusMotion.EaseOutStrong,
            ),
        )
        if (!visible) contentPresent.value = false
    }

    val isContentPresent = contentPresent.value
    if (visible || isContentPresent) {
        content(
            modifier
                .graphicsLayer {
                    val animatedProgress = progress.value
                    this.alpha = animatedProgress
                    scaleX = if (reduced) 1f else 0.95f + 0.05f * animatedProgress
                    scaleY = if (reduced) 1f else 0.95f + 0.05f * animatedProgress
                }
                .offset {
                    IntOffset(x = 0, y = (if (reduced) 0f else (1f - progress.value) * 4.dp.toPx()).roundToInt())
                }
                .windowExitGuard(!visible)
                .composed {
                    ManageDialogWindowFocus(visible)
                    Modifier
                },
        )
    }
}

/** Prevents repeated platform dismiss events while a visible dialog is closing. */
@Composable
internal fun rememberSingleDialogDismissRequest(
    visible: Boolean,
    onDismissRequest: () -> Unit,
): () -> Unit {
    val dispatched = remember(visible) { mutableStateOf(false) }
    return remember(visible, onDismissRequest, dispatched) {
        {
            if (visible && !dispatched.value) {
                dispatched.value = true
                onDismissRequest()
            }
        }
    }
}
