package com.upcpocket.app.dining

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DiningSpatialLogicTest {

    private val f2 = DiningFloor(
        id = "zhushan-2f",
        canteenId = "zhushan",
        code = "2F",
        title = "珠山餐厅 · 2F",
        topType = "self",
        sortOrder = 1,
        layout = DiningFloorLayout(
            sections = listOf(
                DiningFloorSection(
                    id = "2f-main",
                    label = "二楼就餐大厅",
                    groups = listOf(DiningFloorGroup(0), DiningFloorGroup(1, "公示牌通道")),
                ),
                DiningFloorSection(
                    id = "2f-halal",
                    label = "民族餐厅独立区",
                    halal = true,
                    groups = listOf(DiningFloorGroup(0)),
                ),
            ),
        ),
    )

    private val f3 = DiningFloor(
        id = "zhushan-3f",
        canteenId = "zhushan",
        code = "3F",
        title = "珠山餐厅 · 3F",
        topType = "row4",
        sortOrder = 2,
        layout = DiningFloorLayout(
            sections = listOf(
                DiningFloorSection(id = "3f-main", label = "三楼就餐大厅", groups = listOf(DiningFloorGroup(0))),
            ),
        ),
    )

    private val stalls = listOf(
        DiningStall("2-self", "zhushan-2f", "2f-top", 0, isTop = true, code = "自选", shortName = "称重自选菜", category = "SELF", sortOrder = 1),
        DiningStall("2-1", "zhushan-2f", "2f-main", 0, isTop = false, code = "2-1~3", shortName = "拾味小碗菜", fullName = "拾味小碗菜", category = "RICE", sortOrder = 2, dishes = listOf(DiningDish(name = "糖醋里脊"))),
        DiningStall("2-closed", "zhushan-2f", "2f-main", 1, isTop = false, code = "2-10", shortName = "暂闭档口", category = "CLOSED", status = "CLOSED", sortOrder = 3),
        DiningStall("2-empty", "zhushan-2f", "2f-main", 1, isTop = false, code = "2-11", shortName = "空窗", category = "EMPTY", status = "EMPTY", sortOrder = 4),
        DiningStall("2-19", "zhushan-2f", "2f-halal", 0, isTop = false, code = "2-19", shortName = "兰州拉面", category = "HALAL", sortOrder = 5),
        DiningStall("3-25", "zhushan-3f", "3f-main", 0, isTop = false, code = "3-25", shortName = "轻堡", category = "SNACK", sortOrder = 1),
    )

    @Test
    fun orderedFloorStallsPreservesTopThenSections() {
        val ordered = orderedFloorStalls(f2, stalls.reversed())
        assertEquals(listOf("2-self", "2-1", "2-closed", "2-empty", "2-19"), ordered.map { it.id })
    }

    @Test
    fun filterSearchStallsSearchesAcrossFloorsAndDishes() {
        val dishHits = filterSearchStalls(listOf(f2, f3), stalls, "糖醋里脊")
        assertEquals(listOf("2-1"), dishHits.map { it.stall.id })
        assertEquals("2F", dishHits.first().floor.code)

        val floorHits = filterSearchStalls(listOf(f2, f3), stalls, "3-25")
        assertEquals(listOf("3-25"), floorHits.map { it.stall.id })
        assertEquals("3F", floorHits.first().floor.code)

        assertTrue(filterSearchStalls(listOf(f2, f3), stalls, "   ").isEmpty())
    }

    @Test
    fun navigationAndStepPoolWrapAroundAndRespectFavoritesOnly() {
        val floorStalls = orderedFloorStalls(f2, stalls)
        val favs = setOf("2-1", "2-19")
        val allPool = navigationPool(floorStalls, favs, favoritesOnly = false)
        assertEquals("2-19", stepPoolStall(allPool, "2-self", -1)?.id)
        assertEquals("2-self", stepPoolStall(allPool, "2-19", 1)?.id)

        val favPool = navigationPool(floorStalls, favs, favoritesOnly = true)
        assertEquals(listOf("2-1", "2-19"), favPool.map { it.id })
        assertEquals("2-19", stepPoolStall(favPool, "2-1", 1)?.id)
        assertEquals("2-1", stepPoolStall(favPool, "2-19", 1)?.id)
        assertNull(stepPoolStall(emptyList(), "2-1", 1))
    }

    @Test
    fun slotCandidatePoolExcludesClosedEmptyAndFallsBackToTopWhenNeeded() {
        val floorStalls = orderedFloorStalls(f2, stalls)
        val openHall = slotCandidatePool(floorStalls, emptySet(), favoritesOnly = false)
        assertEquals(listOf("2-1", "2-19"), openHall.map { it.id })

        val favOnlyTop = slotCandidatePool(floorStalls, setOf("2-self"), favoritesOnly = true)
        assertEquals(listOf("2-self"), favOnlyTop.map { it.id })

        val favOnlyClosed = slotCandidatePool(floorStalls, setOf("2-closed", "2-empty"), favoritesOnly = true)
        assertTrue(favOnlyClosed.isEmpty())
    }

    @Test
    fun railSlideAndColorPaletteMatchPrototype() {
        assertEquals(200f, computeRailSlidePx(canvasInnerWidthPx = 400f, colLeftInCanvasInnerPx = 142f, indexWidthPx = 58f, minSlidePx = 40f), 1e-4f)
        assertEquals(40f, computeRailSlidePx(canvasInnerWidthPx = 200f, colLeftInCanvasInnerPx = 140f, indexWidthPx = 58f, minSlidePx = 40f), 1e-4f)

        assertEquals(Color(0xFF0F6A82), categoryAccentColor("self"))
        assertEquals(Color(0xFFC44D25), categoryAccentColor("RICE"))
        assertEquals(Color(0xFFB45309), categoryAccentColor("noodle"))
        assertEquals(Color(0xFF7C3AED), categoryAccentColor("SNACK"))
        assertEquals(Color(0xFF1E7E5A), categoryAccentColor("halal"))
        assertEquals(Color(0xFFC9352B), categoryAccentColor("closed"))
    }

    @Test
    fun quickTagAppendAndRelativeTimeFormatting() {
        assertEquals("出餐快，", appendDiningQuickTag("", "出餐快"))
        assertEquals("出餐快，分量足", appendDiningQuickTag("出餐快", "分量足"))
        assertEquals("出餐快，分量足", appendDiningQuickTag("出餐快，分量足", "分量足"))

        val zone = ZoneId.of("Asia/Shanghai")
        val now = Instant.parse("2026-12-30T12:00:00Z").toEpochMilli() // 20:00 CST
        assertEquals("刚刚", formatDiningRelativeTime(now / 1000L - 20L, nowMs = now, zoneId = zone))
        assertEquals("5分钟前", formatDiningRelativeTime(now / 1000L - 300L, nowMs = now, zoneId = zone))
        assertEquals("今天 12:00", formatDiningRelativeTime(Instant.parse("2026-12-30T04:00:00Z").epochSecond, nowMs = now, zoneId = zone))
        assertEquals("昨天 12:00", formatDiningRelativeTime(Instant.parse("2026-12-29T04:00:00Z").epochSecond, nowMs = now, zoneId = zone))
        assertEquals("3天前", formatDiningRelativeTime(Instant.parse("2026-12-27T04:00:00Z").epochSecond, nowMs = now, zoneId = zone))
    }

    @Test
    fun compactScoreStaysHonestForZeroReviews() {
        val empty = DiningStall("e", "f", shortName = "空", status = "EMPTY", avgScore = null, reviewCount = 0)
        val unrated = DiningStall("u", "f", shortName = "新店", status = "OPEN", avgScore = null, reviewCount = 0)
        val rated = DiningStall("r", "f", shortName = "老店", status = "OPEN", avgScore = 4.75, reviewCount = 3)
        assertEquals("暂空", formatCompactScore(empty))
        assertEquals("暂无", formatCompactScore(unrated))
        assertEquals("★4.8", formatCompactScore(rated))
    }
}
