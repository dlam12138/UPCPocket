package com.upcpocket.app.communityauth

import com.upcpocket.app.platform.crypto.ByteCrypto
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CommunityAuthRepositoryTest {

    private val passThroughCrypto = object : ByteCrypto {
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
    fun sessionSwitchDiscardsLateProfileAndInvalidationEvenWithReusedToken() = runTest {
        val dir = Files.createTempDirectory("community-session-switch").toFile()
        try {
            val store = CommunityAuthStore(File(dir, "session.enc"), passThroughCrypto)
            lateinit var repo: CommunityAuthRepository
            var userId = "first"
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/auth/login" -> jsonResp(
                        req, 200,
                        """{"token":"same","expiresAt":99999,"user":{"id":"$userId","nickname":"test","status":"ACTIVE","createdAt":10}}""",
                    )
                    "/api/v1/auth/me" -> {
                        // Complete a new login before returning the old request.
                        userId = "second"
                        runBlocking { repo.login("second@example.invalid", "test") }
                        jsonResp(req, 200, """{"id":"first","nickname":"old","status":"ACTIVE","createdAt":10}""")
                    }
                    else -> jsonResp(req, 404, "{}")
                }
            }.build()
            repo = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)
            val changes = mutableListOf<CommunitySession>()
            repo.addSessionListener {
                assertTrue(repo.session === it)
                changes.add(it)
            }
            assertTrue(repo.login("first@example.invalid", "test") is CommunityAuthResult.Success)
            val previous = repo.session
            val late = repo.refreshMe()
            assertTrue(late is CommunityAuthResult.Failure && late.error.code == "SESSION_CHANGED")
            repo.onSessionInvalidated(previous)
            assertEquals(listOf(previous, repo.session), changes)
            assertEquals("second", repo.state.value.user?.id)
            assertEquals("second", store.load()?.user?.id)
            repo.onSessionInvalidated(repo.session)
            assertNull(repo.state.value.user)
            assertNull(store.load())
            assertEquals(3, changes.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun hydrateRefreshesUnknownAccountKindToStudent() = runTest {
        val dir = Files.createTempDirectory("community-repo-hydrate").toFile()
        try {
            val store = CommunityAuthStore(File(dir, "session.enc"), passThroughCrypto)
            store.save(
                CommunitySavedSession(
                    token = "tok-abc",
                    expiresAt = 99999L,
                    user = CommunityUser(id = "u1", nickname = "小明", accountKind = CommunityAccountKind.UNKNOWN),
                ),
            )
            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/meta" -> jsonResp(req, 200, """{"serviceMode":"NORMAL","powDifficulty":14,"allowedEmailDomains":["s.upc.edu.cn","upc.edu.cn"],"smtpAvailable":true}""")
                    "/api/v1/auth/me" -> jsonResp(req, 200, """{"id":"u1","nickname":"小明","status":"ACTIVE","accountKind":"STUDENT","createdAt":10}""")
                    else -> jsonResp(req, 404, "{}")
                }
            }).build()

            val repo = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)
            repo.hydrate()

            assertEquals(CommunityAccountKind.STUDENT, repo.state.value.user?.accountKind)
            assertEquals("tok-abc", repo.currentToken)
            assertEquals(CommunityAccountKind.STUDENT, store.load()?.user?.accountKind)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deleteAccountFailClosedOn503AndClearsOn200() = runTest {
        val dir = Files.createTempDirectory("community-repo-del").toFile()
        try {
            val store = CommunityAuthStore(File(dir, "session.enc"), passThroughCrypto)
            var deleteStatus = 503
            var capturedDeleteBody = ""
            var capturedDeleteMethod = ""
            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/auth/login" -> jsonResp(
                        req,
                        200,
                        """{"token":"tok-live","expiresAt":99999,"user":{"id":"u2","nickname":"小红","status":"ACTIVE","accountKind":"STUDENT","createdAt":10}}""",
                    )
                    "/api/v1/auth/me" -> {
                        capturedDeleteMethod = req.method
                        val buf = Buffer()
                        req.body?.writeTo(buf)
                        capturedDeleteBody = buf.readUtf8()
                        if (deleteStatus == 200) {
                            jsonResp(req, 200, """{"deleted":true}""")
                        } else {
                            jsonResp(req, 503, """{"error":{"code":"DOWNSTREAM_UNAVAILABLE","message":"busy"}}""")
                        }
                    }
                    else -> jsonResp(req, 404, "{}")
                }
            }).build()

            val repo = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)
            val loginRes = repo.login("a@s.upc.edu.cn", "password123")
            assertTrue(loginRes is CommunityAuthResult.Success)
            assertNotNull(repo.state.value.user)

            val failDel = repo.deleteAccount("password123")
            assertTrue(failDel is CommunityAuthResult.Failure)
            assertEquals("DELETE", capturedDeleteMethod)
            assertTrue(capturedDeleteBody.contains("\"password\":\"password123\""))
            assertNotNull("Session must stay intact when delete fails with 503", repo.state.value.user)

            deleteStatus = 200
            val okDel = repo.deleteAccount("password123")
            assertTrue(okDel is CommunityAuthResult.Success)
            assertNull(repo.state.value.user)
            assertNull(repo.currentToken)
            assertNull(store.load())
        } finally {
            dir.deleteRecursively()
        }
    }
}
