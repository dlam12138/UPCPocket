/*
 * Adapted from LodyAI/lody-android LodyTabLens.kt (commit ead28b8d33bd47b739afb109adb8090352d6f0d3, MIT).
 * Lens dispersion shader synced from afk-surf/comma (AGPL-3.0-only).
 * See assets/third-party/lody-android/NOTICE.md and assets/licenses/AGPL-3.0.txt.
 */
package com.upcpocket.app.ui.components.lody

import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * The clear lens a tab bar's selection lifts into under a finger: lifts out of the selection,
 * follows the finger, stretches along its velocity, and flies to its target tab on release.
 */
@Stable
class LodyTabLens internal constructor(private val scope: CoroutineScope, private val density: Density) {
    internal val lift = Animatable(0f)
    internal val center = Animatable(0f)

    /** Whether the lens is up, lifting, flying or landing. */
    var up by mutableStateOf(false)
        private set
    private var liftedAt = 0L
    private var landing: Job? = null

    /** How far up the lens is, 0 flat to 1 lifted. */
    val liftAmount: Float get() = lift.value

    /** Where the lens's middle is along the bar. */
    val centerX: Float get() = center.value

    /** How much of a glass it is: formed by half its lift, and flat again over the same on its way down. */
    val strength: Float get() = (lift.value / FORMED_BY).coerceIn(0f, 1f)

    /** The stretch along its way, from how fast it moves. */
    internal val stretch: Float
        get() = (abs(center.velocity) / with(density) { FULL_STRETCH_SPEED.toPx() }).coerceAtMost(1f) * MAX_STRETCH

    fun raise(from: Float) {
        landing?.cancel()
        landing = null
        if (!up) scope.launch { center.snapTo(from) }
        up = true
        liftedAt = SystemClock.uptimeMillis()
        scope.launch { lift.animateTo(1f, RISE) }
    }

    fun follow(x: Float) {
        scope.launch { center.animateTo(x, FOLLOW) }
    }

    fun drop(x: Float) {
        if (!up) return
        landing?.cancel()
        landing = scope.launch {
            launch { center.animateTo(x, FOLLOW) }
            val arrived = with(density) { ARRIVED.toPx() }
            if (abs(x - center.value) > arrived) {
                withTimeoutOrNull(MAX_FLIGHT_MS) { snapshotFlow { abs(center.value - x) }.first { it <= arrived } }
            } else {
                delay((MIN_UP_MS - (SystemClock.uptimeMillis() - liftedAt)).coerceAtLeast(0L))
            }
            lift.animateTo(0f, RISE)
            up = false
        }
    }

    private companion object {
        const val FORMED_BY = 0.5f
        const val MAX_STRETCH = 0.15f
        val FULL_STRETCH_SPEED = 800.dp
        val ARRIVED = 8.dp
        const val MAX_FLIGHT_MS = 320L
        const val MIN_UP_MS = 120L
        val FOLLOW = spring<Float>(dampingRatio = 0.86f, stiffness = 400f)
        val RISE = spring<Float>(dampingRatio = 0.9f, stiffness = 520f)
    }
}

@Composable
fun rememberLodyTabLens(): LodyTabLens {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    return remember(scope, density) { LodyTabLens(scope, density) }
}

/** The bar's measures for its lens, in px of the bar: selection middles and rest size. */
class LodyTabLensGeometry(val centers: List<Float>, val restWidth: Float, val restHeight: Float) {
    fun nearest(x: Float): Int = centers.indices.minByOrNull { abs(centers[it] - x) } ?: 0
    fun travel(x: Float): Float = x.coerceIn(centers.first(), centers.last())
}

/** Lens metrics shared by the bar: growth on lift and zoom given to glyphs under it. */
object LodyTabLensMetrics {
    const val PRESS_GROWTH = 0.0486f
    val LIFT_GROW = 20.dp
    const val GLYPH_ZOOM = 1.15f
    val GLYPH_HALF = 14.dp

    fun glyphZoom(reach: Float, lensWidth: Float, lift: Float, glyphHalf: Float): Float {
        val half = lensWidth / 2f
        val under = 1f - smoothstep(half - glyphHalf, half + glyphHalf, abs(reach))
        return 1f + (GLYPH_ZOOM - 1f) * lift.coerceIn(0f, 1f) * under
    }

    fun lensWidth(restWidth: Float, grow: Float, lift: Float, stretch: Float): Float =
        (restWidth + grow * lift) * (1f + stretch * lift.coerceIn(0f, 1f))

    fun lensHeight(restHeight: Float, grow: Float, lift: Float, stretch: Float): Float =
        (restHeight + grow * lift) * (1f - 1.4f * stretch * lift.coerceIn(0f, 1f))

