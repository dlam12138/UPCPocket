package com.upcpocket.app.shiguang

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class ShiguangActivityFilterTest {
    private val now = Instant.parse("2026-11-13T00:00:00Z") // 08:00 in Shanghai

    @Test fun onlyCompleteEndedEventIntervalsAreHidden() {
        val items = listOf(
            activity("ended", "2026-11-12 14:00–16:00"),
            activity("sameDayEnd", "2026/11/13 06:00 至 07:59"),
            activity("atBoundary", "2026-11-13 07:00 至 08:00"),
            activity("future", "2026-11-13 08:00 - 10:00"),
            activity("singleStart", "2026-11-12 14:00"),
            activity("dateOnly", "2026-11-12"),
            activity("invalid", "2026-02-30 14:00 至 16:00"),
            activity("invalidEndDate", "2026-11-12 14:00 至 2026-02-30 16:00"),
            activity("nonLeapDay", "2025-02-29 14:00 至 16:00"),
            activity("nonLeapEndDate", "2026-11-12 14:00 至 2025-02-29 16:00"),
            activity("endBeforeStart", "2026-11-12 14:00 至 13:00"),
            activity("crossMidnightClockOnly", "2026-11-12 22:00 至 01:00"),
            activity("explicitCrossDay", "2026-11-11 23:00 至 2026-11-12 01:00"),
            activity("placeholder", "时间待定"),
            ShiguangActivity("signupOnly", ShiguangKind.ACTIVITY, "signup", mapOf("报名截止时间" to "2026-11-12 12:00")),
            ShiguangActivity("noTime", ShiguangKind.ACTIVITY, "missing"),
        )

        assertEquals(
            listOf("atBoundary", "future", "singleStart", "dateOnly", "invalid", "invalidEndDate", "nonLeapDay",
                "nonLeapEndDate", "endBeforeStart", "crossMidnightClockOnly", "placeholder", "signupOnly", "noTime"),
            ShiguangPage(1, 1, items).visibleActivities(ShiguangActivityFilter.ALL, hideEnded = true, now).map { it.id },
        )
    }

    @Test fun kindAndEndedFiltersComposeAndKeepUnknownTimes() {
        val items = listOf(
            activity("oldCampus", "2026-11-12 14:00 至 16:00"),
            activity("unknownCampus", "2026-11-12 14:00"),
            ShiguangActivity("practice", ShiguangKind.SOCIAL_PRACTICE, "practice", mapOf("活动时间" to "待通知")),
            ShiguangActivity("oldPractice", ShiguangKind.SOCIAL_PRACTICE, "old practice", mapOf("活动时间" to "2026年11月12日 14:00 到 16:00")),
        )
        val page = ShiguangPage(4, 4, items)

        assertEquals(listOf("unknownCampus"), page.visibleActivities(ShiguangActivityFilter.CAMPUS, true, now).map { it.id })
        assertEquals(listOf("practice"), page.visibleActivities(ShiguangActivityFilter.SOCIAL_PRACTICE, true, now).map { it.id })
        assertEquals(listOf("oldCampus", "unknownCampus"), page.visibleActivities(ShiguangActivityFilter.CAMPUS, false, now).map { it.id })
    }

    @Test fun supportsSecondsDateOnlyRangesSeparatorsAndExplicitStatus() {
        val items = listOf(
            activity("secondsEnded", "2026-11-12 14:00:00 至 2026-11-12 16:00:30"),
            activity("secondsFuture", "2026-11-13 08:00:00 - 10:00:00"),
            activity("dateRangeEnded", "2026-11-10 至 2026-11-12"),
            activity("dateRangeToday", "2026-11-10 至 2026-11-13"),
            activity("dateRangeReversed", "2026-11-12 至 2026-11-10"),
            activity("doubleDashEnded", "2026-11-12 14:00 -- 16:00"),
            activity("isoTEnded", "2026-11-12T14:00——16:00"),
            activity("chineseColonEnded", "2026-11-12 14：00 至 16：00"),
            activity("shortEndDateEnded", "2026-11-10 14:00 至 11-12 16:00"),
            activity("trailingNoteEnded", "2026-11-12 14:00 至 16:00 (线下)"),
            ShiguangActivity("statusEnded", ShiguangKind.ACTIVITY, "statusEnded", mapOf("活动状态" to "已结束")),
            ShiguangActivity("statusActivityEnded", ShiguangKind.ACTIVITY, "statusActivityEnded", mapOf("状态" to "活动已结束")),
            ShiguangActivity("signupEndedOnly", ShiguangKind.ACTIVITY, "signupEndedOnly", mapOf("活动状态" to "报名已结束")),
            ShiguangActivity("altKeyEnded", ShiguangKind.ACTIVITY, "altKeyEnded", mapOf("起止时间" to "2026-11-11 09:00 至 11:00")),
            ShiguangActivity("altEndKeyEnded", ShiguangKind.ACTIVITY, "altEndKeyEnded", mapOf("活动结束时间" to "2026-11-12 18:00:00")),
        )

        val result = ShiguangPage(1, 1, items).filterActivities(ShiguangActivityFilter.ALL, hideEnded = true, now)

        assertEquals(
            listOf("secondsFuture", "dateRangeToday", "dateRangeReversed", "signupEndedOnly"),
            result.visible.map { it.id },
        )
        assertEquals(15, result.kindMatchedCount)
        assertEquals(11, result.hiddenEndedCount)
    }

    private fun activity(id: String, eventTime: String) = ShiguangActivity(
        id = id,
        kind = ShiguangKind.ACTIVITY,
        title = id,
        fields = mapOf("活动时间" to eventTime),
    )
}
