package com.upcpocket.app.directory

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectoryDataTest {
    private val directory = DirectoryData.parse(File("src/main/assets/campus_directory.json").readText())

    @Test
    fun syntheticSearchKeepsCrossFieldAndRankOrder() {
        val data = DirectoryData.parse("""{
          "units":[{"id":"u","name":"合成单位","college":false,"aliases":["北楼"]}],
          "offices":[
            {"id":"cross","unitId":"u","name":"服务窗口","category":"服务","address":"A-07","campus":"tdw"},
            {"id":"exact","unitId":"u","name":"北楼07","category":"服务","campus":"tdw"},
            {"id":"other","unitId":"u","name":"窗口","category":"服务","address":"A-07","campus":"gzk"}
          ]
        }""")
        assertEquals(listOf("exact", "cross"), data.search("北楼 ０７", DirectoryCampus.TANGDAOWAN).mapNotNull { it.office?.id })
        assertEquals("cross", data.search("ａ０７", DirectoryCampus.TANGDAOWAN).single().office?.id)
        assertTrue(data.search("北楼 南", null).isEmpty())
        assertNull(data.search("北楼", DirectoryCampus.TANGDAOWAN).first().office)
        assertTrue(data.search("", null).isEmpty())
    }

    @Test
    fun collegeAliasReturnsTheUnitBeforeRelatedOffices() {
        val results = directory.search("机电", DirectoryCampus.GUZHENKOU)

        assertEquals("机电工程学院", results.first().unit.name)
        assertNull(results.first().office)
        assertTrue(results.any { it.office?.address == "惟真楼403" })
        assertTrue(directory.search("机电", DirectoryCampus.TANGDAOWAN).isEmpty())
        assertEquals("computing", directory.search("青岛软件学院", null).first().unit.id)
        assertEquals("computing", directory.search("计算机科学与技术学院", null).first().unit.id)
    }

    @Test
    fun searchCombinesOfficeFieldsAndNormalizesPhoneFormatting() {
        val studentRecords = directory.search("学籍", DirectoryCampus.TANGDAOWAN).first().office!!
        val finance = directory.search("０５３２ ８６９８１６００", null).single().office!!
        val chemistry = directory.search("化工 644", DirectoryCampus.GUZHENKOU).single().office!!

        assertEquals("academic-affairs", studentRecords.unitId)
        assertEquals("行政办公楼206", finance.address)
        assertEquals("admin", finance.mapTarget?.placeId)
        assertEquals("惟实楼644", chemistry.address)
        assertTrue(chemistry.phones.isEmpty())
        assertNull(chemistry.mapTarget)
    }

    @Test
    fun campusesKeepTheirOwnWindowsAndNeverTreatMissingDetailsAsPlaceholders() {
        val westAid = directory.offices("student-affairs", DirectoryCampus.GUZHENKOU)
            .single { it.name == "学生资助中心" }
        val employment = directory.offices("employment", DirectoryCampus.GUZHENKOU).single()

        assertEquals("西区", westAid.region)
        assertEquals("osm-w1510504265", westAid.mapTarget?.placeId)
        assertEquals("", employment.address)
        assertNull(employment.mapTarget)
        assertEquals(setOf("0532-86981075", "0532-86981076"), employment.phones.map { it.number }.toSet())
        assertTrue(directory.search("86981060", null).isEmpty())
        assertFalse(directory.units(null, colleges = true).any { it.id == "physical-education" })
        assertTrue(directory.units(null, colleges = false).any { it.id == "physical-education" })
    }

    @Test
    fun logisticsDutyRoomsMergeDuplicatesAndSupportTheThirdCampus() {
        val apartment = directory.search("10号公寓", DirectoryCampus.TANGDAOWAN).single().office!!
        val apartmentLabelsByNumber = apartment.phones.associate { it.number to it.label }
        assertEquals("1号公寓", apartmentLabelsByNumber["0532-86981722"])
        assertEquals("2号公寓", apartmentLabelsByNumber["0532-86981723"])
        assertEquals("3号公寓", apartmentLabelsByNumber["0532-86981724"])
        assertEquals("10号公寓", apartmentLabelsByNumber["0532-86981741"])
        assertTrue(directory.search("86981714", null).isEmpty())
        assertEquals(1, directory.search("86981234", null).size)
        assertEquals(1, directory.search("86981828", null).size)
        assertTrue(directory.search("公寓值班", DirectoryCampus.TANGDAOWAN).any { it.office?.name == "公寓值班室" })

        val west = directory.search("86981420", DirectoryCampus.GUZHENKOU).single().office!!
        val westService = west.phones.single { it.number == "0532-86981420" }
        assertEquals("西区", west.region)
        assertTrue(westService.label.contains("24 小时后勤服务"))
        assertTrue(directory.search("86181420", null).isEmpty())
        assertTrue(west.phones.none { it.number in setOf("0532-86981410", "0532-86981412") })

        val dongying = directory.offices("logistics", DirectoryCampus.DONGYING).single()
        assertEquals("东营科教园区后勤与供暖", dongying.name)
        assertEquals(
            mapOf("0546-8392686" to "暖气维修", "0546-8392644" to "校园维修"),
            dongying.phones.associate { it.number to it.label },
        )
        assertTrue(directory.units(DirectoryCampus.DONGYING, colleges = true).isEmpty())
        assertFalse(directory.units(DirectoryCampus.DONGYING, colleges = false).isEmpty())
        assertTrue(directory.offices("logistics", DirectoryCampus.TANGDAOWAN).none { it.campus == DirectoryCampus.DONGYING })
    }

    @Test
    fun psychologyBookingUsesOneNumberAndShowsEachCampusAddress() {
        val tangdaowan = directory.search("86981525", DirectoryCampus.TANGDAOWAN).single().office!!
        val guzhenkou = directory.search("86981525", DirectoryCampus.GUZHENKOU).single().office!!

        assertEquals("校医院楼三楼学工部333-9室", tangdaowan.address)
        assertEquals("大学生活动中心三楼309室", guzhenkou.address)
        assertEquals("西区", guzhenkou.region)
        for (office in listOf(tangdaowan, guzhenkou)) {
            assertEquals(DirectoryPhone("0532-86981525", "心理咨询预约"), office.phones.single())
            assertTrue(office.duties.contains("08:00–12:00、14:00–18:00、19:00–21:00"))
            assertFalse(office.duties.contains("24 小时"))
        }
    }

    @Test
    fun hospitalListsSeparateEmergencyAndClinicContacts() {
        val emergency = directory.offices("hospital", DirectoryCampus.TANGDAOWAN).single()
        val clinic = directory.offices("hospital", DirectoryCampus.GUZHENKOU).single()

        assertEquals(DirectoryPhone("0532-86981760", "急诊"), emergency.phones.single())
        assertEquals("古镇口医务室", clinic.name)
        assertEquals(DirectoryPhone("0532-86189120", "医务室"), clinic.phones.single())
    }
}
