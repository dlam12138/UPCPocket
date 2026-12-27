package com.upcpocket.app.dining

import com.upcpocket.app.communityauth.CommunityAuthApiClient
import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.communityauth.CommunityAuthStore
import com.upcpocket.app.platform.crypto.ByteCrypto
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
}
