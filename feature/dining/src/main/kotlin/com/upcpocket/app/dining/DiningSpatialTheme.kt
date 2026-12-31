package com.upcpocket.app.dining

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.upcpocket.app.ui.theme.isDarkTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class DiningSpatialPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val surfaceStone: Color,
    val glass: Color,
    val line: Color,
    val sep: Color,
    val ink: Color,
    val inkSub: Color,
    val inkMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val blue: Color,
    val blueSoft: Color,
    val green: Color,
    val greenSoft: Color,
    val brass: Color,
    val brassBg: Color,
    val brassBorder: Color,
    val red: Color,
    val hallBg: Color,
    val hallLine: Color,
    val tableFill: Color,
    val hallWmBg: Color,
    val halalHallWmBg: Color,
    val closedBg: Color,
    val closedBorder: Color,
)

private val LightDiningSpatialPalette = DiningSpatialPalette(
    isDark = false,
    bg = Color(0xFFF2F1ED),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF7F6F2),
    surfaceStone = Color(0xFFEFECE6),
    glass = Color(0xE6FFFFFF),
    line = Color(0xFFE4E2DC),
    sep = Color(0x14161618),
    ink = Color(0xFF161618),
    inkSub = Color(0xFF5E5D58),
    inkMuted = Color(0xFF8C8A83),
    accent = Color(0xFFC44D25),
    accentSoft = Color(0x1CC44D25),
    blue = Color(0xFF0F6A82),
    blueSoft = Color(0x1C0F6A82),
    green = Color(0xFF1E7E5A),
    greenSoft = Color(0xFFEBF6F0),
    brass = Color(0xFFB87D00),
    brassBg = Color(0xFFFFF7E0),
    brassBorder = Color(0xA6B87D00),
    red = Color(0xFFC9352B),
    hallBg = Color(0xFFF8F7F3),
    hallLine = Color(0xFFE5E3DC),
    tableFill = Color(0xFFEAE6DC),
    hallWmBg = Color(0xD1F8F7F3),
    halalHallWmBg = Color(0xE0EBF6F0),
    closedBg = Color(0x0DC9352B),
    closedBorder = Color(0x47C9352B),
)

private val DarkDiningSpatialPalette = DiningSpatialPalette(
    isDark = true,
    bg = Color(0xFF0D0D0F),
    surface = Color(0xFF18181B),
    surface2 = Color(0xFF222226),
    surfaceStone = Color(0xFF2A2A2F),
    glass = Color(0xE618181B),
    line = Color(0xFF2B2B30),
    sep = Color(0x1AFFFFFF),
    ink = Color(0xFFF4F3EE),
    inkSub = Color(0xFFB3B1A9),
    inkMuted = Color(0xFF7F7D76),
    accent = Color(0xFFE2683F),
    accentSoft = Color(0x2EE2683F),
    blue = Color(0xFF2FA4C2),
    blueSoft = Color(0x2E2FA4C2),
    green = Color(0xFF34C484),
    greenSoft = Color(0x1F34C484),
    brass = Color(0xFFF0B429),
    brassBg = Color(0x29F0B429),
    brassBorder = Color(0xA6F0B429),
    red = Color(0xFFF05248),
    hallBg = Color(0xFF131316),
    hallLine = Color(0xFF28282D),
    tableFill = Color(0xFF212126),
    hallWmBg = Color(0xC7131316),
    halalHallWmBg = Color(0xD1122A20),
    closedBg = Color(0x14F05248),
    closedBorder = Color(0x57F05248),
)

@Composable
internal fun rememberDiningSpatialPalette(): DiningSpatialPalette =
    if (MaterialTheme.colorScheme.isDarkTheme()) DarkDiningSpatialPalette else LightDiningSpatialPalette

internal enum class DiningBlindBoxStyle {
    BOX,
    SWEEP,
}

internal val DiningSpatialEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

internal val DINING_QUICK_TAGS = listOf("出餐快", "分量足", "性价比高", "清淡少油", "排长队", "推荐复购")

internal fun categoryAccentColor(category: String): Color = when (category.uppercase(Locale.ROOT)) {
    "SELF" -> Color(0xFF0F6A82)
    "RICE" -> Color(0xFFC44D25)
    "NOODLE" -> Color(0xFFB45309)
    "DRINK" -> Color(0xFF2563EB)
    "SNACK" -> Color(0xFF7C3AED)
    "MALATANG" -> Color(0xFFC44D25)
    "HALAL" -> Color(0xFF1E7E5A)
    "EMPTY" -> Color(0xFF8C8A83)
    "CLOSED" -> Color(0xFFC9352B)
    else -> Color(0xFFC44D25)
}

