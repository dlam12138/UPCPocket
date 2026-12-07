/*
 * Adapted from LodyAI/lody-android LodyGlass.kt (commit ead28b8d33bd47b739afb109adb8090352d6f0d3, MIT).
 * Optical model & measured parameters from afk-surf/comma LiquidGlass.kt (AGPL-3.0-only).
 * See assets/third-party/lody-android/NOTICE.md and assets/licenses/AGPL-3.0.txt.
 */
package com.upcpocket.app.ui.components.lody

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.modifier.ModifierLocalModifierNode
import androidx.compose.ui.modifier.modifierLocalMapOf
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The glass material for all floating chrome. One AGSL shader draws the whole surface: what lies
 * under it, its tone, the bent rim, the outward-looking outermost dp, the lit edge, the inner and
 * outer lines and the drop shadow. The surface itself has no fill, outline or elevation.
 *
 * - A surface samples the page from [LocalLodyBackdrop] when the screen provides one and the surface
 *   is outside the source, in the same window or a popup over it ([LodyGlassDropdownMenu]); otherwise it
 *   tones a plain [LocalLodyGlassPage] colour (plus optional [LocalLodyWallpaper]), as glass over a flat page.
 * - The look follows the surface's smaller side: up to 64 dp a control (the page under it stays
 *   sharp), from 160 dp a panel (blurred deeper towards its middle, wider shadow), linear between.
 * - Below API 33 or without hardware acceleration there is no runtime shader, and floating surfaces
 *   keep the fallback overlay fill.
 */
val lodyGlassSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Whether the current view supports hardware-accelerated AGSL liquid glass. */
@Composable
fun lodyGlassActive(): Boolean = lodyGlassSupported && LocalView.current.isHardwareAccelerated

/** Recorded host wallpaper layer for inclusion inside Lody optical glass sampling. */
@Stable
class LodyWallpaper internal constructor(internal val layer: GraphicsLayer) {
    internal var coordinates: LayoutCoordinates? = null
    internal var contentVersion: Int = 0
}

/** Optional host wallpaper layer sampled by floating glass surfaces when a custom wallpaper is active. */
val LocalLodyWallpaper = staticCompositionLocalOf<LodyWallpaper?> { null }

@Composable
fun rememberLodyWallpaper(active: Boolean): LodyWallpaper? {
    if (!active || !lodyGlassActive()) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { LodyWallpaper(layer) }
}

@Stable
class LodyBackdrop internal constructor(
    internal val layer: GraphicsLayer,
    internal val pageColor: Color,
    internal val wallpaper: LodyWallpaper? = null,
) {
    internal var source: LayoutCoordinates? = null
    internal var recording = false
    internal var contentVersion: Int = 0

    /** Bumped when the source moves, so surfaces re-read their offset into it. */
    internal val moved = mutableIntStateOf(0)
}

/** The page floating surfaces sample; null where a screen provides none. */
val LocalLodyBackdrop = staticCompositionLocalOf<LodyBackdrop?> { null }

/** The colour under glass that has no backdrop to sample; null means Material `surface`. */
val LocalLodyGlassPage = staticCompositionLocalOf<Color?> { null }

/** A backdrop for one screen whose page is [pageColor], or null when glass is inactive/unsupported. */
@Composable
fun rememberLodyBackdrop(pageColor: Color, active: Boolean = true): LodyBackdrop? {
    if (!active || !lodyGlassActive()) return null
    val layer = rememberGraphicsLayer()
    val wallpaper = LocalLodyWallpaper.current
    return remember(layer, pageColor, wallpaper) { LodyBackdrop(layer, pageColor, wallpaper) }
}

/**
 * Records this content, over the backdrop's page colour (and optional wallpaper), for the glass
 * above it. Floating surfaces must be drawn outside this subtree.
 */
fun Modifier.lodyBackdropSource(backdrop: LodyBackdrop?): Modifier =
    if (backdrop == null) this else this then BackdropSourceElement(backdrop)

/** Records the host wallpaper image into [wallpaper] without obstructing content above it. */
fun Modifier.lodyWallpaperSource(wallpaper: LodyWallpaper?): Modifier =
    if (wallpaper == null) this else this then WallpaperSourceElement(wallpaper)

/** Whether this lies under [ancestor] in the same layout tree, [ancestor] itself included. */
internal fun LayoutCoordinates.isInside(ancestor: LayoutCoordinates): Boolean {
    var node: LayoutCoordinates? = this
    while (node != null) {
        if (node === ancestor) return true
        node = node.parentCoordinates
    }
    return false
}

/**
 * Glass behind this element's bounds (or [bounds] within the element's fixed backing container so
 * animated shapes do not reallocate GPU layers every frame) in [shape]; the shadow and outer line
 * reach past them.
 */
fun Modifier.lodyGlass(
    backdrop: LodyBackdrop?,
    shape: Shape,
    page: Color,
    night: Boolean,
    press: Float = 0f,
    bounds: (() -> Rect)? = null,
    cornerRadiusPx: (() -> Float)? = null,
    pressAmount: (() -> Float)? = null,
    wallpaper: LodyWallpaper? = backdrop?.wallpaper,
): Modifier = this then GlassElement(backdrop, shape, page, night, press, bounds, cornerRadiusPx, pressAmount, wallpaper)

