package com.upcpocket.app.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.upcpocket.app.R
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.theme.LocalHasCustomBackground
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UPC_BRAND_BLUE
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import com.upcpocket.app.ui.theme.isDarkTheme
import java.time.LocalDate
import java.time.ZoneId

private val HERO_CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

/** 四段时区固定在校园所在地；边界采用左闭右开区间。 */
internal enum class HomeDayPeriod(
    val greeting: String,
) {
    MORNING("早上好"),
    NOON("中午好"),
    AFTERNOON("下午好"),
    NIGHT("晚上好"),
}

internal enum class UpcBannerScene(
    @param:DrawableRes val drawableRes: Int,
    val isNight: Boolean,
) {
    TANGDAOWAN_DAY(R.drawable.banner_upc_tangdaowan_day, isNight = false),
    TANGDAOWAN_NIGHT(R.drawable.banner_upc_tangdaowan_night, isNight = true),
    GUZHENKOU_DAY(R.drawable.banner_upc_guzhenkou_day, isNight = false),
    GUZHENKOU_NIGHT(R.drawable.banner_upc_guzhenkou_night, isNight = true),
}

internal fun selectUpcBannerScene(
    period: HomeDayPeriod,
    preferredCampus: PreferredCampus?,
    today: LocalDate,
): UpcBannerScene {
    val isNight = period == HomeDayPeriod.NIGHT
    val useGuzhenkou = when (preferredCampus) {
        PreferredCampus.GUZHENKOU -> true
        PreferredCampus.TANGDAOWAN -> false
        PreferredCampus.ALL, null -> Math.floorMod(today.toEpochDay(), 2L) == 1L
    }
    return when {
        useGuzhenkou && isNight -> UpcBannerScene.GUZHENKOU_NIGHT
        useGuzhenkou -> UpcBannerScene.GUZHENKOU_DAY
        isNight -> UpcBannerScene.TANGDAOWAN_NIGHT
        else -> UpcBannerScene.TANGDAOWAN_DAY
    }
}

internal fun homeDayPeriod(hour: Int): HomeDayPeriod {
    require(hour in 0..23)
    return when (hour) {
        in 5..10 -> HomeDayPeriod.MORNING
        in 11..13 -> HomeDayPeriod.NOON
        in 14..17 -> HomeDayPeriod.AFTERNOON
        else -> HomeDayPeriod.NIGHT
    }
}

internal fun shouldShowHomeHeroIllustration(
    bannerEnabled: Boolean,
    hasCustomBackground: Boolean,
): Boolean = bannerEnabled && !hasCustomBackground

