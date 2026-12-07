package com.upcpocket.app.campusassistant

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPresentationTest {
    @Test fun sourceTimeUsesShanghaiAndTitlesAreReadable() {
        assertEquals("2026-12-07 21:15", formatInstant(Instant.parse("2026-12-07T13:15:00Z")))
        assertEquals("空闲教室", toolTitle("classroom.free"))
        assertEquals("当天课表", toolTitle("timetable.day"))
    }

    @Test fun externalLinksRequireExactKnownSources() {
        assertTrue("https://app.upc.edu.cn/freeclass/" in OFFICIAL_SOURCE_URLS)
        assertTrue("https://office.chaoxing.com/front/third/apps/seat/index?fidEnc=e32f8fbde51f9dba&mappId=4197453" in OFFICIAL_SOURCE_URLS)
        assertFalse("https://app.upc.edu.cn/freeclass/?redirect=https://example.org" in OFFICIAL_SOURCE_URLS)
        assertFalse("https://app.upc.edu.cn.example.org/freeclass/" in OFFICIAL_SOURCE_URLS)
    }
}
