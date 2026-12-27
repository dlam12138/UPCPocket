package com.upcpocket.app.communityauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityPoWTest {

    @Test
    fun solvedNonceSatisfiesDifficultyBits() = runTest {
        val token = "test-challenge-token-abc"
        val difficulty = 10
        val solution = solveCommunityPoW(token, difficulty)
        assertTrue(verifyCommunityPoWWork(token, solution, difficulty))
        assertFalse(verifyCommunityPoWWork(token, "not-matching", 24))
    }

    @Test
    fun countLeadingZeroBitsMatchesExpected() {
        assertEquals(0, countLeadingZeroBits(byteArrayOf(0x80.toByte())))
        assertEquals(7, countLeadingZeroBits(byteArrayOf(0x01.toByte())))
        assertEquals(8, countLeadingZeroBits(byteArrayOf(0x00, 0x80.toByte())))
        assertEquals(12, countLeadingZeroBits(byteArrayOf(0x00, 0x0F)))
    }
}
