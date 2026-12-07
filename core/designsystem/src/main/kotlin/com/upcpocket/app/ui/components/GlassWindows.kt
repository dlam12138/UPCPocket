package com.upcpocket.app.ui.components

import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.MutableWindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.Rect
import com.upcpocket.app.ui.theme.isDarkTheme
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.ui.components.lody.LodyGlassDropdownMenu
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
import com.upcpocket.app.ui.components.lody.lodyGlassMenuItemColors
import com.upcpocket.app.ui.components.lody.lodyHeaderFade
import com.upcpocket.app.ui.theme.LocalUiStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

@Composable
fun CampusScrollTitleHost(title: CampusScrollTitle, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    val direction = LocalLayoutDirection.current
    val reduced = rememberCampusReducedMotion()
    val fade = remember(title) { Animatable(0f) }
    DisposableEffect(title, layer) {
        title.layer = layer
        title.fade = fade
        onDispose {
            if (title.layer === layer) {
                title.layer = null
                title.frameReady = false
                title.fade = null
                title.hostBounds = null
                title.sourceBounds = null
                title.barBounds = null
                title.toolbarBounds = null
                title.actionBounds = null
                title.targetBounds = null
            }
        }
    }
    androidx.compose.runtime.SideEffect { title.reduced = reduced }
    LaunchedEffect(title, reduced) {
        title.fadeReady = false
        if (reduced) {
            var first = true
            snapshotFlow {
                if (title.offset == null || title.barBounds == null) null
                else if (title.hasActor()) title.progress() >= .5f
                else (title.offset?.invoke() ?: 0) > 0
            }.filterNotNull().distinctUntilChanged().collectLatest { collapsed ->
                val value = if (collapsed) 1f else 0f
                if (first) {
                    fade.snapTo(value)
                    title.fadeReady = true
                    first = false
                } else CampusMotion.animateReducedAlphaTo(fade, value)
            }
        }
    }
    CampusScrollTitleScene(title, modifier, layer, reduced, direction, content)
}

/**
 * Window chrome uses a cached glass fill and a finite entrance glint. Native Material 3 owns focus,
 * popup positioning, dismissal, scrolling, insets and accessibility. Nested controls never
 * sample the activity's live backdrop from a separate dialog/popup window.
 */
@Composable
internal fun Modifier.glassWindowMaterial(
    shape: Shape,
    baseColor: Color,
    reveal: () -> Float = { 1f },
    drawBase: Boolean = true,
): Modifier {
    if (!LocalUiStyle.current.usesGlassMaterials || baseColor.alpha == 0f) return this
    val dark = baseColor.luminance() < 0.5f
    // Keep a continuous themed body behind text and the existing cached sheen.
    val backing = baseColor.copy(alpha = 0.96f)
    val top = Color.White.copy(alpha = if (dark) 0.075f else 0.11f).compositeOver(backing)
    val bottom = Color.White.copy(alpha = if (dark) 0.025f else 0.045f).compositeOver(backing)
    val edgeTop = Color.White.copy(alpha = if (dark) 0.24f else 0.40f)
    val edgeBottom = Color.White.copy(alpha = if (dark) 0.08f else 0.14f)
    val commaContour = drawBase && LocalUiStyle.current == UiStyle.COMMA_GLASS
    val material = drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val fill = Brush.linearGradient(
            0f to top, 1f to bottom,
            start = Offset(size.width * 0.3f, 0f),
            end = Offset(size.width * 0.65f, size.height),
        )
        val rim = Brush.verticalGradient(listOf(edgeTop, edgeBottom))
        val stroke = Stroke(1.dp.toPx())
        val clip = when (outline) {
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Generic -> outline.path
        }
        val glintWidth = size.width * 0.42f
        val glint = Brush.horizontalGradient(
            listOf(Color.Transparent, Color.White, Color.Transparent),
            startX = 0f,
            endX = glintWidth.coerceAtLeast(1f),
        )
        val glintSize = Size(glintWidth, size.height)
        val glintOpacity = if (dark) 0.12f else 0.20f
        onDrawBehind {
            if (drawBase) {
                drawOutline(outline, fill)
                if (!commaContour) drawOutline(outline, rim, style = stroke)
            }
            // Only this draw phase observes the short-lived animation. Brushes/outline stay cached.
            val progress = reveal().coerceIn(0f, 1f)
            if (progress > 0f && progress < 1f) {
                val opacity = sin(progress * PI).toFloat() * glintOpacity
                clipPath(clip) {
                    translate(left = -glintWidth + progress * (size.width + glintWidth)) {
                        drawRect(glint, size = glintSize, alpha = opacity)
                    }
                }
            }
        }
    }
    return if (commaContour) material.commaGlassHighlight(shape) else material
}

