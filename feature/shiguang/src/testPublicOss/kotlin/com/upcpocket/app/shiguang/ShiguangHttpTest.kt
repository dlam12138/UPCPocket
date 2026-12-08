package com.upcpocket.app.shiguang

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
class ShiguangHttpTest {
    @Test fun closedHttpNeverInvokesInterceptors() = runBlocking {
        var calls = 0
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { calls++; error("must not send") }.build()
        val failure = runCatching { ShiguangApi(client).summary(ShiguangSession(emptyList(), true)) }.exceptionOrNull()
        assertEquals(ShiguangFailure.ACCESS_DENIED, (failure as ShiguangException).reason)
        assertEquals(0, calls)
    }
}
