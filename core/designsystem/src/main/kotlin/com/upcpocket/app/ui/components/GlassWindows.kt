package com.upcpocket.app.ui.components

import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.MutableWindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.LocalUiStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.first

/**
 * Window chrome uses a cached glass fill and a finite entrance glint. Native Material 3 owns focus,
 * popup positioning, dismissal, scrolling, insets and accessibility. Nested controls never
 * sample the activity's live backdrop from a separate dialog/popup window.
 */
@Composable
private fun Modifier.glassWindowMaterial(
    shape: Shape,
    baseColor: Color,
    reveal: () -> Float = { 1f },
    drawBase: Boolean = true,
): Modifier {
    if (LocalUiStyle.current != UiStyle.LIQUID_GLASS || baseColor.alpha == 0f) return this
    val dark = baseColor.luminance() < 0.5f
    // Keep a continuous themed body behind text and the existing cached sheen.
    val backing = baseColor.copy(alpha = 0.96f)
    val top = Color.White.copy(alpha = if (dark) 0.075f else 0.11f).compositeOver(backing)
    val bottom = Color.White.copy(alpha = if (dark) 0.025f else 0.045f).compositeOver(backing)
    val edgeTop = Color.White.copy(alpha = if (dark) 0.24f else 0.40f)
    val edgeBottom = Color.White.copy(alpha = if (dark) 0.08f else 0.14f)
    return drawWithCache {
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
                drawOutline(outline, rim, style = stroke)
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
private fun glassWindowActive(): Boolean = LocalUiStyle.current == UiStyle.LIQUID_GLASS

internal class GlassSheetVisibility {
    var count by mutableIntStateOf(0)
}

internal val LocalGlassSheetVisibility = staticCompositionLocalOf<GlassSheetVisibility?> { null }

/** Keeps the floating controls behind a translucent sheet from reading as part of the sheet. */
@Composable
fun isModalSheetVisible(): Boolean = (LocalGlassSheetVisibility.current?.count ?: 0) > 0

/** Glass-only visibility for controls that should react to the translucent sheet treatment. */
@Composable
fun isGlassSheetVisible(): Boolean = glassWindowActive() && isModalSheetVisible()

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
    if (!reduced && !visible) return
    if (reduced) {
        ReducedGlassSheet(
            visible = visible, onDismissRequest = onDismissRequest, canDismiss = canDismiss,
            modifier = modifier, skipPartiallyExpanded = skipPartiallyExpanded,
            startExpanded = actualSheetState.currentValue == SheetValue.Expanded,
            sheetMaxWidth = sheetMaxWidth, sheetGesturesEnabled = sheetGesturesEnabled,
            shape = shape, containerColor = containerColor, contentColor = contentColor,
            tonalElevation = tonalElevation, scrimColor = scrimColor, dragHandle = dragHandle,
            contentWindowInsets = contentWindowInsets, glass = glass, properties = properties, content = content,
        )
        return
    }
    if (useGlass) RegisterGlassSheetVisibility()
    val sheet: @Composable () -> Unit = {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = actualSheetState,
            sheetMaxWidth = sheetMaxWidth,
            sheetGesturesEnabled = sheetGesturesEnabled,
            shape = shape,
            containerColor = if (glass && containerColor.alpha > 0f) {
                containerColor.copy(alpha = 0.96f)
            } else containerColor,
            contentColor = contentColor,
            tonalElevation = if (glass) 0.dp else tonalElevation,
            scrimColor = scrimColor,
            dragHandle = dragHandle,
            contentWindowInsets = contentWindowInsets,
            properties = properties,
        ) {
            // The native sheet positions its surface after applying the caller's modifier.
            // Draw the sheen inside the translated surface, beneath the sheet's own controls.
            if (glass && containerColor.alpha > 0f) {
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
    val glass = glassWindowActive()
    val dismissRequest = rememberSingleDialogDismissRequest(visible, onDismissRequest)
    // Match the year-list surface to the dialog's opaque glass backing.
    val backingColor = if (glass) {
        glassDatePickerContainerColor(colors.containerColor)
    } else {
        colors.containerColor
    }
    CampusDialogContainer(
        visible = visible,
        modifier = modifier,
    ) { dialogModifier ->
        GlassNestedSurface {
            DatePickerDialog(
                onDismissRequest = dismissRequest,
                confirmButton = confirmButton,
                modifier = dialogModifier.glassWindowMaterial(shape, backingColor),
                dismissButton = dismissButton,
                shape = shape,
                tonalElevation = if (glass) 0.dp else tonalElevation,
                colors = if (glass) colors.copy(containerColor = Color.Transparent) else colors,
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
    val glass = glassWindowActive() && useGlass
    if (rememberCampusReducedMotion()) {
        ReducedGlassMenu(expanded, onDismissRequest, modifier, offset, scrollState, properties,
            shape, containerColor, tonalElevation, shadowElevation, border, glass, content)
        return
    }
    val reveal = if (glass) rememberWindowReveal(active = expanded) else null
    val decoration = if (reveal != null) {
        modifier.glassWindowMaterial(shape, containerColor, reveal = { reveal.value })
    } else modifier
    val menu: @Composable () -> Unit = {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = decoration,
            offset = offset,
            scrollState = scrollState,
            properties = properties,
            shape = shape,
            containerColor = if (glass) Color.Transparent else containerColor,
            tonalElevation = if (glass) 0.dp else tonalElevation,
            shadowElevation = if (glass) 0.dp else shadowElevation,
            border = border,
            content = content,
        )
    }
    if (useGlass) GlassNestedSurface(menu) else menu()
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
    val glass = glassWindowActive()
    val interactions = if (glass) interactionSource ?: remember { MutableInteractionSource() } else interactionSource
    val decoration = if (glass && enabled) {
        modifier.glassPressHighlight(RectangleShape, interactions)
    } else modifier
    GlassNestedSurface {
        DropdownMenuItem(
            text = text,
            onClick = onClick,
            modifier = decoration,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            enabled = enabled,
            colors = colors,
            contentPadding = contentPadding,
            interactionSource = interactions,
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
        return IntOffset(x, y)
    }
}

@Composable
private fun ReducedGlassMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier, offset: DpOffset,
    scrollState: ScrollState, properties: PopupProperties, shape: Shape, containerColor: Color,
    tonalElevation: Dp, shadowElevation: Dp, border: BorderStroke?, glass: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val position = remember(offset, density) {
        with(density) { ReducedMenuPositionProvider(IntOffset(offset.x.roundToPx(), offset.y.roundToPx()), 48.dp.roundToPx()) }
    }
    CampusRetainedWindow(if (expanded) Unit else null) { _, visible ->
        val alpha = rememberReducedWindowAlpha(visible)
        val dismiss = rememberSingleDialogDismissRequest(visible, onDismissRequest)
        val windowProperties = if (visible) properties else remember(properties) { properties.retainedMenuProperties() }
        Popup(popupPositionProvider = position, onDismissRequest = dismiss, properties = windowProperties) {
            ManageWindowFocus(visible, focusable = properties.focusable)
            GlassNestedSurface {
                Surface(
                    modifier = Modifier.graphicsLayer { this.alpha = alpha.value }.windowExitGuard(!visible),
                    shape = shape, color = if (glass) Color.Transparent else containerColor,
                    tonalElevation = if (glass) 0.dp else tonalElevation,
                    shadowElevation = if (glass) 0.dp else shadowElevation, border = border,
                ) {
                    val menu = if (glass) modifier.glassWindowMaterial(shape, containerColor) else modifier
                    Column(
                        menu.padding(vertical = 8.dp).width(IntrinsicSize.Max).verticalScroll(scrollState),
                        content = content,
                    )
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
                        shape = shape, color = if (glass && containerColor.alpha > 0f)
                            containerColor.copy(alpha = 0.96f) else containerColor,
                        contentColor = contentColor, tonalElevation = if (glass) 0.dp else tonalElevation,
                    ) {
                        Column(Modifier.windowInsetsPadding(contentWindowInsets())) {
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
private fun ManageWindowFocus(visible: Boolean, focusable: Boolean = true) {
    val focus = LocalFocusManager.current
    val window = LocalWindowInfo.current
    val inputMode = LocalInputModeManager.current
    val reduced = rememberCampusReducedMotion()
    LaunchedEffect(visible, reduced, focusable) {
        if (!visible) {
            focus.clearFocus(force = true)
        } else if (reduced && focusable && inputMode.inputMode == InputMode.Keyboard) {
            snapshotFlow { window.isWindowFocused }.first { it }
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
