/*
 * Adapted from LodyAI/lody-android LodySurfaces.kt and PageHeaderFade.kt
 * (commit ead28b8d33bd47b739afb109adb8090352d6f0d3, MIT).
 * Adapted for UPC Pocket MaterialTheme tokens and Compose BOM 2026.02.01.
 * See assets/third-party/lody-android/NOTICE.md.
 */
package com.upcpocket.app.ui.components.lody

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.ui.theme.LocalHasCustomBackground
import com.upcpocket.app.ui.theme.LocalUiStyle

@Composable
internal fun lodyNight(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/**
 * Floating surface: Lody's Android counterpart of iOS Liquid Glass.
 * On hardware-accelerated API 33+, `LodyGlass.kt` draws the refracted backdrop, tone curve,
 * lit rim and shadow; on API 31–32 or software canvases, falls back cleanly to a translucent
 * overlay capsule with a Compose drop shadow and 0.5dp hairline outline.
 */
@Composable
fun Modifier.lodyFloatingSurface(
    shape: Shape = CircleShape,
    elevation: Dp = 4.dp,
    outline: Boolean = true,
    surfaceAlpha: Float = 0.92f,
    press: Float = 0f,
    bounds: (() -> Rect)? = null,
    cornerRadiusPx: (() -> Float)? = null,
    pressAmount: (() -> Float)? = null,
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val night = lodyNight()
    if (lodyGlassActive()) {
        val page = LocalLodyGlassPage.current ?: scheme.surface
        val glass = lodyGlass(
            backdrop = LocalLodyBackdrop.current,
            shape = shape,
            page = page,
            night = night,
            press = press,
            bounds = bounds,
            cornerRadiusPx = cornerRadiusPx,
            pressAmount = pressAmount,
            wallpaper = LocalLodyWallpaper.current,
        )
        return if (bounds == null) glass.clip(shape) else glass
    }
    val shadowColor = Color.Black.copy(alpha = if (night) 0.34f else 0.14f)
    val surface = shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        ambientColor = shadowColor,
        spotColor = shadowColor,
    )
        .clip(shape)
        .background(scheme.surfaceContainerHigh.copy(alpha = surfaceAlpha), shape)
    return if (outline) {
        val hairline = if (night) scheme.outlineVariant else scheme.outlineVariant.copy(alpha = 0.55f)
        surface.border(0.5.dp, hairline, shape)
    } else {
        surface
    }
}

/** A capsule [lodyFloatingSurface] for floating chrome bars and round icon controls. */
@Composable
fun Modifier.lodyFloatingCapsule(
    elevation: Dp = 4.dp,
    outline: Boolean = true,
    surfaceAlpha: Float = 0.92f,
    press: Float = 0f,
    bounds: (() -> Rect)? = null,
    pressAmount: (() -> Float)? = null,
): Modifier = lodyFloatingSurface(
    shape = CircleShape,
    elevation = elevation,
    outline = outline,
    surfaceAlpha = surfaceAlpha,
    press = press,
    bounds = bounds,
    pressAmount = pressAmount,
)

/**
 * The selection resting inside a floating glass surface (e.g. selected tab or rail item):
 * refracted/darkened from the finished glass behind it on API 33+, otherwise a clean translucent pill.
 */
@Composable
fun Modifier.lodyFloatingSelection(
    shape: Shape = CircleShape,
    layerSize: IntSize? = null,
    alpha: () -> Float = { 1f },
): Modifier {
    val night = lodyNight()
    val fallback = MaterialTheme.colorScheme.onSurface.copy(alpha = if (night) 0.14f else 0.09f)
    return lodyGlassMark(shape, fallback, night, alpha, layerSize)
}

/**
 * Top header fade-out veil matching Lody's `PageHeaderFade`: keeps the page base opaque behind
 * the status bar and title, then fades smoothly across [fadeHeight] below the bar so scrolling
 * content passes behind the floating circular glass buttons cleanly.
 */
@Composable
fun Modifier.lodyHeaderFade(fadeHeight: Dp = 20.dp): Modifier {
    val base = MaterialTheme.colorScheme.surface
    val customBg = LocalHasCustomBackground.current
    return drawWithCache {
        val fadePx = fadeHeight.toPx()
        val totalHeight = size.height + fadePx
        val split = if (totalHeight > 0f) (size.height / totalHeight).coerceIn(0f, 1f) else 0.8f
        val topAlpha = if (customBg) 0.62f else 1f
        val midAlpha = if (customBg) 0.48f else 0.92f
        val brush = Brush.verticalGradient(
            0f to base.copy(alpha = topAlpha),
            split to base.copy(alpha = midAlpha),
            1f to base.copy(alpha = 0f),
            startY = 0f,
            endY = totalHeight,
        )
        onDrawBehind {
            drawRect(brush = brush, size = Size(size.width, totalHeight))
        }
    }
}

/**
 * Style-aware `Scaffold` wrapper. In non-`LODY_GLASS` styles, delegates unchanged to Material 3
 * `Scaffold`. In `UiStyle.LODY_GLASS`, records the body content into a [LodyBackdrop] so the
 * top bar chrome, FAB, snackbar, and dropdown popups sample scrolling content outside the tree.
 */
@Composable
fun LodyGlassScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = contentColorFor(containerColor),
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    backdropActive: Boolean = true,
    externalBackdrop: LodyBackdrop? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    if (!LocalUiStyle.current.usesLodyGlass) {
        Scaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            snackbarHost = snackbarHost,
            floatingActionButton = floatingActionButton,
            floatingActionButtonPosition = floatingActionButtonPosition,
            containerColor = containerColor,
            contentColor = contentColor,
            contentWindowInsets = contentWindowInsets,
            content = content,
        )
        return
    }
    val pageColor = MaterialTheme.colorScheme.surface
    val resolvedBackdrop = externalBackdrop ?: rememberLodyBackdrop(pageColor, active = backdropActive)
    CompositionLocalProvider(
        LocalLodyBackdrop provides resolvedBackdrop,
        LocalLodyGlassPage provides pageColor,
    ) {
        Scaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            snackbarHost = snackbarHost,
            floatingActionButton = floatingActionButton,
            floatingActionButtonPosition = floatingActionButtonPosition,
            containerColor = containerColor,
            contentColor = contentColor,
            contentWindowInsets = contentWindowInsets,
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().lodyBackdropSource(resolvedBackdrop)) {
                content(innerPadding)
            }
        }
    }
}