/**
 * A selection lying in the glass around it, as the system's tab bar draws one: the finished glass
 * under it, blurred by 2 dp within its bounds and passed through the system's selection matrix,
 * a step darker by day and nearly black by night. Outside glass it is a plain [fallback] fill.
 */
fun Modifier.lodyGlassMark(
    shape: Shape,
    fallback: Color,
    night: Boolean,
    alpha: () -> Float = { 1f },
    layerSize: IntSize? = null,
): Modifier = this then MarkElement(shape, fallback, night, alpha, layerSize)

private val LocalGlassNode = modifierLocalOf<GlassNode?> { null }

private object Optics {
    const val CELL = 4
    const val GLOW_CELL = 8
    const val GAP = 4
    const val FILL_SIGMA_DP = 16f
    const val PANEL_SIGMA_DP = 6.8f
    const val PANEL_EDGE_SHARE = 0.706f
    const val GLOW_SIDE_SHARE = 0.35f
    const val GLOW_FROM = 0.1f
    const val EDGE_SIGMA_DP = 5f
    const val MARK_SIGMA_DP = 2f

    /** How much whiter the glass goes under a full press, by day and by night. */
    const val PRESS_VEIL = 0.75f
    const val PRESS_VEIL_NIGHT = 0.07f

    fun panel(sideDp: Float) = ((sideDp - 64f) / 96f).coerceIn(0f, 1f)
    fun pad(sideDp: Float) = max(16f, 0.35f * sideDp)

    /** The variance in px that halving a picture to one part in [scale] and reading it back adds. */
    private fun lost(scale: Int) = (scale * scale - 1) / 12f + scale * scale / 6f

    /** The blur a copy kept at one part in [scale] needs, in its own px, to read back [sigmaPx] wide. */
    fun cellSigma(sigmaPx: Float, scale: Int) = sqrt(max(sigmaPx * sigmaPx - lost(scale), 0f)) / scale

    /** The platform blur radius for a Gaussian [sigmaPx] wide. */
    fun radius(sigmaPx: Float) = ((sigmaPx - 0.5f) / 0.57735f).coerceAtLeast(0f)

    /** The narrower and wider panel blurs in dp, null for a control; the wider is 0 when unneeded. */
    fun panelBlurs(panel: Float, density: Float): Pair<Float, Float>? {
        if (panel <= 0f) return null
        val narrow = max(PANEL_SIGMA_DP * PANEL_EDGE_SHARE * panel, sqrt(lost(CELL)) / density)
        val wide = PANEL_SIGMA_DP * panel
        return narrow to (if (wide > narrow + 0.05f) wide else 0f)
    }

    val DAY_MARK = floatArrayOf(
        1.1851f, -0.0502f, -0.0050f, 0f, -0.2f * 255f,
        -0.0149f, 1.1499f, -0.0051f, 0f, -0.2f * 255f,
        -0.0149f, -0.0500f, 1.1949f, 0f, -0.2f * 255f,
        0f, 0f, 0f, 1f, 0f,
    )
    val NIGHT_MARK = floatArrayOf(
        1.1298f, -0.2361f, -0.0237f, 0f, -0.07f * 255f,
        -0.0701f, 0.9640f, -0.0238f, 0f, -0.07f * 255f,
        -0.0702f, -0.2360f, 1.1762f, 0f, -0.07f * 255f,
        0f, 0f, 0f, 1f, 0f,
    )
}

private data class WallpaperSourceElement(val wallpaper: LodyWallpaper) : ModifierNodeElement<WallpaperSourceNode>() {
    override fun create() = WallpaperSourceNode(wallpaper)
    override fun update(node: WallpaperSourceNode) {
        if (node.wallpaper === wallpaper) return
        node.release()
        node.wallpaper = wallpaper
        node.rebind()
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "lodyWallpaperSource" }
}

private class WallpaperSourceNode(var wallpaper: LodyWallpaper) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        wallpaper.coordinates = coordinates
    }

    fun release() {
        if (wallpaper.coordinates === coordinates) wallpaper.coordinates = null
    }

    fun rebind() {
        val coordinates = coordinates ?: return
        wallpaper.coordinates = coordinates
    }

    override fun onDetach() = release()

    override fun ContentDrawScope.draw() {
        wallpaper.layer.record {
            this@draw.drawContent()
        }
        wallpaper.contentVersion++
        drawLayer(wallpaper.layer)
    }
}

private data class BackdropSourceElement(val backdrop: LodyBackdrop) : ModifierNodeElement<BackdropSourceNode>() {
    override fun create() = BackdropSourceNode(backdrop)
    override fun update(node: BackdropSourceNode) {
        if (node.backdrop === backdrop) return
        node.release()
        node.backdrop = backdrop
        // Only the backdrop instance changed; register the coordinates we already hold so
        // surfaces can sample it without waiting for another placement pass.
        node.rebind()
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "lodyBackdropSource" }
}

