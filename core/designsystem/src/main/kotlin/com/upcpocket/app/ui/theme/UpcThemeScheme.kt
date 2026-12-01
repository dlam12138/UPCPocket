package com.upcpocket.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** 中国石油大学（华东）标志蓝（#133F62）。 */
val UPC_BRAND_BLUE = Color(0xFF133F62)

/**
 * 「石油大学」界面风格的全局蓝白配色表（深/浅双档）。
 *
 * 以校色 `#133F62` 与纯净白/深海蓝分层交替，并适度增强正文、次级文字与边框对比度，
 * 保证全应用各模块统一为蓝白视觉层级且在浅色与深色模式下都清晰易读。
 */
private val UpcLightColorScheme = lightColorScheme(
    primary = UPC_BRAND_BLUE,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4F0),
    onPrimaryContainer = Color(0xFF0A263D),
    inversePrimary = Color(0xFF9AC5E8),

    secondary = Color(0xFF1E527C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EDF6),
    onSecondaryContainer = Color(0xFF0E3250),

    tertiary = Color(0xFF0E3250),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE8F3),
    onTertiaryContainer = Color(0xFF092238),

    background = Color(0xFFF3F7FB),
    onBackground = Color(0xFF0B1F33),

    surface = Color(0xFFF3F7FB),
    onSurface = Color(0xFF0B1F33),
    surfaceVariant = Color(0xFFE0EAF3),
    onSurfaceVariant = Color(0xFF28435C),
    surfaceTint = UPC_BRAND_BLUE,
    inverseSurface = UPC_BRAND_BLUE,
    inverseOnSurface = Color.White,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD7E2EC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEBF2F8),
    surfaceContainerHigh = Color(0xFFE1EBF4),
    surfaceContainerHighest = Color(0xFFD5E3F0),

    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),

    outline = Color(0xFF53728F),
    outlineVariant = Color(0xFFA8C0D6),
    scrim = Color.Black,
)

private val UpcDarkColorScheme = darkColorScheme(
    primary = Color(0xFF9AC5E8),
    onPrimary = Color(0xFF082238),
    primaryContainer = UPC_BRAND_BLUE,
    onPrimaryContainer = Color.White,
    inversePrimary = UPC_BRAND_BLUE,

    secondary = Color(0xFFBBD8F0),
    onSecondary = Color(0xFF0B2740),
    secondaryContainer = Color(0xFF184A73),
    onSecondaryContainer = Color.White,

    tertiary = Color(0xFFD5E8F7),
    onTertiary = Color(0xFF0A243B),
    tertiaryContainer = Color(0xFF1E527C),
    onTertiaryContainer = Color.White,

    background = Color(0xFF091623),
    onBackground = Color(0xFFF6FAFE),

    surface = Color(0xFF091623),
    onSurface = Color(0xFFF6FAFE),
    surfaceVariant = Color(0xFF153049),
    onSurfaceVariant = Color(0xFFC5DAEC),
    surfaceTint = Color(0xFF9AC5E8),
    inverseSurface = Color(0xFFF3F7FB),
    inverseOnSurface = Color(0xFF0B1F33),
    surfaceBright = Color(0xFF1B3A57),
    surfaceDim = Color(0xFF06101A),
    surfaceContainerLowest = Color(0xFF06101A),
    surfaceContainerLow = Color(0xFF102438),
    surfaceContainer = Color(0xFF132C44),
    surfaceContainerHigh = Color(0xFF183652),
    surfaceContainerHighest = Color(0xFF1E4263),

    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),

    outline = Color(0xFF6B92B5),
    outlineVariant = Color(0xFF2E5477),
    scrim = Color.Black,
)

/** 返回「石油大学」风格对应的蓝白高对比度配色方案。 */
fun upcBlueWhiteColorScheme(dark: Boolean): ColorScheme =
    if (dark) UpcDarkColorScheme else UpcLightColorScheme
