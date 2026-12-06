package com.upcpocket.app.data.power

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GuzhenkouElectricityProtocolTest {

    @Test
    fun `parses buildings list from school json`() {
        val raw = """
            {
              "errcode": "0",
              "errmsg": "无错误",
              "value": [
                {"buildingName": "1号楼", "buildingId": "20260803162305105456"},
                {"buildingName": "2号楼", "buildingId": "20260803162357435404"}
              ]
            }
        """.trimIndent()

        val buildings = GuzhenkouElectricityProtocol.parseBuildings(raw)
        assertEquals(2, buildings.size)
        assertEquals("20260803162305105456", buildings[0].id)
        assertEquals("1号楼", buildings[0].name)
        assertEquals("2号楼", buildings[1].name)
    }

    @Test
    fun `parses floors and rooms with numeric floor request body`() {
        val floorsRaw = """
            {"errcode":"0","errmsg":"无错误","value":[{"floorName":"1层","floor":1},{"floorName":"2层","floor":2}]}
        """.trimIndent()
        val floors = GuzhenkouElectricityProtocol.parseFloors(floorsRaw)
        assertEquals(listOf(
            GuzhenkouElectricityProtocol.Floor("1", "1层"),
            GuzhenkouElectricityProtocol.Floor("2", "2层"),
        ), floors)

        val roomsReq = GuzhenkouElectricityProtocol.roomsRequestBody("b1", "1")
        assertEquals("""{"buildingId":"b1","floor":1,"area":""}""", roomsReq)

        val roomsRaw = """
            {"errcode":"0","errmsg":"无错误","value":[{"roomNumber":"1-101","roomId":"r101"}]}
        """.trimIndent()
        val rooms = GuzhenkouElectricityProtocol.parseRooms(roomsRaw)
        assertEquals(listOf(GuzhenkouElectricityProtocol.Room("r101", "1-101")), rooms)
    }

    @Test
    fun `parses negative surplus and combines give electric accurately`() {
        val raw = """
            {
              "errcode": "0",
              "errmsg": "无错误",
              "value": [
                {
                  "collectTime": "2026-12-06 10:15:00",
                  "amountOfArrears": 13.26,
                  "surplusElectric": -24.12,
                  "equipmentInfoId": "172.31.67.70#00042",
                  "surplusGiveElectric": 0.0,
                  "totalElectric": 153.02
                }
              ]
            }
        """.trimIndent()

        val readings = GuzhenkouElectricityProtocol.parseElectricInfo(raw)
        assertEquals(1, readings.size)
        val first = readings.single()
        assertEquals("-24.12", first.totalSurplusText)
        assertEquals(BigDecimal("13.26"), first.arrearsYuan)
        assertEquals("2026-12-06 10:15:00", first.collectTime)
    }

    @Test
    fun `combines surplusElectric and surplusGiveElectric without floating error`() {
        val raw = """
            {
              "errcode": "0",
              "value": [
                {
                  "surplusElectric": 12.10,
                  "surplusGiveElectric": 5.25,
                  "collectTime": "2026-12-06 10:15:00"
                }
              ]
            }
        """.trimIndent()

        val reading = GuzhenkouElectricityProtocol.parseElectricInfo(raw).single()
        assertEquals("17.35", reading.totalSurplusText)
    }

    @Test
    fun `rejects non-success errcode and empty room electric list`() {
        val failed = """{"errcode":"-1","errmsg":"系统忙","value":[]}"""
        assertThrows(GuzhenkouElectricityProtocol.ProtocolException::class.java) {
            GuzhenkouElectricityProtocol.parseElectricInfo(failed)
        }

        val empty = """{"errcode":"0","errmsg":"无错误","value":[]}"""
        assertThrows(GuzhenkouElectricityProtocol.ProtocolException::class.java) {
            GuzhenkouElectricityProtocol.parseElectricInfo(empty)
        }
    }
}
