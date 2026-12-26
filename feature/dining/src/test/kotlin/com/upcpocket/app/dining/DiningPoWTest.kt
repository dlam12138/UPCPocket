package com.upcpocket.app.dining

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiningPoWTest {

    @Test
    fun solvesAndVerifiesLeadingZeroBits() = runTest {
        val token = "test-dining-challenge-token"
        val sol = solveDiningPoW(token, difficulty = 8)
        assertTrue(verifyDiningPoWWork(token, sol, 8))
        assertFalse(verifyDiningPoWWork(token, "wrong-$sol", 16))
    }
}
