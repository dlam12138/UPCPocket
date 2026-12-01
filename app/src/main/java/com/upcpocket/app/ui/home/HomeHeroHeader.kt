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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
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
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UPC_BRAND_BLUE
import java.time.LocalDate
import java.time.ZoneId

private val HERO_CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

/** 四段时区固定在校园所在地；边界采用左闭右开区间。 */
internal enum class HomeDayPeriod(
    val greeting: String,
    val badge: String,
) {
    MORNING("早上好", "☀ 早上"),
    NOON("中午好", "☀ 中午"),
    AFTERNOON("下午好", "⛅ 下午"),
    NIGHT("晚上好", "☾ 晚上"),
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
    period: HomeDayPeriod,
    anniversary: HomeAnniversaryLine?,
    showIllustration: Boolean,
    onOpenSettings: () -> Unit,
    preferredCampus: PreferredCampus? = PreferredCampus.ALL,
    today: LocalDate = LocalDate.now(HERO_CAMPUS_ZONE),
) {
    val density = LocalDensity.current
    val statusBarHeight = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val surface = MaterialTheme.colorScheme.surface
    val isUpcBanner = showIllustration && LocalUiStyle.current == UiStyle.UPC
    val upcScene = if (isUpcBanner) {
        selectUpcBannerScene(period = period, preferredCampus = preferredCampus, today = today)
    } else {
        null
    }
    val foreground = when {
        upcScene != null -> if (upcScene.isNight) Color.White else UPC_BRAND_BLUE
        dark -> Color.White
        else -> Color(0xFF18324A)
    }
    val secondary = when {
        upcScene != null -> if (upcScene.isNight) Color.White.copy(alpha = 0.92f) else Color(0xFF1D496E)
        dark -> Color.White.copy(alpha = 0.86f)
        else -> Color(0xFF27445D)
    }
    val height = (if (showIllustration) 222.dp else 124.dp) + statusBarHeight

    val illustrationModifier = if (showIllustration && !isUpcBanner) {
        Modifier.drawCampusHero(
            period = period,
            dark = dark,
            surface = surface,
        )
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .then(illustrationModifier),
    ) {
        if (upcScene != null) {
            Image(
                painter = painterResource(upcScene.drawableRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0.22f, 0f),
                modifier = Modifier
                    .matchParentSize()
                    .testTag("home_upc_banner"),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawUpcBannerOverlay(
                        isNight = upcScene.isNight,
                        surface = surface,
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 20.dp,
                    end = 12.dp,
                    top = statusBarHeight + 10.dp,
                    bottom = if (showIllustration) 22.dp else 8.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (showIllustration) 19.dp else 9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "UPC POCKET",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (showIllustration) foreground.copy(alpha = 0.92f) else MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.weight(1f))
                val badgeBackground = when {
                    upcScene != null && upcScene.isNight -> UPC_BRAND_BLUE.copy(alpha = 0.72f)
                    upcScene != null -> Color.White.copy(alpha = 0.80f)
                    showIllustration -> (if (dark) Color.White else Color.Black).copy(alpha = 0.12f)
                    else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.76f)
                }
                val badgeBorder = when {
                    upcScene != null && upcScene.isNight ->
                        Modifier.border(0.75.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                    upcScene != null ->
                        Modifier.border(0.75.dp, UPC_BRAND_BLUE.copy(alpha = 0.20f), RoundedCornerShape(50))
                    else -> Modifier
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(badgeBackground)
                        .then(badgeBorder)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = period.badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (showIllustration) foreground else MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.size(6.dp))
                CampusIconButton(
                    onClick = onOpenSettings,
                    tonal = showIllustration && upcScene == null,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = if (showIllustration) foreground else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column {
                Text(
                    text = period.greeting,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = if (showIllustration) 31.sp else 25.sp,
                    ),
                    color = if (showIllustration) foreground else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(if (showIllustration) 22.dp else 14.dp))
                Text(
                    text = poem,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (showIllustration) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_poem"),
                )
                anniversary?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = it.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (showIllustration) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_anniversary"),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = it.countText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showIllustration) secondary else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("home_anniversary_count"),
                    )
                }
            }
        }
    }
}

