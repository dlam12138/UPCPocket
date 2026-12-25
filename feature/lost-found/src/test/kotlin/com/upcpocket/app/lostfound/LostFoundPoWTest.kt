package com.upcpocket.app.lostfound

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LostFoundPoWTest {

    @Test
    fun `leading zero bit mask checks exact boundaries`() {
        assertTrue(hasLeadingZeroBits(byteArrayOf(0x00, 0x7F.toByte()), 9))
        assertFalse(hasLeadingZeroBits(byteArrayOf(0x00, 0x80.toByte()), 9))
        assertTrue(hasLeadingZeroBits(byteArrayOf(0x00, 0x00, 0x0F), 20))
        assertFalse(hasLeadingZeroBits(byteArrayOf(0x00, 0x00, 0x10), 20))
    }

    @Test
    fun `solvePoW produces valid solution verified by SHA-256`() = runTest {
        val token = "eyJjIjoiMTIzIn0.abcdef"
        val sol = solvePoW(token, difficulty = 10)
        assertTrue(verifyPoWWork(token, sol, 10))
        assertFalse(verifyPoWWork(token, "wrong-$sol", 12))
    }
}
