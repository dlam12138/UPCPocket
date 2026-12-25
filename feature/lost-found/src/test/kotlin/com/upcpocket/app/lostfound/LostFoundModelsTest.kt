package com.upcpocket.app.lostfound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LostFoundModelsTest {

    @Test
    fun `lost post requires contact`() {
        val err = validateCreateDraft(
            LostFoundCreateDraft(
                type = LostFoundPostType.LOST,
                campus = LostFoundCampus.TANGDAOWAN,
                category = LostFoundCategory.CAMPUS_CARD,
                title = "丢失校园卡",
                location = "南教 101",
                pickupLocation = "服务台",
            ),
        )
        assertNotNull(err)
    }

    @Test
    fun `found post allows pickupLocation without contact`() {
        val err = validateCreateDraft(
            LostFoundCreateDraft(
                type = LostFoundPostType.FOUND,
                campus = LostFoundCampus.GUZHENKOU,
                category = LostFoundCategory.KEYS,
                title = "捡到一串钥匙",
                location = "图书馆门口",
                pickupLocation = "图书馆二楼服务台",
            ),
        )
        assertNull(err)
    }

    @Test
    fun `found post rejects missing both contact and pickupLocation`() {
        val err = validateCreateDraft(
            LostFoundCreateDraft(
                type = LostFoundPostType.FOUND,
                campus = LostFoundCampus.GUZHENKOU,
                category = LostFoundCategory.OTHER,
                title = "捡到水杯",
                location = "食堂门口",
            ),
        )
        assertNotNull(err)
    }

    @Test
    fun `chinese rune bounds and control characters are enforced`() {
        assertNull(
            validateCreateDraft(
                LostFoundCreateDraft(
                    type = LostFoundPostType.LOST,
                    campus = LostFoundCampus.TANGDAOWAN,
                    category = LostFoundCategory.BOOKS,
                    title = "卡".repeat(60),
                    location = "操场",
                    contact = "vx1234",
                ),
            ),
        )
        assertNotNull(
            validateCreateDraft(
                LostFoundCreateDraft(
                    type = LostFoundPostType.LOST,
                    campus = LostFoundCampus.TANGDAOWAN,
                    category = LostFoundCategory.BOOKS,
                    title = "卡".repeat(61),
                    location = "操场",
                    contact = "vx1234",
                ),
            ),
        )
        assertNotNull(
            validateCreateDraft(
                LostFoundCreateDraft(
                    type = LostFoundPostType.LOST,
                    campus = LostFoundCampus.TANGDAOWAN,
                    category = LostFoundCategory.KEYS,
                    title = "钥匙\n换行",
                    location = "宿舍",
                    contact = "vx1234",
                ),
            ),
        )
    }

    @Test
    fun `remaining days formatting covers days hours and expired`() {
        val now = 1_700_000_000L
        assertEquals("已过期", formatRemainingDays(now, now))
        assertEquals("剩 5 小时", formatRemainingDays(now + 5 * 3600L, now))
        assertEquals("剩 7 天", formatRemainingDays(now + 7 * 86400L, now))
    }
}
