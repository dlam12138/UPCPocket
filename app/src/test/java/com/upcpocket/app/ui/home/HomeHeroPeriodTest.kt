package com.upcpocket.app.ui.home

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
}
