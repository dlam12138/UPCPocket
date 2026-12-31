package com.upcpocket.app.dining

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DiningSpatialLogicTest {

    private val cZhushan = DiningCanteen(id = "zhushan", campusId = "GUZHENKOU", name = "珠山餐厅", sortOrder = 1)
    private val cLsw = DiningCanteen(id = "lingshanwan", campusId = "GUZHENKOU", name = "灵山湾餐厅", sortOrder = 2)

    private val f1 = DiningFloor(
        id = "zhushan-1f",
        canteenId = "zhushan",
        code = "1F",
        title = "珠山餐厅 · 1F",
        topType = "row5",
        sortOrder = 1,
        layout = DiningFloorLayout(
            sections = listOf(DiningFloorSection(id = "1f-main", label = "一楼大厅", groups = listOf(DiningFloorGroup(0)))),
        ),
    )

    private val f2 = DiningFloor(
        id = "zhushan-2f",
        canteenId = "zhushan",
        code = "2F",
        title = "珠山餐厅 · 2F",
        topType = "self",
        sortOrder = 2,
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
        sortOrder = 3,
        layout = DiningFloorLayout(
            sections = listOf(
                DiningFloorSection(id = "3f-main", label = "三楼就餐大厅", groups = listOf(DiningFloorGroup(0))),
            ),
        ),
    )

    private val lsw1 = DiningFloor(
        id = "lingshanwan-1f",
        canteenId = "lingshanwan",
        code = "1F",
        title = "灵山湾餐厅 · 1F",
        topType = "none",
        sortOrder = 1,
        layout = DiningFloorLayout(
            sections = listOf(DiningFloorSection(id = "1f-main", label = "灵山湾一楼大厅", groups = listOf(DiningFloorGroup(0)))),
            hallSectionId = "1f-hall",
            hasMidDoor = true,
            noElevator = true,
        ),
    )

    private val stalls = listOf(
        DiningStall("z-1-1", "zhushan-1f", "1f-top", 0, isTop = true, code = "1-1", shortName = "不辣快餐", category = "RICE", sortOrder = 1),
        DiningStall("2-self", "zhushan-2f", "2f-top", 0, isTop = true, code = "自选", shortName = "称重自选菜", category = "SELF", sortOrder = 1),
        DiningStall("2-1", "zhushan-2f", "2f-main", 0, isTop = false, code = "2-1~3", shortName = "拾味小碗菜", fullName = "拾味小碗菜", category = "RICE", sortOrder = 2, dishes = listOf(DiningDish(name = "糖醋里脊"))),
        DiningStall("2-closed", "zhushan-2f", "2f-main", 1, isTop = false, code = "2-10", shortName = "暂闭档口", category = "CLOSED", status = "CLOSED", sortOrder = 3),
        DiningStall("2-empty", "zhushan-2f", "2f-main", 1, isTop = false, code = "2-11", shortName = "空窗", category = "EMPTY", status = "EMPTY", sortOrder = 4),
        DiningStall("2-19", "zhushan-2f", "2f-halal", 0, isTop = false, code = "2-19", shortName = "兰州拉面", category = "HALAL", sortOrder = 5),
        DiningStall("3-23", "zhushan-3f", "3f-main", 0, isTop = false, code = "3-23", shortName = "香满堂", fullName = "香满堂麻辣香锅", category = "MALATANG", sortOrder = 1),
        DiningStall("l1-drink", "lingshanwan-1f", "1f-hall", 0, isTop = false, code = "水吧", shortName = "水韵情澜", category = "DRINK", sortOrder = 1),
        DiningStall("l1-01", "lingshanwan-1f", "1f-main", 0, isTop = false, code = "01", shortName = "面纳坤乾", category = "HALAL", sortOrder = 2),
    )

    @Test
    fun orderedFloorStallsPreservesTopThenHallThenSections() {
        val ordered2F = orderedFloorStalls(f2, stalls.reversed())
        assertEquals(listOf("2-self", "2-1", "2-closed", "2-empty", "2-19"), ordered2F.map { it.id })

        val orderedLsw1 = orderedFloorStalls(lsw1, stalls.reversed())
        assertEquals(listOf("l1-drink", "l1-01"), orderedLsw1.map { it.id })
    }

    @Test
    fun filterSearchStallsSearchesAcrossCanteensFloorsAndDishes() {
        val canteens = listOf(cZhushan, cLsw)
        val floors = listOf(f1, f2, f3, lsw1)

        val dishHits = filterSearchStalls(canteens, floors, stalls, "糖醋里脊")
        assertEquals(listOf("2-1"), dishHits.map { it.stall.id })
        assertEquals("zhushan", dishHits.first().canteen?.id)
        assertEquals("2F", dishHits.first().floor.code)

        val lswHits = filterSearchStalls(canteens, floors, stalls, "水韵情澜")
        assertEquals(listOf("l1-drink"), lswHits.map { it.stall.id })
        assertEquals("lingshanwan", lswHits.first().canteen?.id)
        assertEquals("1F", lswHits.first().floor.code)

        val canteenNameHits = filterSearchStalls(canteens, floors, stalls, "灵山湾")
        assertEquals(listOf("l1-drink", "l1-01"), canteenNameHits.map { it.stall.id })

        assertTrue(filterSearchStalls(canteens, floors, stalls, "   ").isEmpty())
    }

    @Test
    fun blindBoxPoolSupportsCurrentFloorAllFloorsAndFavoritesOnly() {
        val zFloors = listOf(f1, f2, f3)
        val singleFloor = blindBoxPool(cZhushan, zFloors, f2, stalls, emptySet(), favoritesOnly = false, allFloors = false)
        assertEquals(listOf("2-self", "2-1", "2-19"), singleFloor.map { it.stall.id })

        val allFloors = blindBoxPool(cZhushan, zFloors, f2, stalls, emptySet(), favoritesOnly = false, allFloors = true)
        assertEquals(listOf("z-1-1", "2-self", "2-1", "2-19", "3-23"), allFloors.map { it.stall.id })

        val favAll = blindBoxPool(cZhushan, zFloors, f2, stalls, setOf("z-1-1", "2-closed", "3-23"), favoritesOnly = true, allFloors = true)
        assertEquals(listOf("z-1-1", "3-23"), favAll.map { it.stall.id })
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
    fun railSlideColorsLabelsAndShortNamesMatchPr96() {
        assertEquals(200f, computeRailSlidePx(canvasInnerWidthPx = 400f, colLeftInCanvasInnerPx = 142f, indexWidthPx = 58f, minSlidePx = 40f), 1e-4f)
        assertEquals(40f, computeRailSlidePx(canvasInnerWidthPx = 200f, colLeftInCanvasInnerPx = 140f, indexWidthPx = 58f, minSlidePx = 40f), 1e-4f)

        assertEquals(Color(0xFF0F6A82), categoryAccentColor("self"))
        assertEquals(Color(0xFFC44D25), categoryAccentColor("RICE"))
        assertEquals(Color(0xFFC44D25), categoryAccentColor("malatang"))
        assertEquals(Color(0xFFB45309), categoryAccentColor("noodle"))
        assertEquals(Color(0xFF7C3AED), categoryAccentColor("SNACK"))
        assertEquals(Color(0xFF1E7E5A), categoryAccentColor("halal"))
        assertEquals(Color(0xFFC9352B), categoryAccentColor("closed"))

        assertEquals("麻辣香锅", diningCategoryLabel("MALATANG"))
        assertEquals("小吃轻食", diningCategoryLabel("SNACK"))
        assertEquals("珠山", canteenShortName("珠山餐厅"))
        assertEquals("灵山湾", canteenShortName("灵山湾餐厅"))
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
