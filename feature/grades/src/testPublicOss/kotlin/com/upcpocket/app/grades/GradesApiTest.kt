package com.upcpocket.app.grades

import com.upcpocket.app.upcauth.UpcAuthCookie
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class GradesApiTest {
    @Test fun indexAndTermAreDeniedBeforeTransport() = runTest {
        var calls = 0
        val api = GradesApi(object : GradesHttpTransport {
            override suspend fun execute(request: GradesHttpRequest): GradesHttpResponse {
                calls++
                error("Public build must not reach transport")
            }
        })
        val cookies = listOf(UpcAuthCookie("session", "synthetic"))
        try { api.getIndex(cookies); fail("must deny index") }
        catch (failure: GradesRemoteException) { assertEquals(GradesRemoteFailure.ACCESS_DENIED, failure.failure) }
        try { api.getTerm(cookies, GradesTerm("2026", "1")); fail("must deny term") }
        catch (failure: GradesRemoteException) { assertEquals(GradesRemoteFailure.ACCESS_DENIED, failure.failure) }
        assertEquals(0, calls)
    }
}
