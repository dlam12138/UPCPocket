package com.upcpocket.app.lostfound

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class LostFoundApiClientTest {

    @Test
    fun `rejects plaintext http outside explicit test flag`() {
        val caught = runCatching { LostFoundApiClient(baseUrl = "http://lostfound.upcpocket.cn") }
        assertTrue(caught.isFailure)
    }

    @Test
    fun `sends multipart pow headers manage token and parses structured error codes`() = runTest {
        var sawPoWChallenge = ""
        var sawPoWSolution = ""
        var sawMultipartPayload = ""
        var sawManageToken = ""

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val (code, jsonBody) = when (req.method) {
                        "POST" -> {
                            sawPoWChallenge = req.header("X-PoW-Challenge").orEmpty()
                            sawPoWSolution = req.header("X-PoW-Solution").orEmpty()
                            val buf = Buffer()
                            req.body?.writeTo(buf)
                            sawMultipartPayload = buf.readString(StandardCharsets.UTF_8)
                            201 to """
                                {"id":"11111111-1111-4111-8111-111111111111","status":"PENDING_REVIEW","createdAt":100,"expiresAt":200,"manageToken":"mtok","notice":"审核中"}
                            """.trimIndent()
                        }
                        "DELETE" -> {
                            sawManageToken = req.header("X-Manage-Token").orEmpty()
                            403 to """{"error":{"code":"INVALID_MANAGE_TOKEN","message":"凭证无效"},"retryAfterSeconds":30}"""
                        }
                        else -> 404 to """{"error":{"code":"POST_NOT_FOUND","message":"not found"}}"""
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("OK")
                        .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                },
            )
            .build()

        val base = "https://lostfound.upcpocket.cn"
        val api = LostFoundApiClient(baseUrl = base, client = client)
        val created = api.createPost(
            draft = LostFoundCreateDraft(
                type = LostFoundPostType.FOUND,
                campus = LostFoundCampus.GUZHENKOU,
                category = LostFoundCategory.KEYS,
                title = "捡到钥匙",
                location = "图书馆",
                pickupLocation = "一楼服务台",
                images = listOf(
                    CompressedUploadImage("1", byteArrayOf(1, 2, 3), "image/webp", "item_1.webp", 10, 10),
                ),
            ),
            challengeToken = "chal-tok",
            powSolution = "42",
        )
        assertTrue(created is LostFoundResult.Success)
        assertEquals("chal-tok", sawPoWChallenge)
        assertEquals("42", sawPoWSolution)
        assertTrue(sawMultipartPayload.contains("item_1.webp"))
        assertTrue(sawMultipartPayload.contains("一楼服务台"))

        val del = api.deletePost("11111111-1111-4111-8111-111111111111", "bad-tok")
        assertTrue(del is LostFoundResult.Failure)
        val fail = del as LostFoundResult.Failure
        assertEquals("bad-tok", sawManageToken)
        assertEquals(LostFoundErrorCode.INVALID_MANAGE_TOKEN, fail.code)
        assertEquals(30, fail.retryAfterSeconds)

        assertNull(api.resolveImageUrl("https://evil.example/x.jpg"))
        assertEquals("$base/api/v1/images/abc?size=thumb", api.resolveImageUrl("/api/v1/images/abc?size=thumb"))
    }
}
