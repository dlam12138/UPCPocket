package com.upcpocket.app.dining

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiningApiClientTest {

    private fun fakeClient(handler: (okhttp3.Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String, etag: String? = null): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .apply { if (etag != null) header("ETag", etag) }
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    @Test
    fun catalogSupportsEtagAnd304AndRejectsForeignImagePaths() = runTest {
        val seenIfNoneMatch = mutableListOf<String?>()
        val api = DiningApiClient(
            baseUrl = "https://dining.upcpocket.cn",
            client = fakeClient { req ->
                seenIfNoneMatch += req.header("If-None-Match")
                if (req.header("If-None-Match") == "\"v1\"") {
                    jsonResponse(req, 304, "")
                } else {
                    jsonResponse(req, 200, """{"version":"v1","campuses":[],"canteens":[],"floors":[],"stalls":[]}""", etag = "\"v1\"")
                }
            },
        )
        val first = api.fetchCatalog()
        assertTrue(first is DiningCatalogResult.Updated)
        val second = api.fetchCatalog("\"v1\"")
        assertTrue(second is DiningCatalogResult.NotModified)
        assertEquals(listOf(null, "\"v1\""), seenIfNoneMatch)

        assertEquals("https://dining.upcpocket.cn/api/v1/catalog/photos/abc", api.resolveMediaUrl("/api/v1/catalog/photos/abc"))
        assertNull(api.resolveMediaUrl("https://evil.example/x.jpg"))
    }

    @Test
    fun parsesFixedErrorEnvelope() = runTest {
        val api = DiningApiClient(
            baseUrl = "https://dining.upcpocket.cn",
            client = fakeClient { req ->
                jsonResponse(req, 429, """{"error":{"code":"SMTP_QUOTA_EXCEEDED","message":"cap"},"retryAfterSeconds":60}""")
            },
        )
        val res = api.sendCode("a@s.upc.edu.cn", DiningOTPPurpose.REGISTER, "tok", "sol")
        assertTrue(res is DiningResult.Failure)
        val err = (res as DiningResult.Failure).error
        assertEquals("SMTP_QUOTA_EXCEEDED", err.code)
        assertEquals(60, err.retryAfterSeconds)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCleartextBaseUrlByDefault() {
        DiningApiClient(baseUrl = "http://dining.upcpocket.cn")
    }
}
