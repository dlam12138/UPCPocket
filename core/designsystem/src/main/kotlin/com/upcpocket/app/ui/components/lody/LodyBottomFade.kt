package com.upcpocket.app.ui.components.lody

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.theme.LocalHasCustomBackground
import kotlin.math.PI
import kotlin.math.cos

/** Extends a soft mask above the composer while keeping its inset area covered. */
@Composable
fun Modifier.lodyBottomFade(fadeHeight: Dp = 20.dp): Modifier {
    val base = MaterialTheme.colorScheme.surface
    val opacity = if (LocalHasCustomBackground.current) .64f else .96f
    return drawWithCache {
        val fade = fadeHeight.toPx().coerceAtLeast(1f)
        val stops = Array(17) { index ->
            val fraction = index / 16f
            fraction to base.copy(alpha = opacity * ((1 - cos(PI * fraction)) / 2).toFloat())
        }
        val brush = Brush.verticalGradient(*stops, startY = -fade, endY = 0f)
        onDrawBehind {
            drawRect(brush, topLeft = Offset(0f, -fade), size = Size(size.width, fade))
            drawRect(base, alpha = opacity)
        }
    }
}