/** 缓存石油大学头图的文字可读遮罩与底部过渡渐变，滚动重绘时不分配 Brush。 */
private fun Modifier.drawUpcBannerOverlay(
    isNight: Boolean,
    surface: Color,
): Modifier = drawWithCache {
    val width = size.width
    val height = size.height
    val leftScrimBrush = Brush.horizontalGradient(
        colorStops = if (isNight) {
            arrayOf(
                0f to Color(0xFF0A1D33).copy(alpha = 0.44f),
                0.48f to Color(0xFF0A1D33).copy(alpha = 0.22f),
                0.76f to Color.Transparent,
            )
        } else {
            arrayOf(
                0f to Color(0xFFF3F7FB).copy(alpha = 0.50f),
                0.46f to Color(0xFFF3F7FB).copy(alpha = 0.24f),
                0.74f to Color.Transparent,
            )
        },
        endX = width,
    )
    val bottomFadeTop = height * 0.72f
    val bottomFadeBrush = Brush.verticalGradient(
        colors = listOf(Color.Transparent, surface.copy(alpha = 0.96f)),
        startY = bottomFadeTop,
        endY = height,
    )
    val fadeTopLeft = Offset(0f, bottomFadeTop)
    val fadeSize = Size(width, height - bottomFadeTop)

    onDrawBehind {
        drawRect(brush = leftScrimBrush)
        drawRect(
            brush = bottomFadeBrush,
            topLeft = fadeTopLeft,
            size = fadeSize,
        )
    }
}

private data class HeroPalette(
    val skyTop: Color,
    val skyMiddle: Color,
    val horizon: Color,
    val farHill: Color,
    val nearHill: Color,
    val building: Color,
    val window: Color,
    val celestial: Color,
)

private fun palette(period: HomeDayPeriod, dark: Boolean): HeroPalette = when (period) {
    HomeDayPeriod.MORNING -> if (dark) {
        HeroPalette(Color(0xFF263B5A), Color(0xFF4A6883), Color(0xFFA88B83), Color(0xFF364B5B), Color(0xFF263B48), Color(0xFF314352), Color(0xFFFFD89A), Color(0xFFFFD48D))
    } else {
        HeroPalette(Color(0xFF9EC8E3), Color(0xFFC8DFE9), Color(0xFFF4D0A8), Color(0xFF91A99A), Color(0xFF718F83), Color(0xFF607B7B), Color(0xFFFFE6B0), Color(0xFFFFC76D))
    }
    HomeDayPeriod.NOON -> if (dark) {
        HeroPalette(Color(0xFF244363), Color(0xFF47708C), Color(0xFF9EB6B1), Color(0xFF344F5D), Color(0xFF263F4D), Color(0xFF314A5A), Color(0xFFFFE3A4), Color(0xFFFFD37D))
    } else {
        HeroPalette(Color(0xFF84BDE0), Color(0xFFB7D8E7), Color(0xFFE2E6D7), Color(0xFF8FAF9B), Color(0xFF6D9482), Color(0xFF587D7A), Color(0xFFFFEAB8), Color(0xFFFFD06C))
    }
    HomeDayPeriod.AFTERNOON -> if (dark) {
        HeroPalette(Color(0xFF453B58), Color(0xFF89606A), Color(0xFFC88770), Color(0xFF51475A), Color(0xFF3C3A50), Color(0xFF394153), Color(0xFFFFD299), Color(0xFFFFC879))
    } else {
        HeroPalette(Color(0xFFE8AE91), Color(0xFFF0C096), Color(0xFFE7A38D), Color(0xFF9C8A76), Color(0xFF7E786F), Color(0xFF6B6970), Color(0xFFFFE2AA), Color(0xFFFFBC68))
    }
    HomeDayPeriod.NIGHT -> if (dark) {
        HeroPalette(Color(0xFF142442), Color(0xFF29395B), Color(0xFF564F6D), Color(0xFF26364E), Color(0xFF182B43), Color(0xFF18283D), Color(0xFFFFD58B), Color(0xFFE7E9F2))
    } else {
        HeroPalette(Color(0xFFB5C8DE), Color(0xFFC3C7D9), Color(0xFFD8B4B0), Color(0xFF7B8A9C), Color(0xFF5C7087), Color(0xFF4B5E74), Color(0xFFFFD995), Color(0xFFE8ECF7))
    }
}

private val NIGHT_STARS = listOf(
    0.11f to 0.31f,
    0.25f to 0.18f,
    0.41f to 0.35f,
    0.52f to 0.17f,
    0.69f to 0.27f,
    0.85f to 0.13f,
)

