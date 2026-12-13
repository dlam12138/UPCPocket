package com.upcpocket.app.ui.home

import com.upcpocket.app.data.prefs.PreferredCampus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeHeroPeriodTest {

    @Test
    fun `Shanghai greeting periods use the agreed four boundaries`() {
        assertEquals(HomeDayPeriod.NIGHT, homeDayPeriod(4))
        assertEquals(HomeDayPeriod.MORNING, homeDayPeriod(5))
        assertEquals(HomeDayPeriod.MORNING, homeDayPeriod(10))
        assertEquals(HomeDayPeriod.NOON, homeDayPeriod(11))
        assertEquals(HomeDayPeriod.NOON, homeDayPeriod(13))
        assertEquals(HomeDayPeriod.AFTERNOON, homeDayPeriod(14))
        assertEquals(HomeDayPeriod.AFTERNOON, homeDayPeriod(17))
        assertEquals(HomeDayPeriod.NIGHT, homeDayPeriod(18))
    }

    @Test
    fun `custom background and disabled preference both retreat the illustration`() {
        assertEquals(true, shouldShowHomeHeroIllustration(bannerEnabled = true, hasCustomBackground = false))
        assertEquals(false, shouldShowHomeHeroIllustration(bannerEnabled = true, hasCustomBackground = true))
        assertEquals(false, shouldShowHomeHeroIllustration(bannerEnabled = false, hasCustomBackground = false))
    }

    @Test
    fun `upc banner selects campus and day or night artwork`() {
        val evenDay = LocalDate.ofEpochDay(20_000)
        val oddDay = LocalDate.ofEpochDay(20_001)

        assertEquals(
            UpcBannerScene.TANGDAOWAN_DAY,
            selectUpcBannerScene(HomeDayPeriod.MORNING, PreferredCampus.TANGDAOWAN, oddDay),
        )
        assertEquals(
            UpcBannerScene.TANGDAOWAN_NIGHT,
            selectUpcBannerScene(HomeDayPeriod.NIGHT, PreferredCampus.TANGDAOWAN, oddDay),
        )
        assertEquals(
            UpcBannerScene.GUZHENKOU_DAY,
            selectUpcBannerScene(HomeDayPeriod.AFTERNOON, PreferredCampus.GUZHENKOU, evenDay),
        )
        assertEquals(
            UpcBannerScene.GUZHENKOU_NIGHT,
            selectUpcBannerScene(HomeDayPeriod.NIGHT, PreferredCampus.GUZHENKOU, evenDay),
        )
        assertEquals(
            UpcBannerScene.TANGDAOWAN_DAY,
            selectUpcBannerScene(HomeDayPeriod.NOON, PreferredCampus.ALL, evenDay),
        )
        assertEquals(
            UpcBannerScene.GUZHENKOU_NIGHT,
            selectUpcBannerScene(HomeDayPeriod.NIGHT, PreferredCampus.ALL, oddDay),
        )
        assertEquals(
            UpcBannerScene.entries.size,
            UpcBannerScene.entries.map { it.wideDrawableRes }.toSet().size,
        )
        UpcBannerScene.entries.forEach { scene ->
            assertEquals(true, scene.wideDrawableRes != scene.drawableRes)
        }
    }

    @Test
    fun `light-mode night banners keep tight bottom fade start to preserve text contrast`() {
        assertEquals(
            0.74f,
            bannerBottomFadeStart(isUpc = true, isNight = true, isDark = false, isTablet = false),
        )
        assertEquals(
            0.76f,
            bannerBottomFadeStart(isUpc = true, isNight = true, isDark = false, isTablet = true),
        )
        assertEquals(
            0.74f,
            bannerBottomFadeStart(isUpc = false, isNight = true, isDark = false, isTablet = false),
        )
        assertEquals(
            0.56f,
            bannerBottomFadeStart(isUpc = true, isNight = false, isDark = false, isTablet = false),
        )
        assertEquals(
            0.68f,
            bannerBottomFadeStart(isUpc = true, isNight = false, isDark = false, isTablet = true),
        )
        assertEquals(
            0.56f,
            bannerBottomFadeStart(isUpc = true, isNight = true, isDark = true, isTablet = false),
        )
        assertEquals(
            0.68f,
            bannerBottomFadeStart(isUpc = true, isNight = true, isDark = true, isTablet = true),
        )
    }
}
