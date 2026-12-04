package com.upcpocket.app.data.classroom

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeClassroomCrossBuildingTest {
    @Test
    fun `free code in another known group matches directory globally`() {
        val query = FreeClassroomQuery(FreeClassroomCampus.TANGDAOWAN, LocalDate.of(2026, 10, 27))
        val body = """{"e":0,"d":{
            "listLh":[{"id":"全部"},{"id":"东楼"},{"id":"西楼"}],
            "js":{"西楼":[{"code":"E101"}]},
            "all":{"东楼":[{"code":"E101","name":"东101","num":"30","jxlm":"东楼","xqm":"唐岛湾校区"}],
                   "西楼":[{"code":"W101","name":"西101","num":"40","jxlm":"西楼","xqm":"唐岛湾校区"}]}
        }}"""
        val result = FreeClassroomProtocol.parse(body, query, Instant.parse("2026-10-27T06:00:00Z"))
        assertTrue(result.rooms.single { it.code == "E101" }.available)
        assertFalse(result.rooms.single { it.code == "W101" }.available)
        assertEquals(listOf("E101"), result.availableRooms.map { it.code })
    }
}
