package com.upcpocket.app.data.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class PowerCampusEntriesTest {
    @Test
    fun `both campuses use distinct school hosts`() {
        assertTrue(PowerCampusEntries.TANGDAOWAN_URL.startsWith("http://dfcz.upc.edu.cn/"))
        assertTrue(PowerCampusEntries.GUZHENKOU_URL.startsWith("http://shny.upc.edu.cn/"))
    }

    @Test
    fun `guzhenkou template has no personal input`() {
        assertTrue(PowerCampusEntries.GUZHENKOU_URL.endsWith("?openId="))
        assertFalse(PowerCampusEntries.GUZHENKOU_URL.contains("token="))
    }

    @Test
    fun `only nonempty ASCII letters and digits produce the fixed school URL`() {
        assertEquals("http://shny.upc.edu.cn/ydd/sydxPay/payMobile?openId=12345678", PowerCampusEntries.guzhenkouUrl("12345678"))
        assertEquals("http://shny.upc.edu.cn/ydd/sydxPay/payMobile?openId=bz99999999", PowerCampusEntries.guzhenkouUrl("bz99999999"))
        listOf("", "123", "ABC", " ", "12&x=3", "１２３").forEach { assertNull(PowerCampusEntries.guzhenkouUrl(it)) }
    }
}