private class BackdropSourceNode(var backdrop: LodyBackdrop) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var lastPosition = Offset.Unspecified

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        backdrop.source = coordinates
        val position = coordinates.localToRoot(Offset.Zero)
        if (position != lastPosition) {
            lastPosition = position
            backdrop.moved.intValue++
        }
    }

    fun release() {
        if (backdrop.source === coordinates) backdrop.source = null
    }

    /** Registers the laid-out coordinates with the current backdrop. */
    fun rebind() {
        val coordinates = coordinates ?: return
        backdrop.source = coordinates
        backdrop.moved.intValue++
    }

    override fun onDetach() = release()

    override fun ContentDrawScope.draw() {
        // A caller can mark a page that already holds a source for the same backdrop. Its content
        // is inside the outer record already; recording the shared layer again would re-enter it.
        if (backdrop.recording) {
            drawContent()
            return
        }
        backdrop.recording = true
        try {
            backdrop.layer.record {
                drawRect(backdrop.pageColor)
                backdrop.wallpaper?.let { wp ->
                    val src = coordinates ?: backdrop.source
                    val wpCoord = wp.coordinates
                    if (src != null && wpCoord != null && src.isAttached && wpCoord.isAttached &&
                        src.findRootCoordinates() === wpCoord.findRootCoordinates()
                    ) {
                        val delta = src.localPositionOf(wpCoord, Offset.Zero)
                        translate(delta.x, delta.y) { drawLayer(wp.layer) }
                    } else {
                        drawLayer(wp.layer)
                    }
                }
                this@draw.drawContent()
            }
            backdrop.contentVersion++
        } finally {
            backdrop.recording = false
        }
        drawLayer(backdrop.layer)
    }
}

private data class GlassElement(
    val backdrop: LodyBackdrop?,
    val shape: Shape,
    val page: Color,
    val night: Boolean,
    val press: Float,
    val bounds: (() -> Rect)?,
    val cornerRadiusPx: (() -> Float)?,
    val pressAmount: (() -> Float)?,
    val wallpaper: LodyWallpaper?,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(backdrop, shape, page, night, press, bounds, cornerRadiusPx, pressAmount, wallpaper)
    override fun update(node: GlassNode) {
        if (
            node.backdrop === backdrop &&
            node.shape == shape &&
            node.page == page &&
            node.night == night &&
            node.press == press &&
            node.bounds === bounds &&
            node.cornerRadiusPx === cornerRadiusPx &&
            node.pressAmount === pressAmount &&
            node.wallpaper === wallpaper
        ) return
        if (node.night != night) node.layoutFor = Size.Unspecified
        if (node.shape != shape || node.night != night || node.bounds !== bounds || node.cornerRadiusPx !== cornerRadiusPx) {
            node.boxFor = Rect.Zero
        }
        if (node.backdrop !== backdrop || node.wallpaper !== wallpaper || node.page != page || node.night != night) {
            node.invalidateRecorded()
        }
        node.backdrop = backdrop
        node.shape = shape
        node.page = page
        node.night = night
        node.press = press
        node.bounds = bounds
        node.cornerRadiusPx = cornerRadiusPx
        node.pressAmount = pressAmount
        node.wallpaper = wallpaper
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "lodyGlass" }
}

/** A blurred copy of the half-size page, kept small, in its own cell under the picture. */
private class Cell(val layer: GraphicsLayer) {
    val box = FloatArray(4)
    var scale = Optics.CELL
    val used get() = box[2] > 0f
    private var lastTopLeft = IntOffset(Int.MIN_VALUE, Int.MIN_VALUE)
    private var lastBlurRadius = Float.NaN

    @RequiresApi(Build.VERSION_CODES.S)
    fun place(left: Int, top: Int, width: Int, height: Int, sigmaDp: Float, scale: Int, density: Float) {
        this.scale = scale
        box[0] = left.toFloat(); box[1] = top.toFloat(); box[2] = width.toFloat(); box[3] = height.toFloat()
        val topLeft = IntOffset(left, top)
        if (topLeft != lastTopLeft) {
            lastTopLeft = topLeft
            layer.topLeft = topLeft
        }
        val radius = Optics.radius(Optics.cellSigma(sigmaDp * density, scale))
        if (radius != lastBlurRadius) {
            lastBlurRadius = radius
            layer.renderEffect = if (radius > 0.05f) {
                android.graphics.RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
            } else null
        }
    }

    fun clear() = box.fill(0f)
}

