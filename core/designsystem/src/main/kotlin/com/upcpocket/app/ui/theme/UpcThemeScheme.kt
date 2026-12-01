package com.upcpocket.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** 中国石油大学（华东）标志蓝（#133F62）。 */
val UPC_BRAND_BLUE = Color(0xFF133F62)

/** 深色模式下基于校色色相（207°）提亮的高对比度点缀蓝。 */
internal val UPC_DARK_ACCENT_BLUE = Color(0xFF5EB2FA)

/**
 * 「石油大学」界面风格的全局配色表（浅/深双档）。
 *
 * 参考 Apple Music 的高对比中性画布与克制层次：
 * - 浅色模式以近中性浅灰画布（#F5F6F8）托起纯白卡片，将高对比校色 `#133F62`
 *   集中于交互与重点元素，消除大面积蓝灰蒙层；
 * - 深色模式以纯黑画布（#000000）配合中性炭黑抬升表面（#1C1C1E / #2C2C2E），
 *   用高亮度同色相点缀蓝（#5EB2FA）和校色主容器形成清晰可读的视觉焦点；
 * - 正文与次级文字均维持 WCAG AAA（≥ 7:1）对比度，同时拉开清晰的主次字色层级。
 */
private val UpcLightColorScheme = lightColorScheme(
    primary = UPC_BRAND_BLUE,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EEF8),
    onPrimaryContainer = Color(0xFF0A2A43),
    inversePrimary = UPC_DARK_ACCENT_BLUE,

    secondary = Color(0xFF2B5B84),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF0F6),
    onSecondaryContainer = UPC_BRAND_BLUE,

    tertiary = Color(0xFF0E5A7A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE1F0F6),
    onTertiaryContainer = Color(0xFF073447),

    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF0D1117),

    surface = Color(0xFFF5F6F8),
    onSurface = Color(0xFF0D1117),
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = Color(0xFF49515B),
    surfaceTint = UPC_BRAND_BLUE,
    inverseSurface = Color(0xFF14181E),
    inverseOnSurface = Color(0xFFF7F8FA),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE6E9EE),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF0F2F5),
    surfaceContainerHigh = Color(0xFFE9ECF1),
    surfaceContainerHighest = Color(0xFFE1E5EC),

    error = Color(0xFFC91D2A),
    onError = Color.White,
    errorContainer = Color(0xFFFDEBED),
    onErrorContainer = Color(0xFF68000A),

    outline = Color(0xFF707985),
    outlineVariant = Color(0xFFD5DCE4),
    scrim = Color.Black,
)

private val UpcDarkColorScheme = darkColorScheme(
    primary = UPC_DARK_ACCENT_BLUE,
    onPrimary = Color(0xFF041A2E),
    primaryContainer = UPC_BRAND_BLUE,
    onPrimaryContainer = Color.White,
    inversePrimary = UPC_BRAND_BLUE,

    secondary = Color(0xFF9AC9F2),
    onSecondary = Color(0xFF072138),
    secondaryContainer = Color(0xFF1B2B3A),
    onSecondaryContainer = Color(0xFFCEE7FC),

    tertiary = Color(0xFF68C7E8),
    onTertiary = Color(0xFF05222E),
    tertiaryContainer = Color(0xFF143544),
    onTertiaryContainer = Color(0xFFD5F1FA),

    background = Color.Black,
    onBackground = Color(0xFFF7F8FA),

    surface = Color.Black,
    onSurface = Color(0xFFF7F8FA),
    surfaceVariant = Color(0xFF24262B),
    onSurfaceVariant = Color(0xFFA2A8B0),
    surfaceTint = UPC_DARK_ACCENT_BLUE,
    inverseSurface = Color(0xFFF5F6F8),
    inverseOnSurface = Color(0xFF0D1117),
    surfaceBright = Color(0xFF32343A),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF1C1C1E),
    surfaceContainer = Color(0xFF232428),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF36373B),

    error = Color(0xFFFF6961),
    onError = Color(0xFF330004),
    errorContainer = Color(0xFF4A1418),
    onErrorContainer = Color(0xFFFFD8D6),

    outline = Color(0xFF727882),
    outlineVariant = Color(0xFF2F3136),
    scrim = Color.Black,
)

/** 返回「石油大学」风格对应的高对比度配色方案。 */
fun upcBlueWhiteColorScheme(dark: Boolean): ColorScheme =
    if (dark) UpcDarkColorScheme else UpcLightColorScheme
