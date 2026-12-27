package com.upcpocket.app.courseeval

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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseEvalApiClientTest {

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
    fun enforcesHttpsByDefault() {
        assertThrows(IllegalArgumentException::class.java) {
            CourseEvalApiClient(baseUrl = "http://eval.upcpocket.cn")
        }
    }

    @Test
    fun sendsRatingVersionHeaderAndHandlesIfNoneMatch304() = runTest {
        var capturedIfNoneMatch: String? = null
        var capturedRatingVersion: String? = null
        var capturedPostBody = ""
        var capturedQueryUrl = ""

        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val req = chain.request()
            when {
                req.url.encodedPath == "/api/v1/meta" -> {
                    capturedIfNoneMatch = req.header("If-None-Match")
                    if (capturedIfNoneMatch == "\"etag-1\"") {
                        jsonResp(req, 304, "")
                    } else {
                        jsonResp(req, 200, """{"serviceMode":"NORMAL","ratingVersion":2,"minIndependentReviews":5,"commentsEnabled":false,"catalogVersion":1}""", "\"etag-1\"")
                    }
                }
                req.url.encodedPath == "/api/v1/teachers" -> {
                    capturedQueryUrl = req.url.toString()
                    jsonResp(req, 200, """{"items":[],"total":0}""")
                }
                req.url.encodedPath == "/api/v1/reviews" && req.method == "POST" -> {
                    capturedRatingVersion = req.header("X-Rating-Version")
                    val buf = Buffer()
                    req.body?.writeTo(buf)
                    capturedPostBody = buf.readUtf8()
                    jsonResp(req, 201, """{"review":{"id":"r1","teacherId":"t1","courseId":"c1","termId":"tm1","status":"PENDING_REVIEW"},"message":"已提交，等待审核。"}""")
                }
                else -> jsonResp(req, 404, "{}")
            }
        }).build()

        val api = CourseEvalApiClient(client = client)

        val meta1 = api.fetchMeta()
        assertTrue(meta1 is CourseEvalMetaResult.Updated)
        val meta2 = api.fetchMeta("\"etag-1\"")
        assertTrue(meta2 is CourseEvalMetaResult.NotModified)
        assertEquals("\"etag-1\"", capturedIfNoneMatch)

        api.listTeachers(query = "线性代数", collegeId = "col-1", onlyThisTerm = true, courseOnly = true, page = 1, pageSize = 20)
        assertTrue(capturedQueryUrl.contains("onlyThisTerm=true"))
        assertTrue(capturedQueryUrl.contains("courseOnly=true"))
        assertTrue(capturedQueryUrl.contains("collegeId=col-1"))

        val write = api.createReview(
            bearerToken = "tok-1",
            teacherId = "t1",
            courseId = "c1",
            termId = "tm1",
            dimensions = SixDimensionsTicks(42, 45, 46, 44, 48, 49).toSixDimensions(),
            assessmentMode = EvalAssessmentMode.FINAL_CLOSED,
            comment = null,
        )
        assertTrue(write is CourseEvalResult.Success)
        assertEquals("2", capturedRatingVersion)
        assertTrue(capturedPostBody.contains("\"assessmentMode\":\"FINAL_CLOSED\""))
        assertFalse(capturedPostBody.contains("\"comment\""))
    }

    @Test
    fun parsesErrorEnvelope() = runTest {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            jsonResp(chain.request(), 403, """{"error":{"code":"STUDENT_ACCOUNT_REQUIRED","message":"students only"}}""")
        }).build()
        val api = CourseEvalApiClient(client = client)
        val res = api.createReview("tok", "t1", "c1", "tm1", SixDimensionsTicks().toSixDimensions(), null)
        assertTrue(res is CourseEvalResult.Failure)
        val err = (res as CourseEvalResult.Failure).error
        assertEquals("STUDENT_ACCOUNT_REQUIRED", err.code)
        assertTrue(err.message.contains("学生邮箱"))
    }
}