private class GlassNode(
    var backdrop: LodyBackdrop?,
    var shape: Shape,
    var page: Color,
    var night: Boolean,
    var press: Float,
    var bounds: (() -> Rect)?,
    var cornerRadiusPx: (() -> Float)?,
    var pressAmount: (() -> Float)?,
    var wallpaper: LodyWallpaper?,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, ModifierLocalModifierNode {
    override val providedValues = modifierLocalMapOf(LocalGlassNode to this)

    private var coordinates: LayoutCoordinates? = null
    private var lastOffset: Offset? = null
    private val layers = mutableListOf<GraphicsLayer>()
    private lateinit var half: GraphicsLayer

    /** The finished glass, drawn [padPx] up and left of this element; marks read it. */
    lateinit var out: GraphicsLayer
    private lateinit var fill: Cell
    private lateinit var low: Cell
    private lateinit var high: Cell
    private lateinit var glow: Cell
    private lateinit var edge: Cell
    private lateinit var cells: Array<Cell>
    private var shader: RuntimeShader? = null
    var layoutFor = Size.Unspecified
    var boxFor = Rect.Zero
    private var radiusFor = -1f
    private var veilFor = -1f
    var padPx = 0
        private set
    private var sourceSize = IntSize.Zero
    private var outSize = IntSize.Zero
    private var recordedValid = false
    private var recordedBackdrop: LodyBackdrop? = null
    private var recordedBackdropVersion = -1
    private var recordedWallpaper: LodyWallpaper? = null
    private var recordedWallpaperVersion = -1
    private var recordedOffset: Offset? = null
    private var recordedWpOffset: Offset? = null
    private var recordedPageColor = Color.Unspecified
    private var recordedSourceSize = IntSize.Zero
    var ready = false
        private set

    fun invalidateRecorded() {
        recordedValid = false
    }

    val layoutCoordinates get() = coordinates

    override fun onAttach() {
        val graphics = requireGraphicsContext()
        fun layer() = graphics.createGraphicsLayer().also { it.clip = true; layers += it }
        half = layer()
        out = layer()
        fill = Cell(layer()); low = Cell(layer()); high = Cell(layer()); glow = Cell(layer()); edge = Cell(layer())
        cells = arrayOf(fill, low, high, glow, edge)
        layoutFor = Size.Unspecified
        boxFor = Rect.Zero
        radiusFor = -1f
        veilFor = -1f
        recordedValid = false
    }

    override fun onDetach() {
        val graphics = requireGraphicsContext()
        layers.forEach(graphics::releaseGraphicsLayer)
        layers.clear()
        coordinates = null
        shader = null
        ready = false
        recordedValid = false
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        if (offsetInSource() != lastOffset) invalidateDraw()
    }

    private fun offsetInSource(): Offset? {
        val backdrop = backdrop ?: return null
        if (backdrop.recording) return null
        val source = backdrop.source ?: return null
        val own = coordinates ?: return null
        if (!source.isAttached || !own.isAttached) return null
        // A surface floating over the page must be drawn outside its source. One nested in it
        // would place the page's layer inside the surface's own layers, a RenderNode cycle whose
        // prepare pass recurses until the render thread runs out of stack. Tone a flat page there.
        if (own.isInside(source)) return null
        // A popup window draws the same page: place it by screen position.
        if (source.findRootCoordinates() !== own.findRootCoordinates()) {
            return own.positionOnScreen() - source.positionOnScreen()
        }
        return source.localPositionOf(own, Offset.Zero)
    }

    private fun offsetInWallpaper(): Offset? {
        val wp = wallpaper ?: return null
        val wpCoord = wp.coordinates ?: return null
        val own = coordinates ?: return null
        if (!wpCoord.isAttached || !own.isAttached) return null
        if (own.isInside(wpCoord)) return null
        if (wpCoord.findRootCoordinates() !== own.findRootCoordinates()) {
            return own.positionOnScreen() - wpCoord.positionOnScreen()
        }
        return wpCoord.localPositionOf(own, Offset.Zero)
    }

    override fun ContentDrawScope.draw() {
        backdrop?.moved?.intValue
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || size.minDimension <= 0f) {
            drawContent()
            return
        }
        val activeBounds = bounds?.invoke() ?: Rect(Offset.Zero, size)
        if (activeBounds.width <= 0f || activeBounds.height <= 0f) {
            drawContent()
            return
        }
        if (size != layoutFor) layoutCells()
        if (shader == null) {
            drawContent()
            return
        }
        val currentPress = (pressAmount?.invoke() ?: press).coerceIn(0f, 1f)
        val veil = currentPress * if (night) Optics.PRESS_VEIL_NIGHT else Optics.PRESS_VEIL
        val boxSize = activeBounds.size
        val targetRadius = (cornerRadiusPx?.invoke() ?: when (val outline = shape.createOutline(boxSize, layoutDirection, this)) {
            is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
            is Outline.Rectangle -> 0f
            is Outline.Generic -> 0f
        }).coerceIn(0f, boxSize.minDimension / 2f)
        if (activeBounds != boxFor || targetRadius != radiusFor || veil != veilFor) {
            updateBoxUniforms(activeBounds, targetRadius, veil)
        }
        val activeBackdrop = backdrop
        val offset = offsetInSource()
        lastOffset = offset
        val wp = wallpaper
        val wpOffset = if (offset == null) offsetInWallpaper() else null
        val backdropVersion = activeBackdrop?.contentVersion ?: 0
        val wpVersion = wp?.contentVersion ?: 0
        val effectivePageColor = if (offset != null && activeBackdrop != null) activeBackdrop.pageColor else page
        if (
            !recordedValid ||
            activeBackdrop !== recordedBackdrop ||
            backdropVersion != recordedBackdropVersion ||
            wp !== recordedWallpaper ||
            wpVersion != recordedWallpaperVersion ||
            offset != recordedOffset ||
            wpOffset != recordedWpOffset ||
            effectivePageColor != recordedPageColor ||
            sourceSize != recordedSourceSize
        ) {
            record(offset, wpOffset)
            recordedBackdrop = activeBackdrop
            recordedBackdropVersion = backdropVersion
            recordedWallpaper = wp
            recordedWallpaperVersion = wpVersion
            recordedOffset = offset
            recordedWpOffset = wpOffset
            recordedPageColor = effectivePageColor
            recordedSourceSize = sourceSize
            recordedValid = true
        }
        val pad = padPx.toFloat()
        if (bounds != null) {
            clipRect(
                activeBounds.left - pad,
                activeBounds.top - pad,
                activeBounds.right + pad,
                activeBounds.bottom + pad,
            ) {
                translate(-pad, -pad) { drawLayer(out) }
            }
        } else {
            translate(-pad, -pad) { drawLayer(out) }
        }
        ready = true
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun DrawScope.layoutCells() {
        val density = density
        val sideDp = size.minDimension / density
        val panel = Optics.panel(sideDp)
        padPx = ceil(Optics.pad(sideDp) * density).toInt()
        val width = ceil(size.width).toInt() + padPx * 2
        val height = ceil(size.height).toInt() + padPx * 2
        sourceSize = IntSize(width, height)
        recordedValid = false
        // Aligned to the coarsest cell so every reduced copy is covered to its last pixel.
        val alignedWidth = align(width, Optics.GLOW_CELL)
        val alignedHeight = align(height, Optics.GLOW_CELL)
        half.topLeft = IntOffset.Zero
        val cellWidth = alignedWidth / Optics.CELL
        val cellHeight = alignedHeight / Optics.CELL
        val top = height + Optics.GAP
        fill.place(0, top, cellWidth, cellHeight, Optics.FILL_SIGMA_DP, Optics.CELL, density)
        val blurs = Optics.panelBlurs(panel, density)
        val lowSigma = blurs?.first ?: 0f
        val highSigma = blurs?.second ?: 0f
        if (blurs == null) low.clear() else low.place(cellWidth + Optics.GAP, top, cellWidth, cellHeight, lowSigma, Optics.CELL, density)
        if (highSigma <= 0f) high.clear() else high.place((cellWidth + Optics.GAP) * 2, top, cellWidth, cellHeight, highSigma, Optics.CELL, density)
        if (panel < Optics.GLOW_FROM) glow.clear() else glow.place(
            (cellWidth + Optics.GAP) * 3, top, alignedWidth / Optics.GLOW_CELL, alignedHeight / Optics.GLOW_CELL,
            Optics.GLOW_SIDE_SHARE * sideDp, Optics.GLOW_CELL, density,
        )
        val second = top + cellHeight + Optics.GAP
        edge.place(0, second, cellWidth, cellHeight, Optics.EDGE_SIGMA_DP, Optics.CELL, density)
        outSize = IntSize(max(alignedWidth, (cellWidth + Optics.GAP) * 4), second + cellHeight + Optics.GAP)

        val activeShader = shader ?: runCatching { RuntimeShader(GLASS_SHADER) }.getOrNull()?.also { shader = it }
        if (activeShader == null) {
            layoutFor = size
            ready = false
            return
        }
        activeShader.setFloatUniform("source", width.toFloat(), height.toFloat())
        activeShader.setFloatUniform("density", density)
        activeShader.setFloatUniform("night", if (night) 1f else 0f)
        activeShader.setFloatUniform("fillCell", fill.box)
        activeShader.setFloatUniform("lowCell", low.box)
        activeShader.setFloatUniform("highCell", high.box)
        activeShader.setFloatUniform("glowCell", glow.box)
        activeShader.setFloatUniform("edgeCell", edge.box)
        activeShader.setFloatUniform("sigmas", lowSigma, highSigma)
        layoutFor = size
        boxFor = Rect.Zero
        radiusFor = -1f
        veilFor = -1f
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun DrawScope.updateBoxUniforms(activeBounds: Rect, radius: Float, veil: Float) {
        val activeShader = checkNotNull(shader)
        val boxSize = activeBounds.size
        val sideDp = boxSize.minDimension / density
        activeShader.setFloatUniform(
            "box",
            padPx + activeBounds.left,
            padPx + activeBounds.top,
            padPx + activeBounds.right,
            padPx + activeBounds.bottom,
        )
        activeShader.setFloatUniform("radius", radius)
        activeShader.setFloatUniform("side", sideDp)
        activeShader.setFloatUniform("veil", veil)
        out.renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(activeShader, "content").asComposeRenderEffect()
        boxFor = activeBounds
        radiusFor = radius
        veilFor = veil
    }

    private fun DrawScope.record(offset: Offset?, wpOffset: Offset?) {
        val pad = padPx.toFloat()
        val backdrop = backdrop
        val alignedWidth = align(sourceSize.width, Optics.GLOW_CELL)
        val alignedHeight = align(sourceSize.height, Optics.GLOW_CELL)
        val wp = wallpaper
        // The page at half its size, as the system's glass reads it.
        half.record(IntSize(alignedWidth / 2, alignedHeight / 2)) {
            scale(0.5f, 0.5f, pivot = Offset.Zero) {
                drawRect(
                    if (offset != null && backdrop != null) backdrop.pageColor else page,
                    size = Size(alignedWidth.toFloat(), alignedHeight.toFloat()),
                )
                if (offset != null && backdrop != null) {
                    translate(pad - offset.x, pad - offset.y) { drawLayer(backdrop.layer) }
                } else if (wp != null && wpOffset != null) {
                    translate(pad - wpOffset.x, pad - wpOffset.y) { drawLayer(wp.layer) }
                }
            }
        }
        for (cell in cells) {
            if (!cell.used) continue
            cell.layer.record(IntSize(cell.box[2].toInt(), cell.box[3].toInt())) {
                scale(2f / cell.scale, 2f / cell.scale, pivot = Offset.Zero) { drawLayer(half) }
            }
        }
        out.record(outSize) {
            clipRect(0f, 0f, sourceSize.width.toFloat(), sourceSize.height.toFloat()) {
                scale(2f, 2f, pivot = Offset.Zero) { drawLayer(half) }
            }
            for (cell in cells) {
                if (cell.used) drawLayer(cell.layer)
            }
        }
    }

    private fun align(value: Int, step: Int) = (value + step - 1) / step * step
}

private data class MarkElement(
    val shape: Shape,
    val fallback: Color,
    val night: Boolean,
    val alpha: () -> Float,
    val layerSize: IntSize?,
) : ModifierNodeElement<MarkNode>() {
    override fun create() = MarkNode(shape, fallback, night, alpha, layerSize)
    override fun update(node: MarkNode) {
        if (node.night != night) node.effectReady = false
        node.alpha = alpha
        node.shape = shape
        node.fallback = fallback
        node.night = night
        node.layerSize = layerSize
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "lodyGlassMark" }
}

private class MarkNode(
    var shape: Shape,
    var fallback: Color,
    var night: Boolean,
    var alpha: () -> Float,
    var layerSize: IntSize?,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, ModifierLocalModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var layer: GraphicsLayer? = null
    private val cachedPath = Path()
    private var cachedPathSize = Size.Unspecified
    private var cachedPathDirection: LayoutDirection? = null
    private var cachedPathShape: Shape? = null
    private var lastRootPosition = Offset.Unspecified
    private var lastLayoutSize = IntSize.Zero
    var effectReady = false

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer().also { it.clip = true }
        effectReady = false
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        coordinates = null
        lastRootPosition = Offset.Unspecified
        lastLayoutSize = IntSize.Zero
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        val pos = if (coordinates.isAttached) coordinates.positionInRoot() else Offset.Unspecified
        val sz = coordinates.size
        if (pos != lastRootPosition || sz != lastLayoutSize) {
            lastRootPosition = pos
            lastLayoutSize = sz
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val shown = alpha().coerceIn(0f, 1f)
        if (shown <= 0f) {
            drawContent()
            return
        }
        val glass = LocalGlassNode.current
        val own = coordinates
        val glassCoordinates = glass?.layoutCoordinates
        val layer = layer
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || glass == null || !glass.ready || own == null || glassCoordinates == null || layer == null ||
            !own.isAttached || !glassCoordinates.isAttached
        ) {
            drawOutline(shape.createOutline(size, layoutDirection, this), fallback, alpha = shown)
            drawContent()
            return
        }
        if (!effectReady) {
            val radius = Optics.radius(Optics.MARK_SIGMA_DP * density)
            layer.renderEffect = android.graphics.RenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(ColorMatrix(if (night) Optics.NIGHT_MARK else Optics.DAY_MARK)),
                android.graphics.RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP),
            ).asComposeRenderEffect()
            effectReady = true
        }
        val offset = glassCoordinates.localPositionOf(own, Offset.Zero)
        val pad = glass.padPx.toFloat()
        val out = glass.out
        val neededW = ceil(size.width).toInt().coerceAtLeast(1)
        val neededH = ceil(size.height).toInt().coerceAtLeast(1)
        val recordSize = layerSize?.let { IntSize(max(it.width, neededW), max(it.height, neededH)) }
            ?: IntSize(neededW, neededH)
        layer.record(recordSize) {
            translate(-offset.x - pad, -offset.y - pad) { drawLayer(out) }
        }
        if (size != cachedPathSize || layoutDirection != cachedPathDirection || shape != cachedPathShape) {
            cachedPath.rewind()
            cachedPath.addOutline(shape.createOutline(size, layoutDirection, this@draw))
            cachedPathSize = size
            cachedPathDirection = layoutDirection
            cachedPathShape = shape
        }
        layer.alpha = shown
        clipPath(cachedPath) { drawLayer(layer) }
        drawContent()
    }
}

