/*
 * Derived from Comma LiquidGlass.kt, GlassSheet SHARED_MATH, buildSolidShader and buildShader:
 * https://github.com/afk-surf/comma/blob/b403221fc9d90764606b9c0cbdaa1ec5946e4a16/clients/apps/android/app/src/main/java/surf/comma/android/ui/widget/LiquidGlass.kt
 * AGPL-3.0-only. Modified 2026-12-04.
 * See assets/third-party/comma/NOTICE.md and assets/licenses/AGPL-3.0.txt.
 */
package com.upcpocket.app.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop

/** Comma-inspired surface; the optional backdrop must belong to the same window. */
@Composable
fun Modifier.commaGlassPane(shape: Shape, color: Color, backdrop: Backdrop? = null): Modifier {
    if (color == Color.Unspecified || color.alpha <= 0f) return this
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val view = LocalView.current
    val fill = color.copy(alpha = color.alpha * if (dark) 0.72f else 0.78f)
    val sampled = if (backdrop != null && Build.VERSION.SDK_INT >= 33 && view.isHardwareAccelerated) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { commaRefraction() },
            highlight = null, shadow = null, innerShadow = null,
            onDrawSurface = { drawRect(fill) },
        )
    } else Modifier.background(fill, shape)
    return this.then(sampled).commaGlassHighlight(shape)
        .border(1.dp, Color.White.copy(alpha = if (dark) 0.24f else 0.58f), shape)
}

/** Draw only the Comma contour, with a separate shader instance for each modifier node. */
@Composable
internal fun Modifier.commaGlassHighlight(shape: Shape): Modifier {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val view = LocalView.current
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(COMMA_EDGE_SHADER) }.getOrNull() else null
    }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    return this.then(
        if (shader != null && brush != null && view.isHardwareAccelerated) {
            Modifier.drawWithCache {
                if (!size.hasValidGlassSize()) return@drawWithCache onDrawBehind { }
                val outline = shape.createOutline(size, layoutDirection, this)
                val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x
                    ?.coerceIn(0f, size.minDimension / 2f) ?: 0f
                shader.setFloatUniform("centerA", size.width / 2f, size.height / 2f)
                shader.setFloatUniform("innerA", size.width / 2f - radius, size.height / 2f - radius)
                val r = radius.coerceAtLeast(0.001f)
                shader.setFloatUniform("radA", radius, 1f / r, -0.43f * r)
                shader.setFloatUniform("roomA", ((size.width / 2f - radius) / (0.45f * r)).coerceIn(0f, 1f), ((size.height / 2f - radius) / (0.45f * r)).coerceIn(0f, 1f))
                shader.setFloatUniform("invDensity", 1f / density)
                shader.setFloatUniform("strength", if (dark) 0.45f else 0.8f)
                onDrawBehind { drawOutline(outline, brush) }
            }
        } else {
            Modifier.drawWithCache {
                if (!size.hasValidGlassSize()) return@drawWithCache onDrawBehind { }
                val outline = shape.createOutline(size, layoutDirection, this)
                val rim = Brush.verticalGradient(listOf(
                    Color.White.copy(alpha = if (dark) 0.24f else 0.58f),
                    Color.White.copy(alpha = if (dark) 0.05f else 0.12f),
                ))
                val stroke = Stroke(1.dp.toPx())
                onDrawBehind { drawOutline(outline, rim, style = stroke) }
            }
        },
    )
}

private fun Size.hasValidGlassSize(): Boolean =
    isSpecified && width.isFinite() && height.isFinite() && width > 0f && height > 0f

