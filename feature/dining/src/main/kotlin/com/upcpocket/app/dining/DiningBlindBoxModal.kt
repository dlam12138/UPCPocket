package com.upcpocket.app.dining

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private enum class BlindBoxPhase {
    IDLE,
    SHAKING,
    CRACKING,
    REVEALED,
}

/**
 * PR #96 「🎁 惊喜拆盒」 blind-box modal with 3D box shake/crack animation,
 * cross-floor toggle, honest real ratings, and one-tap jump/reroll actions.
 */
@Composable
internal fun DiningBlindBoxModal(
    canteen: DiningCanteen?,
    canteenFloors: List<DiningFloor>,
    activeFloor: DiningFloor?,
    allStalls: List<DiningStall>,
    favorites: Set<String>,
    favoritesOnly: Boolean,
    imageLoader: DiningImageLoader,
    palette: DiningSpatialPalette,
    onDismiss: () -> Unit,
    onAccept: (DiningBlindBoxPick) -> Unit,
    onEmptyPool: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val canteenShort = canteenShortName(canteen?.name.orEmpty().ifBlank { "珠山餐厅" })
    val orderedFloors = remember(canteenFloors) { canteenFloors.sortedBy { it.sortOrder } }
    val floorRangeText = remember(orderedFloors) {
        if (orderedFloors.size > 1) "${orderedFloors.first().code}~${orderedFloors.last().code}" else orderedFloors.firstOrNull()?.code.orEmpty()
    }

    var allFloorsChecked by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(BlindBoxPhase.IDLE) }
    var rollToken by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<DiningBlindBoxPick?>(null) }

    val pool = remember(canteen?.id, orderedFloors, activeFloor?.id, allStalls, favorites, favoritesOnly, allFloorsChecked) {
        blindBoxPool(
            canteen = canteen,
            canteenFloors = orderedFloors,
            activeFloor = activeFloor,
            allStalls = allStalls,
            favorites = favorites,
            favoritesOnly = favoritesOnly,
            allFloors = allFloorsChecked,
        )
    }

    val shakeX = remember { Animatable(0f) }
    val shakeRot = remember { Animatable(0f) }
    val lidProgress = remember { Animatable(0f) }
    val sparkProgress = remember { Animatable(0f) }
    val revealProgress = remember { Animatable(0f) }
    val cardEnter = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        cardEnter.animateTo(1f, tween(280, easing = DiningSpatialEase))
        delay(180L)
        if (pool.isNotEmpty()) {
            rollToken = 1
        }
    }

    LaunchedEffect(rollToken) {
        if (rollToken <= 0) return@LaunchedEffect
        val currentPool = pool
        if (currentPool.isEmpty()) {
            phase = BlindBoxPhase.IDLE
            onEmptyPool("当前筛选范围内没有营业中的档口")
            return@LaunchedEffect
        }
        val nextPick = currentPool[Random.nextInt(currentPool.size)]
        picked = nextPick
        phase = BlindBoxPhase.SHAKING
        revealProgress.snapTo(0f)
        lidProgress.snapTo(0f)
        sparkProgress.snapTo(0f)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        val shakeXJob = launch {
            shakeX.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 680
                    0f at 0 using LinearEasing
                    -7f at 100
                    7f at 200
                    -6f at 300
                    6f at 400
                    -4f at 500
                    3f at 600
                    0f at 680
                },
            )
        }
        val shakeRotJob = launch {
            shakeRot.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 680
                    0f at 0 using LinearEasing
                    -5f at 100
                    5f at 200
                    -4f at 300
                    4f at 400
                    -2f at 500
                    2f at 600
                    0f at 680
                },
            )
        }
        shakeXJob.join()
        shakeRotJob.join()

        phase = BlindBoxPhase.CRACKING
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val lidJob = launch {
            lidProgress.animateTo(1f, tween(320, easing = DiningSpatialEase))
        }
        val sparkJob = launch {
            sparkProgress.animateTo(1f, tween(360, easing = LinearEasing))
        }
        lidJob.join()
        sparkJob.join()

        phase = BlindBoxPhase.REVEALED
        revealProgress.animateTo(1f, tween(320, easing = DiningSpatialEase))
    }

    val scopeText = if (allFloorsChecked && orderedFloors.size > 1) {
        "$canteenShort $floorRangeText 全楼层"
    } else {
        "$canteenShort ${activeFloor?.code.orEmpty()}"
    }
    val favText = if (favoritesOnly) "收藏" else "营业"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x8F121216))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 356.dp)
                    .graphicsLayer {
                        val t = cardEnter.value
                        translationY = with(density) { (16f * (1f - t)).dp.toPx() }
                        val s = 0.95f + 0.05f * t
                        scaleX = s
                        scaleY = s
                        alpha = t
                    }
                    .shadow(24.dp, RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.line, RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 20.dp),
            ) {
                // Close button.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.surface2)
                        .border(1.dp, palette.line, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", color = palette.inkSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 36.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "🎁 $scopeText · ${pool.size} 家${favText}档口盲盒",
                            color = palette.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                        )
                        if (orderedFloors.size > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clickable(
                                        enabled = phase != BlindBoxPhase.SHAKING && phase != BlindBoxPhase.CRACKING,
                                    ) { allFloorsChecked = !allFloorsChecked },
                            ) {
                                Checkbox(
                                    checked = allFloorsChecked,
                                    onCheckedChange = {
                                        if (phase != BlindBoxPhase.SHAKING && phase != BlindBoxPhase.CRACKING) {
                                            allFloorsChecked = it
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = palette.accent),
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "$floorRangeText 全楼层随机",
                                    color = palette.inkSub,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }

                    // Stage.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 248.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val currentPick = picked
                        if (phase != BlindBoxPhase.REVEALED || currentPick == null) {
                            val busy = phase == BlindBoxPhase.SHAKING || phase == BlindBoxPhase.CRACKING
                            BlindBoxGiftGraphic(
                                tipText = when (phase) {
                                    BlindBoxPhase.IDLE -> "点击拆开盲盒 · 看看今天吃什么"
                                    BlindBoxPhase.SHAKING -> "正在摇晃盲盒…"
                                    BlindBoxPhase.CRACKING -> "✨ 盲盒已揭晓！"
                                    BlindBoxPhase.REVEALED -> ""
                                },
                                shakeXDp = { shakeX.value },
                                shakeRotDeg = { shakeRot.value },
                                lidProgress = { lidProgress.value },
                                sparkProgress = { sparkProgress.value },
                                palette = palette,
                                onTap = {
                                    if (!busy) {
                                        if (pool.isEmpty()) {
                                            onEmptyPool("当前筛选范围内没有营业中的档口")
                                        } else {
                                            rollToken++
                                        }
                                    }
                                },
                            )
                        } else {
                            val s = currentPick.stall
                            val fl = currentPick.floor
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        val r = revealProgress.value
                                        alpha = r
                                        translationY = with(density) { (14f * (1f - r)).dp.toPx() }
                                        val sc = 0.94f + 0.06f * r
                                        scaleX = sc
                                        scaleY = sc
                                    },
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 10f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.surface2)
                                        .border(1.dp, palette.line, RoundedCornerShape(14.dp)),
                                ) {
                                    DiningRemoteImage(
                                        relativePath = s.coverPhotoUrl,
                                        imageLoader = imageLoader,
                                        maxEdgePx = 720,
                                        contentDescription = s.fullName.ifBlank { s.shortName },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Text(
                                        text = "$canteenShort ${fl.code}",
                                        color = Color.White,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xB8141416))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                    Text(
                                        text = s.code,
                                        color = Color.White,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .clip(CircleShape)
                                            .background(palette.accent)
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                                Text(
                                    text = s.fullName.ifBlank { s.shortName },
                                    color = palette.ink,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val metaText = buildString {
                                    append(formatRatingBadge(s))
                                    if (s.refPrice > 0) append(" · 人均 ¥${s.refPrice}")
                                    if (s.zone.isNotBlank()) append(" · ${s.zone}")
                                }
                                Text(
                                    text = metaText,
                                    color = if (s.reviewCount > 0) palette.brass else palette.inkSub,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                val quote = s.summary.ifBlank { s.subtitle }
                                if (quote.isNotBlank()) {
                                    Text(
                                        text = quote,
                                        color = palette.inkSub,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.5.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.surface2)
                                            .padding(horizontal = 11.dp, vertical = 9.dp),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(palette.surface2)
                                            .border(1.dp, palette.line, RoundedCornerShape(11.dp))
                                            .clickable {
                                                if (pool.isEmpty()) {
                                                    onEmptyPool("当前筛选范围内没有营业中的档口")
                                                } else {
                                                    rollToken++
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "↻ 再拆一个",
                                            color = palette.ink,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1.45f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(palette.accent)
                                            .clickable { onAccept(currentPick) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "就吃这家 · 看详情 →",
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlindBoxGiftGraphic(
    tipText: String,
    shakeXDp: () -> Float,
    shakeRotDeg: () -> Float,
    lidProgress: () -> Float,
    sparkProgress: () -> Float,
    palette: DiningSpatialPalette,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
            )
            .padding(top = 18.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.Center,
        ) {
            // 4 celebration sparkles.
            SparkleGlyph("✦", Color(0xFFE5A530), 14.sp, sparkProgress, Modifier.align(Alignment.TopStart).offset(x = 68.dp, y = 16.dp))
            SparkleGlyph("★", palette.accent, 14.sp, sparkProgress, Modifier.align(Alignment.TopEnd).offset(x = (-68).dp, y = 6.dp))
            SparkleGlyph("✦", Color(0xFFE5A530), 14.sp, sparkProgress, Modifier.align(Alignment.BottomStart).offset(x = 54.dp, y = (-36).dp))
            SparkleGlyph("●", palette.green, 10.sp, sparkProgress, Modifier.align(Alignment.BottomEnd).offset(x = (-58).dp, y = (-34).dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Gift lid + golden bow.
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val lidT = lidProgress()
                            translationX = with(density) { shakeXDp().dp.toPx() }
                            translationY = with(density) { (-34f * lidT).dp.toPx() }
                            rotationZ = shakeRotDeg() - 14f * lidT
                            alpha = (1f - lidT).coerceIn(0f, 1f)
                        },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .offset(y = (-12).dp)
                            .width(44.dp)
                            .height(16.dp)
                            .border(3.5.dp, Color(0xFFF4C46A), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .width(128.dp)
                            .height(28.dp)
                            .shadow(6.dp, RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                            .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFFD95B32), Color(0xFFB83E1A)))),
                    )
                }

                // Gift body + ribbon + "?" seal.
                Box(
                    modifier = Modifier
                        .offset(y = (-3).dp)
                        .graphicsLayer {
                            translationX = with(density) { shakeXDp().dp.toPx() }
                            rotationZ = shakeRotDeg()
                        }
                        .width(116.dp)
                        .height(96.dp)
                        .shadow(14.dp, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 14.dp, bottomEnd = 14.dp))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 14.dp, bottomEnd = 14.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFFE56A40), Color(0xFFC44D25)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(96.dp)
                            .background(Brush.verticalGradient(listOf(Color(0xFFF6CF7D), Color(0xFFDFA43C)))),
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color(0xFFFFF9EE)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "?",
                            color = Color(0xFFC44D25),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }

        if (tipText.isNotBlank()) {
            Text(
                text = tipText,
                color = palette.accent,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(top = 14.dp)
                    .clip(CircleShape)
                    .background(palette.accentSoft)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SparkleGlyph(
    glyph: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Text(
        text = glyph,
        color = color,
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        modifier = modifier.graphicsLayer {
            val p = progress()
            if (p <= 0f || p >= 1f) {
                alpha = 0f
            } else {
                alpha = if (p < 0.5f) p * 2f else (1f - p) * 2f
                val sc = if (p < 0.5f) 0.4f + 1.7f * p else 1.25f - 0.7f * (p - 0.5f)
                scaleX = sc
                scaleY = sc
                val dy = if (p < 0.5f) 10f - 48f * p else -14f - 28f * (p - 0.5f)
                translationY = with(density) { dy.dp.toPx() }
            }
        },
    )
}