/** Animatable honors Compose's duration scale; there is no idle ticker or delayed dismissal. */
@Composable
internal fun rememberWindowReveal(
    key: Any = Unit,
    active: Boolean = true,
    durationMillis: Int = 360,
): Animatable<Float, AnimationVector1D> {
    val scope = rememberCoroutineScope()
    val motionEnabled = scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val reveal = remember(key) { Animatable(if (active && motionEnabled) 0f else 1f) }
    LaunchedEffect(reveal, active, durationMillis) {
        if (!active || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            reveal.snapTo(1f)
        } else {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing))
        }
    }
    return reveal
}

@Composable
private fun glassWindowActive(): Boolean = LocalUiStyle.current.usesGlassMaterials

internal class GlassSheetVisibility {
    var count by mutableIntStateOf(0)
}

internal val LocalGlassSheetVisibility = staticCompositionLocalOf<GlassSheetVisibility?> { null }

/** Keeps the floating controls behind a translucent sheet from reading as part of the sheet. */
@Composable
fun isModalSheetVisible(): Boolean = (LocalGlassSheetVisibility.current?.count ?: 0) > 0

/** Observes [LocalGlassSheetVisibility] inside a deferred state read so callers avoid composing on sheet transitions. */
@Composable
fun rememberModalSheetVisible(): State<Boolean> {
    val sheets = LocalGlassSheetVisibility.current
    return remember(sheets) { derivedStateOf { (sheets?.count ?: 0) > 0 } }
}

/** Glass-only visibility for controls that should react to the translucent sheet treatment. */
@Composable
fun isGlassSheetVisible(): Boolean =
    (glassWindowActive() || LocalUiStyle.current.usesLodyGlass) && isModalSheetVisible()

internal val LocalInLodyTopBarAction = staticCompositionLocalOf { false }

