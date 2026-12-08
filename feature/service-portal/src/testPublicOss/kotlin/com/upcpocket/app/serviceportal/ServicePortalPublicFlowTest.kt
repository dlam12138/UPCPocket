package com.upcpocket.app.serviceportal

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class ServicePortalPublicFlowTest {
    @Test fun closedPublicCatalogNeverCallsInjectedClient() = runBlocking {
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { requests++; error("must not send") }.build()
        val error = runCatching { ServicePortalApi(client).catalog(null) }.exceptionOrNull()
        assertEquals(ServicePortalFailure.ACCESS_DENIED, (error as ServicePortalException).reason)
        assertEquals(0, requests)
    }

    @Test fun typedLocalCatalogSearchHandlesUnicodeWhitespace() {
        val item = ServicePortalItem(0, 7L, "a b c d e f g h", "i j k l m n o", ServicePortalAccess.GUIDE_ONLY, null, false)
        val catalog = ServicePortalCatalog(listOf(item), 0, ServicePortalScope.PUBLIC)
        val terms = "abcdefghijklmno".map { it.toString() }
        val separators = listOf(
            " ", "\t\t", "\n", "\r\n", "\u0085", "\u00a0", "\u1680",
            "\u2000", "\u200a", "\u2028", "\u2029", "\u202f", "\u205f", "\u3000",
        )
        val keyword = buildString {
            terms.forEachIndexed { index, term -> append(term); separators.getOrNull(index)?.let(::append) }
        }
        val page = ServicePortalProtocol.search(catalog, keyword, 1)
        assertEquals(1, page.total)
        assertEquals(listOf(item), page.items)
        assertTrue(page.completeForPage)
        assertTrue(page.completeForScope)
        assertEquals("a", ServicePortalProtocol.normalizeSearchKeyword("\u0085a\u3000"))
    }
}