internal fun canteenShortName(name: String): String {
    val trimmed = name.trim()
    return if (trimmed.endsWith("餐厅") && trimmed.length > 2) trimmed.removeSuffix("餐厅") else trimmed
}

internal fun formatRatingBadge(stall: DiningStall): String {
    val avg = stall.avgScore
    return if (avg != null && stall.reviewCount > 0) {
        String.format(Locale.US, "★ %.1f (%d)", avg, stall.reviewCount)
    } else {
        "暂无评价"
    }
}

internal fun formatCompactScore(stall: DiningStall): String {
    if (stall.status.equals("EMPTY", ignoreCase = true)) return "暂空"
    val avg = stall.avgScore
    return if (avg != null && stall.reviewCount > 0) {
        String.format(Locale.US, "★%.1f", avg)
    } else {
        "暂无"
    }
}

internal fun orderedFloorStalls(floor: DiningFloor, allStalls: List<DiningStall>): List<DiningStall> {
    val onFloor = allStalls.filter { it.floorId == floor.id }
    val seen = HashSet<String>(onFloor.size * 2)
    val out = ArrayList<DiningStall>(onFloor.size)

    onFloor.filter { it.isTop }
        .sortedBy { it.sortOrder }
        .forEach {
            if (seen.add(it.id)) out.add(it)
        }

    val hallSectionId = floor.layout.hallSectionId
    if (hallSectionId.isNotBlank()) {
        onFloor.filter { !it.isTop && it.sectionId == hallSectionId }
            .sortedBy { it.sortOrder }
            .forEach {
                if (seen.add(it.id)) out.add(it)
            }
    }

    floor.layout.sections.forEach { sec ->
        val secStalls = onFloor.filter { !it.isTop && it.sectionId == sec.id }
        sec.groups.forEach { grp ->
            secStalls.filter { it.groupIndex == grp.index }
                .sortedBy { it.sortOrder }
                .forEach {
                    if (seen.add(it.id)) out.add(it)
                }
        }
        secStalls.sortedBy { it.sortOrder }.forEach {
            if (seen.add(it.id)) out.add(it)
        }
    }

    onFloor.sortedBy { it.sortOrder }.forEach {
        if (seen.add(it.id)) out.add(it)
    }
    return out
}

internal data class DiningSearchHit(
    val canteen: DiningCanteen?,
    val floor: DiningFloor,
    val stall: DiningStall,
)

internal fun filterSearchStalls(
    canteens: List<DiningCanteen>,
    floors: List<DiningFloor>,
    stalls: List<DiningStall>,
    rawQuery: String,
    limit: Int = 10,
): List<DiningSearchHit> {
    val q = rawQuery.trim().lowercase(Locale.ROOT)
    if (q.isEmpty()) return emptyList()
    val canteenById = canteens.associateBy { it.id }
    val canteenOrder = canteens.sortedBy { it.sortOrder }.mapIndexed { idx, c -> c.id to idx }.toMap()
    val hits = ArrayList<DiningSearchHit>(limit.coerceAtLeast(1))
    val orderedFloors = floors.sortedWith(
        compareBy<DiningFloor> { canteenOrder[it.canteenId] ?: Int.MAX_VALUE }
            .thenBy { it.sortOrder },
    )
    for (fl in orderedFloors) {
        val cn = canteenById[fl.canteenId]
        val flStalls = orderedFloorStalls(fl, stalls)
        for (s in flStalls) {
            val haystack = buildString {
                if (cn != null) append(cn.name).append(' ')
                append(fl.code).append(' ')
                append(s.code).append(' ')
                append(s.shortName).append(' ')
                append(s.fullName).append(' ')
                append(s.zone).append(' ')
                append(s.subtitle).append(' ')
                append(s.summary)
                if (s.dishes.isNotEmpty()) {
                    for (d in s.dishes) {
                        append(' ').append(d.name)
                    }
                }
            }.lowercase(Locale.ROOT)
            if (q in haystack) {
                hits.add(DiningSearchHit(canteen = cn, floor = fl, stall = s))
                if (hits.size >= limit) return hits
            }
        }
    }
    return hits
}