@Composable
private fun LodyTopBarCapsuleSlot(
    startPadding: Dp = 0.dp,
    endPadding: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Layout(
        content = {
            Row(
                modifier = Modifier.lodyFloatingCapsule(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalInLodyTopBarAction provides true) {
                    content()
                }
            }
        },
    ) { measurables, constraints ->
        val startPx = startPadding.roundToPx()
        val endPx = endPadding.roundToPx()
        val placeable = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        if (placeable.width <= 0 || placeable.height <= 0) {
            layout(0, 0) {}
        } else {
            layout(placeable.width + startPx + endPx, placeable.height) {
                placeable.placeRelative(startPx, 0)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    if (LocalUiStyle.current.usesLodyGlass) {
        TopAppBar(
            title = title,
            modifier = modifier.lodyHeaderFade(),
            navigationIcon = {
                LodyTopBarCapsuleSlot(startPadding = 8.dp) {
                    navigationIcon()
                }
            },
            actions = {
                LodyTopBarCapsuleSlot(endPadding = 8.dp) {
                    actions()
                }
            },
            expandedHeight = expandedHeight,
            windowInsets = windowInsets,
            colors = colors.copy(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
            scrollBehavior = scrollBehavior,
        )
        return
    }
    val transparentBar = glassWindowActive() || com.upcpocket.app.ui.theme.LocalHasCustomBackground.current
    GlassNestedSurface {
        TopAppBar(
            title = title,
            // A full-width painted pane reads as a band, so glass / custom-background top bars stay transparent.
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            expandedHeight = expandedHeight,
            windowInsets = windowInsets,
            colors = if (transparentBar) colors.copy(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ) else colors,
            scrollBehavior = scrollBehavior,
        )
    }
}

@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
    visible: Boolean = true,
) {
    val glass = glassWindowActive()
    val dismissRequest = rememberSingleDialogDismissRequest(visible, onDismissRequest)
    CampusDialogContainer(
        visible = visible,
        modifier = modifier,
    ) { dialogModifier ->
        GlassNestedSurface {
            AlertDialog(
                onDismissRequest = dismissRequest,
                confirmButton = confirmButton,
                modifier = dialogModifier.glassWindowMaterial(shape, containerColor),
                dismissButton = dismissButton,
                icon = icon,
                title = title,
                text = text,
                shape = shape,
                containerColor = if (glass) Color.Transparent else containerColor,
                iconContentColor = iconContentColor,
                titleContentColor = titleContentColor,
                textContentColor = textContentColor,
                tonalElevation = if (glass) 0.dp else tonalElevation,
                properties = properties,
            )
        }
    }
}


/** A restrained light wash inside the moving native sheet, without a second outline. */
@Composable
private fun Modifier.commaSheetLight(): Modifier {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return drawWithCache {
        val wash = Brush.verticalGradient(
            0f to Color.Transparent,
            0.16f to Color.White.copy(alpha = if (dark) 0.045f else 0.08f),
            0.4f to Color.Transparent,
            1f to Color.Black.copy(alpha = if (dark) 0.035f else 0.015f),
        )
        onDrawBehind { drawRect(wash) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState? = null,
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    sheetGesturesEnabled: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    visible: Boolean = true,
    skipPartiallyExpanded: Boolean = false,
    useGlass: Boolean = true,
    canDismiss: () -> Boolean = { true },
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = glassWindowActive() && useGlass
    val actualSheetState = sheetState ?: rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val reduced = rememberCampusReducedMotion()
    val comma = glass && LocalUiStyle.current == UiStyle.COMMA_GLASS
    val sheetColor = if (comma && containerColor == BottomSheetDefaults.ContainerColor)
        containerColor.copy(alpha = 0.96f) else containerColor
    if (!reduced && !visible) return
    if (reduced) {
        ReducedGlassSheet(
            visible = visible, onDismissRequest = onDismissRequest, canDismiss = canDismiss,
            modifier = modifier, skipPartiallyExpanded = skipPartiallyExpanded,
            startExpanded = actualSheetState.currentValue == SheetValue.Expanded,
            sheetMaxWidth = sheetMaxWidth, sheetGesturesEnabled = sheetGesturesEnabled,
            shape = shape, containerColor = sheetColor, contentColor = contentColor,
            tonalElevation = tonalElevation, scrimColor = scrimColor, dragHandle = dragHandle,
            contentWindowInsets = contentWindowInsets, glass = glass, properties = properties, content = content,
        )
        return
    }
    if (useGlass) RegisterGlassSheetVisibility()
    val sheet: @Composable () -> Unit = {
        // Apply top insets outside ModalBottomSheet so draggableAnchors measures against a stable
        // height and avoids M3 1.4.0's consumeWindowInsets(offset) + contentWindowInsets crawl loop.
        val resolvedInsets = contentWindowInsets()
        val topInsets = resolvedInsets.only(WindowInsetsSides.Top)
        val innerInsets = resolvedInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier.windowInsetsPadding(topInsets),
            sheetState = actualSheetState,
            sheetMaxWidth = sheetMaxWidth,
            sheetGesturesEnabled = sheetGesturesEnabled,
            shape = shape,
            containerColor = if (comma) sheetColor else if (glass && containerColor.alpha > 0f) {
                containerColor.copy(alpha = 0.96f)
            } else containerColor,
            contentColor = contentColor,
            tonalElevation = if (glass) 0.dp else tonalElevation,
            scrimColor = scrimColor,
            dragHandle = dragHandle,
            contentWindowInsets = { innerInsets },
            properties = properties,
        ) {
            // The native sheet positions its surface after applying the caller's modifier.
            // Draw the sheen inside the translated surface, beneath the sheet's own controls.
            if (comma && containerColor.alpha > 0f) {
                Column(Modifier.fillMaxWidth().commaSheetLight(), content = content)
            } else if (glass && !comma && containerColor.alpha > 0f) {
                val reveal = rememberWindowReveal(
                    key = actualSheetState,
                    active = actualSheetState.targetValue != SheetValue.Hidden || actualSheetState.isVisible,
                )
                Column(
                    Modifier.fillMaxWidth()
                        .glassWindowMaterial(shape, containerColor, reveal = { reveal.value }, drawBase = false),
                    content = content,
                )
            } else {
                content()
            }
        }
    }
    if (useGlass) GlassNestedSurface(sheet) else sheet()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    shape: Shape = DatePickerDefaults.shape,
    tonalElevation: Dp = DatePickerDefaults.TonalElevation,
    colors: DatePickerColors = DatePickerDefaults.colors(),
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    visible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val uiStyle = LocalUiStyle.current
    val glass = glassWindowActive()
    val isUpc = uiStyle == UiStyle.UPC
    val dark = isDarkTheme()
    val dismissRequest = rememberSingleDialogDismissRequest(visible, onDismissRequest)
    // Match the year-list surface to the dialog's opaque glass backing.
    val backingColor = if (glass) {
        glassDatePickerContainerColor(colors.containerColor)
    } else {
        colors.containerColor
    }
    val upcContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val upcBorder = BorderStroke(
        0.5.dp,
        if (dark) Color.White.copy(alpha = 0.11f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
    )
    CampusDialogContainer(
        visible = visible,
        modifier = modifier,
    ) { dialogModifier ->
        GlassNestedSurface {
            DatePickerDialog(
                onDismissRequest = dismissRequest,
                confirmButton = confirmButton,
                modifier = dialogModifier
                    .glassWindowMaterial(shape, backingColor)
                    .then(if (isUpc) Modifier.border(upcBorder, shape) else Modifier),
                dismissButton = dismissButton,
                shape = shape,
                tonalElevation = if (glass || isUpc) 0.dp else tonalElevation,
                colors = when {
                    glass -> colors.copy(containerColor = Color.Transparent)
                    isUpc -> colors.copy(containerColor = upcContainerColor)
                    else -> colors
                },
                properties = properties,
                content = content,
            )
        }
    }
}

@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset.Zero,
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    useGlass: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalUiStyle.current.usesLodyGlass && useGlass) {
        LodyGlassDropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            offset = offset,
            shape = RoundedCornerShape(22.dp),
            properties = properties,
            scrollState = scrollState,
            content = content,
        )
        return
    }
    val glass = glassWindowActive() && useGlass
    ReducedGlassMenu(expanded, onDismissRequest, modifier, offset, scrollState, properties,
        shape, containerColor, tonalElevation, shadowElevation, border, glass, content)
}

@Composable
fun GlassDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = MenuDefaults.itemColors(),
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    val resolvedColors = if (LocalUiStyle.current.usesLodyGlass && colors == MenuDefaults.itemColors()) {
        lodyGlassMenuItemColors()
    } else {
        colors
    }
    val menuMotion = LocalMenuMotion.current
    val glass = glassWindowActive() && (menuMotion?.glass != false)
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val item = remember { MenuItemMotion() }
    SideEffect { item.enabled = enabled }
    if (menuMotion != null) {
        DisposableEffect(menuMotion, item) {
            menuMotion.items.add(item)
            onDispose {
                menuMotion.items.remove(item)
                if (menuMotion.highlightOwner === item) menuMotion.highlightOwner = null
            }
        }
        LaunchedEffect(menuMotion, item, focused, hovered, pressed, enabled) {
            item.active = enabled && (focused || hovered || pressed)
            if (item.active) menuMotion.highlightOwner = item
            else if (menuMotion.highlightOwner === item) menuMotion.highlightOwner = menuMotion.items.lastOrNull { it.active }
        }
    }
    var decoration = modifier
    if (menuMotion != null) {
        decoration = decoration.onGloballyPositioned { coordinates ->
            val topLeft = coordinates.positionInRoot()
            item.bounds = Rect(topLeft, Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
        }
        val interactive by remember(menuMotion, item) {
            derivedStateOf { menuItemInteractive(menuMotion, item) }
        }
        decoration = decoration.windowExitGuard(!interactive)
        if (!menuMotion.reduced) decoration = decoration.graphicsLayer {
            val itemAlpha = if (menuMotion.entryComplete || menuMotion.scrollState.value != menuMotion.openScroll) {
                1f
            } else {
                val bounds = item.bounds
                val viewport = menuMotion.viewport
                if (bounds.bottom <= viewport.top || bounds.top >= viewport.bottom) {
                    1f
                } else {
                    val index = menuMotion.items.count { other ->
                        other !== item && other.bounds.bottom > viewport.top && other.bounds.top < viewport.bottom && other.bounds.top < bounds.top
                    }
                    menuItemAlpha(menuMotion.entryClock.value, menuMotion.durationMillis, index)
                }
            }
            alpha = itemAlpha
            translationY = (1f - itemAlpha) * 4.dp.toPx()
        }
    }
    if (glass && enabled) decoration = decoration.glassPressHighlight(RectangleShape, interactions)
    GlassNestedSurface {
        DropdownMenuItem(
            text = text, onClick = onClick, modifier = decoration, leadingIcon = leadingIcon,
            trailingIcon = trailingIcon, enabled = enabled, colors = resolvedColors,
            contentPadding = contentPadding, interactionSource = interactions,
        )
    }

}

@Composable
private fun rememberReducedWindowAlpha(visible: Boolean): Animatable<Float, AnimationVector1D> {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        CampusMotion.animateReducedAlphaTo(alpha, if (visible) 1f else 0f)
    }
    return alpha
}

internal class ReducedMenuPositionProvider(
    private val offset: IntOffset,
    private val verticalMargin: Int,
    private val onPositioned: (IntRect, IntRect) -> Unit = { _, _ -> },
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val dx = if (layoutDirection == LayoutDirection.Ltr) offset.x else -offset.x
        val start = (if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - width) + dx
        val end = (if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - width else anchorBounds.left) + dx
        val fallbackX = if (width >= windowSize.width) (windowSize.width - width) / 2
            else if (anchorBounds.center.x < windowSize.width / 2) 0 else windowSize.width - width
        val x = listOf(start, end).firstOrNull { it >= 0 && it + width <= windowSize.width } ?: fallbackX
        val fallbackY = if (height >= windowSize.height - 2 * verticalMargin) (windowSize.height - height) / 2
            else if (anchorBounds.center.y < windowSize.height / 2) verticalMargin
            else windowSize.height - verticalMargin - height
        val y = listOf(anchorBounds.bottom + offset.y, anchorBounds.top - height + offset.y,
            anchorBounds.top - height / 2 + offset.y)
            .firstOrNull { it >= verticalMargin && it + height <= windowSize.height - verticalMargin } ?: fallbackY
        onPositioned(anchorBounds, IntRect(x, y, x + width, y + height))
        return IntOffset(x, y)
    }
}

