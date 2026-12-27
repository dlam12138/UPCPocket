package com.upcpocket.app.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.upcpocket.app.designsystem.AppFontFamily
import com.upcpocket.app.designsystem.R
import com.upcpocket.app.designsystem.DEFAULT_CUSTOM_THEME_SEED_ARGB
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.normalizeOpaqueSeedArgb
import com.upcpocket.app.ui.components.lody.LodyPressIndication

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 36.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    ),
)

/** 「石油大学」风格的编辑式排印参数：更利落的标题字重与收紧字距，参考 Apple Music 层次。 */
private val UpcTypography = AppTypography.copy(
    displaySmall = AppTypography.displaySmall.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = AppTypography.headlineMedium.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = AppTypography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = AppTypography.titleLarge.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp,
    ),
    titleMedium = AppTypography.titleMedium.copy(
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = AppTypography.titleSmall.copy(
        fontWeight = FontWeight.SemiBold,
    ),
    labelLarge = AppTypography.labelLarge.copy(
        fontWeight = FontWeight.SemiBold,
    ),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(ExperimentalTextApi::class)
private val AppSerifFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.upc_serif_sc,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.upc_serif_sc,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.upc_serif_sc,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.upc_serif_sc,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

/** 宿主与业务界面共用的字体选择；默认衬线字体。 */
val LocalAppFontFamily = staticCompositionLocalOf { AppFontFamily.SERIF }

fun AppFontFamily.toComposeFontFamily(): FontFamily = when (this) {
    AppFontFamily.SERIF -> AppSerifFontFamily
    AppFontFamily.SYSTEM -> FontFamily.Default
}

private fun Typography.withFontFamily(fontFamily: FontFamily): Typography = copy(
    displayLarge = displayLarge.copy(fontFamily = fontFamily),
    displayMedium = displayMedium.copy(fontFamily = fontFamily),
    displaySmall = displaySmall.copy(fontFamily = fontFamily),
    headlineLarge = headlineLarge.copy(fontFamily = fontFamily),
    headlineMedium = headlineMedium.copy(fontFamily = fontFamily),
    headlineSmall = headlineSmall.copy(fontFamily = fontFamily),
    titleLarge = titleLarge.copy(fontFamily = fontFamily),
    titleMedium = titleMedium.copy(fontFamily = fontFamily),
    titleSmall = titleSmall.copy(fontFamily = fontFamily),
    bodyLarge = bodyLarge.copy(fontFamily = fontFamily),
    bodyMedium = bodyMedium.copy(fontFamily = fontFamily),
    bodySmall = bodySmall.copy(fontFamily = fontFamily),
    labelLarge = labelLarge.copy(fontFamily = fontFamily),
    labelMedium = labelMedium.copy(fontFamily = fontFamily),
    labelSmall = labelSmall.copy(fontFamily = fontFamily),
)

/**
 * 全应用主题。
 *
 * Material 3 与液态玻璃风格的配色由用户的动态取色/预设/取色卡决定；
 * 「石油大学」风格则统一应用高对比中性画布与 `#133F62` 校色体系的主题配色及编辑式排印。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcPocketTheme(
    darkMode: DarkMode = DarkMode.SYSTEM,
    preset: ThemePreset = ThemePreset.DYNAMIC,
    customSeedArgb: Int? = null,
    uiStyle: UiStyle = LocalUiStyle.current,
    fontFamily: AppFontFamily = LocalAppFontFamily.current,
    content: @Composable () -> Unit,
) {
    val dark = when (darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val colorScheme = rememberAppColorScheme(
        preset = preset,
        dark = dark,
        customSeedArgb = customSeedArgb,
        uiStyle = uiStyle,
    )
    val baseTypography = if (uiStyle == UiStyle.UPC) UpcTypography else AppTypography
    val typography = remember(baseTypography, fontFamily) {
        baseTypography.withFontFamily(fontFamily.toComposeFontFamily())
    }
    val isLodyGlass = uiStyle == UiStyle.LODY_GLASS
    val lodyPressIndication = remember(isLodyGlass, colorScheme.onSurface) {
        if (isLodyGlass) LodyPressIndication(colorScheme.onSurface.copy(alpha = 0.06f)) else null
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = AppShapes,
    ) {
        val innerContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.surface),
            ) {
                content()
            }
        }
        if (lodyPressIndication != null) {
            CompositionLocalProvider(
                LocalAppFontFamily provides fontFamily,
                LocalContentColor provides colorScheme.onSurface,
                LocalRippleConfiguration provides null,
                LocalIndication provides lodyPressIndication,
                content = innerContent,
            )
        } else {
            CompositionLocalProvider(
                LocalAppFontFamily provides fontFamily,
                LocalContentColor provides colorScheme.onSurface,
                content = innerContent,
            )
        }
    }
}

/** 判断颜色方案是否为深色主题（统一以 `surface` 亮度为基准，兼容未包 `UpcPocketTheme` 的局部预览）。 */
fun ColorScheme.isDarkTheme(): Boolean = surface.luminance() < 0.5f

/** 当前 `MaterialTheme` 是否处于深色主题。 */
@Composable
@ReadOnlyComposable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.isDarkTheme()

/**
 * 按预设与界面风格算出配色。
 *
 * 单独抽出来是给「外观」页做实时预览用的 —— 预览某套配色时，当前主题还不是它。
 */
@Composable
fun rememberAppColorScheme(
    preset: ThemePreset,
    dark: Boolean,
    variant: SchemeVariant = SchemeVariant.TONAL_SPOT,
    customSeedArgb: Int? = null,
    uiStyle: UiStyle = UiStyle.MATERIAL3,
): ColorScheme {
    if (uiStyle == UiStyle.UPC) {
        return remember(dark) { upcBlueWhiteColorScheme(dark = dark) }
    }
    val context = LocalContext.current
    val resolvedCustomSeed = normalizeOpaqueSeedArgb(customSeedArgb ?: DEFAULT_CUSTOM_THEME_SEED_ARGB)
    return remember(preset, dark, variant, resolvedCustomSeed, uiStyle) {
        val seed = when (preset) {
            ThemePreset.CUSTOM -> resolvedCustomSeed
            else -> preset.seedArgb
        }
        val scheme = if (seed == null) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            MaterialYouScheme.fromSeed(seedArgb = seed, dark = dark, variant = variant)
        }
        when (uiStyle) {
            UiStyle.COMMA_GLASS -> scheme.copy(
                background = Color(if (dark) 0xFF111113 else 0xFFF3F3F4),
                surface = Color(if (dark) 0xFF111113 else 0xFFF3F3F4),
                surfaceDim = Color(if (dark) 0xFF111113 else 0xFFE4E4E6),
                surfaceBright = Color(if (dark) 0xFF39393B else 0xFFFAFAFB),
                surfaceContainerLowest = Color(if (dark) 0xFF0D0D0F else 0xFFFFFFFF),
                surfaceContainerLow = Color(if (dark) 0xFF1B1B1D else 0xFFEEEEF0),
                surfaceContainer = Color(if (dark) 0xFF222224 else 0xFFE9E9EB),
                surfaceContainerHigh = Color(if (dark) 0xFF2B2B2D else 0xFFE3E3E5),
                surfaceContainerHighest = Color(if (dark) 0xFF353537 else 0xFFDDDDDF),
                onSurface = Color(if (dark) 0xFFE7E7E9 else 0xFF1B1B1D),
                onSurfaceVariant = Color(if (dark) 0xFFC5C5C8 else 0xFF464649),
            )
            UiStyle.LODY_GLASS -> scheme.copy(
                background = Color(if (dark) 0xFF111113 else 0xFFF2F2F4),
                surface = Color(if (dark) 0xFF111113 else 0xFFF2F2F4),
                surfaceDim = Color(if (dark) 0xFF0A0A0B else 0xFFE5E5EA),
                surfaceBright = Color(if (dark) 0xFF2B2B2E else 0xFFFFFFFF),
                surfaceContainerLowest = Color(if (dark) 0xFF0A0A0B else 0xFFFFFFFF),
                surfaceContainerLow = Color(if (dark) 0xFF1C1C1E else 0xFFFFFFFF),
                surfaceContainer = Color(if (dark) 0xFF222225 else 0xFFF6F6F8),
                surfaceContainerHigh = Color(if (dark) 0xFF2B2B2E else 0xFFEBEBEF),
                surfaceContainerHighest = Color(if (dark) 0xFF353539 else 0xFFE2E2E7),
                onSurface = Color(if (dark) 0xFFFFFFFF else 0xFF1C1C1C),
                onSurfaceVariant = Color(if (dark) 0xFFABABAB else 0xFF646464),
                outlineVariant = Color(if (dark) 0xFF2A2A2D else 0xFFDCDCE0),
            )
            else -> scheme
        }
    }
}
