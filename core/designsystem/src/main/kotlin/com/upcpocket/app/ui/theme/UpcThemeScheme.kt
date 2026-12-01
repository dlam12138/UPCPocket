package com.upcpocket.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** 中国石油大学（华东）标志蓝（#133F62）。 */
val UPC_BRAND_BLUE = Color(0xFF133F62)

/** 深色模式下基于校色色相（207°）提亮的高对比度点缀蓝（文字、图标、链接）。 */
internal val UPC_DARK_ACCENT_BLUE = Color(0xFF66B8FF)

/** 深色模式下实心主按钮使用的饱和校色蓝（配纯白字，满足 WCAG AAA）。 */
internal val UPC_DARK_FILLED_BUTTON_BLUE = Color(0xFF1B5F96)

/** 深色模式下选中态筛选芯片使用的深蓝底色（配纯白字与亮蓝细描边）。 */
internal val UPC_DARK_SELECTED_CHIP_BLUE = Color(0xFF1A5687)

/** 深色模式下开关开启态轨道蓝（配纯白圆钮，参考 Apple 深色控件质感）。 */
internal val UPC_DARK_SWITCH_TRACK_BLUE = Color(0xFF2678BF)

/** 浅色模式下开关关闭态的柔和中性灰轨道（配纯白圆钮，对齐 Apple 浅色控件质感）。 */
internal val UPC_LIGHT_SWITCH_UNCHECKED_TRACK = Color(0xFFDCE2EA)

/** 浅色模式下开关关闭态的克制发丝边框。 */
internal val UPC_LIGHT_SWITCH_UNCHECKED_BORDER = Color(0xFFC8D0DC)

/**
 * 「石油大学」界面风格的全局配色表（浅/深双档）。
 *
 * 参考 Apple Music 的高对比中性画布与克制层次：
 * - 浅色模式以近中性浅灰画布（#F5F6F8）托起纯白卡片，将高对比校色 `#133F62`
 *   集中于交互与重点元素，消除大面积蓝灰蒙层；
 * - 深色模式以 OLED 纯黑画布（#000000）配合低反光冷曜石抬升阶梯
 *   （#14161A / #1B1E24 / #232730 / #2D323E），弱化纯白眩光的同时保持清晰卡片层级、
 *   可见分隔线（#3B404C）、深海蓝图标底座（#1A4366）与同色相高亮蓝点缀（#66B8FF）；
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
    onPrimary = Color(0xFF051B2E),
    primaryContainer = UPC_BRAND_BLUE,
    onPrimaryContainer = Color.White,
    inversePrimary = UPC_BRAND_BLUE,

    secondary = Color(0xFF9AC7F0),
    onSecondary = Color(0xFF072138),
    secondaryContainer = Color(0xFF1A4366),
    onSecondaryContainer = Color(0xFFE5F2FF),

    tertiary = Color(0xFF6CD0EC),
    onTertiary = Color(0xFF04222B),
    tertiaryContainer = Color(0xFF153D4D),
    onTertiaryContainer = Color(0xFFD6F4FC),

    background = Color.Black,
    onBackground = Color(0xFFF3F5F8),

    surface = Color.Black,
    onSurface = Color(0xFFF3F5F8),
    surfaceVariant = Color(0xFF21252D),
    onSurfaceVariant = Color(0xFFA0A8B5),
    surfaceTint = UPC_DARK_ACCENT_BLUE,
    inverseSurface = Color(0xFFF3F5F8),
    inverseOnSurface = Color(0xFF0D1117),
    surfaceBright = Color(0xFF343A47),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF14161A),
    surfaceContainer = Color(0xFF1B1E24),
    surfaceContainerHigh = Color(0xFF232730),
    surfaceContainerHighest = Color(0xFF2D323E),

    error = Color(0xFFFF6961),
    onError = Color(0xFF330004),
    errorContainer = Color(0xFF4F161B),
    onErrorContainer = Color(0xFFFFDAD6),

    outline = Color(0xFF7D8594),
    outlineVariant = Color(0xFF3B404C),
    scrim = Color.Black,
)

/** 返回「石油大学」风格对应的高对比度配色方案。 */
fun upcBlueWhiteColorScheme(dark: Boolean): ColorScheme =
    if (dark) UpcDarkColorScheme else UpcLightColorScheme
