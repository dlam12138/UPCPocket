package com.upcpocket.app.serviceportal

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
class ServicePortalHttpTest {
    @Test fun closedPublicReadNeverInvokesInterceptors() = runBlocking {
        var calls = 0
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { calls++; error("must not send") }.build()
        val failure = runCatching { ServicePortalApi(client).catalog(null) }.exceptionOrNull()
        assertEquals(ServicePortalFailure.ACCESS_DENIED, (failure as ServicePortalException).reason)
        assertEquals(0, calls)
    }
}
