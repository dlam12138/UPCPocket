package com.upcpocket.app.ui.components

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.launch

data class CampusSheetOrigin internal constructor(
    internal val bounds: Rect,
    internal val color: Color,
    internal val radius: Dp,
    internal val viewportWidth: Int,
    internal val viewportHeight: Int,
    internal val title: String?,
    internal val source: CampusSheetSource,
    internal val returnFallback: CampusSheetOrigin? = null,
) {
    internal fun restoreFocus() {
        if (!source.restoreFocus()) returnFallback?.restoreFocus()
    }
}

fun CampusSheetOrigin.withReturnTo(fallback: CampusSheetOrigin?): CampusSheetOrigin = CampusSheetOrigin(
    bounds, color, radius, viewportWidth, viewportHeight, title, source, fallback,
)

class CampusSheetSource internal constructor(
    private val view: View, private val color: Color, private val radius: Dp, private val title: String?,
) {
    internal var coordinates: LayoutCoordinates? = null
    internal val focusRequester = FocusRequester()

    internal fun restoreFocus(): Boolean = coordinates?.isAttached == true &&
        runCatching { focusRequester.requestFocus() }.getOrDefault(false)

    fun capture(): CampusSheetOrigin? {
        val layout = coordinates?.takeIf { it.isAttached } ?: return null
        val position = layout.positionOnScreen()
        if (!position.x.isFinite() || !position.y.isFinite()) return null
        val bounds = Rect(position, Size(layout.size.width.toFloat(), layout.size.height.toFloat()))
        val root = view.rootView
        if (bounds.width <= 0f || bounds.height <= 0f || root.width <= 0 || root.height <= 0) return null
        return CampusSheetOrigin(bounds, color, radius, root.width, root.height, title, this)
    }
}

@Composable
fun rememberCampusSheetSource(color: Color = Color.Unspecified, cornerRadius: Dp = 12.dp, title: String? = null): CampusSheetSource {
    val view = LocalView.current
    return remember(view, color, cornerRadius, title) { CampusSheetSource(view, color, cornerRadius, title) }
}

fun Modifier.campusSheetSource(source: CampusSheetSource): Modifier =
    focusRequester(source.focusRequester).onGloballyPositioned { source.coordinates = it }

@Composable
fun rememberCampusSheetInputReady(): Boolean = true

@Composable
fun CampusSheetMotionHost(content: @Composable (Modifier) -> Unit) {
    content(Modifier)
}

@Composable
fun <T : Any> CampusRetainedSheet(value: T?, origin: CampusSheetOrigin?, content: @Composable (T, Boolean) -> Unit) {
    var retained by remember { mutableStateOf(value) }
    var captured by remember { mutableStateOf(origin) }
    val scope = rememberCoroutineScope()
    val latestValue by rememberUpdatedState(value)
    SideEffect {
        if (value != null) {
            retained = value
            captured = origin
        }
    }
    val reduced = rememberCampusReducedMotion()
    val view = LocalView.current
    val lifecycle = view.findViewTreeLifecycleOwner()?.lifecycle
    val lifetime = remember { Animatable(1f) }
    LaunchedEffect(value != null, reduced) {
        if (value != null) {
            lifetime.snapTo(1f)
        } else if (retained != null) {
            val restoreOrigin = captured
            if (reduced) CampusMotion.animateReducedAlphaTo(lifetime, 0f)
            retained = null
            captured = null
            if (restoreOrigin != null) {
                scope.launch {
                    withFrameNanos { }
                    if (latestValue == null && lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false) {
                        restoreOrigin.restoreFocus()
                    }
                }
            }
        } else {
            captured = null
        }
    }
    val displayed = value ?: if (reduced) retained else null
    if (displayed != null) content(displayed, value != null)
}