internal fun menuPivot(anchorStart: Int, anchorEnd: Int, menuStart: Int, menuEnd: Int): Float = when {
    menuStart >= anchorEnd -> 0f
    menuEnd <= anchorStart -> 1f
    menuEnd == menuStart -> 0f
    else -> ((maxOf(anchorStart, menuStart) + minOf(anchorEnd, menuEnd)) / 2f - menuStart) / (menuEnd - menuStart)
}

private val menuItemStartFraction = campusBackSeekFraction((0.45f - 0.02f) / 0.98f)

internal fun menuItemStartMillis(panelDuration: Int, index: Int): Float =
    panelDuration * menuItemStartFraction + index.coerceAtLeast(0) * 25f

internal fun menuItemAlpha(elapsedMillis: Float, panelDuration: Int, index: Int): Float =
    ((elapsedMillis - menuItemStartMillis(panelDuration, index)) / 90f).coerceIn(0f, 1f)

internal fun menuEntryDurationMillis(panelDuration: Int, visibleItems: Int): Int =
    maxOf(panelDuration, kotlin.math.ceil(menuItemStartMillis(panelDuration, (visibleItems - 1).coerceAtLeast(0)) + 90f).toInt())

private class MenuItemMotion {
    var bounds by mutableStateOf(Rect.Zero)
    var active = false
    var enabled by mutableStateOf(true)
}

