package com.upcpocket.app.ui.library

import com.upcpocket.app.data.chaoxing.ChaoxingSeatKind
import com.upcpocket.app.data.chaoxing.ChaoxingSeatPlace
import com.upcpocket.app.data.chaoxing.ChaoxingSeatRoom
import com.upcpocket.app.data.chaoxing.ChaoxingSeatRoomDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChaoxingSeatUiStateTest {

    @Test
    fun closedSeatApplicationsDoNotExposeEntryUrls(): Unit { assertEquals("about:blank", ChaoxingSeatKind.SEAT.officialUrl); assertEquals("about:blank", ChaoxingSeatKind.SEATENGINE.officialUrl) }

    @Test
    fun `closing seat map keeps campus and date selection`() {
        val room = ChaoxingSeatRoom(
            id = 12814,
            name = "求是图书馆-二楼-阶梯学习区",
            floor = "二楼",
            capacity = 30,
            usedCount = 8,
            startMinute = 8 * 60,
            endMinute = 22 * 60,
        )
        val opened = ChaoxingSeatUiState(
            kind = ChaoxingSeatKind.SEATENGINE,
            selectedDate = "2026-11-05",
            rooms = listOf(room),
            detail = ChaoxingSeatRoomDetail(
                roomId = 12814,
                name = room.name,
                capacity = 30,
                startMinute = room.startMinute,
                endMinute = room.endMinute,
                timeUnit = 30,
                places = emptyList(),
            ),
            selectedStart = 9 * 60,
            usedSeats = setOf("001", "002"),
        )

        val closed = opened.afterCloseRoom()

        assertNull(closed.detail)
        assertNull(closed.selectedStart)
        assertEquals(emptySet<String>(), closed.usedSeats)
        assertFalse(closed.usedSeatsLoaded)
        org.junit.Assert.assertNull(closed.selectedEnd)
        assertEquals(ChaoxingSeatKind.SEATENGINE, closed.kind)
        assertEquals("2026-11-05", closed.selectedDate)
    }

    @Test
    fun `verify guard blocks native confirmation when official config requires verification`() {
        val now = java.time.ZonedDateTime.parse("2026-12-01T08:00:00+08:00[Asia/Shanghai]")
        val detail = ChaoxingSeatRoomDetail(
            roomId = 8548,
            name = "东区图书馆-三楼-A区",
            capacity = 2,
            timeUnit = 30,
            startMinute = 8 * 60,
            endMinute = 21 * 60 + 30,
            places = listOf(
                ChaoxingSeatPlace("001", 0f, 0f, 40f, 24f, 0f),
                ChaoxingSeatPlace("002", 40f, 0f, 40f, 24f, 0f),
            ),
            seatRulesKnown = true,
            minDurationMinutes = 30,
            maxDurationMinutes = 240,
            guardKnown = true,
        )
        val base = ChaoxingSeatUiState(
            kind = ChaoxingSeatKind.SEAT,
            dates = listOf("2026-12-01"),
            selectedDate = "2026-12-01",
            detail = detail,
            selectedStart = 8 * 60 + 30,
            selectedEnd = 9 * 60,
            usedSeatsLoaded = true,
            selectedSeat = "001",
            hiddenLoaded = true,
        )
        // 官方预判“不需要安全验证”：允许原生提交（零安全验证预约）。
        assertTrue(base.canConfirm(now))
        // 官方预判“需要安全验证”：不提供原生提交，页面改为引导到学校页面完成验证并预约。
        val verify = base.copy(detail = detail.copy(needVerify = true, verifyReason = "安全验证（易盾）"))
        assertFalse(verify.canConfirm(now))
    }
}
