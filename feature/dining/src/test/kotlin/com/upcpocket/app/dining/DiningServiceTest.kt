package com.upcpocket.app.dining

import com.upcpocket.app.communityauth.CommunityAuthApiClient
import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.communityauth.CommunityAuthStore
import com.upcpocket.app.communityauth.CommunitySavedSession
import com.upcpocket.app.communityauth.CommunityUser
import com.upcpocket.app.platform.crypto.ByteCrypto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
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
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DiningServiceTest {

    private val fakeCrypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray): ByteArray = plain
        override fun decrypt(stored: ByteArray): ByteArray = stored
    }

    private fun jsonResp(req: okhttp3.Request, code: Int, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    @Test
    fun offlineFailureRetainsCachedCatalogAndZeroRatingsStayHonest() = runTest {
        val dir = Files.createTempDirectory("dining-svc-test").toFile()
        try {
            val cache = DiningCatalogCacheStore(File(dir, "catalog.json"))
            val snap = DiningCatalogSnapshot(
                version = "v1",
                floors = listOf(DiningFloor("zhushan-2f", "zhushan", "2F", "珠山 2F")),
                stalls = listOf(DiningStall("zhushan-2-1", "zhushan-2f", shortName = "小碗菜", reviewCount = 0, avgScore = null)),
            )
            cache.save(DiningCatalogCacheEntry(etag = "\"v1\"", snapshot = snap, cachedAtMs = 1L))

            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                jsonResp(chain.request(), 503, """{"error":{"code":"SERVICE_READ_ONLY","message":"维护"}}""")
            }).build()
            val svc = DiningService(
                api = DiningApiClient(client = client),
                communityAuth = CommunityAuthRepository(
                    api = CommunityAuthApiClient(client = client),
                    store = CommunityAuthStore(File(dir, "sess.enc"), fakeCrypto),
                ),
                favoritesStore = DiningFavoritesStore(File(dir, "fav.json")),
                catalogCacheStore = cache,
            )

            svc.activate()
            val st = svc.state.value
            assertTrue(st.isUsingCachedCatalog)
            assertEquals("服务当前处于只读维护状态", st.errorMessage)
            assertEquals(1, st.catalog?.stalls?.size)
            assertNull(st.catalog?.stalls?.first()?.avgScore)

            svc.toggleFavorite("zhushan-2-1")
            assertTrue("zhushan-2-1" in svc.state.value.favoriteStallIds)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sharedLogoutRejectsLateReviewsAndKeepsGuestFavoritesSeparate() = runTest {
        val dir = Files.createTempDirectory("dining-session").toFile()
        val release = CountDownLatch(1)
        try {
            val started = CompletableDeferred<Unit>()
            val mutations = AtomicInteger()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/me/favorites") -> jsonResp(req, 200, """{"stallIds":["account"]}""")
                    path.contains("/me/favorites/") -> {
                        mutations.incrementAndGet()
                        jsonResp(req, 200, "{}")
                    }
                    path.endsWith("/me/reviews") -> {
                        started.complete(Unit)
                        check(release.await(10, TimeUnit.SECONDS))
                        jsonResp(req, 200, """{"items":[{"id":"old","stallId":"a","tasteScore":4,"valueScore":4,"speedScore":4,"overallScore":4.0,"content":"old"}]}""")
                    }
                    else -> jsonResp(req, 503, "{}")
                }
            }.build()
            val store = CommunityAuthStore(File(dir, "sess.enc"), fakeCrypto)
            store.save(CommunitySavedSession("test", Long.MAX_VALUE, CommunityUser("a", "a")))
            val auth = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)
            val guest = DiningFavoritesStore(File(dir, "guest.json"))
            guest.save(setOf("guest"))
            val svc = DiningService(DiningApiClient(client = client), auth, guest, DiningCatalogCacheStore(File(dir, "catalog.json")))
            svc.activate()
            assertEquals(setOf("account"), svc.state.value.favoriteStallIds)
            assertEquals(setOf("guest"), guest.load())
            assertEquals(0, mutations.get())
            val old = auth.session
            val job = launch { svc.loadMyReviews() }
            started.await()
            auth.onSessionInvalidated(old)
            release.countDown()
            job.join()
            svc.toggleFavorite("late", old)
            assertEquals(setOf("guest"), svc.state.value.favoriteStallIds)
            assertTrue(svc.state.value.myReviews.isEmpty())
            assertTrue(!svc.state.value.myReviewsLoading)
        } finally {
            release.countDown()
            dir.deleteRecursively()
        }
    }

    @Test
    fun imageEvictionHooksFireOnDeleteEditFoldLogoutAndForceRefresh() = runTest {
        val dir = Files.createTempDirectory("dining-evict").toFile()
        try {
            val evicted = mutableListOf<List<String>>()
            var clears = 0
            val revJson = """{"id":"rev-1","stallId":"s1","userId":"u1","authorNickname":"a","tasteScore":5,"valueScore":5,"speedScore":5,"overallScore":5.0,"content":"不错很好吃呀","isMine":true,"images":[{"id":"img-1","thumbUrl":"/api/v1/review-images/1?size=thumb","fullUrl":"/api/v1/review-images/1"},{"id":"img-2","thumbUrl":"/api/v1/review-images/2?size=thumb","fullUrl":"/api/v1/review-images/2"}]}"""
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/me/reviews") -> jsonResp(req, 200, """{"items":[$revJson],"nextCursor":""}""")
                    path == "/api/v1/reviews/rev-1" && req.method == "PUT" ->
                        jsonResp(req, 200, """{"review":$revJson,"stallSummary":{"id":"s1","reviewCount":1},"message":"ok"}""")
                    path == "/api/v1/reviews/rev-1" && req.method == "DELETE" ->
                        jsonResp(req, 200, """{"deleted":true,"stallSummary":{"id":"s1","reviewCount":0}}""")
                    path == "/api/v1/reviews/rev-1/reports" ->
                        jsonResp(req, 200, """{"accepted":true,"folded":true}""")
                    path.endsWith("/stalls/s1") -> jsonResp(req, 200, """{"id":"s1","shortName":"s1"}""")
                    path.endsWith("/stalls/s1/reviews") -> jsonResp(req, 200, """{"items":[$revJson],"nextCursor":""}""")
                    path.endsWith("/me/favorites") -> jsonResp(req, 200, """{"stallIds":[]}""")
                    path.endsWith("/catalog") -> jsonResp(req, 200, """{"version":"v1","floors":[],"stalls":[]}""")
                    path.endsWith("/meta") -> jsonResp(req, 200, """{"serviceMode":"NORMAL","maxImages":3}""")
                    path.endsWith("/auth/me") -> jsonResp(req, 200, """{"id":"u1","nickname":"a","status":"ACTIVE"}""")
                    else -> jsonResp(req, 404, "{}")
                }
            }.build()
            val store = CommunityAuthStore(File(dir, "sess.enc"), fakeCrypto)
            store.save(CommunitySavedSession("tok-1", Long.MAX_VALUE, CommunityUser("u1", "a")))
            val auth = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)
            val svc = DiningService(
                api = DiningApiClient(client = client),
                communityAuth = auth,
                favoritesStore = DiningFavoritesStore(File(dir, "guest.json")),
                catalogCacheStore = DiningCatalogCacheStore(File(dir, "catalog.json")),
                onEvictImages = { evicted += it.toList() },
                onClearReviewImages = { clears++ },
            )
            svc.activate()
            svc.loadMyReviews()

            // Edit drops img-2 -> evicts img-2 thumb + full.
            val editRes = svc.submitReview(
                stallId = "s1",
                editingReviewId = "rev-1",
                draft = DiningReviewDraft(
                    tasteScore = 5, valueScore = 5, speedScore = 5,
                    content = "不错很好吃呀",
                    keepImageIds = listOf("img-1"),
                ),
                images = emptyList(),
            )
            assertTrue(editRes is DiningResult.Success)
            assertEquals(
                listOf("/api/v1/review-images/2?size=thumb", "/api/v1/review-images/2"),
                evicted.last(),
            )

            // Folded report evicts known URLs for rev-1.
            val repRes = svc.reportReview("rev-1", DiningReportReason.PRIVACY, "leak")
            assertTrue(repRes is DiningResult.Success && repRes.value.folded)
            assertTrue(evicted.last().contains("/api/v1/review-images/1"))

            // Delete evicts known URLs for rev-1.
            val delRes = svc.deleteReview("rev-1", "s1")
            assertTrue(delRes is DiningResult.Success)
            assertTrue(evicted.last().contains("/api/v1/review-images/1"))

            // Force refresh clears review images.
            val clearsBeforeRefresh = clears
            svc.activate(forceRefresh = true)
            assertTrue(clears > clearsBeforeRefresh)

            // Session invalidation clears review images.
            val clearsBeforeLogout = clears
            auth.onSessionInvalidated(auth.session)
            assertTrue(clears > clearsBeforeLogout)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rapidOpenStallDiscardsStaleDetailAndReviews() = runTest {
        val dir = Files.createTempDirectory("dining-rapid-open").toFile()
        val releaseS1 = CountDownLatch(1)
        val s1Started = CompletableDeferred<Unit>()
        try {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/stalls/s1") -> {
                        s1Started.complete(Unit)
                        check(releaseS1.await(10, TimeUnit.SECONDS))
                        jsonResp(req, 200, """{"id":"s1","shortName":"旧档口"}""")
                    }
                    path.endsWith("/stalls/s1/reviews") ->
                        jsonResp(req, 200, """{"items":[{"id":"r-old","stallId":"s1","tasteScore":1,"valueScore":1,"speedScore":1,"overallScore":1.0,"content":"stale review"}],"nextCursor":""}""")
                    path.endsWith("/stalls/s2") ->
                        jsonResp(req, 200, """{"id":"s2","shortName":"新档口"}""")
                    path.endsWith("/stalls/s2/reviews") ->
                        jsonResp(req, 200, """{"items":[{"id":"r-new","stallId":"s2","tasteScore":5,"valueScore":5,"speedScore":5,"overallScore":5.0,"content":"fresh review"}],"nextCursor":""}""")
                    else -> jsonResp(req, 404, "{}")
                }
            }.build()
            val svc = DiningService(
                api = DiningApiClient(client = client),
                communityAuth = CommunityAuthRepository(
                    api = CommunityAuthApiClient(client = client),
                    store = CommunityAuthStore(File(dir, "sess.enc"), fakeCrypto),
                ),
                favoritesStore = DiningFavoritesStore(File(dir, "fav.json")),
                catalogCacheStore = DiningCatalogCacheStore(File(dir, "catalog.json")),
            )

            val job1 = launch { svc.openStall("s1") }
            s1Started.await()
            val job2 = launch { svc.openStall("s2") }
            job2.join()
            releaseS1.countDown()
            job1.join()

            val st = svc.state.value
            assertEquals("s2", st.activeStallId)
            assertEquals("s2", st.activeDetail?.id)
            assertEquals(listOf("r-new"), st.reviews.map { it.id })
        } finally {
            releaseS1.countDown()
            dir.deleteRecursively()
        }
    }

    @Test
    fun selectCanteenSwitchesCanteenAndFloorAndClearsActiveStall() = runTest {
        val dir = Files.createTempDirectory("dining-canteen-switch").toFile()
        try {
            val catalogJson = """
                {
                  "version": "2",
                  "campuses": [{"id": "GUZHENKOU", "name": "古镇口校区", "sortOrder": 1, "enabled": true}],
                  "canteens": [
                    {"id": "zhushan", "campusId": "GUZHENKOU", "name": "珠山餐厅", "sortOrder": 1, "enabled": true},
                    {"id": "lingshanwan", "campusId": "GUZHENKOU", "name": "灵山湾餐厅", "sortOrder": 2, "enabled": true}
                  ],
                  "floors": [
                    {"id": "zhushan-2f", "canteenId": "zhushan", "code": "2F", "title": "珠山 2F", "topType": "self", "sortOrder": 2, "enabled": true},
                    {"id": "zhushan-1f", "canteenId": "zhushan", "code": "1F", "title": "珠山 1F", "topType": "row5", "sortOrder": 1, "enabled": true},
                    {"id": "lingshanwan-1f", "canteenId": "lingshanwan", "code": "1F", "title": "灵山湾 1F", "topType": "none", "sortOrder": 1, "enabled": true}
                  ],
                  "stalls": [
                    {"id": "zhushan-1-1", "floorId": "zhushan-1f", "code": "1-1", "shortName": "快餐", "category": "RICE", "status": "OPEN"}
                  ]
                }
            """.trimIndent()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                when {
                    req.url.encodedPath.endsWith("/catalog") -> jsonResp(req, 200, catalogJson)
                    req.url.encodedPath.endsWith("/meta") -> jsonResp(req, 200, """{"serviceMode":"NORMAL"}""")
                    req.url.encodedPath.endsWith("/stalls/zhushan-1-1") -> jsonResp(req, 200, """{"id":"zhushan-1-1","shortName":"快餐"}""")
                    req.url.encodedPath.endsWith("/stalls/zhushan-1-1/reviews") -> jsonResp(req, 200, """{"items":[],"nextCursor":""}""")
                    else -> jsonResp(req, 404, "{}")
                }
            }.build()
            val svc = DiningService(
                api = DiningApiClient(client = client),
                communityAuth = CommunityAuthRepository(
                    api = CommunityAuthApiClient(client = client),
                    store = CommunityAuthStore(File(dir, "sess.enc"), fakeCrypto),
                ),
                favoritesStore = DiningFavoritesStore(File(dir, "fav.json")),
                catalogCacheStore = DiningCatalogCacheStore(File(dir, "catalog.json")),
            )
            svc.activate()
            assertEquals("zhushan", svc.state.value.selectedCanteenId)
            assertEquals("zhushan-1f", svc.state.value.selectedFloorId)

            svc.openStall("zhushan-1-1")
            assertEquals("zhushan-1-1", svc.state.value.activeStallId)

            svc.selectCanteen("lingshanwan")
            assertEquals("lingshanwan", svc.state.value.selectedCanteenId)
            assertEquals("lingshanwan-1f", svc.state.value.selectedFloorId)
            assertNull(svc.state.value.activeStallId)
            assertNull(svc.state.value.activeDetail)
        } finally {
            dir.deleteRecursively()
        }
    }
}
