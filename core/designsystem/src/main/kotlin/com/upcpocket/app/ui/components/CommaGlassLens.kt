/*
 * GlassLens sampling adapted from Comma LiquidGlass.kt at b403221fc9d90764606b9c0cbdaa1ec5946e4a16.
 * https://github.com/afk-surf/comma/blob/b403221fc9d90764606b9c0cbdaa1ec5946e4a16/clients/apps/android/app/src/main/java/surf/comma/android/ui/widget/LiquidGlass.kt
 * AGPL-3.0-only; modified 2026-12-05. See assets/third-party/comma/NOTICE.md.
 */
package com.upcpocket.app.ui.components

import android.graphics.RenderEffect
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop

/** The caller supplies a same-window backdrop with the already-composited content. */
@Composable
fun Modifier.commaGlassLens(shape: Shape, backdrop: Backdrop, lift: () -> Float): Modifier {
    val view = LocalView.current
    val paint = remember { Paint() }
    val transform: GraphicsLayerScope.() -> Unit = {
        val amount = lift().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        scaleX = 1f + 0.28f * amount
        scaleY = 1f + 0.28f * amount
        translationY = -4.dp.toPx() * amount
    }
    val sample = if (Build.VERSION.SDK_INT >= 33 && view.isHardwareAccelerated) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { commaLensEffect() },
            layerBlock = transform,
            highlight = null, shadow = null, innerShadow = null,
            onDrawBackdrop = { draw ->
                val amount = lift().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                if (amount > 0f) {
                    paint.alpha = amount
                    drawContext.canvas.saveLayer(Rect(Offset.Zero, size), paint)
                    draw()
                    drawContext.canvas.restore()
                }
            },
        )
    } else Modifier.graphicsLayer(transform)
    return this.then(sample).drawWithCache {
        if (!size.isSpecified || !size.width.isFinite() || !size.height.isFinite() ||
            size.width <= 0f || size.height <= 0f) return@drawWithCache onDrawBehind { }
        val outline = shape.createOutline(size, layoutDirection, this)
        val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Black.copy(alpha = 0.18f)))
        val stroke = Stroke(0.8.dp.toPx())
        onDrawBehind {
            val amount = lift().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
            if (amount > 0f) drawOutline(outline, rim, alpha = amount, style = stroke)
        }
    }
}

private fun BackdropEffectScope.commaLensEffect() {
    if (Build.VERSION.SDK_INT < 33 || !size.isSpecified || !size.width.isFinite() ||
        !size.height.isFinite() || size.width <= 0f || size.height <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this) as? Outline.Rounded ?: return
    val radius = outline.roundRect.topLeftCornerRadius.x.coerceIn(0f, size.minDimension / 2f)
    runCatching {
        val shader = obtainRuntimeShader("comma-drag-lens", COMMA_LENS_SHADER)
        shader.setFloatUniform("center", size.width / 2f, size.height / 2f)
        shader.setFloatUniform("inner", size.width / 2f - radius, size.height / 2f - radius)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("limit", (size.width - 0.5f).coerceAtLeast(0.5f), (size.height - 0.5f).coerceAtLeast(0.5f))
        shader.setFloatUniform("band", (size.minDimension * 0.22f).coerceAtLeast(1f))
        shader.setFloatUniform("depth", minOf(8f * density, size.minDimension * 0.15f))
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}

// Single rounded shape, clear center and GlassLens-style edge dispersion.
private const val COMMA_LENS_SHADER = """
uniform shader content;
uniform float2 center;
uniform float2 inner;
uniform float radius;
uniform float2 limit;
uniform float band;
uniform float depth;
float2 normalAt(float2 rel, float2 q) {
    float2 s = float2(rel.x < 0.0 ? -1.0 : 1.0, rel.y < 0.0 ? -1.0 : 1.0);
    if (q.x > 0.0 && q.y > 0.0) {
        float len = length(q);
        return len > 0.0001 ? s * q / len : float2(0.0, -1.0);
    }
    float diff = q.x - q.y;
    if (abs(diff) < 1.0) {
        float w = clamp(0.5 + 0.5 * diff, 0.0, 1.0);
        float2 g = float2(s.x * w, s.y * (1.0 - w));
        float len = length(g);
        return len > 0.0001 ? g / len : float2(0.0, -1.0);
    }
    return diff > 0.0 ? float2(s.x, 0.0) : float2(0.0, s.y);
}
half4 main(float2 p) {
    float2 rel = p - center;
    float2 q = abs(rel) - inner;
    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
    float2 zoomed = center + rel * 0.96;
    float t = clamp(1.0 + d / band, 0.0, 1.0);
    float2 base = mix(zoomed, p, t);
    float2 lo = float2(0.5);
    if (t <= 0.0) return content.eval(clamp(base, lo, limit));
    float2 way = normalAt(rel, q) * (depth * t * t);
    half4 green = content.eval(clamp(base - way, lo, limit));
    half4 red = content.eval(clamp(base - way * 1.035, lo, limit));
    half4 blue = content.eval(clamp(base - way * 0.965, lo, limit));
    return half4(min(red.r, green.a), green.g, min(blue.b, green.a), green.a);
}
"""