private fun Path.addOutline(outline: Outline) {
    when (outline) {
        is Outline.Rectangle -> addRect(outline.rect)
        is Outline.Rounded -> addRoundRect(outline.roundRect)
        is Outline.Generic -> addPath(outline.path)
    }
}

/**
 * Corners as the system draws them, which leave the straight side 0.43 of a radius before a circle
 * would and run at most 0.017 of a radius inside it; circles and capsule ends stay round.
 */
private const val SHAPE_FUNCTIONS = """
float roundedBox(float2 p, float4 box, float radius) {
    float2 mid = (box.xy + box.zw) * 0.5;
    float2 ext = (box.zw - box.xy) * 0.5;
    float2 q = abs(p - mid) - ext + radius;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

float cornerInset(float along) {
    float k = cos(clamp((along - 0.1) / 1.06, -0.5, 0.5) * 3.14159265);
    return 0.017 * k * k;
}

float continuousCorner(float2 p, float4 box, float radius) {
    float2 mid = (box.xy + box.zw) * 0.5;
    float2 ext = (box.zw - box.xy) * 0.5;
    float r = max(radius, 0.001);
    float2 q = abs(p - mid) - ext + radius;
    float2 straight = clamp((ext - radius) / (0.45 * r), float2(0.0), float2(1.0));
    float ax = q.y > 0.0 ? (q.x > 0.0 ? atan(q.x / q.y) : q.x / r) : 1.6;
    float ay = q.x > 0.0 ? (q.y > 0.0 ? atan(q.y / q.x) : q.y / r) : 1.6;
    return r * (straight.x * cornerInset(ax) + straight.y * cornerInset(ay));
}
"""