/** 使用 drawWithCache 缓存渐变与路径，滚动重绘时不按帧分配 Brush/Path。 */
private fun Modifier.drawCampusHero(
    period: HomeDayPeriod,
    dark: Boolean,
    surface: Color,
): Modifier = drawWithCache {
    val colors = palette(period, dark)
    val width = size.width
    val height = size.height
    val skyBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to colors.skyTop,
            0.58f to colors.skyMiddle,
            1f to colors.horizon,
        ),
        endY = height,
    )
    val bottomFadeBrush = Brush.verticalGradient(
        colors = listOf(Color.Transparent, surface.copy(alpha = 0.94f)),
        startY = height * 0.72f,
        endY = height,
    )
    val farHill = buildHillPath(width, height, top = 0.70f, leftPeak = 0.23f, rightPeak = 0.53f)
    val nearHill = buildHillPath(width, height, top = 0.78f, leftPeak = 0.52f, rightPeak = 0.91f)
    val buildingLeft = width * 0.63f
    val buildingTop = height * 0.56f
    val buildingWidth = width * 0.25f
    val buildingHeight = height * 0.25f
    val roof = Path().apply {
        moveTo(buildingLeft - width * 0.025f, buildingTop)
        lineTo(buildingLeft + buildingWidth * 0.5f, buildingTop - height * 0.09f)
        lineTo(buildingLeft + buildingWidth + width * 0.025f, buildingTop)
        close()
    }
    val roofColor = colors.building.copy(alpha = 0.95f)
    val windowColor = colors.window.copy(
        alpha = if (period == HomeDayPeriod.NIGHT || period == HomeDayPeriod.AFTERNOON) 0.92f else 0.42f,
    )
    val windowWidth = width * 0.021f
    val windowHeight = height * 0.045f
    val windowSize = Size(windowWidth, windowHeight)
    val windowCorner = CornerRadius(windowWidth * 0.2f)
    val buildingTopLeft = Offset(buildingLeft, buildingTop)
    val buildingSize = Size(buildingWidth, buildingHeight)
    val fadeTopLeft = Offset(0f, height * 0.72f)
    val fadeSize = Size(width, height * 0.28f)
    val celestialCenter = Offset(width * 0.2f, height * 0.42f)
    val starColor = Color.White.copy(alpha = 0.5f)
    val cloudColor = Color.White.copy(alpha = 0.38f)

    onDrawBehind {
        drawRect(brush = skyBrush)

        if (period == HomeDayPeriod.NIGHT) {
            NIGHT_STARS.forEachIndexed { index, (x, y) ->
                val radius = if (index % 2 == 0) 1.7f else 1.2f
                drawCircle(starColor, radius, Offset(width * x, height * y))
            }
            drawCircle(colors.celestial.copy(alpha = 0.9f), height * 0.07f, celestialCenter)
            drawCircle(
                colors.skyMiddle,
                height * 0.065f,
                Offset(celestialCenter.x + height * 0.035f, celestialCenter.y - height * 0.015f),
            )
        } else {
            drawCircle(colors.celestial.copy(alpha = 0.84f), height * 0.07f, celestialCenter)
            if (period == HomeDayPeriod.MORNING || period == HomeDayPeriod.NOON) {
                drawCircle(cloudColor, height * 0.035f, Offset(width * 0.42f, height * 0.36f))
                drawCircle(cloudColor, height * 0.045f, Offset(width * 0.46f, height * 0.35f))
                drawCircle(cloudColor, height * 0.032f, Offset(width * 0.5f, height * 0.37f))
            }
        }

        drawPath(farHill, colors.farHill)
        drawPath(nearHill, colors.nearHill)

        drawRect(colors.building, buildingTopLeft, buildingSize)
        drawPath(roof, roofColor)
        for (row in 0..2) {
            for (column in 0..5) {
                val windowLeft = buildingLeft + buildingWidth * (0.09f + column * 0.16f)
                val windowTop = buildingTop + buildingHeight * (0.12f + row * 0.27f)
                drawRoundRect(
                    color = windowColor,
                    topLeft = Offset(windowLeft, windowTop),
                    size = windowSize,
                    cornerRadius = windowCorner,
                )
            }
        }

        drawRect(
            brush = bottomFadeBrush,
            topLeft = fadeTopLeft,
            size = fadeSize,
        )
    }
}

private fun buildHillPath(
    width: Float,
    height: Float,
    top: Float,
    leftPeak: Float,
    rightPeak: Float,
): Path = Path().apply {
    moveTo(0f, height * top)
    cubicTo(
        width * 0.15f,
        height * (top - 0.09f),
        width * 0.19f,
        height * (top - 0.07f),
        width * leftPeak,
        height * top,
    )
    cubicTo(
        width * 0.68f,
        height * (top - 0.11f),
        width * 0.79f,
        height * (top - 0.08f),
        width * rightPeak,
        height * (top + 0.02f),
    )
    lineTo(width, height)
    lineTo(0f, height)
    close()
}