private class MenuMotion(
    val progress: Animatable<Float, AnimationVector1D>, val reduced: Boolean,
    val durationMillis: Int, val glass: Boolean, val scrollState: ScrollState,
) {
    val items = mutableStateListOf<MenuItemMotion>()
    val entryClock = Animatable(0f)
    var entryComplete by mutableStateOf(false)
    var viewport by mutableStateOf(Rect.Zero)
    var highlightOwner by mutableStateOf<MenuItemMotion?>(null)
    var openScroll = scrollState.value
}

private fun menuItemInViewport(motion: MenuMotion, item: MenuItemMotion): Boolean =
    item.bounds.bottom > motion.viewport.top && item.bounds.top < motion.viewport.bottom &&
        item.bounds.width > 0f && motion.viewport.height > 0f

private fun menuItemInteractive(motion: MenuMotion, item: MenuItemMotion): Boolean {
    if (item.bounds.width <= 0f || motion.viewport.height <= 0f) return false
    if (motion.reduced) return motion.progress.value > 0f
    if (motion.entryComplete || motion.scrollState.value != motion.openScroll) return true
    if (!menuItemInViewport(motion, item)) return false
    val index = motion.items.count { other ->
        other !== item && menuItemInViewport(motion, other) && other.bounds.top < item.bounds.top
    }
    return menuItemAlpha(motion.entryClock.value, motion.durationMillis, index) > 0f
}

private val LocalMenuMotion = staticCompositionLocalOf<MenuMotion?> { null }