/**
 * The glass for one shape. `content` holds the page under the glass, padded around it, and below
 * that its blurred copies. The page is laid half over a 16 dp blur of itself and lightened by it
 * (darkened at night), panels blur deeper towards the middle, the result goes through the system's
 * tone curve, the rim bends inward by a quarter-circle bevel, the outermost dp looks outward at the
 * page, the edge is lit from above and below, and the outline casts inner and outer lines and a
 * drop shadow.
 */
private const val GLASS_SHADER = """
uniform shader content;
uniform float2 source;
uniform float4 box;
uniform float radius;
uniform float side;
uniform float density;
uniform float night;
uniform float4 fillCell;
uniform float4 lowCell;
uniform float4 highCell;
uniform float4 glowCell;
uniform float4 edgeCell;
uniform float2 sigmas;
uniform float veil;

const float3 LUMA = float3(0.2126, 0.7152, 0.0722);
""" + SHAPE_FUNCTIONS + """
float outline(float2 p) { return roundedBox(p, box, radius); }

float normalCdf(float x) {
    float z = abs(x) * 0.70710678;
    float k = 1.0 / (1.0 + 0.47047 * z);
    float tail = k * (0.3480242 + k * (-0.0958798 + k * 0.7478556)) * exp(-z * z);
    return x < 0.0 ? 0.5 * tail : 1.0 - 0.5 * tail;
}

float lightOn(float facing, float spread) {
    float off = acos(clamp(facing, 0.0, 1.0)) * 57.29578;
    return pow(clamp(1.0 - off / spread, 0.0, 1.0), 1.3333);
}

float3 pageAt(float2 q) { return content.eval(clamp(q, float2(0.5), source - 0.5)).rgb; }

float3 copyAt(float2 q, float4 cell, float scale) {
    float2 at = clamp(q / scale - 0.5, float2(0.0), cell.zw - 1.001);
    float2 base = floor(at);
    float2 f = at - base;
    float2 o = cell.xy + base + 0.5;
    float3 top = mix(content.eval(o).rgb, content.eval(o + float2(1.0, 0.0)).rgb, f.x);
    float3 bottom = mix(content.eval(o + float2(0.0, 1.0)).rgb, content.eval(o + float2(1.0, 1.0)).rgb, f.x);
    return mix(top, bottom, f.y);
}

float3 tone(float3 c, float t, float t2) {
    float luma = dot(c, LUMA);
    float3 chroma = c - luma;
    if (night > 0.5) {
        float ease = 0.4 + 0.25 * t2;
        float sink = clamp(1.0 - luma / 0.69, 0.0, 1.0);
        float grey = 0.1247 + luma * (1.0 - ease * luma - 0.16 * t * sink * sink);
        float gain = (1.2942 - 0.086 * t) * (1.0 + luma * (-0.279 - 0.2 * t2 + 0.22 * t - (0.047 + 0.06 * t2 + 0.18 * t) * luma));
        return clamp(grey + chroma * gain, 0.0, 1.0);
    }
    float grey = 0.5205 + 0.0134 * t + luma * (0.5014 + 0.0352 * t + luma * (-0.0278 + 0.0555 * t - (0.0014 + 0.0994 * t) * luma));
    float gain = 0.9595 + 0.0148 * t + luma * (-0.0448 + 0.0059 * t + (0.0030 + 0.1151 * t) * luma);
    return clamp(grey + chroma * gain, 0.0, 1.0);
}

float3 litColor(float3 c) {
    return float3(dot(c, float3(1.1202, -0.1894, -0.0190)), dot(c, float3(-0.0563, 0.9871, -0.0191)),
        dot(c, float3(-0.0563, -0.1893, 1.1574))) + 0.1471;
}

half4 main(float2 p) {
    if (p.y >= source.y) return half4(0.0);
    float d = outline(p) + continuousCorner(p, box, radius);
    float t = clamp((side - 64.0) / 96.0, 0.0, 1.0);
    float t2 = clamp((side - 64.0) / 40.0, 0.0, 1.0);
    float2 slope = float2(outline(p + float2(1.0, 0.0)) - outline(p - float2(1.0, 0.0)),
                          outline(p + float2(0.0, 1.0)) - outline(p - float2(0.0, 1.0)));
    float steep = length(slope);
    float2 n = steep > 0.0001 ? slope / steep : float2(0.0, -1.0);
    float deep = -d / density;
    float cover = clamp(0.5 - d / (abs(n.x) + abs(n.y)), 0.0, 1.0);
    float dropped = outline(p - float2(0.0, 8.0 * density)) / density;

    half4 around = half4(0.0);
    if (cover < 1.0) {
        float shade = 0.3 * (0.04 + (night > 0.5 ? 0.56 : 0.36) * t) * (1.0 - normalCdf(dropped / (4.0 + 20.0 * t)));
        float3 keep = float3(1.0 - shade);
        float3 under = float3(0.0);
        if (deep > -0.85) {
            under = pageAt(p);
            float3 wide = fillCell.z > 0.0 ? copyAt(p, fillCell, 4.0) : under;
            float turn = asin(clamp(abs(n.y), 0.0, 1.0)) * 57.29578;
            float least = night > 0.5 ? 0.0 : 0.35;
            float line = (least + (1.0 - least) * clamp((75.0 - turn) / 55.0, 0.0, 1.0)) * clamp(1.12 + 1.344 * min(deep, 0.0), 0.0, 1.0);
            float3 ring = 0.65 * wide;
            if (night > 0.5) ring *= clamp(1.0 - 1.15 * (dot(wide, LUMA) - 0.55), 0.0, 1.0);
            keep *= 1.0 - line * (1.0 - ring);
        }
        float alpha = 1.0 - min(keep.r, min(keep.g, keep.b));
        around = half4(half3(under * (keep - 1.0 + alpha)), half(alpha));
    }
    if (cover <= 0.0) return around;

    float reach = min(side * 0.5, 60.0) * density;
    float band = min(side * 0.25, 20.0) * density;
    float u = 1.0 - clamp(-d / band, 0.0, 1.0);
    float2 q = p - n * (reach * (1.0 - sqrt(max(1.0 - u * u, 0.0))));
    float3 c = pageAt(q);
    if (lowCell.z > 0.0) {
        float o0 = 0.68 * t;
        float o1 = 0.48 * t;
        float mid = side * 0.5;
        float opacity = o0 + (o1 - o0) * clamp((mid - deep) / max(mid - 1.0, 0.001), 0.0, 1.0);
        float v = 100.0 * opacity * opacity;
        float v1 = sigmas.x * sigmas.x;
        c = mix(c, copyAt(q, lowCell, 4.0), clamp(v / max(v1, 0.0001), 0.0, 1.0));
        if (highCell.z > 0.0) c = mix(c, copyAt(q, highCell, 4.0), clamp((v - v1) / max(sigmas.y * sigmas.y - v1, 0.0001), 0.0, 1.0));
    }
    float3 wide = fillCell.z > 0.0 ? copyAt(p, fillCell, 4.0) : c;
    c = mix(c, wide, 0.5);
    c = mix(c, night > 0.5 ? min(c, wide) : max(c, wide), 0.9);
    float rimLine = 0.6 * clamp(1.0 - deep, 0.0, 1.0);
    if (edgeCell.z > 0.0 && rimLine > 0.0) c = mix(c, copyAt(p + n * (max(16.0, 0.25 * side) * 0.875 * density), edgeCell, 4.0), rimLine);
    float3 color = tone(c, t, t2);
    if (glowCell.z > 0.0) color = mix(color, tone(copyAt(p, glowCell, 8.0), t, t2), 0.1 * t * t);
    color = mix(color, float3(1.0), veil);
    color *= 1.0 - 0.06 * (normalCdf((dropped + 2.0) / 5.0) - normalCdf((dropped - 2.0) / 5.0));
    float facing = abs(n.y);
    float far = clamp(1.0 - deep / 8.7, 0.0, 1.0);
    float lit = 1.45 * lightOn(facing, 80.0) * clamp(1.0 - deep / 1.24, 0.0, 1.0) + 0.374 * lightOn(facing, 58.0) * far * far;
    color = clamp(color + lit * (litColor(color) - color), 0.0, 1.0);
    return around * half(1.0 - cover) + half4(half3(color * cover), half(cover));
}
"""
