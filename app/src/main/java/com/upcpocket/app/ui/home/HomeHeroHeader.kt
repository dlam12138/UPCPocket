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
import com.upcpocket.app.ui.components.CampusIconButton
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
    val bannerScene = if (showIllustration) {
        selectUpcBannerScene(period = period, preferredCampus = preferredCampus, today = today)
    } else {
        null
    }
    val foreground = when {
        bannerScene == null -> MaterialTheme.colorScheme.onSurface
        bannerScene.isNight -> Color.White
        else -> UPC_BRAND_BLUE
    }
    val secondary = when {
        bannerScene == null -> MaterialTheme.colorScheme.onSurfaceVariant
        bannerScene.isNight -> Color.White.copy(alpha = 0.92f)
        else -> Color(0xFF1D496E)
    }
    val height = (if (showIllustration) 162.dp else 118.dp) + statusBarHeight

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = height),
    ) {
        if (bannerScene != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBannerBottomFade(),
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
                        .drawBannerScrim(isNight = bannerScene.isNight),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 20.dp,
                    end = 12.dp,
                    top = statusBarHeight + 10.dp,
                    bottom = if (showIllustration) 14.dp else 8.dp,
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
                val badgeBackground = when {
                    bannerScene != null && bannerScene.isNight -> UPC_BRAND_BLUE.copy(alpha = 0.72f)
                    bannerScene != null -> Color.White.copy(alpha = 0.80f)
                    else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.76f)
                }
                val badgeBorder = when {
                    bannerScene != null && bannerScene.isNight ->
                        Modifier.border(0.75.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                    bannerScene != null ->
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
                        color = if (bannerScene != null) foreground else MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.size(6.dp))
                CampusIconButton(
                    onClick = onOpenSettings,
                    tonal = false,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = if (bannerScene != null) foreground else MaterialTheme.colorScheme.onSurface,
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
                Spacer(Modifier.height(if (showIllustration) 10.dp else 14.dp))
                Text(
                    text = poem,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (bannerScene != null) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_poem"),
                )
                anniversary?.let {
                    Spacer(Modifier.height(4.dp))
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

/** 缓存头图文字可读渐变遮罩，滚动重绘时不按帧分配 Brush。 */
private fun Modifier.drawBannerScrim(
    isNight: Boolean,
): Modifier = drawWithCache {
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
        endX = size.width,
    )
    onDrawBehind {
        drawRect(brush = leftScrimBrush)
    }
}

/** 将头图底缘渐隐到底层页面背景（适配 Material 3、轻量玻璃与石油大学主题）。 */
private fun Modifier.drawBannerBottomFade(): Modifier =
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fadeMaskBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Black,
                    0.74f to Color.Black,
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
