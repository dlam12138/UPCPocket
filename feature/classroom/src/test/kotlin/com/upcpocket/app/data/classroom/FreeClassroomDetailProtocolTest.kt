package com.upcpocket.app.data.classroom

import java.io.IOException
import java.net.URLDecoder
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeClassroomDetailProtocolTest {

    @Test
    fun `form encodes room code and iso date without credentials`() {
        val form = FreeClassroomDetailProtocol.formBody("DL101", LocalDate.of(2026, 12, 7))
        val fields = form.split('&').map { field ->
            field.split('=', limit = 2).map { URLDecoder.decode(it, "UTF-8") }
        }
        assertEquals(listOf("code", "DL101"), fields[0])
        assertEquals(listOf("date", "2026-12-07"), fields[1])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blank room code is rejected`() {
        FreeClassroomDetailProtocol.formBody("   ", LocalDate.of(2026, 12, 7))
    }

    @Test
    fun `parses requested day slots and spanning courses from kclist`() {
        val schedule = FreeClassroomDetailProtocol.parse(
            body = SAMPLE_WEEK_RESPONSE,
            roomCode = "DL101",
            date = LocalDate.of(2026, 12, 7), // weekdays[1] -> kclist["2"]
        )
        assertEquals("DL101", schedule.roomCode)
        assertEquals(LocalDate.of(2026, 12, 7), schedule.date)
        assertEquals("12.06-12.12 第14周", schedule.weekLabel)
        assertEquals(13, schedule.slots.size)
        assertTrue(schedule.slots[0].occupied)
        assertEquals("合成课程A", schedule.slots[0].label)
        assertTrue(schedule.slots[1].occupied)
        assertEquals("合成课程A", schedule.slots[1].label)
        assertFalse(schedule.slots[2].occupied)
        assertNull(schedule.slots[2].label)
        assertTrue(schedule.slots[9].occupied)
        assertEquals("借用", schedule.slots[9].label)
        assertTrue(schedule.slots[11].occupied)
        assertFalse(schedule.slots[12].occupied)
        assertEquals(
            listOf(
                FreeClassroomDayCourse(listOf(1, 2), "合成课程A"),
                FreeClassroomDayCourse(listOf(10, 11, 12), "借用"),
            ),
            schedule.courses,
        )
    }

    @Test
    fun `parses valid empty day with all thirteen periods free`() {
        val schedule = FreeClassroomDetailProtocol.parse(
            body = SAMPLE_WEEK_RESPONSE,
            roomCode = "DL101",
            date = LocalDate.of(2026, 12, 11), // weekdays[5] -> kclist["6"]
        )
        assertEquals(13, schedule.slots.size)
        assertTrue(schedule.slots.none { it.occupied })
        assertTrue(schedule.courses.isEmpty())
    }

    @Test
    fun `falls back to order and totalLength when lessArr is omitted`() {
        val body = """{
            "e":0,"m":"操作成功","d":{
                "weekdays":$SAMPLE_WEEKDAYS,
                "kclist":{"1":{
                    "c_1":{"name":"合成课程B","order":1,"totalLength":3},
                    "c_4":[],"c_5":[],"c_6":[],"c_7":[],"c_8":[],"c_9":[],"c_10":[],"c_11":[],"c_12":[],"c_13":[]
                }}
            }
        }"""
        val schedule = FreeClassroomDetailProtocol.parse(body, "DL101", LocalDate.of(2026, 12, 6))
        assertEquals(listOf(1, 2, 3), schedule.courses.single().periods)
        assertTrue(schedule.slots.take(3).all { it.occupied })
        assertTrue(schedule.slots.drop(3).none { it.occupied })
    }

    @Test
    fun `rejects business error, missing date, incomplete day, or html`() {
        assertThrowsIo {
            FreeClassroomDetailProtocol.parse("""{"e":1,"m":"失败","d":{}}""", "DL101", LocalDate.of(2026, 12, 7))
        }
        assertThrowsIo {
            FreeClassroomDetailProtocol.parse(SAMPLE_WEEK_RESPONSE, "DL101", LocalDate.of(2026, 12, 20))
        }
        assertThrowsIo {
            FreeClassroomDetailProtocol.parse(
                """{"e":0,"d":{"weekdays":$SAMPLE_WEEKDAYS,"kclist":{"1":{"c_1":[]}}}}""",
                "DL101",
                LocalDate.of(2026, 12, 6),
            )
        }
        assertThrowsIo {
            FreeClassroomDetailProtocol.parse("<html><title>登录</title></html>", "DL101", LocalDate.of(2026, 12, 7))
        }
    }

    @Test
    fun `rejects malformed occupied slots instead of displaying them as free`() {
        val invalidSlots = listOf(
            """{}""",
            """{"lessArr":[5]}""",
            """{"name":"合成课程B"}""",
            """{"name":"合成课程B","lessArr":[5,null]}""",
        )
        invalidSlots.forEach { slot ->
            assertThrowsIo {
                FreeClassroomDetailProtocol.parse(
                    SAMPLE_WEEK_RESPONSE.replace("\"c_5\":[]", "\"c_5\":$slot"),
                    "DL101",
                    LocalDate.of(2026, 12, 7),
                )
            }
        }
    }

    @Test
    fun `rejects malformed weekday slots without shifting the kclist index`() {
        assertThrowsIo {
            FreeClassroomDetailProtocol.parse(
                SAMPLE_WEEK_RESPONSE.replace("\"2026-12-06\"", "null"),
                "DL101",
                LocalDate.of(2026, 12, 8),
            )
        }
        assertThrowsIo {
            FreeClassroomDetailProtocol.parse(
                SAMPLE_WEEK_RESPONSE.replace("\"2026-12-08\"", "\"2026-12-07\""),
                "DL101",
                LocalDate.of(2026, 12, 7),
            )
        }
    }

    private fun assertThrowsIo(block: () -> Unit) {
        try {
            block()
        } catch (_: IOException) {
            return
        }
        error("应抛出 IOException")
    }

    companion object {
        private const val SAMPLE_WEEKDAYS =
            """["2026-12-06","2026-12-07","2026-12-08","2026-12-09","2026-12-10","2026-12-11","2026-12-12"]"""

        private val SAMPLE_WEEK_RESPONSE = """{
            "e":0,"m":"操作成功","d":{
                "weekdays":$SAMPLE_WEEKDAYS,
                "dateInfo":{"name":"12.06-12.12 第14周","date":"2026-12-07"},
                "kclist":{
                    "2":{
                        "c_1":{"name":"合成课程A","order":1,"lessArr":[1,2],"totalLength":2},
                        "c_3":[],"c_4":[],"c_5":[],"c_6":[],"c_7":[],"c_8":[],"c_9":[],
                        "c_10":{"name":"借用","order":10,"lessArr":[10,11,12],"totalLength":3},
                        "c_13":[]
                    },
                    "6":{
                        "c_1":[],"c_2":[],"c_3":[],"c_4":[],"c_5":[],"c_6":[],"c_7":[],"c_8":[],"c_9":[],"c_10":[],"c_11":[],"c_12":[],"c_13":[]
                    }
                }
            }
        }"""
    }
}
