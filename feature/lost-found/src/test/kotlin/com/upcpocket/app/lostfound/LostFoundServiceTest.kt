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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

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
        val store = LostFoundLocalStore(tempFolder.newFolder("lf-service").resolve("my.enc"), passThrough)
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
        assertTrue(submit is LostFoundSubmitOutcome.PublishedAndSaved)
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
        assertTrue(submit2 is LostFoundSubmitOutcome.PublishedAndSaved)
        assertTrue(svc.resolveMyPost(postId) is LostFoundResult.Success)
        assertEquals(4, cleared)
    }

    @Test
    fun `reports credential save failure result unknown and unreadable storage honestly`() = runTest {
        val postId = "33333333-3333-4333-8333-333333333333"
        val now = 1_700_000_000L
        var challengeIOFail = false
        var createMode = "OK"

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    if (path == "/api/v1/challenge" && challengeIOFail) {
                        throw IOException("offline before submit")
                    }
                    if (path == "/api/v1/posts" && req.method == "POST" && createMode == "IO_FAIL") {
                        throw IOException("dropped during submit")
                    }
                    val (code, json) = when {
                        path == "/api/v1/meta" ->
                            200 to """{"serviceMode":"NORMAL","imagesAllowed":true,"maxImages":3,"powDifficulty":8,"retentionDays":7}"""
                        path == "/api/v1/challenge" ->
                            200 to """{"challengeId":"c1","nonce":"n1","difficulty":1,"issuedAt":$now,"expiresAt":${now + 120},"signature":"s","token":"tok-1"}"""
                        path == "/api/v1/posts" && req.method == "GET" ->
                            200 to """{"items":[],"nextCursor":""}"""
                        path == "/api/v1/posts" && req.method == "POST" && createMode == "HTTP_504" ->
                            504 to ""
                        path == "/api/v1/posts" && req.method == "POST" ->
                            201 to """{"id":"$postId","status":"PUBLISHED","createdAt":$now,"expiresAt":${now + 7 * 86400},"manageToken":"m-secret","notice":"已发布"}"""
                        path == "/api/v1/my-posts/status" ->
                            200 to """{"items":[{"id":"$postId","status":"PUBLISHED","expiresAt":${now + 7 * 86400},"reportCount":0}]}"""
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

        var failEncrypt = true
        var failDecrypt = false
        val crypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray): ByteArray {
                if (failEncrypt) throw IllegalStateException("encrypt down")
                return plain
            }
            override fun decrypt(stored: ByteArray): ByteArray {
                if (failDecrypt) throw IllegalStateException("decrypt down")
                return stored
            }
        }
        val file = tempFolder.newFolder("lf-s08").resolve("my.enc")
        val store = LostFoundLocalStore(file, crypto)
        val svc = LostFoundService(
            api = LostFoundApiClient(client = client),
            localStore = store,
            nowEpochSec = { now },
        )
        val draft = LostFoundCreateDraft(
            type = LostFoundPostType.LOST,
            campus = LostFoundCampus.TANGDAOWAN,
            category = LostFoundCategory.KEYS,
            title = "测试钥匙",
            location = "教学楼",
            contact = "vx9999",
        )

        // 1. Challenge IO failure stays Rejected(NETWORK_ERROR).
        challengeIOFail = true
        val chFail = svc.submitPost(draft)
        assertTrue(chFail is LostFoundSubmitOutcome.Rejected)
        assertEquals(LostFoundErrorCode.NETWORK_ERROR, (chFail as LostFoundSubmitOutcome.Rejected).code)
        challengeIOFail = false

        // 2. POST IO failure and HTTP 504 yield ResultUnknown.
        createMode = "IO_FAIL"
        assertTrue(svc.submitPost(draft) is LostFoundSubmitOutcome.ResultUnknown)
        createMode = "HTTP_504"
        assertTrue(svc.submitPost(draft) is LostFoundSubmitOutcome.ResultUnknown)
        createMode = "OK"

        // 3. Encryption failure on save yields PublishedCredentialSaveFailed and keeps record in memory.
        val saveFail = svc.submitPost(draft)
        assertTrue(saveFail is LostFoundSubmitOutcome.PublishedCredentialSaveFailed)
        assertTrue(postId in svc.state.value.unsavedMyPostIds)
        assertEquals(1, svc.state.value.myPosts.size)
        assertFalse(file.exists())

        // Retry persist succeeds once encryption recovers.
        failEncrypt = false
        assertTrue(svc.retryPersistUnsavedPosts())
        assertTrue(svc.state.value.unsavedMyPostIds.isEmpty())
        assertTrue(file.isFile)

        // 4. Unreadable storage on openIfNeeded marks localStoreUnreadable instead of pretending empty.
        failDecrypt = true
        val svc2 = LostFoundService(
            api = LostFoundApiClient(client = client),
            localStore = LostFoundLocalStore(file, crypto),
            nowEpochSec = { now },
        )
        svc2.openIfNeeded()
        assertTrue(svc2.state.value.localStoreUnreadable)
        assertNotNull(svc2.state.value.localStoreError)
        assertTrue(file.isFile)

        // retryLoadMyPosts recovers intact record once decrypt works again.
        failDecrypt = false
        assertTrue(svc2.retryLoadMyPosts())
        assertFalse(svc2.state.value.localStoreUnreadable)
        assertEquals(1, svc2.state.value.myPosts.size)
    }
}
