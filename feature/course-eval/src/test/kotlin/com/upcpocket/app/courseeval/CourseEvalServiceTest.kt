package com.upcpocket.app.courseeval

import com.upcpocket.app.communityauth.CommunityAuthApiClient
import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.communityauth.CommunityAuthStore
import com.upcpocket.app.communityauth.CommunityAccountKind
import com.upcpocket.app.communityauth.CommunitySavedSession
import com.upcpocket.app.communityauth.CommunityUser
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CourseEvalServiceTest {

    private val passThroughCrypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray): ByteArray = plain
        override fun decrypt(stored: ByteArray): ByteArray = stored
    }

    private fun jsonResp(req: okhttp3.Request, code: Int, body: String, etag: String? = null): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .apply { if (etag != null) header("ETag", etag) }
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    @Test
    fun lateOwnerReviewCannotRestoreHistoryAfterSessionChange() = runTest {
        val dir = Files.createTempDirectory("eval-session").toFile()
        try {
            val store = CommunityAuthStore(File(dir, "comm.enc"), passThroughCrypto)
            store.save(CommunitySavedSession("test-session", 99999L, CommunityUser("u1", "test")))
            lateinit var auth: CommunityAuthRepository
            var invalidate = false
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/auth/me" -> jsonResp(req, 200, """{"id":"u1","nickname":"test"}""")
                    "/api/v1/me/reviews" -> {
                        if (invalidate) runBlocking { auth.onSessionInvalidated(auth.session) }
                        jsonResp(req, 200, """{"items":[{"id":"r1","teacherId":"t1","courseId":"c1","termId":"tm1"}]}""")
                    }
                    else -> jsonResp(req, 404, "{}")
                }
            }.build()
            auth = CommunityAuthRepository(CommunityAuthApiClient(client = client), store)
            val service = CourseEvalService(CourseEvalApiClient(client = client), auth, CourseEvalCacheStore(File(dir, "meta")))
            auth.hydrate()
            service.loadMyReviews()
            assertEquals("r1", service.state.value.myReviews.single().id)
            val previous = auth.session
            invalidate = true
            service.loadMyReviews()
            assertNull(auth.currentToken)
            val staleWrite = service.withdrawReview("r1", previous)
            assertEquals("SESSION_CHANGED", (staleWrite as CourseEvalResult.Failure).error.code)
            assertTrue(service.state.value.myReviews.isEmpty())
            assertFalse(service.state.value.loadingMyReviews)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun offlineMetaFallsBackToCacheAndOmitsCommentWhenDisabled() = runTest {
        val dir = Files.createTempDirectory("eval-svc-test").toFile()
        try {
            val cache = CourseEvalCacheStore(File(dir, "meta-cache.json"))
            cache.save(
                CourseEvalMetaCacheEntry(
                    etag = "\"v1\"",
                    meta = CourseEvalMeta(commentsEnabled = false, minIndependentReviews = 5, catalogVersion = 1),
                    defaultTeachers = listOf(EvalTeacher(id = "t1", name = "李四", collegeId = "c1", ratingPublic = false, independentReviewerCount = 2)),
                    defaultTotalTeachers = 1,
                ),
            )
            val authStore = CommunityAuthStore(File(dir, "comm.enc"), passThroughCrypto)
            authStore.save(
                CommunitySavedSession("tok-student", 99999L, CommunityUser("u1", "小明", accountKind = CommunityAccountKind.STUDENT)),
            )

            var capturedBody = ""
            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                when {
                    req.url.encodedPath == "/api/v1/meta" -> jsonResp(req, 503, """{"error":{"code":"SERVICE_READ_ONLY"}}""")
                    req.url.encodedPath == "/api/v1/teachers" -> jsonResp(req, 503, """{"error":{"code":"SERVICE_READ_ONLY"}}""")
                    req.url.encodedPath == "/api/v1/auth/me" -> jsonResp(req, 200, """{"id":"u1","nickname":"小明","status":"ACTIVE","accountKind":"STUDENT"}""")
                    req.url.encodedPath == "/api/v1/reviews" && req.method == "POST" -> {
                        val buf = Buffer()
                        req.body?.writeTo(buf)
                        capturedBody = buf.readUtf8()
                        jsonResp(req, 201, """{"review":{"id":"r1","teacherId":"t1","courseId":"c1","termId":"tm1","status":"PENDING_REVIEW"},"message":"已提交，等待审核。"}""")
                    }
                    req.url.encodedPath == "/api/v1/me/reviews" -> jsonResp(req, 200, """{"items":[],"total":0}""")
                    else -> jsonResp(req, 404, "{}")
                }
            }).build()

            val authRepo = CommunityAuthRepository(CommunityAuthApiClient(client = client), authStore)
            val svc = CourseEvalService(CourseEvalApiClient(client = client), authRepo, cache)

            svc.activate()
            assertTrue(svc.state.value.usingCachedMeta)
            assertEquals(1, svc.state.value.teachers.size)
            assertFalse(svc.state.value.teachers.first().ratingPublic)

            val sub = svc.submitReview("t1", "c1", "tm1", null, SixDimensionsTicks(45, 45, 45, 45, 45, 45), EvalAssessmentMode.FINAL_CLOSED, "应被忽略的评论")
            assertTrue(sub is CourseEvalResult.Success)
            assertFalse("Comment must be omitted while commentsEnabled == false", capturedBody.contains("应被忽略的评论"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun authRequiredFromEvalInvalidatesSharedCommunitySession() = runTest {
        val dir = Files.createTempDirectory("eval-auth-inv").toFile()
        try {
            val authStore = CommunityAuthStore(File(dir, "comm.enc"), passThroughCrypto)
            authStore.save(
                CommunitySavedSession("tok-expired", 99999L, CommunityUser("u1", "小明", accountKind = CommunityAccountKind.STUDENT)),
            )
            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/auth/me" -> jsonResp(req, 200, """{"id":"u1","nickname":"小明","status":"ACTIVE","accountKind":"STUDENT"}""")
                    "/api/v1/reviews" -> jsonResp(req, 401, """{"error":{"code":"AUTH_REQUIRED"}}""")
                    else -> jsonResp(req, 200, """{"items":[],"total":0}""")
                }
            }).build()

            val authRepo = CommunityAuthRepository(CommunityAuthApiClient(client = client), authStore)
            authRepo.hydrate()
            assertNotNull(authRepo.state.value.user)

            val svc = CourseEvalService(
                CourseEvalApiClient(client = client),
                authRepo,
                CourseEvalCacheStore(File(dir, "cache.json")),
            )
            val res = svc.submitReview("t1", "c1", "tm1", null, SixDimensionsTicks(), null)
            assertTrue(res is CourseEvalResult.Failure)
            assertNull(authRepo.state.value.user)
            assertNull(authRepo.currentToken)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun staleMetaRetriesOnceWithPoWWhenServerRequiresChallenge() = runTest {
        val dir = Files.createTempDirectory("eval-pow-retry").toFile()
        try {
            val authStore = CommunityAuthStore(File(dir, "comm.enc"), passThroughCrypto)
            authStore.save(
                CommunitySavedSession("tok-student", 99999L, CommunityUser("u1", "小明", accountKind = CommunityAccountKind.STUDENT)),
            )
            var reviewAttempts = 0
            var seenPowSol: String? = null
            val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                when (req.url.encodedPath) {
                    "/api/v1/auth/me" -> jsonResp(req, 200, """{"id":"u1","nickname":"小明","status":"ACTIVE","accountKind":"STUDENT"}""")
                    "/api/v1/challenge" -> jsonResp(req, 200, """{"challengeId":"c1","nonce":"n1","difficulty":8,"issuedAt":1,"expiresAt":999,"signature":"sig","token":"eval-pow-tok"}""")
                    "/api/v1/reviews" -> {
                        reviewAttempts++
                        val sol = req.header("X-PoW-Solution")
                        seenPowSol = sol
                        if (sol.isNullOrBlank()) {
                            jsonResp(req, 403, """{"error":{"code":"POW_INVALID"}}""")
                        } else {
                            jsonResp(req, 201, """{"review":{"id":"r1","teacherId":"t1","courseId":"c1","termId":"tm1","status":"APPROVED"},"message":"已生效"}""")
                        }
                    }
                    else -> jsonResp(req, 200, """{"items":[],"total":0}""")
                }
            }).build()
            val authRepo = CommunityAuthRepository(CommunityAuthApiClient(client = client), authStore)
            authRepo.hydrate()
            val svc = CourseEvalService(CourseEvalApiClient(client = client), authRepo, CourseEvalCacheStore(File(dir, "cache.json")))
            val res = svc.submitReview("t1", "c1", "tm1", null, SixDimensionsTicks(), EvalAssessmentMode.PROCESS_ONLY)
            assertTrue(res is CourseEvalResult.Success)
            assertEquals(2, reviewAttempts)
            assertNotNull(seenPowSol)
            assertTrue(com.upcpocket.app.communityauth.verifyCommunityPoWWork("eval-pow-tok", seenPowSol!!, 8))
        } finally {
            dir.deleteRecursively()
        }
    }
}
