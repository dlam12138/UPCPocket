package com.upcpocket.app.ui.home

import java.time.LocalDate
import java.time.Month
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHeroPoemTest {

    @Test
    fun `gregorian and solar term festivals match expected dates`() {
        assertEquals(listOf(HomeHeroFestival.NEW_YEAR_DAY), homeHeroFestivals(LocalDate.of(2026, 1, 1)))
        assertEquals(listOf(HomeHeroFestival.LABOR_DAY), homeHeroFestivals(LocalDate.of(2026, 5, 1)))
        assertEquals(listOf(HomeHeroFestival.YOUTH_DAY), homeHeroFestivals(LocalDate.of(2026, 5, 4)))
        assertEquals(listOf(HomeHeroFestival.TEACHERS_DAY), homeHeroFestivals(LocalDate.of(2026, 9, 10)))
        assertEquals(listOf(HomeHeroFestival.NATIONAL_DAY), homeHeroFestivals(LocalDate.of(2026, 10, 1)))

        assertEquals(listOf(HomeHeroFestival.QINGMING), homeHeroFestivals(LocalDate.of(2024, 4, 4)))
        assertEquals(listOf(HomeHeroFestival.QINGMING), homeHeroFestivals(LocalDate.of(2025, 4, 4)))
        assertEquals(listOf(HomeHeroFestival.QINGMING), homeHeroFestivals(LocalDate.of(2026, 4, 5)))

        assertEquals(listOf(HomeHeroFestival.WINTER_SOLSTICE), homeHeroFestivals(LocalDate.of(2024, 12, 21)))
        assertEquals(listOf(HomeHeroFestival.WINTER_SOLSTICE), homeHeroFestivals(LocalDate.of(2025, 12, 21)))
        assertEquals(listOf(HomeHeroFestival.WINTER_SOLSTICE), homeHeroFestivals(LocalDate.of(2026, 12, 22)))
    }

    @Test
    fun `lunar festivals including leap month year and 29-day Chuxi match expected dates`() {
        // 2024: 腊月三十除夕
        assertEquals(listOf(HomeHeroFestival.CHUXI), homeHeroFestivals(LocalDate.of(2024, 2, 9)))
        assertEquals(listOf(HomeHeroFestival.SPRING_FESTIVAL), homeHeroFestivals(LocalDate.of(2024, 2, 10)))
        assertEquals(listOf(HomeHeroFestival.MID_AUTUMN), homeHeroFestivals(LocalDate.of(2024, 9, 17)))

        // 2025: 腊月廿九除夕、闰六月后的七夕与中秋
        assertEquals(listOf(HomeHeroFestival.CHUXI), homeHeroFestivals(LocalDate.of(2025, 1, 28)))
        assertEquals(listOf(HomeHeroFestival.SPRING_FESTIVAL), homeHeroFestivals(LocalDate.of(2025, 1, 29)))
        assertEquals(listOf(HomeHeroFestival.LANTERN_FESTIVAL), homeHeroFestivals(LocalDate.of(2025, 2, 12)))
        assertEquals(listOf(HomeHeroFestival.DRAGON_BOAT), homeHeroFestivals(LocalDate.of(2025, 5, 31)))
        assertEquals(listOf(HomeHeroFestival.QIXI), homeHeroFestivals(LocalDate.of(2025, 8, 29)))
        assertEquals(listOf(HomeHeroFestival.MID_AUTUMN), homeHeroFestivals(LocalDate.of(2025, 10, 6)))
        assertEquals(listOf(HomeHeroFestival.DOUBLE_NINTH), homeHeroFestivals(LocalDate.of(2025, 10, 29)))

        // 2026
        assertEquals(listOf(HomeHeroFestival.LABA), homeHeroFestivals(LocalDate.of(2026, 1, 26)))
        assertEquals(listOf(HomeHeroFestival.CHUXI), homeHeroFestivals(LocalDate.of(2026, 2, 16)))
        assertEquals(listOf(HomeHeroFestival.SPRING_FESTIVAL), homeHeroFestivals(LocalDate.of(2026, 2, 17)))
        assertEquals(listOf(HomeHeroFestival.LANTERN_FESTIVAL), homeHeroFestivals(LocalDate.of(2026, 3, 3)))
        assertEquals(listOf(HomeHeroFestival.DRAGON_BOAT), homeHeroFestivals(LocalDate.of(2026, 6, 19)))
        assertEquals(listOf(HomeHeroFestival.QIXI), homeHeroFestivals(LocalDate.of(2026, 8, 19)))
        assertEquals(listOf(HomeHeroFestival.MID_AUTUMN), homeHeroFestivals(LocalDate.of(2026, 9, 25)))
        assertEquals(listOf(HomeHeroFestival.DOUBLE_NINTH), homeHeroFestivals(LocalDate.of(2026, 10, 18)))
    }

    @Test
    fun `overlapping Mid-Autumn and National Day returns both festival pools`() {
        val overlap = LocalDate.of(2020, 10, 1)
        assertEquals(
            listOf(HomeHeroFestival.MID_AUTUMN, HomeHeroFestival.NATIONAL_DAY),
            homeHeroFestivals(overlap),
        )
        val expectedPoems = HomeHeroFestival.MID_AUTUMN.poems + HomeHeroFestival.NATIONAL_DAY.poems
        repeat(10) { seed ->
            val poem = selectHomeHeroPoem(overlap, HomeDayPeriod.NIGHT, Random(seed))
            assertTrue(poem in expectedPoems)
        }
    }

    @Test
    fun `festival days always select corresponding festival poem`() {
        val springFestival = LocalDate.of(2026, 2, 17)
        repeat(12) { seed ->
            val poem = selectHomeHeroPoem(springFestival, HomeDayPeriod.MORNING, Random(seed))
            assertTrue(poem in HomeHeroFestival.SPRING_FESTIVAL.poems)
        }
    }

    @Test
    fun `regular days select varied non-blank random poems`() {
        val regularDay = LocalDate.of(2026, 12, 1)
        assertTrue(homeHeroFestivals(regularDay).isEmpty())

        val picked = (0 until 20)
            .map { seed -> selectHomeHeroPoem(regularDay, HomeDayPeriod.NIGHT, Random(seed)) }
            .toSet()
        assertTrue(picked.all { it.isNotBlank() })
        assertTrue(picked.size > 1)
    }

    @Test
    fun `all poem pools are non-blank and have no duplicates`() {
        HomeHeroFestival.entries.forEach { festival ->
            assertTrue(festival.poems.isNotEmpty())
            assertTrue(festival.poems.all { it.isNotBlank() })
            assertEquals(festival.poems.size, festival.poems.distinct().size)
        }
        val allRegular = allRegularHeroPoems()
        assertTrue(allRegular.isNotEmpty())
        assertTrue(allRegular.all { it.isNotBlank() })
        assertEquals(allRegular.size, allRegular.distinct().size)

        val regularPoems = HomeDayPeriod.entries.flatMap { period ->
            (0 until 300).map { seed ->
                selectHomeHeroPoem(LocalDate.of(2026, 12, 1), period, Random(seed))
            }
        }
        assertTrue(regularPoems.all { it.isNotBlank() })
    }

    @Test
    fun `months map to expected meteorological seasons`() {
        val expected = mapOf(
            Month.JANUARY to HomeHeroSeason.WINTER,
            Month.FEBRUARY to HomeHeroSeason.WINTER,
            Month.MARCH to HomeHeroSeason.SPRING,
            Month.APRIL to HomeHeroSeason.SPRING,
            Month.MAY to HomeHeroSeason.SPRING,
            Month.JUNE to HomeHeroSeason.SUMMER,
            Month.JULY to HomeHeroSeason.SUMMER,
            Month.AUGUST to HomeHeroSeason.SUMMER,
            Month.SEPTEMBER to HomeHeroSeason.AUTUMN,
            Month.OCTOBER to HomeHeroSeason.AUTUMN,
            Month.NOVEMBER to HomeHeroSeason.AUTUMN,
            Month.DECEMBER to HomeHeroSeason.WINTER,
        )
        expected.forEach { (month, season) ->
            assertEquals(season, homeHeroSeason(LocalDate.of(2026, month, 10)))
        }
    }

    @Test
    fun `seasonal poems appear more frequently during their matching season`() {
        val winterDay = LocalDate.of(2026, 12, 6)
        val summerDay = LocalDate.of(2026, 7, 15)
        val winterPoems = seasonHeroPoems(HomeHeroSeason.WINTER).toSet()
        val summerPoems = seasonHeroPoems(HomeHeroSeason.SUMMER).toSet()

        val winterSamples = (0 until 1000).map { seed ->
            selectHomeHeroPoem(winterDay, HomeDayPeriod.AFTERNOON, Random(seed))
        }
        val summerSamples = (0 until 1000).map { seed ->
            selectHomeHeroPoem(summerDay, HomeDayPeriod.AFTERNOON, Random(seed))
        }

        val winterInWinter = winterSamples.count { it in winterPoems }
        val winterInSummer = summerSamples.count { it in winterPoems }
        val summerInSummer = summerSamples.count { it in summerPoems }
        val summerInWinter = winterSamples.count { it in summerPoems }

        assertTrue("Expected winter poems more frequent in winter ($winterInWinter vs $winterInSummer)", winterInWinter > winterInSummer * 2)
        assertTrue("Expected summer poems more frequent in summer ($summerInSummer vs $summerInWinter)", summerInSummer > summerInWinter * 2)
    }
}
