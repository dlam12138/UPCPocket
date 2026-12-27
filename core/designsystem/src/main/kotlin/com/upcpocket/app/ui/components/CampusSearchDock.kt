package com.upcpocket.app.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.LocalUiStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

@Stable
class CampusSearchMotion internal constructor() {
    var editing by mutableStateOf(false)
        internal set
    internal var origin by mutableStateOf<Rect?>(null)
    internal var target by mutableStateOf<Rect?>(null)
    internal var root by mutableStateOf<Rect?>(null)
    internal var reduced by mutableStateOf(false)
    internal var restoringTitle by mutableStateOf(false)
    internal var titleActive by mutableStateOf(false)
    internal val titleFocusRequester = FocusRequester()
    internal val progress = Animatable(0f)
}

@Composable
fun rememberCampusSearchMotion(): CampusSearchMotion = remember { CampusSearchMotion() }

/** Marks a measured placeholder for the resting field or its expanded position. */
fun Modifier.campusSearchSlot(motion: CampusSearchMotion, expanded: Boolean = false): Modifier =
    onGloballyPositioned { coordinates ->
        if (!coordinates.isAttached) return@onGloballyPositioned
        val bounds = coordinates.unclippedBoundsInRoot()
        if (expanded) {
            motion.target = bounds
        } else if (bounds.width > 0f && bounds.height > 0f && !motion.editing && motion.progress.value == 0f) {
            motion.origin = bounds
        }
    }

/** Smoothly collapses the resting search slot height to 0 while editing to prevent blank gaps. */
fun Modifier.campusCollapsibleSearchSlot(motion: CampusSearchMotion): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val p = if (motion.reduced) if (motion.editing) 1f else 0f else motion.progress.value.coerceIn(0f, 1f)
        val visibleHeight = (placeable.height * (1f - p)).roundToInt().coerceAtLeast(0)
        layout(placeable.width, visibleHeight) {
            if (visibleHeight > 0) {
                placeable.place(0, 0)
            }
        }
    }

/** The title yields its space visually while the same search field moves into the slot. */
@Composable
fun Modifier.campusSearchTitle(motion: CampusSearchMotion, active: Boolean = true): Modifier {
    DisposableEffect(motion, active) {
        if (active) motion.titleActive = true
        onDispose { if (active) motion.titleActive = false }
    }
    val hidden by remember(motion) { derivedStateOf {
        val p = motion.progress.value
        if (motion.reduced) p >= 0.45f else p >= 0.27f
    } }
    return then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)
        .then(if (active) Modifier.focusRequester(motion.titleFocusRequester)
            .focusProperties { canFocus = !hidden && !motion.editing }.focusable() else Modifier)
        .graphicsLayer {
        val p = motion.progress.value
        alpha = if (motion.reduced) (1f - p * 2f).coerceIn(0f, 1f) else (1f - p / 0.3f).coerceIn(0f, 1f)
    }
}

