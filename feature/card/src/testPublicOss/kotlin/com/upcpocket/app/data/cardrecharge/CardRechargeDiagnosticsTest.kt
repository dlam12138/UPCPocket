package com.upcpocket.app.data.cardrecharge

import org.junit.Assert.*
import org.junit.Test

class CardRechargeDiagnosticsTest {
    @Test fun closedTransportDoesNotConsumeTokenOrRunInterceptors() {
        var requests = 0
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { requests++; error("must not send") }.build()
        val error = assertThrows(RechargeFailure::class.java) { RechargeHttpTransport(client).request("https://example.invalid", null, "synthetic") }
        assertEquals("CLOSED_SOURCE", error.stage)
        assertEquals(0, requests)
    }
}
