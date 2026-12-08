package com.upcpocket.app.data.cardhistory

import org.junit.Assert.*
import org.junit.Test

class CardHistoryClientTest {
    @Test fun closedLoginNeverReadsCredentialsOrStartsHttp() = kotlinx.coroutines.runBlocking {
        var authentications = 0
        var requests = 0
        val account = com.upcpocket.app.data.ecard.FakeAccountIdentity().also { it.bind() }
        val client = CardHistoryClient(account, CardHistoryAuthenticator { authentications++; "synthetic" },
            okhttp3.OkHttpClient.Builder().addInterceptor { requests++; error("no network") }.build())
        val error = runCatching { client.login() }.exceptionOrNull()
        assertEquals(CardHistoryFailure.ACCESS_DENIED, (error as CardHistoryException).reason)
        assertEquals(0, authentications)
        assertEquals(0, requests)
        assertFalse(client.hasSession())
    }

    @Test fun closedInteractiveEntryNeverInvokesInjectedBridge() = kotlinx.coroutines.runBlocking {
        var callbacks = 0
        val bridge = object : CardHistoryInteractiveAuthenticator {
            override val entryUrl: String get() { callbacks++; return "https://example.invalid/login" }
            override fun inspectNavigation(url: String, method: String, isMainFrame: Boolean): CardHistoryWebNavigation {
                callbacks++; return CardHistoryWebNavigation.Allow
            }
            override suspend fun completeResult(identity: com.upcpocket.app.account.api.SchoolStudentIdentity, resultUrl: String): String {
                callbacks++; return "synthetic"
            }
        }
        val account = com.upcpocket.app.data.ecard.FakeAccountIdentity().also { it.bind() }
        val client = CardHistoryClient(account, CardHistoryAuthenticator { error("must not authenticate") }, interactiveAuthenticator = bridge)
        assertEquals(CardHistoryFailure.ACCESS_DENIED, (runCatching { client.beginInteractiveLogin() }.exceptionOrNull() as CardHistoryException).reason)
        assertEquals(CardHistoryWebNavigation.Block, client.inspectInteractiveNavigation("https://example.invalid", "GET", true))
        assertEquals(CardHistoryFailure.ACCESS_DENIED, (runCatching { client.completeInteractiveLogin(1, "https://example.invalid/callback") }.exceptionOrNull() as CardHistoryException).reason)
        assertEquals(0, callbacks)
        assertTrue(client.invalidateForAccountChange())
        assertFalse(client.hasSession())
    }
}