@Composable
internal fun HomeHeroHeader(
    poem: String,
    showPoem: Boolean = true,
    period: HomeDayPeriod,
    anniversary: HomeAnniversaryLine?,
    showIllustration: Boolean,
    onOpenSettings: () -> Unit,
    preferredCampus: PreferredCampus? = PreferredCampus.ALL,
    today: LocalDate = LocalDate.now(HERO_CAMPUS_ZONE),
) {
    val density = LocalDensity.current
    val statusBarHeight = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val uiStyle = LocalUiStyle.current
    val isUpc = uiStyle == UiStyle.UPC
    val fadeTargetColor = if (uiStyle.usesGlassMaterials) null else appScaffoldContainerColor()
    val isDark = isDarkTheme()
    val isUpcDark = isUpc && isDark
    val bannerScene = if (showIllustration) {
        selectUpcBannerScene(period = period, preferredCampus = preferredCampus, today = today)
    } else {
        null
    }
    val foreground = when {
        bannerScene == null -> MaterialTheme.colorScheme.onSurface
        bannerScene.isNight || isUpcDark -> Color(0xFFF5F8FC)
        else -> UPC_BRAND_BLUE
    }
    val secondary = when {
        bannerScene == null -> MaterialTheme.colorScheme.onSurfaceVariant
        bannerScene.isNight || isUpcDark -> Color(0xFFD4DEE9)
        else -> Color(0xFF1D496E)
    }
    val adaptive = LocalAdaptiveLayoutInfo.current
    val isTablet = adaptive.widthClass != WindowWidthClass.COMPACT
    val baseHeight = when (adaptive.widthClass) {
        WindowWidthClass.COMPACT -> if (showIllustration) 162.dp else 118.dp
        WindowWidthClass.MEDIUM -> if (showIllustration) 190.dp else 126.dp
        WindowWidthClass.EXPANDED -> if (showIllustration) 216.dp else 134.dp
    }
    val height = baseHeight + statusBarHeight

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .then(
                if (uiStyle == UiStyle.COMMA_GLASS && LocalHasCustomBackground.current) {
                    Modifier.drawCustomBackgroundHeaderScrim(dark = isDark)
                } else if (isTablet && bannerScene != null) {
                    Modifier.drawTabletBannerBase(
                        isNight = bannerScene.isNight,
                        isDark = isDark,
                        fadeTargetColor = fadeTargetColor,
                    )
                } else if (bannerScene == null && isUpc) {
                    Modifier.drawUpcAmbientHeaderWash(dark = isDark)
                } else {
                    Modifier
                },
            ),
    ) {
        if (bannerScene != null) {
            if (isTablet) {
                val bannerWidth = (height * 1.88f).coerceIn(380.dp, 580.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                        .matchParentSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(bannerWidth)
                            .fillMaxHeight()
                            .drawTabletBannerFade(isUpc = isUpc),
                    ) {
                        Image(
                            painter = painterResource(bannerScene.drawableRes),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(0.15f, -0.35f),
                            modifier = Modifier
                                .matchParentSize()
                                .testTag("home_upc_banner"),
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .drawBannerScrim(
                                    isNight = bannerScene.isNight,
                                    isUpc = isUpc,
                                    isUpcDark = isUpcDark,
                                ),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBannerBottomFade(isUpc = isUpc, fadeTargetColor = fadeTargetColor),
                ) {
                    Image(
                        painter = painterResource(bannerScene.drawableRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = BiasAlignment(0.22f, -1f),
                        modifier = Modifier
                            .matchParentSize()
                            .testTag("home_upc_banner"),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .drawBannerScrim(
                                isNight = bannerScene.isNight,
                                isUpc = isUpc,
                                isUpcDark = isUpcDark,
                            ),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                .padding(
                    start = adaptive.horizontalPadding,
                    end = (adaptive.horizontalPadding - 8.dp).coerceAtLeast(12.dp),
                    top = statusBarHeight + if (isTablet) 14.dp else 10.dp,
                    bottom = when {
                        isTablet && showIllustration -> 20.dp
                        isTablet -> 12.dp
                        showIllustration -> 14.dp
                        else -> 8.dp
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(if (showIllustration) 12.dp else 9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "UPC POCKET",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (bannerScene != null) foreground.copy(alpha = 0.92f) else MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(6.dp))
                CampusIconButton(
                    onClick = onOpenSettings,
                    tonal = false,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = if (uiStyle == UiStyle.COMMA_GLASS) LocalContentColor.current
                        else if (bannerScene != null) foreground else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column {
                Text(
                    text = period.greeting,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = if (showIllustration) 30.sp else 25.sp,
                    ),
                    color = if (bannerScene != null) foreground else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Column {
                    if (showPoem) {
                        Spacer(Modifier.height(if (showIllustration) 10.dp else 14.dp))
                        Text(
                            text = poem,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (bannerScene != null) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("home_poem"),
                        )
                    } else if (anniversary != null) {
                        Spacer(Modifier.height(4.dp))
                    }
                    anniversary?.let {
                        if (showPoem) Spacer(Modifier.height(4.dp))
                        Text(
                            text = it.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (bannerScene != null) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("home_anniversary"),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = it.countText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (bannerScene != null) secondary else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("home_anniversary_count"),
                        )
                    }
                }
            }
        }
    }
}

/** Keep text legible over a user image while allowing the image to show through. */
private fun Modifier.drawCustomBackgroundHeaderScrim(dark: Boolean): Modifier = drawWithCache {
    val neutral = if (dark) Color(0xFF111111) else Color(0xFFF6F6F6)
    val scrim = Brush.horizontalGradient(
        0f to neutral.copy(alpha = 0.88f),
        1f to neutral.copy(alpha = 0.78f),
        endX = size.width,
    )
    onDrawBehind { drawRect(scrim) }
}

/** 缓存头图文字可读渐变遮罩，滚动重绘时不按帧分配 Brush。 */
private fun Modifier.drawBannerScrim(
    isNight: Boolean,
    isUpc: Boolean,
    isUpcDark: Boolean,
): Modifier = drawWithCache {
    val leftScrimBrush = Brush.horizontalGradient(
        colorStops = when {
            isUpcDark && !isNight -> arrayOf(
                0f to Color(0xFF050910).copy(alpha = 0.72f),
                0.52f to Color(0xFF070D17).copy(alpha = 0.56f),
                1f to Color(0xFF070D17).copy(alpha = 0.42f),
            )
            isUpcDark -> arrayOf(
                0f to Color(0xFF05080D).copy(alpha = 0.56f),
                0.50f to Color(0xFF05080D).copy(alpha = 0.28f),
                0.80f to Color.Transparent,
            )
            isNight -> arrayOf(
                0f to Color(0xFF0A1D33).copy(alpha = 0.44f),
                0.48f to Color(0xFF0A1D33).copy(alpha = 0.22f),
                0.76f to Color.Transparent,
            )
            isUpc -> arrayOf(
                0f to Color(0xFFF5F6F8).copy(alpha = 0.54f),
                0.48f to Color(0xFFF5F6F8).copy(alpha = 0.26f),
                0.76f to Color.Transparent,
            )
            else -> arrayOf(
                0f to Color(0xFFF3F7FB).copy(alpha = 0.50f),
                0.46f to Color(0xFFF3F7FB).copy(alpha = 0.24f),
                0.74f to Color.Transparent,
            )
        },
        endX = size.width,
    )
    val topStatusScrimBrush = if (isUpcDark) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Black.copy(alpha = if (isNight) 0.34f else 0.42f),
                0.42f to Color.Transparent,
            ),
            startY = 0f,
            endY = size.height,
        )
    } else {
        null
    }
    onDrawBehind {
        drawRect(brush = leftScrimBrush)
        topStatusScrimBrush?.let { drawRect(brush = it) }
    }
}

/** 石油大学风格在无头图时铺一层克制的校色顶部氛围光晕，浅/深模式对称呼应 Apple Music 顶栏层次。 */
private fun Modifier.drawUpcAmbientHeaderWash(dark: Boolean): Modifier = drawWithCache {
    val washBrush = Brush.verticalGradient(
        colorStops = if (dark) {
            arrayOf(
                0f to UPC_BRAND_BLUE.copy(alpha = 0.30f),
                0.55f to UPC_BRAND_BLUE.copy(alpha = 0.10f),
                1f to Color.Transparent,
            )
        } else {
            arrayOf(
                0f to UPC_BRAND_BLUE.copy(alpha = 0.085f),
                0.55f to UPC_BRAND_BLUE.copy(alpha = 0.03f),
                1f to Color.Transparent,
            )
        },
        startY = 0f,
        endY = size.height,
    )
    onDrawBehind {
        drawRect(brush = washBrush)
    }
}

/** 平板端头图右侧承载插画时，为整行头部提供与昼夜场景一致的氛围底色并平滑过渡到页面背景。 */
private fun Modifier.drawTabletBannerBase(
    isNight: Boolean,
    isDark: Boolean,
    fadeTargetColor: Color?,
): Modifier = drawWithCache {
    val baseColor = when {
        isNight -> Color(0xFF0B1C30)
        isDark -> Color(0xFF101926)
        else -> UPC_BRAND_BLUE.copy(alpha = 0.08f)
    }
    val bottomColor = fadeTargetColor?.takeIf { it != Color.Transparent } ?: Color.Transparent
    val brush = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to baseColor,
            0.58f to baseColor,
            1f to bottomColor,
        ),
        startY = 0f,
        endY = size.height,
    )
    onDrawBehind { drawRect(brush) }
}

/** 平板端将头图插画的左缘与底缘同时渐隐，避免横向拉伸裁切并自然融入左侧问候区。 */
private fun Modifier.drawTabletBannerFade(isUpc: Boolean): Modifier {
    val bottomFadeStart = if (isUpc) 0.56f else 0.72f
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val verticalMask = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Black,
                    bottomFadeStart to Color.Black,
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = size.height,
            )
            val horizontalMask = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.30f to Color.Black,
                    1f to Color.Black,
                ),
                startX = 0f,
                endX = size.width,
            )
            onDrawWithContent {
                drawContent()
                drawRect(brush = verticalMask, blendMode = BlendMode.DstIn)
                drawRect(brush = horizontalMask, blendMode = BlendMode.DstIn)
            }
        }
}

/** 将头图底缘渐隐到底层页面背景；标准/石油风格直接叠加渐变色以消除离屏渲染层。 */
private fun Modifier.drawBannerBottomFade(
    isUpc: Boolean,
    fadeTargetColor: Color?,
): Modifier {
    val fadeStart = if (isUpc) 0.56f else 0.74f
    if (fadeTargetColor != null && fadeTargetColor != Color.Transparent) {
        return drawWithCache {
            val fadeOverlayBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    fadeStart to Color.Transparent,
                    1f to fadeTargetColor,
                ),
                startY = 0f,
                endY = size.height,
            )
            onDrawWithContent {
                drawContent()
                drawRect(brush = fadeOverlayBrush)
            }
        }
    }
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fadeMaskBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Black,
                    fadeStart to Color.Black,
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = size.height,
            )
            onDrawWithContent {
                drawContent()
                drawRect(brush = fadeMaskBrush, blendMode = BlendMode.DstIn)
            }
        }
}