/** The backdrop node caches the shader and updates this effect when its geometry changes. */
private fun BackdropEffectScope.commaRefraction() {
    if (Build.VERSION.SDK_INT < 33 || !size.hasValidGlassSize()) return
    val outline = shape.createOutline(size, layoutDirection, this) as? Outline.Rounded ?: return
    val radius = outline.roundRect.topLeftCornerRadius.x.coerceIn(0f, size.minDimension / 2f)
    val width = size.width
    val height = size.height
    // The same single-radius approximation is used for the contour highlight.
    runCatching {
        val shader = obtainRuntimeShader("comma-sheet-refraction", COMMA_REFRACTION_SHADER)
        shader.setFloatUniform("centerA", width / 2f, height / 2f)
        shader.setFloatUniform("innerA", width / 2f - radius, height / 2f - radius)
        shader.setFloatUniform("radiusA", radius)
        shader.setFloatUniform("maxSource", (width - 0.5f).coerceAtLeast(0.5f), (height - 0.5f).coerceAtLeast(0.5f))
        // GlassSheet uses the smaller dimension in dp to cap the edge height and displacement.
        val sideDp = size.minDimension / density
        shader.setFloatUniform("height", minOf(sideDp * 0.25f, 20f) * density)
        shader.setFloatUniform("amount", minOf(sideDp * 0.5f, 60f) * density)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}

// GlassSheet.buildShader single-shape edge refraction, using Kyant's local backdrop coordinates.
private const val COMMA_REFRACTION_SHADER = """
uniform shader content;
uniform float2 centerA;
uniform float2 innerA;
uniform float radiusA;
uniform float2 maxSource;
uniform float height;
uniform float amount;
float2 roundedGradQ(float2 rel, float2 q) {
    float2 s = float2(rel.x < 0.0 ? -1.0 : 1.0, rel.y < 0.0 ? -1.0 : 1.0);
    if (q.x > 0.0 && q.y > 0.0) {
        float len = length(q);
        return len > 0.0001 ? s * (q / len) : float2(0.0, -1.0);
    }
    float diff = q.x - q.y;
    if (abs(diff) < 1.0) {
        float w = clamp(0.5 + 0.5 * diff, 0.0, 1.0);
        float2 g = float2(s.x * w, s.y * (1.0 - w));
        float gl = length(g);
        return gl > 0.0001 ? g / gl : float2(0.0, -1.0);
    }
    return diff > 0.0 ? float2(s.x, 0.0) : float2(0.0, s.y);
}
half4 main(float2 p) {
    float2 rel = p - centerA;
    float2 q = abs(rel) - innerA;
    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radiusA;
    float2 samplePoint = p;
    if (d <= 0.0 && -d < height && height > 0.0) {
        float2 n = roundedGradQ(rel, q);
        float u = 1.0 - clamp(-d / height, 0.0, 1.0);
        samplePoint = p - n * (amount * (1.0 - sqrt(max(1.0 - u * u, 0.0))));
    }
    return content.eval(clamp(samplePoint, float2(0.5), maxSource));
}
"""

// Adapted single-shape distance, corner easing, normal and directional edge highlight.
private const val COMMA_EDGE_SHADER = """
uniform float2 centerA;
uniform float2 innerA;
uniform float3 radA;
uniform float2 roomA;
uniform float invDensity;
uniform float strength;
float ease(float along) {
    float turn = cos(clamp((along - 0.1) * 0.94339623, -0.5, 0.5) * 3.14159265);
    return 0.017 * turn * turn;
}
float easedQ(float2 q, float3 rad, float2 room) {
    if (room.x <= 0.0 && room.y <= 0.0) return 0.0;
    if (q.x <= rad.z && q.y <= rad.z) return 0.0;
    float ex = 0.0; float ey = 0.0;
    if (room.x > 0.0 && q.y > 0.0 && q.x > rad.z) {
        float a = q.x > 0.0 ? atan(q.x, q.y) : q.x * rad.y;
        if (a < 0.63) ex = room.x * ease(a);
    }
    if (room.y > 0.0 && q.x > 0.0 && q.y > rad.z) {
        float a = q.y > 0.0 ? atan(q.y, q.x) : q.y * rad.y;
        if (a < 0.63) ey = room.y * ease(a);
    }
    return rad.x * (ex + ey);
}
float2 roundedGradQ(float2 rel, float2 q) {
    float2 s = float2(rel.x < 0.0 ? -1.0 : 1.0, rel.y < 0.0 ? -1.0 : 1.0);
    if (q.x > 0.0 && q.y > 0.0) {
        float len = length(q);
        return len > 0.0001 ? s * (q / len) : float2(0.0, -1.0);
    }
    float diff = q.x - q.y;
    if (abs(diff) < 1.0) {
        float w = clamp(0.5 + 0.5 * diff, 0.0, 1.0);
        float2 g = float2(s.x * w, s.y * (1.0 - w));
        float gl = length(g);
        return gl > 0.0001 ? g / gl : float2(0.0, -1.0);
    }
    return diff > 0.0 ? float2(s.x, 0.0) : float2(0.0, s.y);
}
float pow43(float u) {
    float s = sqrt(u);
    return u * (0.122202 + s * (1.220128 + s * (-0.478813 + s * 0.136637)));
}
half4 main(float2 p) {
    float2 rel = p - centerA;
    float2 q = abs(rel) - innerA;
    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radA.x + easedQ(q, radA, roomA);
    float deep = -d * invDensity;
    if (deep < 0.0 || deep >= 8.7) return half4(0.0);
    float facing = abs(roundedGradQ(rel, q).y);
    float edge = 0.0;
    if (facing > 0.1736) {
        float off = sqrt(max(1.0 - facing, 0.0)) * (89.99613 + facing * (-12.15326 + facing * (4.25484 - facing * 1.07311)));
        if (off < 58.0) {
            float far = 1.0 - deep * 0.11494253;
            edge = 0.374 * pow43(1.0 - off * 0.01724138) * far * far;
        }
        if (deep < 1.24 && off < 80.0) edge += 1.45 * pow43(1.0 - off * 0.0125) * clamp(1.0 - deep * 0.8064516, 0.0, 1.0);
    }
    float a = clamp(edge * strength, 0.0, 0.8);
    return half4(half3(a), half(a));
}
"""
