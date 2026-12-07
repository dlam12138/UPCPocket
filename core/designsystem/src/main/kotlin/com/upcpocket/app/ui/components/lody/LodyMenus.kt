/*
 * Adapted from LodyAI/lody-android LodyMenus.kt (commit ead28b8d33bd47b739afb109adb8090352d6f0d3, MIT).
 * Motion curves & droplet morph synced from afk-surf/comma (AGPL-3.0-only).
 * See assets/third-party/lody-android/NOTICE.md and assets/licenses/AGPL-3.0.txt.
 */
package com.upcpocket.app.ui.components.lody

import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dropdown menu panel rendered in a `Popup` that samples [LocalLodyBackdrop] by screen coordinates
 * on hardware-accelerated API 33+, and falls back cleanly on API 31–32. Compact anchors (<= 64 dp)
 * smoothly morph out of their anchor capsule with staggered dual-axis springs.
 */
@Composable
fun LodyGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    shape: Shape = RoundedCornerShape(MenuCornerRadius),
    properties: PopupProperties = PopupProperties(focusable = true),
    enterScale: Float = MenuDefaultEnterScale,
    scaleMillis: Int = LodyMotion.baseMillis,
    alphaMillis: Int = LodyMotion.menuEnterMillis,
    scrollState: ScrollState? = null,
    topAligned: Boolean = false,
    morphFromAnchor: Boolean = enterScale == MenuDefaultEnterScale,
    content: @Composable ColumnScope.() -> Unit,
) {
    var mounted by remember { mutableStateOf(expanded) }
    if (expanded && !mounted) mounted = true
    if (!mounted) return

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val anchorView = LocalView.current
    val reducedMotion = rememberCampusReducedMotion()
    val morphMaxAnchorPx = with(density) { MenuMorphMaxAnchor.roundToPx() }
    val morphBlurMaxPx = with(density) { MenuMorphBlurDp.toPx() }
    val canMorph = morphFromAnchor && lodyGlassActive() && !reducedMotion
    val nestedMenu = enterScale != MenuDefaultEnterScale

    var origin by remember { mutableStateOf(TransformOrigin(0.5f, 0f)) }
    var targetRoom by remember(offset, density, anchorView, topAligned) { mutableStateOf(MenuRoomPx.Zero) }
    var anchorStart by remember { mutableStateOf<Rect?>(null) }
    var panelSize by remember { mutableStateOf(Size.Zero) }

    val position = remember(offset, density, anchorView, topAligned, morphMaxAnchorPx) {
        GlassMenuPosition(
            offset = offset,
            maxRoom = MenuRoom,
            density = density,
            topAligned = topAligned,
            maxMorphAnchorPx = morphMaxAnchorPx,
            visibleBounds = { visibleBoundsInAnchorSpace(anchorView, it) },
            onOrigin = { origin = it },
            onRoom = { targetRoom = it },
            onAnchorStart = { anchorStart = it },
        )
    }

    val morphWide = remember { Animatable(0f) }
    val morphTall = remember { Animatable(0f) }
    val popupScale = remember { Animatable(enterScale) }
    val popupAlpha = remember { Animatable(0f) }
    var morphActive by remember { mutableStateOf(false) }

    LaunchedEffect(expanded, reducedMotion) {
        if (reducedMotion) {
            if (expanded) {
                morphActive = false
                morphWide.snapTo(1f)
                morphTall.snapTo(1f)
                popupScale.snapTo(1f)
                popupAlpha.snapTo(1f)
            } else {
                morphActive = false
                morphWide.snapTo(0f)
                morphTall.snapTo(0f)
                popupScale.snapTo(enterScale)
                popupAlpha.snapTo(0f)
                mounted = false
            }
            return@LaunchedEffect
        }
        if (expanded) {
            withFrameNanos { }
            val useMorph = canMorph && anchorStart != null
            morphActive = useMorph
            if (useMorph) {
                popupScale.snapTo(1f)
                popupAlpha.snapTo(1f)
                coroutineScope {
                    launch { morphTall.animateTo(1f, LodySpring.menuMorphOpenTall()) }
                    launch {
                        delay(MenuMorphSpreadDelayMillis)
                        morphWide.animateTo(1f, LodySpring.menuMorphOpenWide())
                    }
                }
            } else {
                morphWide.snapTo(1f)
                morphTall.snapTo(1f)
                val scaleSpec = if (nestedMenu) LodySpring.snappy<Float>() else LodySpring.scale<Float>()
                coroutineScope {
                    launch { popupScale.animateTo(1f, scaleSpec) }
                    launch { popupAlpha.animateTo(1f, tween(alphaMillis, easing = LodyMotion.smoothOut)) }
                }
            }
        } else {
            if (morphActive && anchorStart != null) {
                coroutineScope {
                    launch { morphWide.animateTo(MenuMorphCloseNarrow, LodySpring.menuMorphCloseWide()) }
                    launch {
                        delay(MenuMorphDrawDelayMillis)
                        morphTall.animateTo(0f, LodySpring.menuMorphCloseTall())
                    }
                }
                morphWide.snapTo(0f)
                morphTall.snapTo(0f)
                morphActive = false
                mounted = false
            } else {
                val exitFade = if (nestedMenu) scaleMillis.coerceAtMost(LodyMotion.baseMillis) else LodyMotion.menuExitMillis
                coroutineScope {
                    launch { popupScale.animateTo(enterScale, LodySpring.snappy()) }
                    launch { popupAlpha.animateTo(0f, tween(exitFade, easing = LodyMotion.softInOut)) }
                }
                mounted = false
            }
        }
    }

    Popup(popupPositionProvider = position, onDismissRequest = onDismissRequest, properties = properties) {
        val panelScroll = scrollState ?: rememberScrollState()
        val clipPath = remember { Path() }
        val blurCache = remember { MorphBlurCache() }

        val targetCornerPx = remember(shape, panelSize, layoutDirection, density) {
            if (panelSize.minDimension <= 0f) {
                with(density) { MenuCornerRadius.toPx() }
            } else {
                when (val outline = shape.createOutline(panelSize, layoutDirection, density)) {
                    is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                    is Outline.Rectangle -> 0f
                    is Outline.Generic -> with(density) { MenuCornerRadius.toPx() }
                }
            }
        }

        val currentMorphRect: () -> Rect = {
            val start = anchorStart
            val end = Rect(Offset.Zero, panelSize)
            if (morphActive && start != null && panelSize.minDimension > 0f) {
                glassMenuMorphRect(start, end, morphWide.value, morphTall.value)
            } else {
                end
            }
        }
        val currentMorphCorner: () -> Float = {
            val rect = currentMorphRect()
            if (morphActive && anchorStart != null) {
                glassMenuMorphCorner(rect, targetCornerPx, morphWide.value)
            } else {
                targetCornerPx.coerceAtMost(rect.minDimension / 2f)
            }
        }

        val useDynamicGlass = canMorph && morphActive && anchorStart != null

        Layout(
            modifier = Modifier.pointerInput(onDismissRequest) { detectTapGestures { onDismissRequest() } },
            content = {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            if (morphActive && anchorStart != null) {
                                scaleX = 1f
                                scaleY = 1f
                                alpha = if (!expanded) {
                                    (morphTall.value / MenuMorphHandover).coerceIn(0f, 1f)
                                } else {
                                    1f
                                }
                            } else {
                                scaleX = popupScale.value
                                scaleY = popupScale.value
                                alpha = popupAlpha.value
                                transformOrigin = origin
                            }
                        }
                        .then(modifier)
                        .widthIn(min = MenuMinWidth)
                        .lodyFloatingSurface(
                            shape = shape,
                            bounds = if (useDynamicGlass) currentMorphRect else null,
                            cornerRadiusPx = if (useDynamicGlass) currentMorphCorner else null,
                        )
                        .pointerInput(Unit) { detectTapGestures { } },
                    propagateMinConstraints = true,
                ) {
                    Column(
                        Modifier
                            .drawWithContent {
                                if (useDynamicGlass) {
                                    val rect = currentMorphRect()
                                    val corner = currentMorphCorner()
                                    clipPath.reset()
                                    clipPath.addRoundRect(RoundRect(rect, CornerRadius(corner, corner)))
                                    clipPath(clipPath) {
                                        this@drawWithContent.drawContent()
                                    }
                                } else {
                                    drawContent()
                                }
                            }
                            .graphicsLayer {
                                if (useDynamicGlass) {
                                    val w = morphWide.value
                                    val away = w.coerceIn(0f, 1f)
                                    val rise = if (!expanded) {
                                        (away - MenuMorphRowsGone) / (1f - MenuMorphRowsGone)
                                    } else {
                                        (away - MenuMorphRowsFrom) / (1f - MenuMorphRowsFrom)
                                    }
                                    alpha = rise.coerceIn(0f, 1f)
                                    val rowScale = (1f + MenuMorphRowsGrowth * (1f - w)).coerceAtLeast(0.5f)
                                    scaleX = rowScale
                                    scaleY = rowScale
                                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        blurCache.forRadius(morphBlurMaxPx * (1f - away))
                                    } else {
                                        null
                                    }
                                } else {
                                    alpha = 1f
                                    scaleX = 1f
                                    scaleY = 1f
                                    renderEffect = null
                                }
                            }
                            .verticalScroll(panelScroll)
                            .padding(vertical = MenuVerticalPadding)
                            .width(IntrinsicSize.Max),
                    ) {
                        content()
                    }
                }
            },
        ) { measurables, constraints ->
            val current = targetRoom
            val maxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth - current.horizontal).coerceAtLeast(0) else constraints.maxWidth
            val maxHeight = if (constraints.hasBoundedHeight) (constraints.maxHeight - current.vertical).coerceAtLeast(0) else constraints.maxHeight
            val panel = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = maxWidth, maxHeight = maxHeight))
            val measuredSize = Size(panel.width.toFloat(), panel.height.toFloat())
            if (panelSize != measuredSize) panelSize = measuredSize
            position.appliedRoom = current
            layout(panel.width + current.horizontal, panel.height + current.vertical) {
                panel.place(current.left, current.top)
            }
        }
    }
}

