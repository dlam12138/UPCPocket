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
}
