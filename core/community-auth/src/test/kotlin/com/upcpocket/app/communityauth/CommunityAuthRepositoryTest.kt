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

    @Test
    fun logoutAndLogoutAllDistinguishServerConfirmExpiryLocalFailureAndSwitch() = runTest {
        val dir = Files.createTempDirectory("community-repo-logout").toFile()
        try {
            val primaryFile = File(dir, "community/session-v1.enc")
            val store = CommunityAuthStore(primaryFile, passThroughCrypto)
            var logoutStatus = 200
            var logoutBody = """{"loggedOut":true}"""
            var logoutAllStatus = 200
            var logoutAllBody = """{"loggedOut":true,"allDevices":true}"""
            var onLogoutHook: (() -> Unit)? = null
            var userSeq = 0

            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/auth/login" -> {
                        userSeq++
                        jsonResp(
                            req,
                            200,
                            """{"token":"tok-$userSeq","expiresAt":99999,"user":{"id":"u-$userSeq","nickname":"测试$userSeq","status":"ACTIVE","accountKind":"STUDENT","createdAt":10}}""",
                        )
                    }
                    "/api/v1/auth/logout" -> {
                        onLogoutHook?.invoke()
                        jsonResp(req, logoutStatus, logoutBody)
                    }
                    "/api/v1/auth/logout-all" -> jsonResp(req, logoutAllStatus, logoutAllBody)
                    else -> jsonResp(req, 404, "{}")
                }
            }).build()

            val repo = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)

            // 1. logout success revokes and clears local session.
            assertTrue(repo.login("a@s.upc.edu.cn", "password123") is CommunityAuthResult.Success)
            val r1 = repo.logout()
            assertEquals(CommunityLogoutResult.Revoked(allDevices = false), r1)
            assertNull(repo.state.value.user)
            assertNull(store.load())
            assertEquals("已退出登录", repo.state.value.statusNotice)
            repo.clearStatusNotice()
            assertNull(repo.state.value.statusNotice)

            // 2. logout 500 preserves session, then forceLocalLogout clears locally.
            assertTrue(repo.login("a@s.upc.edu.cn", "password123") is CommunityAuthResult.Success)
            logoutStatus = 500
            logoutBody = """{"error":{"code":"INTERNAL_ERROR","message":"boom"}}"""
            val r2 = repo.logout()
            assertTrue(r2 is CommunityLogoutResult.ServerRevokeFailed && !r2.allDevices)
            assertNotNull("Session must remain intact on server revoke failure", repo.state.value.user)
            val r2Local = repo.forceLocalLogout()
            assertEquals(CommunityLogoutResult.LocalOnly(localCleared = true), r2Local)
            assertNull(repo.state.value.user)
            assertNull(store.load())

            // 3. logout 200 without loggedOut:true is treated as ServerRevokeFailed.
            assertTrue(repo.login("a@s.upc.edu.cn", "password123") is CommunityAuthResult.Success)
            logoutStatus = 200
            logoutBody = "{}"
            val r3 = repo.logout()
            assertTrue(r3 is CommunityLogoutResult.ServerRevokeFailed && r3.error.code == "INVALID_RESPONSE")
            assertNotNull(repo.state.value.user)

            // 4. logoutAll success clears local session and reports allDevices = true.
            logoutAllStatus = 200
            logoutAllBody = """{"loggedOut":true,"allDevices":true}"""
            val r4 = repo.logoutAll()
            assertEquals(CommunityLogoutResult.Revoked(allDevices = true), r4)
            assertNull(repo.state.value.user)
            assertEquals("已退出全部设备", repo.state.value.statusNotice)

            // 5. logoutAll with 401 AUTH_REQUIRED reports CurrentSessionExpiredOnly (NOT Revoked(true)).
            assertTrue(repo.login("a@s.upc.edu.cn", "password123") is CommunityAuthResult.Success)
            logoutAllStatus = 401
            logoutAllBody = """{"error":{"code":"AUTH_REQUIRED","message":"expired"}}"""
            val r5 = repo.logoutAll()
            assertEquals(CommunityLogoutResult.CurrentSessionExpiredOnly(localCleared = true), r5)
            assertNull(repo.state.value.user)

            // 6. logout when store.clear() fails sets localClearFailed and retryLocalClear recovers.
            assertTrue(repo.login("a@s.upc.edu.cn", "password123") is CommunityAuthResult.Success)
            primaryFile.delete()
            primaryFile.mkdirs()
            val nested = File(primaryFile, "lock")
            nested.writeText("x")
            logoutStatus = 200
            logoutBody = """{"loggedOut":true}"""
            val r6 = repo.logout()
            assertEquals(CommunityLogoutResult.LocalClearFailed(allDevices = false), r6)
            assertNull(repo.state.value.user)
            assertTrue(repo.state.value.localClearFailed)
            nested.delete()
            assertTrue(repo.retryLocalClear())
            assertTrue(!repo.state.value.localClearFailed)

            // 7. Concurrent session switch during in-flight logout returns SessionChanged and preserves new session.
            assertTrue(repo.login("a@s.upc.edu.cn", "password123") is CommunityAuthResult.Success)
            val oldSession = repo.session
            val expectedNewSeq = userSeq + 1
            onLogoutHook = {
                onLogoutHook = null
                runBlocking { repo.login("b@s.upc.edu.cn", "password123") }
            }
            val r7 = repo.logout(oldSession)
            assertEquals(CommunityLogoutResult.SessionChanged, r7)
            assertEquals("u-$expectedNewSeq", repo.state.value.user?.id)
            assertEquals("u-$expectedNewSeq", store.load()?.user?.id)
        } finally {
            dir.deleteRecursively()
        }
    }
}