    private fun smoothstep(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * Draws [lens] over a bar whose whole drawing (glass, selection and glyphs) is recorded in [bar].
 * Nothing is drawn below API 33, without hardware acceleration, or while the lens is down.
 */
@Composable
fun LodyTabLensLayer(
    lens: LodyTabLens,
    bar: GraphicsLayer,
    geometry: LodyTabLensGeometry?,
    modifier: Modifier = Modifier,
) {
    if (!lodyGlassActive()) return
    val layer = rememberGraphicsLayer()
    val holder = remember { LensHolder() }
    val backdrop = LocalLodyBackdrop.current
    val page = LocalLodyGlassPage.current ?: MaterialTheme.colorScheme.surface
    val night = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Spacer(
        modifier
            .onGloballyPositioned { holder.coordinates = it }
            .drawBehind {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || geometry == null || !lens.up) return@drawBehind
                val activeShader = holder.shader ?: runCatching { RuntimeShader(LENS_SHADER) }.getOrNull()?.also { holder.shader = it }
                    ?: return@drawBehind
                val l = lens.lift.value
                val stretch = lens.stretch
                val grow = LodyTabLensMetrics.LIFT_GROW.toPx()
                val width = LodyTabLensMetrics.lensWidth(geometry.restWidth, grow, l, stretch)
                val height = LodyTabLensMetrics.lensHeight(geometry.restHeight, grow, l, stretch)
                val cx = lens.center.value
                val cy = size.height / 2f
                val shape = Rect(cx - width / 2f, cy - height / 2f, cx + width / 2f, cy + height / 2f)
                val pad = PAD.toPx()
                val left = floor(shape.left) - pad
                val top = floor(shape.top) - pad
                val area = IntSize((ceil(shape.right) + pad - left).toInt(), (ceil(shape.bottom) + pad - top).toInt())
                if (area.width <= 0 || area.height <= 0) return@drawBehind
                val offset = holder.offsetIn(backdrop)
                layer.record(area) {
                    drawRect(page)
                    translate(-left, -top) {
                        if (backdrop != null && offset != null) translate(-offset.x, -offset.y) { drawLayer(backdrop.layer) }
                        drawLayer(bar)
                    }
                }
                holder.configure(activeShader, this, shape.translate(-left, -top), shape, size.width, lens.strength, night)
                layer.renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(activeShader, "content").asComposeRenderEffect()
                translate(left, top) { drawLayer(layer) }
            },
    )
}

private val PAD = 32.dp

private class LensHolder {
    var coordinates: LayoutCoordinates? = null
    var shader: RuntimeShader? = null