@Composable
fun lodyGlassMenuItemColors(): MenuItemColors {
    val scheme = MaterialTheme.colorScheme
    return MenuDefaults.itemColors(
        textColor = scheme.onSurface,
        leadingIconColor = scheme.onSurface,
        trailingIconColor = scheme.onSurface,
        disabledTextColor = scheme.onSurface.copy(alpha = 0.38f),
        disabledLeadingIconColor = scheme.onSurface.copy(alpha = 0.38f),
        disabledTrailingIconColor = scheme.onSurface.copy(alpha = 0.38f),
    )
}

@Composable
fun LodyGlassDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = lodyGlassMenuItemColors(),
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = modifier.indication(resolvedInteraction, LocalIndication.current),
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = resolvedInteraction,
    )
}

private class MorphBlurCache {
    private var lastPx = -1
    private var lastEffect: RenderEffect? = null

    fun forRadius(radiusPx: Float): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val quantized = if (radiusPx >= 1f) radiusPx.roundToInt() else 0
        if (quantized == lastPx) return lastEffect
        lastPx = quantized
        lastEffect = if (quantized >= 1) {
            android.graphics.RenderEffect
                .createBlurEffect(quantized.toFloat(), quantized.toFloat(), Shader.TileMode.DECAL)
                .asComposeRenderEffect()
        } else {
            null
        }
        return lastEffect
    }
}

