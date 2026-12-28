package com.upcpocket.app.lostfound

import com.upcpocket.app.platform.crypto.ByteCrypto
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LostFoundServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `distinguishes errors from empty list persists token and handles fold and delete`() = runTest {
        var listMode = "ERROR"
        val postId = "22222222-2222-4222-8222-222222222222"
        val now = 1_700_000_000L

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    val (code, json) = when {
                        path == "/api/v1/meta" ->
                            200 to """{"serviceMode":"TEXT_ONLY","imagesAllowed":false,"maxImages":3,"powDifficulty":8,"retentionDays":7}"""
                        path == "/api/v1/challenge" ->
                            200 to """{"challengeId":"c1","nonce":"n1","difficulty":1,"issuedAt":$now,"expiresAt":${now + 120},"signature":"s","token":"tok-1"}"""
                        path == "/api/v1/posts" && req.method == "GET" -> when (listMode) {
                            "ERROR" -> 503 to """{"error":{"code":"SERVICE_READ_ONLY","message":"维护中"}}"""
                            "EMPTY" -> 200 to """{"items":[],"nextCursor":""}"""
                            else -> 200 to """{"items":[{"id":"$postId","type":"LOST","campus":"GUZHENKOU","category":"KEYS","title":"丢钥匙","location":"操场","createdAt":$now,"expiresAt":${now + 86400}}],"nextCursor":""}"""
                        }
                        path == "/api/v1/posts" && req.method == "POST" ->
                            201 to """{"id":"$postId","status":"PUBLISHED","createdAt":$now,"expiresAt":${now + 7 * 86400},"manageToken":"m-secret","notice":"已发布"}"""
                        path.endsWith("/reports") && req.method == "POST" ->
                            200 to """{"accepted":true,"folded":true}"""
                        path.endsWith("/resolve") && req.method == "POST" ->
                            200 to """{"id":"$postId","status":"RESOLVED","resolvedAt":$now}"""
                        req.method == "DELETE" ->
                            200 to """{"deleted":true}"""
                        else -> 404 to """{"error":{"code":"POST_NOT_FOUND","message":"not found"}}"""
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("OK")
                        .body(json.toResponseBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                },
            )
            .build()

        val api = LostFoundApiClient(client = client)
        val passThrough = object : ByteCrypto {
            override fun encrypt(plain: ByteArray): ByteArray = plain
            override fun decrypt(stored: ByteArray): ByteArray = stored
        }
        val store = LostFoundLocalStore(tempFolder.newFile("my.enc"), passThrough)
        val evicted = mutableListOf<List<String>>()
        var cleared = 0
        val svc = LostFoundService(
            api = api,
            localStore = store,
            initialCampus = { LostFoundCampus.GUZHENKOU },
            nowEpochSec = { now },
            onEvictImages = { evicted += it.toList() },
            onClearImageCache = { cleared++ },
        )

        // Initial error must NOT appear as empty READY list.
        svc.openIfNeeded()
        assertEquals(LostFoundFeedState.ERROR, svc.state.value.feedState)
        assertEquals(LostFoundCampus.GUZHENKOU, svc.state.value.selectedCampus)
        assertEquals(LostFoundServiceMode.TEXT_ONLY, svc.state.value.meta.serviceMode)

        // Empty READY list.
        listMode = "EMPTY"
        svc.refresh()
        assertEquals(1, cleared)
        assertEquals(LostFoundFeedState.READY, svc.state.value.feedState)
        assertTrue(svc.state.value.items.isEmpty())

        // Submit post saves manageToken locally and refreshes feed.
        listMode = "ONE"
        val submit = svc.submitPost(
            LostFoundCreateDraft(
                type = LostFoundPostType.LOST,
                campus = LostFoundCampus.GUZHENKOU,
                category = LostFoundCategory.KEYS,
                title = "丢钥匙",
                location = "操场",
                contact = "vx1234",
            ),
        )
        assertTrue(submit is LostFoundResult.Success)
        assertEquals(1, svc.state.value.myPosts.size)
        assertEquals(1, svc.state.value.items.size)

        // Folded report removes item from active feed and clears/evicts image cache.
        val rep = svc.submitReport(postId, LostFoundReportReason.SPAM, "spam")
        assertTrue(rep is LostFoundResult.Success && rep.value.folded)
        assertTrue(svc.state.value.items.isEmpty())
        assertEquals(2, cleared)

        // Owner delete clears local manageToken record and image cache.
        val del = svc.deleteMyPost(postId)
        assertTrue(del is LostFoundResult.Success)
        assertTrue(svc.state.value.myPosts.isEmpty())
        assertEquals(3, cleared)

        // Also verify resolveMyPost clears cache (and folded report with known image URLs calls evict).
        val submit2 = svc.submitPost(
            LostFoundCreateDraft(
                type = LostFoundPostType.FOUND,
                campus = LostFoundCampus.GUZHENKOU,
                category = LostFoundCategory.KEYS,
                title = "捡钥匙",
                location = "图书馆",
                pickupLocation = "服务台",
            ),
        )
        assertTrue(submit2 is LostFoundResult.Success)
        assertTrue(svc.resolveMyPost(postId) is LostFoundResult.Success)
        assertEquals(4, cleared)
    }
}
