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
        assertEquals(setOf("https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm", "https://www.upc.edu.cn/"), OFFICIAL_SOURCE_URLS)
        assertFalse("https://www.upc.edu.cn/?redirect=https://example.org" in OFFICIAL_SOURCE_URLS)
        assertFalse("https://www.upc.edu.cn.example.org/" in OFFICIAL_SOURCE_URLS)
    }
}