internal data class DiningBlindBoxPick(
    val canteen: DiningCanteen?,
    val floor: DiningFloor,
    val stall: DiningStall,
)

internal fun blindBoxPool(
    canteen: DiningCanteen?,
    canteenFloors: List<DiningFloor>,
    activeFloor: DiningFloor?,
    allStalls: List<DiningStall>,
    favorites: Set<String>,
    favoritesOnly: Boolean,
    allFloors: Boolean,
): List<DiningBlindBoxPick> {
    val targetFloors = if (allFloors) {
        canteenFloors.sortedBy { it.sortOrder }
    } else {
        listOfNotNull(activeFloor)
    }
    val pool = ArrayList<DiningBlindBoxPick>()
    for (fl in targetFloors) {
        val flStalls = orderedFloorStalls(fl, allStalls)
        for (s in flStalls) {
            if (s.status.equals("OPEN", ignoreCase = true) && (!favoritesOnly || s.id in favorites)) {
                pool.add(DiningBlindBoxPick(canteen = canteen, floor = fl, stall = s))
            }
        }
    }
    return pool
}

internal fun navigationPool(
    floorStalls: List<DiningStall>,
    favorites: Set<String>,
    favoritesOnly: Boolean,
): List<DiningStall> = if (favoritesOnly) {
    floorStalls.filter { it.id in favorites }
} else {
    floorStalls
}

internal fun stepPoolStall(
    pool: List<DiningStall>,
    activeId: String?,
    delta: Int,
): DiningStall? {
    if (pool.isEmpty()) return null
    val idx = pool.indexOfFirst { it.id == activeId }
    if (idx == -1) return pool.first()
    val n = pool.size
    val nextIdx = ((idx + delta) % n + n) % n
    return pool[nextIdx]
}

internal fun slotCandidatePool(
    floorStalls: List<DiningStall>,
    favorites: Set<String>,
    favoritesOnly: Boolean,
): List<DiningStall> {
    val open = floorStalls.filter {
        it.status.equals("OPEN", ignoreCase = true) && (!favoritesOnly || it.id in favorites)
    }
    if (open.isEmpty()) return emptyList()
    val hallOpen = open.filterNot { it.isTop }
    return if (hallOpen.isNotEmpty()) hallOpen else open
}

internal fun computeRailSlidePx(
    canvasInnerWidthPx: Float,
    colLeftInCanvasInnerPx: Float,
    indexWidthPx: Float,
    minSlidePx: Float,
): Float = (canvasInnerWidthPx - indexWidthPx - colLeftInCanvasInnerPx).coerceAtLeast(minSlidePx)

internal fun appendDiningQuickTag(current: String, tag: String): String {
    if (tag.isEmpty() || tag in current) return current
    val trimmed = current.trim()
    return if (trimmed.isEmpty()) "$tag，" else "$trimmed，$tag"
}

private val DiningHourMinFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
private val DiningMonthDayFmt = DateTimeFormatter.ofPattern("MM-dd", Locale.CHINA)

internal fun formatDiningRelativeTime(
    epochRaw: Long,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (epochRaw <= 0L) return ""
    // Backend stores Unix seconds; accept milliseconds defensively too.
    val tsMs = if (epochRaw < 10_000_000_000L) epochRaw * 1000L else epochRaw
    val diffMs = (nowMs - tsMs).coerceAtLeast(0L)
    if (diffMs < 60_000L) return "刚刚"
    val diffMin = diffMs / 60_000L
    if (diffMin < 60L) return "${diffMin}分钟前"

    val thenZdt = Instant.ofEpochMilli(tsMs).atZone(zoneId)
    val nowZdt = Instant.ofEpochMilli(nowMs).atZone(zoneId)
    val thenDate = thenZdt.toLocalDate()
    val nowDate = nowZdt.toLocalDate()
    return when (thenDate) {
        nowDate -> "今天 ${DiningHourMinFmt.format(thenZdt)}"
        nowDate.minusDays(1) -> "昨天 ${DiningHourMinFmt.format(thenZdt)}"
        else -> {
            val days = (nowDate.toEpochDay() - thenDate.toEpochDay()).coerceAtLeast(0L)
            if (days in 2L..6L) "${days}天前" else DiningMonthDayFmt.format(thenZdt)
        }
    }
}
