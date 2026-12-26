package com.upcpocket.app.dining

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal fun categoryAccentColor(category: String): Color = when (category.uppercase()) {
    "SELF" -> Color(0xFF0E7490)
    "RICE" -> Color(0xFFD97706)
    "NOODLE" -> Color(0xFFEA580C)
    "DRINK" -> Color(0xFF2563EB)
    "HALAL" -> Color(0xFF059669)
    "CLOSED" -> Color(0xFF64748B)
    "EMPTY" -> Color(0xFF94A3B8)
    else -> Color(0xFF475569)
}

internal fun formatRatingBadge(stall: DiningStall): String {
    val avg = stall.avgScore
    return if (avg != null && stall.reviewCount > 0) {
        String.format(Locale.US, "★ %.1f (%d)", avg, stall.reviewCount)
    } else {
        "暂无评价"
    }
}

/**
 * Vertical topography floor-plan view faithfully adapted from PR #93 Zhushan 2F/3F blueprint.
 * Uses drawWithCache for architectural tables, CAD diagonal-hatch halal partition walls,
 * structural pillars, and double-door swing arcs.
 */
@Composable
fun DiningFloorPlanView(
    floor: DiningFloor,
    stalls: List<DiningStall>,
    favorites: Set<String>,
    onStallClick: (DiningStall) -> Unit,
    onToggleFavorite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val topStalls = stalls.filter { it.isTop }.sortedBy { it.sortOrder }
    val hallStalls = stalls.filterNot { it.isTop }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top Hero Zone (2F: self-service long counter; 3F: strict 4-slot single row).
        if (topStalls.isNotEmpty()) {
            if (floor.topType == "self") {
                SelfServiceHeroCard(
                    stall = topStalls.first(),
                    isFavorite = topStalls.first().id in favorites,
                    onClick = { onStallClick(topStalls.first()) },
                    onToggleFavorite = { onToggleFavorite(topStalls.first().id) },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    topStalls.forEach { stall ->
                        TopRowMiniCard(
                            stall = stall,
                            isFavorite = stall.id in favorites,
                            onClick = { onStallClick(stall) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Architectural hallway + right stall columns per section.
        floor.layout.sections.forEach { section ->
            val sectionStalls = hallStalls.filter { it.sectionId == section.id }
            if (sectionStalls.isEmpty()) return@forEach

            if (section.halal) {
                HalalPartitionDivider(label = section.label, en = section.en)
            } else if (section.label.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = section.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (section.en.isNotBlank()) {
                        Text(
                            text = section.en,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            section.groups.forEach { group ->
                val groupStalls = sectionStalls
                    .filter { it.groupIndex == group.index }
                    .sortedBy { it.sortOrder }
                if (groupStalls.isEmpty()) return@forEach

                if (!group.divider.isNullOrBlank()) {
                    CorridorDividerBadge(label = group.divider)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ArchitecturalHallStrip(
                        halal = section.halal,
                        showAmenities = group.index == 0,
                        modifier = Modifier
                            .width(68.dp)
                            .fillMaxHeight(),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        groupStalls.forEach { stall ->
                            FloorStallCard(
                                stall = stall,
                                isFavorite = stall.id in favorites,
                                onClick = { onStallClick(stall) },
                                onToggleFavorite = { onToggleFavorite(stall.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfServiceHeroCard(
    stall: DiningStall,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val accent = categoryAccentColor(stall.category)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stall.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        text = stall.shortName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stall.subtitle.ifBlank { stall.summary },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (stall.refPrice > 0) {
                        Text(
                            text = "约 ¥${stall.refPrice}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = formatRatingBadge(stall),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stall.reviewCount > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FavoriteStarButton(isFavorite = isFavorite, onClick = onToggleFavorite)
        }
    }
}

@Composable
private fun TopRowMiniCard(
    stall: DiningStall,
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = categoryAccentColor(stall.category)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .height(92.dp)
            .border(
                width = 0.75.dp,
                color = if (isFavorite) Color(0xFFD97706) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp),
            ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stall.code,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                )
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "已收藏",
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            Text(
                text = stall.shortName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp,
            )
            Text(
                text = if (stall.reviewCount > 0 && stall.avgScore != null) {
                    String.format(Locale.US, "★%.1f", stall.avgScore)
                } else if (stall.refPrice > 0) {
                    "¥${stall.refPrice}"
                } else {
                    diningCategoryLabel(stall.category)
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HalalPartitionDivider(label: String, en: String) {
    val lineColor = Color(0xFF059669)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .drawWithCache {
                    val hatch = Path()
                    var x = -size.height
                    while (x < size.width + size.height) {
                        hatch.moveTo(x, size.height)
                        hatch.lineTo(x + size.height, 0f)
                        x += 8.dp.toPx()
                    }
                    onDrawBehind {
                        drawRect(lineColor.copy(alpha = 0.14f))
                        drawPath(hatch, color = lineColor.copy(alpha = 0.55f), style = Stroke(1.2.dp.toPx()))
                        drawLine(lineColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.5.dp.toPx())
                        drawLine(lineColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.5.dp.toPx())
                    }
                },
        )
        Text(
            text = if (en.isNotBlank()) "$label · $en" else label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = lineColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun CorridorDividerBadge(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                .padding(horizontal = 10.dp, vertical = 2.dp),
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * Left hallway architectural strip drawn via drawWithCache:
 * renders dining tables, structural pillars, elevator/restroom hints,
 * and CAD double-door swing arcs for the Halal zone partition.
 */
@Composable
private fun ArchitecturalHallStrip(
    halal: Boolean,
    showAmenities: Boolean,
    modifier: Modifier = Modifier,
) {
    val wallColor = if (halal) Color(0xFF059669) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val tableColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (halal) Color(0xFF059669).copy(alpha = 0.06f) else MaterialTheme.colorScheme.surfaceContainerLowest)
            .drawWithCache {
                val hatch = Path()
                val step = 10.dp.toPx()
                val w = size.width
                val h = size.height
                if (halal) {
                    var y = 0f
                    while (y < h) {
                        hatch.moveTo(w - 7.dp.toPx(), y + 5.dp.toPx())
                        hatch.lineTo(w - 1.dp.toPx(), y)
                        y += step
                    }
                }
                onDrawBehind {
                    // Tables inside the dining hall strip.
                    val tableW = 24.dp.toPx()
                    val tableH = 14.dp.toPx()
                    val spacing = 46.dp.toPx()
                    var ty = if (showAmenities) 42.dp.toPx() else 14.dp.toPx()
                    while (ty + tableH < h - 10.dp.toPx()) {
                        drawRoundRect(
                            color = tableColor,
                            topLeft = Offset(10.dp.toPx(), ty),
                            size = Size(tableW, tableH),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        )
                        drawCircle(accent, radius = 2.dp.toPx(), center = Offset(15.dp.toPx(), ty - 3.dp.toPx()))
                        drawCircle(accent, radius = 2.dp.toPx(), center = Offset(29.dp.toPx(), ty - 3.dp.toPx()))
                        drawCircle(accent, radius = 2.dp.toPx(), center = Offset(15.dp.toPx(), ty + tableH + 3.dp.toPx()))
                        drawCircle(accent, radius = 2.dp.toPx(), center = Offset(29.dp.toPx(), ty + tableH + 3.dp.toPx()))
                        ty += spacing
                    }

                    // Structural pillar & CAD partition wall along the right edge.
                    if (halal) {
                        drawRect(
                            color = wallColor.copy(alpha = 0.16f),
                            topLeft = Offset(w - 8.dp.toPx(), 0f),
                            size = Size(8.dp.toPx(), h),
                        )
                        drawPath(hatch, color = wallColor.copy(alpha = 0.55f), style = Stroke(1.dp.toPx()))
                        drawLine(wallColor, Offset(w - 8.dp.toPx(), 0f), Offset(w - 8.dp.toPx(), h), strokeWidth = 1.2.dp.toPx())
                        // Double-door swing arc cue near bottom of partition.
                        val arcY = (h * 0.5f).coerceAtLeast(24.dp.toPx())
                        drawArc(
                            color = wallColor.copy(alpha = 0.7f),
                            startAngle = 90f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(w - 28.dp.toPx(), arcY - 20.dp.toPx()),
                            size = Size(20.dp.toPx(), 20.dp.toPx()),
                            style = Stroke(1.dp.toPx()),
                        )
                        drawRect(
                            color = wallColor,
                            topLeft = Offset(w - 9.dp.toPx(), 0f),
                            size = Size(8.dp.toPx(), 8.dp.toPx()),
                        )
                    } else {
                        drawLine(
                            color = wallColor,
                            start = Offset(w - 2.dp.toPx(), 6.dp.toPx()),
                            end = Offset(w - 2.dp.toPx(), h - 6.dp.toPx()),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (showAmenities) {
            Text(
                text = if (halal) "清真\n门厅" else "客梯\n大厅",
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = if (halal) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, end = 6.dp),
            )
        }
    }
}

@Composable
private fun FloorStallCard(
    stall: DiningStall,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val isInactive = stall.status == "CLOSED" || stall.status == "EMPTY"
    val accent = categoryAccentColor(stall.category)
    val minHeight: Dp = when (stall.spanHint) {
        "tall" -> 96.dp
        "mid" -> 78.dp
        else -> 62.dp
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isInactive) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(minHeight)
            .border(
                width = if (isFavorite) 1.dp else 0.75.dp,
                color = if (isFavorite) Color(0xFFD97706).copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(0.75f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (isInactive) accent.copy(alpha = 0.45f) else accent),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stall.code,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.12f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Text(
                        text = stall.shortName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isInactive) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isInactive) {
                        Text(
                            text = if (stall.status == "CLOSED") "暂闭" else "空窗",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                if (stall.subtitle.isNotBlank() || stall.summary.isNotBlank()) {
                    Text(
                        text = stall.subtitle.ifBlank { stall.summary },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (stall.spanHint == "tall") 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (stall.refPrice > 0) {
                        Text(
                            text = "约 ¥${stall.refPrice}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = formatRatingBadge(stall),
                        fontSize = 11.sp,
                        color = if (stall.reviewCount > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!isInactive) {
                FavoriteStarButton(isFavorite = isFavorite, onClick = onToggleFavorite)
            } else {
                Spacer(Modifier.size(28.dp))
            }
        }
    }
}

@Composable
internal fun FavoriteStarButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            contentDescription = if (isFavorite) "取消收藏" else "收藏档口",
            tint = if (isFavorite) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp),
        )
    }
}
