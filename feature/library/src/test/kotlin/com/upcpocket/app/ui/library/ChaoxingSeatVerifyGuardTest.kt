package com.upcpocket.app.ui.library

import com.upcpocket.app.data.chaoxing.ChaoxingSeatKind
import com.upcpocket.app.data.chaoxing.ChaoxingSeatPlace
import com.upcpocket.app.data.chaoxing.ChaoxingSeatRoomDetail
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChaoxingSeatVerifyGuardTest {

    @Test
    fun `verify guard blocks native confirmation only when official config requires verification`() {
        val now = ZonedDateTime.parse("2026-12-01T08:00:00+08:00[Asia/Shanghai]")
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
        assertTrue(base.canConfirm(now))
        val verify = base.copy(detail = detail.copy(needVerify = true, verifyReason = "安全验证（易盾）"))
        assertFalse(verify.canConfirm(now))
        val unknownGuard = base.copy(detail = detail.copy(guardKnown = false, needVerify = false))
        assertTrue(unknownGuard.canConfirm(now))
    }
}