internal fun glassMenuMorphRect(start: Rect, end: Rect, wide: Float, tall: Float): Rect {
    val left = (start.left + (end.left - start.left) * wide).coerceIn(end.left, end.right)
    val right = (start.right + (end.right - start.right) * wide).coerceIn(left, end.right)
    val top = (start.top + (end.top - start.top) * tall).coerceIn(end.top, end.bottom)
    val bottom = (start.bottom + (end.bottom - start.bottom) * tall).coerceIn(top, end.bottom)
    return Rect(left, top, right, bottom)
}

internal fun glassMenuMorphCorner(rect: Rect, targetRadiusPx: Float, wide: Float): Float {
    val away = wide.coerceIn(0f, 1f)
    val round = min(rect.width, rect.height) / 2f
    return (round + (targetRadiusPx - round) * away * away * away).coerceIn(0f, round)
}

internal fun glassMenuMorphAnchorStart(
    anchorBounds: IntRect,
    panelLeft: Int,
    panelTop: Int,
    panelWidth: Int,
    panelHeight: Int,
    maxAnchorPx: Int,
): Rect? {
    if (panelWidth <= 0 || panelHeight <= 0) return null
    if (anchorBounds.width <= 0 || anchorBounds.height <= 0) return null
    if (anchorBounds.width > maxAnchorPx || anchorBounds.height > maxAnchorPx) return null
    if (anchorBounds.width > panelWidth || anchorBounds.height > panelHeight) return null
    val w = anchorBounds.width.toFloat()
    val h = anchorBounds.height.toFloat()
    val left = (anchorBounds.left - panelLeft).toFloat().coerceIn(0f, (panelWidth - w).coerceAtLeast(0f))
    val top = (anchorBounds.top - panelTop).toFloat().coerceIn(0f, (panelHeight - h).coerceAtLeast(0f))
    return Rect(left, top, left + w, top + h)
}

internal val MenuRoom = 28.dp
private val MenuCornerRadius = 22.dp
private val MenuVerticalPadding = 8.dp
private val MenuMinWidth = 112.dp
internal val MenuGap = 8.dp
internal val MenuMargin = 8.dp
private const val MenuDefaultEnterScale = 0.9f
private val MenuMorphMaxAnchor = 64.dp
private val MenuMorphBlurDp = 8.dp
private const val MenuMorphRowsFrom = 0.2f
private const val MenuMorphRowsGone = 0.7f
private const val MenuMorphRowsGrowth = 0.6f
private const val MenuMorphSpreadDelayMillis = 16L
private const val MenuMorphDrawDelayMillis = 20L
private const val MenuMorphCloseNarrow = -0.12f
private const val MenuMorphHandover = 0.12f