/** Hosts one live field above the measured scaffold; [field] must apply its modifier to the input. */
@Composable
fun CampusSearchDock(
    motion: CampusSearchMotion,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactive: Boolean = enabled,
    field: @Composable (Modifier) -> Unit,
    content: @Composable () -> Unit,
) {
    val reduced = rememberCampusReducedMotion()
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val currentInteractive by rememberUpdatedState(interactive)
    val closeSearch = {
        if (!motion.restoringTitle) {
            motion.restoringTitle = true
            motion.editing = false
            keyboard?.hide()
            onCancel()
            scope.launch {
                snapshotFlow {
                    val visible = motion.progress.value < if (motion.reduced) 0.45f else 0.27f
                    !motion.restoringTitle || motion.editing || !currentInteractive || !motion.titleActive || visible
                }.first { it }
                if (!motion.restoringTitle || motion.editing || !currentInteractive || !motion.titleActive) {
                    motion.restoringTitle = false
                    return@launch
                }
                withFrameNanos { }
                val visible = motion.progress.value < if (motion.reduced) 0.45f else 0.27f
                if (motion.restoringTitle && !motion.editing && currentInteractive && motion.titleActive && visible) {
                    runCatching { motion.titleFocusRequester.requestFocus() }
                }
                motion.restoringTitle = false
            }
        }
    }
    val desktop = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK ||
        config.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH
    SideEffect { motion.reduced = reduced }
    LaunchedEffect(motion, motion.editing, reduced, desktop, interactive) {
        val target = if (interactive && motion.editing) 1f else 0f
        if (reduced) CampusMotion.animateReducedAlphaTo(motion.progress, target)
        else motion.progress.animateTo(target, tween(if (desktop) 240 else 360, easing = CampusMotion.EaseDrawer))
    }
    LaunchedEffect(interactive) {
        if (!interactive) motion.editing = false
    }
    val cancelVisible by remember(motion, reduced) { derivedStateOf {
        val p = motion.progress.value
        (if (reduced) (p * 2f - 1f).coerceIn(0f, 1f) else p) >= 0.35f
    } }
    Box(modifier.onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) motion.root = coordinates.unclippedBoundsInRoot()
    }) {
        content()
        val origin = motion.origin
        val destination = motion.target
        val root = motion.root
        if (enabled && origin != null && root != null && origin.width > 0f && origin.height > 0f) {
            val cancelWidth = with(density) { 64.dp.toPx() }
            val target = destination ?: origin
            val fieldTargetWidth = if (destination == null) origin.width else (target.width - cancelWidth).coerceAtLeast(1f)
            val rtl = direction == LayoutDirection.Rtl
            val targetX = target.left + if (rtl && destination != null) cancelWidth else 0f
            val targetY = target.top + (target.height - origin.height) / 2f
            val fieldModifier = Modifier
                .absoluteOffset {
                    val p = if (reduced) if (motion.progress.value >= 0.5f) 1f else 0f else motion.progress.value
                    IntOffset((origin.left - root.left + (targetX - origin.left) * p).roundToInt(),
                        (origin.top - root.top + (targetY - origin.top) * p).roundToInt())
                }
                .layout { measurable, constraints ->
                    val p = if (reduced) if (motion.progress.value >= 0.5f) 1f else 0f else motion.progress.value
                    val width = constraints.constrainWidth((origin.width + (fieldTargetWidth - origin.width) * p).roundToInt().coerceAtLeast(0))
                    val height = constraints.constrainHeight(origin.height.roundToInt().coerceAtLeast(0))
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) { placeable.place(0, 0) }
                }
                .graphicsLayer {
                    alpha = if (reduced) abs(2f * motion.progress.value - 1f) else 1f
                }
                .focusProperties { canFocus = interactive }
                .onFocusChanged {
                    if (interactive && it.isFocused) {
                        motion.restoringTitle = false
                        motion.editing = true
                    }
                }
            Box(Modifier.matchParentSize()
                .onPreviewKeyEvent { event ->
                    if (motion.editing && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        closeSearch()
                        true
                    } else false
                }
                .onFocusChanged {
                    if (!it.hasFocus) {
                        motion.editing = false
                        motion.restoringTitle = false
                    }
                }
                .focusGroup()) {
                field(fieldModifier)
                if (destination != null) {
                CampusSearchCancelButton(
                    onClick = closeSearch,
                    enabled = (motion.editing && cancelVisible) || motion.restoringTitle,
                    modifier = Modifier
                        .then(if (cancelVisible) Modifier else Modifier.clearAndSetSemantics { })
                        .onPreviewKeyEvent { event ->
                            val activation = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.DirectionCenter
                            if (activation && ((motion.editing && cancelVisible) || motion.restoringTitle)) {
                                if (event.type == KeyEventType.KeyUp) closeSearch()
                                true
                            } else false
                        }
                        .absoluteOffset {
                            val p = if (reduced) 1f else motion.progress.value
                            val x = if (rtl) target.left else target.right - cancelWidth
                            IntOffset((x - root.left + (1f - p) * (if (rtl) -cancelWidth else cancelWidth)).roundToInt(),
                                (target.top - root.top).roundToInt())
                        }
                        .width(with(density) { cancelWidth.toDp() })
                        .height(with(density) { target.height.toDp() })
                        .graphicsLayer {
                            val p = motion.progress.value
                            alpha = if (reduced) (p * 2f - 1f).coerceIn(0f, 1f) else p
                        },
                )
                }
            }
        }
    }
}

@Composable
private fun CampusSearchCancelButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier) {
    if (LocalUiStyle.current == UiStyle.COMMA_GLASS) {
        GlassTextButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text("取消") }
    } else {
        TextButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text("取消") }
    }
}