    fun offsetIn(backdrop: LodyBackdrop?): Offset? {
        val source = backdrop?.source ?: return null
        val own = coordinates ?: return null
        if (backdrop.recording || !source.isAttached || !own.isAttached) return null
        // A lens nested in the page's source would record the page into itself.
        if (own.isInside(source)) return null
        if (source.findRootCoordinates() !== own.findRootCoordinates()) return null
        return source.localPositionOf(own, Offset.Zero)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun configure(shader: RuntimeShader, density: Density, local: Rect, onBar: Rect, barWidth: Float, strength: Float, night: Boolean) {
        with(density) {
            val thickness = local.height
            val depth = min(thickness * 0.375f, 22.dp.toPx())
            shader.setFloatUniform("box", local.left, local.top, local.right, local.bottom)
            shader.setFloatUniform("radius", thickness / 2f)
            shader.setFloatUniform("band", min(thickness * 0.3f, 18.dp.toPx()) * 1.2f)
            shader.setFloatUniform("sideDepth", depth * 0.5f * strength)
            shader.setFloatUniform("ring", depth * 0.2f * strength)
            val clear = 16.dp.toPx()
            fun end(past: Float) = ((clear - past) / clear).coerceIn(0f, 1f)
            shader.setFloatUniform("ends", end(onBar.left), end(barWidth - onBar.right))
            shader.setFloatUniform("zoom", 1f + 0.08f * strength)
            shader.setFloatUniform("zoomCenter", local.center.x, local.center.y)
            shader.setFloatUniform("strength", strength)
            val rim = if (night) Color(1f, 1f, 1f, 0.2f * 1.25f) else Color(1f, 1f, 1f, 0.65f)
            val line = if (night) Color(0f, 0f, 0f, 89f / 255f) else Color(0f, 0f, 0f, 82f / 255f * 0.72f)
            shader.setFloatUniform("rim", rim.red, rim.green, rim.blue, rim.alpha * strength)
            shader.setFloatUniform("line", line.red, line.green, line.blue, line.alpha * strength)
            shader.setFloatUniform("lineWidth", 0.7.dp.toPx())
            shader.setFloatUniform("highlight", min(thickness * 0.22f, 1.7.dp.toPx()))
            shader.setFloatUniform("shadowReach", 20.dp.toPx())
            shader.setFloatUniform("shadowDrop", 7.dp.toPx())
        }
    }
}

private const val LENS_SHADER = """
uniform shader content;
uniform float4 box;
uniform float radius;
uniform float band;
uniform float sideDepth;
uniform float ring;
uniform float2 ends;
uniform float zoom;
uniform float2 zoomCenter;
uniform float strength;
uniform float4 rim;
uniform float4 line;
uniform float lineWidth;
uniform float highlight;
uniform float shadowReach;
uniform float shadowDrop;

const float DISPERSION = 0.09;
const float PALE_FRINGE = 0.55;
const float IRIDESCENCE = 0.018;
const float INNER_SHADOW = 0.05;
const float SHADOW = 0.045;
const float CYAN = 0.12;

float field(float2 p) {
    float2 mid = (box.xy + box.zw) * 0.5;
    float2 ext = (box.zw - box.xy) * 0.5;
    float2 q = abs(p - mid) - ext + radius;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 p) {
    float d = field(p);
    float cover = clamp(0.5 - d, 0.0, 1.0);
    if (cover <= 0.0) {
        float fall = 1.0 - smoothstep(0.0, shadowReach, field(p - float2(0.0, shadowDrop)));
        return half4(0.0, 0.0, 0.0, half(SHADOW * strength * fall * fall));
    }
    float t = clamp(1.0 + d / band, 0.0, 1.0);
    float2 zoomed = zoomCenter + (p - zoomCenter) / zoom;
    float2 outward = float2(0.0, -1.0);
    float over = 0.0;
    float3 color;
    if (t <= 0.0) {
        color = content.eval(zoomed).rgb;
    } else {
        float2 g = float2(field(p + float2(1.0, 0.0)) - field(p - float2(1.0, 0.0)),
                          field(p + float2(0.0, 1.0)) - field(p - float2(0.0, 1.0)));
        float len = length(g);
        if (len > 0.0001) outward = g / len;
        float top = smoothstep(0.5, 0.99, outward.y * outward.y);
        over = max(top, outward.x < 0.0 ? ends.x : ends.y);
        float shift = mix(sideDepth * t * t * (2.0 - t), -ring * t * t, over);
        float2 q = mix(zoomed, p, over * smoothstep(0.0, 0.5, t));
        float2 way = outward * shift;
        color = float3(content.eval(q - way * (1.0 + DISPERSION)).r, content.eval(q - way).g,
            content.eval(q - way * (1.0 - DISPERSION)).b);
        color = mix(color, float3((color.r + color.g + color.b) / 3.0), PALE_FRINGE * strength * t);
    }
    color.g = clamp(color.g + CYAN * strength * max(color.b - color.r, 0.0), 0.0, 1.0);
    if (t > 0.0) {
        float bands = t * 22.0 + atan(outward.y, outward.x) * 1.5;
        float3 film = cos(bands + float3(0.0, 2.1, 4.2));
        float zone = over * smoothstep(0.35, 0.55, t) * smoothstep(0.15, 0.5, abs(outward.x));
        color = clamp(color + film * IRIDESCENCE * strength * max(zone, smoothstep(0.82, 0.95, t) * abs(outward.x)), 0.0, 1.0);
    }
    color *= 1.0 - INNER_SHADOW * strength * t * t;
    float inner = -d;
    float side = abs(outward.x);
    float up = abs(outward.y);
    float edgeIn = lineWidth * 0.9;
    float past = inner - edgeIn;
    float ridge = 0.25 * lineWidth;
    float decay = max(highlight * (outward.y > 0.0 ? 0.26 : 0.32), 0.35 * lineWidth);
    float angular = smoothstep(0.25, 0.92, up);
    float peak = smoothstep(-ridge, ridge, past) * exp(-max(past - ridge, 0.0) / decay);
    float glow = 0.14 * exp(-max(past, 0.0) / max(highlight * 0.85, 1.0)) * smoothstep(0.65, 0.96, up);
    float lit = max(peak, glow) * angular;
    color = mix(color, rim.rgb, clamp(rim.a * lit, 0.0, 1.0));
    color = mix(color, line.rgb, line.a * (0.55 + 0.45 * smoothstep(0.35, 0.9, side))
        * (1.0 - smoothstep(lineWidth * 0.45, lineWidth * 0.95, inner)));
    return half4(half3(color * cover), half(cover));
}
"""