internal data class MenuRoomPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val horizontal: Int get() = left + right
    val vertical: Int get() = top + bottom

    companion object {
        val Zero = MenuRoomPx(0, 0, 0, 0)
    }
}

private fun visibleBoundsInAnchorSpace(view: View, windowSize: IntSize): IntRect {
    val rect = android.graphics.Rect()
    view.getWindowVisibleDisplayFrame(rect)
    if (rect.width() <= 0 || rect.height() <= 0) {
        return IntRect(0, 0, windowSize.width, windowSize.height)
    }
    val root = view.rootView
    val isSubWindow = (root.layoutParams as? WindowManager.LayoutParams)?.let {
        it.type >= WindowManager.LayoutParams.FIRST_SUB_WINDOW
    } == true
    return if (isSubWindow) {
        IntRect(rect.left, rect.top, rect.right, rect.bottom)
    } else {
        val origin = IntArray(2)
        root.getLocationOnScreen(origin)
        IntRect(rect.left - origin[0], rect.top - origin[1], rect.right - origin[0], rect.bottom - origin[1])
    }
}

internal class GlassMenuPosition(
    private val offset: DpOffset,
    private val maxRoom: Dp,
    private val density: Density,
    private val topAligned: Boolean = false,
    private val maxMorphAnchorPx: Int = 0,
    private val visibleBounds: (IntSize) -> IntRect = { IntRect(0, 0, it.width, it.height) },
    private val onOrigin: (TransformOrigin) -> Unit,
    private val onRoom: (MenuRoomPx) -> Unit = {},
    private val onAnchorStart: (Rect?) -> Unit = {},
) : PopupPositionProvider {
    var appliedRoom: MenuRoomPx = MenuRoomPx.Zero
    private var requestedRoom: MenuRoomPx = MenuRoomPx.Zero
    private var reportedAnchorStart: Rect? = null
    private var anchorStartReported = false

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        with(density) {
            val maxPad = maxRoom.roundToPx()
            val margin = MenuMargin.roundToPx()
            val dx = offset.x.roundToPx()
            val dy = offset.y.roundToPx() + MenuGap.roundToPx()
            val applied = appliedRoom
            val width = (popupContentSize.width - applied.horizontal).coerceAtLeast(0)
            val height = (popupContentSize.height - applied.vertical).coerceAtLeast(0)
            val bounds = visibleBounds(windowSize)
            val marginX = margin.coerceAtMost(((bounds.width - width) / 2).coerceAtLeast(0))
            val minX = bounds.left + marginX
            val maxX = (bounds.right - marginX - width).coerceAtLeast(minX)
            val ltr = layoutDirection == LayoutDirection.Ltr
            val start = if (ltr) anchorBounds.left + dx else anchorBounds.right - width - dx
            val end = if (ltr) anchorBounds.right - width - dx else anchorBounds.left + dx
            val x = listOf(start, end).firstOrNull { it in minX..maxX } ?: start.coerceIn(minX, maxX)

            val marginY = margin.coerceAtMost(((bounds.height - height) / 2).coerceAtLeast(0))
            val minY = bounds.top + marginY
            val maxY = (bounds.bottom - marginY - height).coerceAtLeast(minY)
            val below = anchorBounds.bottom + dy
            val above = anchorBounds.top - dy - height
            val down = topAligned || below + height <= bounds.bottom - marginY || above < minY
            val y = if (topAligned) {
                anchorBounds.top.coerceIn(minY, maxY)
            } else if (down) {
                below.coerceIn(minY, maxY)
            } else {
                above.coerceIn(minY, maxY)
            }

            val fitRoom = MenuRoomPx(
                left = (x - bounds.left).coerceIn(0, maxPad),
                top = (y - bounds.top).coerceIn(0, maxPad),
                right = (bounds.right - (x + width)).coerceIn(0, maxPad),
                bottom = (bounds.bottom - (y + height)).coerceIn(0, maxPad),
            )
            if (fitRoom != requestedRoom) {
                requestedRoom = fitRoom
                onRoom(fitRoom)
            }

            val pivotX = ((anchorBounds.center.x - x).toFloat() / width.coerceAtLeast(1)).coerceIn(0f, 1f)
            onOrigin(TransformOrigin(pivotX, if (down) 0f else 1f))
            if (maxMorphAnchorPx > 0) {
                val startRect = glassMenuMorphAnchorStart(anchorBounds, x, y, width, height, maxMorphAnchorPx)
                if (!anchorStartReported || startRect != reportedAnchorStart) {
                    anchorStartReported = true
                    reportedAnchorStart = startRect
                    onAnchorStart(startRect)
                }
            }
            return IntOffset(x - applied.left, y - applied.top)
        }
    }
}