@Composable
private fun ReducedGlassMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier, offset: DpOffset,
    scrollState: ScrollState, properties: PopupProperties, shape: Shape, containerColor: Color,
    tonalElevation: Dp, shadowElevation: Dp, border: BorderStroke?, glass: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val reduced = rememberCampusReducedMotion()
    val inputMode = LocalInputModeManager.current
    val duration = if (inputMode.inputMode == InputMode.Keyboard) 250 else 380
    val progress = remember { Animatable(0f) }
    val motion = remember(progress, reduced, duration, glass) { MenuMotion(progress, reduced, duration, glass, scrollState) }
    var present by remember { mutableStateOf(expanded) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    val position = remember(offset, density) {
        with(density) {
            ReducedMenuPositionProvider(IntOffset(offset.x.roundToPx(), offset.y.roundToPx()), 48.dp.roundToPx()) { anchor, menu ->
                val x = menuPivot(anchor.left, anchor.right, menu.left, menu.right)
                val y = menuPivot(anchor.top, anchor.bottom, menu.top, menu.bottom)
                origin = TransformOrigin(x, y)
            }
        }
    }
    LaunchedEffect(expanded, reduced, duration, motion) {
        if (expanded) {
            present = true
            motion.openScroll = scrollState.value
        }
        if (reduced) {
            CampusMotion.animateReducedAlphaTo(progress, if (expanded) 1f else 0f)
        } else if (expanded) {
            coroutineScope {
                // Establish the viewport before starting both clocks on the same frame.
                withFrameNanos { }
                launch { progress.animateTo(1f, tween(duration, easing = LinearEasing)) }
                if (!motion.entryComplete) {
                    val viewport = motion.viewport
                    val visibleItems = motion.items.count { it.bounds.bottom > viewport.top && it.bounds.top < viewport.bottom }
                    val end = menuEntryDurationMillis(duration, visibleItems).toFloat()
                    val remaining = (end - motion.entryClock.value).coerceAtLeast(0f)
                    motion.entryClock.animateTo(end, tween(remaining.roundToInt(), easing = LinearEasing))
                    motion.entryComplete = true
                }
            }
        } else {
            progress.animateTo(0f, tween(duration, easing = LinearEasing))
            motion.entryClock.snapTo(0f)
            motion.entryComplete = false
        }
        if (!expanded) present = false
    }
    if (expanded || present) {
        val dismiss = rememberSingleDialogDismissRequest(expanded, onDismissRequest)
        val windowProperties = if (expanded) properties else remember(properties) { properties.retainedMenuProperties() }
        Popup(popupPositionProvider = position, onDismissRequest = dismiss, properties = windowProperties) {
            ManageWindowFocus(expanded, focusable = properties.focusable, focusOnOpen = true, menuMotion = motion)
            CompositionLocalProvider(LocalMenuMotion provides motion) {
                GlassNestedSurface {
                    Surface(
                        modifier = Modifier.graphicsLayer {
                            val p = progress.value.coerceIn(0f, 1f)
                            val factor = if (reduced) 1f else 0.02f + 0.98f * CampusMotion.EaseDrawer.transform(p)
                            alpha = if (reduced) p else 1f
                            scaleX = factor
                            scaleY = factor
                            transformOrigin = origin
                        }.windowExitGuard(!expanded),
                        shape = shape, color = if (glass) Color.Transparent else containerColor,
                        tonalElevation = if (glass) 0.dp else tonalElevation,
                        shadowElevation = if (glass) 0.dp else shadowElevation, border = border,
                    ) {
                        var menu = modifier
                        if (glass) {
                            menu = menu.drawWithContent {
                                val p = progress.value.coerceIn(0f, 1f)
                                if (!reduced && p < 1f) {
                                    val outline = shape.createOutline(size, layoutDirection, this)
                                    drawOutline(outline, containerColor.copy(alpha = 1f))
                                }
                                drawContent()
                            }.glassWindowMaterial(shape, containerColor, reveal = { if (reduced) 1f else progress.value })
                        }
                        val target = motion.highlightOwner?.bounds
                        val localTarget = target?.let { it.translate(-motion.viewport.topLeft) } ?: Rect.Zero
                        val highlightSpec = tween<Float>(if (reduced) 0 else 140, easing = CampusMotion.EaseDrawer)
                        val highlightX = animateFloatAsState(localTarget.left, highlightSpec, label = "Menu highlight x")
                        val highlightY = animateFloatAsState(localTarget.top, highlightSpec, label = "Menu highlight y")
                        val highlightWidth = animateFloatAsState(localTarget.width, highlightSpec, label = "Menu highlight width")
                        val highlightHeight = animateFloatAsState(localTarget.height, highlightSpec, label = "Menu highlight height")
                        val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        Column(
                            menu.onGloballyPositioned { coordinates ->
                                motion.viewport = Rect(coordinates.positionInRoot(), Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
                            }.drawWithContent {
                                if (target != null) drawRect(highlightColor, Offset(highlightX.value, highlightY.value), Size(highlightWidth.value.coerceAtLeast(0f), highlightHeight.value.coerceAtLeast(0f)))
                                drawContent()
                            }.padding(vertical = 8.dp).width(IntrinsicSize.Max).verticalScroll(scrollState),
                            content = content,
                        )
                    }
                }
            }
        }
    }

}

private fun PopupProperties.retainedMenuProperties(): PopupProperties {
    var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    if (!clippingEnabled) flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (securePolicy == SecureFlagPolicy.SecureOn) flags = flags or WindowManager.LayoutParams.FLAG_SECURE
    return PopupProperties(
        flags = flags,
        inheritSecurePolicy = securePolicy == SecureFlagPolicy.Inherit,
        dismissOnBackPress = false,
        dismissOnClickOutside = false,
        excludeFromSystemGesture = false,
        usePlatformDefaultWidth = usePlatformDefaultWidth,
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ReducedGlassSheet(
    visible: Boolean, onDismissRequest: () -> Unit, canDismiss: () -> Boolean,
    modifier: Modifier, skipPartiallyExpanded: Boolean, startExpanded: Boolean, sheetMaxWidth: Dp,
    sheetGesturesEnabled: Boolean, shape: Shape, containerColor: Color, contentColor: Color,
    tonalElevation: Dp, scrimColor: Color, dragHandle: (@Composable () -> Unit)?,
    contentWindowInsets: @Composable () -> WindowInsets, glass: Boolean, properties: ModalBottomSheetProperties,
    content: @Composable ColumnScope.() -> Unit,
) {
    CampusRetainedWindow(if (visible) Unit else null) { _, interactive ->
        RegisterGlassSheetVisibility()
        val alpha = rememberReducedWindowAlpha(interactive)
        val density = LocalDensity.current
        // Match Material 3's positional and velocity thresholds in density-independent units.
        val distanceThreshold = with(density) { 56.dp.toPx() }
        val velocityThreshold = with(density) { 125.dp.toPx() }
        val consumedTop = remember { MutableWindowInsets() }
        var hasPartial by remember { mutableStateOf(false) }
        var expanded by remember { mutableStateOf(startExpanded) }
        var displayedExpanded by remember { mutableStateOf(startExpanded) }
        val anchorAlpha = remember { Animatable(1f) }
        LaunchedEffect(expanded, interactive) {
            if (interactive) {
                if (displayedExpanded != expanded) {
                    CampusMotion.animateReducedAlphaTo(anchorAlpha, 0f, CampusMotion.REDUCED_FADE_MS / 2)
                    displayedExpanded = expanded
                }
                CampusMotion.animateReducedAlphaTo(anchorAlpha, 1f, CampusMotion.REDUCED_FADE_MS / 2)
            }
        }
        var dragDistance by remember { mutableFloatStateOf(0f) }
        val latestDismiss by rememberUpdatedState(onDismissRequest)
        val latestCanDismiss by rememberUpdatedState(canDismiss)
        val dismissOnce = rememberSingleDialogDismissRequest(interactive) { latestDismiss() }
        val requestDismiss = { if (latestCanDismiss()) dismissOnce() }
        fun settle(velocity: Float = 0f) {
            val direction = when {
                abs(velocity) >= velocityThreshold -> velocity
                abs(dragDistance) >= distanceThreshold -> dragDistance
                else -> 0f
            }
            dragDistance = 0f
            if (direction < 0f) expanded = true
            if (direction > 0f) {
                if (expanded && hasPartial) expanded = false
                else requestDismiss()
            }
        }
        val dragGesture = remember(interactive, sheetGesturesEnabled, distanceThreshold, velocityThreshold) {
            if (!interactive || !sheetGesturesEnabled) Modifier else Modifier.pointerInput(Unit) {
                val velocity = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        dragDistance = 0f
                        velocity.resetTracking()
                    },
                    onDragCancel = { dragDistance = 0f },
                    onDragEnd = { settle(velocity.calculateVelocity().y) },
                ) { change, distance ->
                    velocity.addPosition(change.uptimeMillis, change.position)
                    dragDistance += distance
                }
            }
        }
        val nested = remember(interactive, sheetGesturesEnabled, distanceThreshold, velocityThreshold) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (!interactive || !sheetGesturesEnabled || source != NestedScrollSource.UserInput ||
                        available.y >= 0 || expanded || !hasPartial
                    ) return Offset.Zero
                    dragDistance += available.y
                    return Offset(0f, available.y)
                }
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (!interactive || !sheetGesturesEnabled || source != NestedScrollSource.UserInput ||
                        available.y <= 0
                    ) return Offset.Zero
                    dragDistance += available.y
                    return Offset(0f, available.y)
                }
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragDistance == 0f) return Velocity.Zero
                    settle(available.y)
                    return Velocity(0f, available.y)
                }
            }
        }
        Dialog(
            onDismissRequest = {
                if (interactive && properties.shouldDismissOnBackPress) {
                    if (expanded && hasPartial) expanded = false
                    else requestDismiss()
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
                securePolicy = properties.securePolicy, dismissOnBackPress = properties.shouldDismissOnBackPress,
                dismissOnClickOutside = false),
        ) {
            ManageDialogWindowFocus(interactive)
            val view = LocalView.current
            val lightSystemBars = contentColor.luminance() < 0.5f
            SideEffect {
                val window = (view.parent as? DialogWindowProvider)?.window
                window?.apply {
                    setDimAmount(0f)
                    setWindowAnimations(0)
                    val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    insetsController?.setSystemBarsAppearance(if (lightSystemBars) bars else 0, bars)
                }
            }
            Box(
                Modifier.fillMaxSize().imePadding().graphicsLayer { this.alpha = alpha.value }
                    .clipToBounds().semantics { isTraversalGroup = true }.windowExitGuard(!interactive),
            ) {
                if (scrimColor != Color.Unspecified) {
                    val scrimDismiss = if (interactive && properties.shouldDismissOnClickOutside && canDismiss()) {
                        Modifier.pointerInput(Unit) { detectTapGestures { requestDismiss() } }
                            .semantics(mergeDescendants = true) {
                                traversalIndex = 1f
                                contentDescription = "关闭面板"
                                onClick {
                                    requestDismiss()
                                    true
                                }
                            }
                    } else Modifier
                    Box(Modifier.matchParentSize().background(scrimColor).then(scrimDismiss))
                }
                GlassNestedSurface {
                    Surface(
                        modifier = modifier.align(Alignment.TopCenter).widthIn(max = sheetMaxWidth).fillMaxWidth()
                            .graphicsLayer { this.alpha = anchorAlpha.value }
                            .layout { measurable, constraints ->
                                val panel = measurable.measure(constraints)
                                val halfHeight = (constraints.maxHeight / 2f).roundToInt()
                                val partial = !skipPartiallyExpanded && panel.height > halfHeight
                                val top = if (partial && !displayedExpanded) halfHeight else constraints.maxHeight - panel.height
                                layout(panel.width, panel.height) {
                                    hasPartial = partial
                                    if (!partial && panel.height > 0) expanded = true
                                    consumedTop.insets = WindowInsets(top = top)
                                    panel.placeRelative(0, top)
                                }
                            }
                            .then(if (sheetGesturesEnabled) Modifier.nestedScroll(nested).then(dragGesture) else Modifier)
                            .consumeWindowInsets(consumedTop)
                            .semantics {
                                paneTitle = "底部面板"
                                traversalIndex = 0f
                            },
                        shape = shape, color = if (glass && LocalUiStyle.current != UiStyle.COMMA_GLASS && containerColor.alpha > 0f)
                            containerColor.copy(alpha = 0.96f) else containerColor,
                        contentColor = contentColor, tonalElevation = if (glass) 0.dp else tonalElevation,
                    ) {
                        Column(Modifier.windowInsetsPadding(contentWindowInsets()).then(
                            if (glass && LocalUiStyle.current == UiStyle.COMMA_GLASS && containerColor.alpha > 0f)
                                Modifier.commaSheetLight() else Modifier,
                        )) {
                            if (dragHandle != null) {
                                Box(
                                    Modifier.fillMaxWidth().clickable(enabled = interactive && sheetGesturesEnabled) {
                                        if (!expanded && hasPartial) expanded = true
                                        else requestDismiss()
                                    }.semantics(mergeDescendants = true) {
                                        if (interactive && sheetGesturesEnabled) {
                                            if (canDismiss()) dismiss("关闭") {
                                                requestDismiss()
                                                true
                                            }
                                            if (hasPartial && !expanded) expand("展开") { expanded = true; true }
                                            if (hasPartial && expanded) collapse("收起") { expanded = false; true }
                                        }
                                    }, contentAlignment = Alignment.Center,
                                ) { dragHandle() }
                            }
                            content()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ManageDialogWindowFocus(visible: Boolean) {
    val view = LocalView.current
    val dialogWindow = (view.parent as? DialogWindowProvider)?.window ?: return
    val reduced = rememberCampusReducedMotion()
    val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    val originalFlags = remember(dialogWindow) { dialogWindow.attributes.flags and flags }
    SideEffect {
        val desiredFlags = if (reduced && !visible) flags else originalFlags
        if ((dialogWindow.attributes.flags and flags) != desiredFlags) dialogWindow.setFlags(desiredFlags, flags)
    }
    ManageWindowFocus(visible)
}

@Composable
private fun ManageWindowFocus(visible: Boolean, focusable: Boolean = true, focusOnOpen: Boolean = false, menuMotion: MenuMotion? = null) {
    val focus = LocalFocusManager.current
    val window = LocalWindowInfo.current
    val inputMode = LocalInputModeManager.current
    val reduced = rememberCampusReducedMotion()
    LaunchedEffect(visible, reduced, focusable, focusOnOpen, menuMotion) {
        if (!visible) {
            focus.clearFocus(force = true)
        } else if ((reduced || focusOnOpen) && focusable && inputMode.inputMode == InputMode.Keyboard) {
            snapshotFlow { window.isWindowFocused }.first { it }
            if (menuMotion != null) {
                snapshotFlow {
                    menuMotion.items.any { it.enabled && menuItemInViewport(menuMotion, it) && menuItemInteractive(menuMotion, it) }
                }.first { it }
            }
            withFrameNanos { }
            focus.moveFocus(FocusDirection.Enter)
        }
    }
}

@Composable
private fun RegisterGlassSheetVisibility() {
    val visibility = LocalGlassSheetVisibility.current
    if (visibility != null) DisposableEffect(visibility) {
        visibility.count++
        onDispose { visibility.count-- }
    }
}
