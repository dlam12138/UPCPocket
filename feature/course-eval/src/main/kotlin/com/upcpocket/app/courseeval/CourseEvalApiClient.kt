package com.upcpocket.app.courseeval

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
private data class CreateReviewPayload(
    val teacherId: String,
    val courseId: String,
    val termId: String,
    val dimensions: SixDimensions,
    val assessmentMode: EvalAssessmentMode? = null,
    val comment: String? = null,
)

@Serializable
private data class UpdateReviewPayload(
    val dimensions: SixDimensions,
    val assessmentMode: EvalAssessmentMode? = null,
    val comment: String? = null,
)

@Serializable
private data class ReportReviewPayload(
    val reasonCode: EvalReportReason,
    val note: String = "",
)

@Serializable
private data class CreateGovernancePayload(
    val requestType: GovernanceRequestType,
    val targetTeacherId: String? = null,
    val targetCourseId: String? = null,
    val targetOfferingId: String? = null,
    val targetReviewId: String? = null,
    val statement: String,
    val evidenceSummary: String = "",
)

@Serializable
private data class EvalErrorDetail(val code: String = "", val message: String = "")

@Serializable
private data class EvalErrorEnvelope(
    val error: EvalErrorDetail? = null,
    val retryAfterSeconds: Int = 0,
)

/**
 * Stateless HTTPS client for the Go course-eval backend (https://eval.upcpocket.cn).
 * Disables redirects, enforces HTTPS outside tests, and sends X-Rating-Version: 2 on review writes.
 */
class CourseEvalApiClient(
    baseUrl: String = COURSE_EVAL_DEFAULT_BASE_URL,
    allowInsecureForTests: Boolean = false,
    private val client: OkHttpClient = defaultClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val normalizedBaseUrl: String = baseUrl.trimEnd('/').also { trimmed ->
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid course eval base URL")
        if (parsed.scheme != "https" && !(allowInsecureForTests && parsed.scheme == "http")) {
            throw IllegalArgumentException("Course eval base URL must use HTTPS")
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchMeta(ifNoneMatch: String? = null): CourseEvalMetaResult = withContext(ioDispatcher) {
        val builder = Request.Builder().url("$normalizedBaseUrl/api/v1/meta").get()
        if (!ifNoneMatch.isNullOrBlank()) {
            builder.header("If-None-Match", ifNoneMatch)
        }
        try {
            client.newCall(builder.build()).execute().use { resp ->
                if (resp.code == 304) return@withContext CourseEvalMetaResult.NotModified
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CourseEvalMetaResult.Failure(parseError(resp.code, bodyStr))
                }
                val meta = json.decodeFromString(CourseEvalMeta.serializer(), bodyStr)
                CourseEvalMetaResult.Updated(meta, resp.header("ETag").orEmpty())
            }
        } catch (_: IOException) {
            CourseEvalMetaResult.Failure(CourseEvalError("NETWORK_ERROR", courseEvalErrorMessage("NETWORK_ERROR")))
        } catch (_: Throwable) {
            CourseEvalMetaResult.Failure(CourseEvalError("INVALID_RESPONSE", "服务返回异常"))
        }
    }

    suspend fun listTeachers(
        query: String = "",
        collegeId: String = "",
        onlyThisTerm: Boolean = false,
        courseOnly: Boolean = false,
        page: Int = 0,
        pageSize: Int = 20,
    ): CourseEvalResult<TeacherPageResponse> {
        val url = "$normalizedBaseUrl/api/v1/teachers".toHttpUrlOrNull()!!.newBuilder()
            .apply {
                if (query.isNotBlank()) addQueryParameter("query", query.trim())
                if (collegeId.isNotBlank()) addQueryParameter("collegeId", collegeId.trim())
                if (onlyThisTerm) addQueryParameter("onlyThisTerm", "true")
                if (courseOnly) addQueryParameter("courseOnly", "true")
            }
            .addQueryParameter("page", page.coerceAtLeast(0).toString())
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 50).toString())
            .build()
        return executeJson(Request.Builder().url(url).get().build(), TeacherPageResponse.serializer())
    }

    suspend fun getTeacher(teacherId: String): CourseEvalResult<EvalTeacher> {
        val url = "$normalizedBaseUrl/api/v1/teachers".toHttpUrlOrNull()!!.newBuilder()
            .addPathSegment(teacherId)
            .build()
        return executeJson(
            Request.Builder().url(url).get().build(),
            EvalTeacher.serializer(),
        )
    }

    suspend fun listTeacherReviews(
        teacherId: String,
        courseId: String = "",
        courseName: String = "",
        termId: String = "",
        page: Int = 0,
        pageSize: Int = 20,
        bearerToken: String? = null,
    ): CourseEvalResult<PublicReviewPageResponse> {
        val url = "$normalizedBaseUrl/api/v1/teachers".toHttpUrlOrNull()!!.newBuilder()
            .addPathSegment(teacherId)
            .addPathSegment("reviews")
            .apply {
                if (courseId.isNotBlank()) addQueryParameter("courseId", courseId)
                else if (courseName.isNotBlank()) addQueryParameter("courseName", courseName.trim())
                if (termId.isNotBlank()) addQueryParameter("termId", termId)
            }
            .addQueryParameter("page", page.coerceAtLeast(0).toString())
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 30).toString())
            .build()
        return executeJson(
            Request.Builder().url(url).get().withBearer(bearerToken).build(),
            PublicReviewPageResponse.serializer(),
        )
    }

    suspend fun fetchChallenge(): CourseEvalResult<EvalChallenge> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/challenge").get().build(),
        EvalChallenge.serializer(),
    )

    suspend fun createReview(
        bearerToken: String,
        teacherId: String,
        courseId: String,
        termId: String,
        dimensions: SixDimensions,
        assessmentMode: EvalAssessmentMode? = null,
        comment: String? = null,
        powToken: String? = null,
        powSolution: String? = null,
    ): CourseEvalResult<ReviewWriteResponse> {
        val payload = json.encodeToString(
            CreateReviewPayload.serializer(),
            CreateReviewPayload(
                teacherId = teacherId,
                courseId = courseId,
                termId = termId,
                dimensions = dimensions,
                assessmentMode = assessmentMode,
                comment = comment?.trim()?.takeIf(String::isNotEmpty),
            ),
        )
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/reviews")
            .header("X-Rating-Version", COURSE_EVAL_RATING_VERSION.toString())
            .withPoW(powToken, powSolution)
            .withBearer(bearerToken)
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson(req, ReviewWriteResponse.serializer())
    }

    suspend fun updateReview(
        bearerToken: String,
        reviewId: String,
        dimensions: SixDimensions,
        assessmentMode: EvalAssessmentMode? = null,
        comment: String? = null,
        powToken: String? = null,
        powSolution: String? = null,
    ): CourseEvalResult<ReviewWriteResponse> {
        val payload = json.encodeToString(
            UpdateReviewPayload.serializer(),
            UpdateReviewPayload(
                dimensions = dimensions,
                assessmentMode = assessmentMode,
                comment = comment?.trim()?.takeIf(String::isNotEmpty),
            ),
        )
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/reviews/$reviewId")
            .header("X-Rating-Version", COURSE_EVAL_RATING_VERSION.toString())
            .withPoW(powToken, powSolution)
            .withBearer(bearerToken)
            .put(payload.toRequestBody(jsonMediaType))
            .build()
        return executeJson(req, ReviewWriteResponse.serializer())
    }

    suspend fun withdrawReview(bearerToken: String, reviewId: String): CourseEvalResult<Unit> = executeUnit(
        Request.Builder()
            .url("$normalizedBaseUrl/api/v1/reviews/$reviewId/withdraw")
            .withBearer(bearerToken)
            .post("{}".toRequestBody(jsonMediaType))
            .build(),
    )

    suspend fun listMyReviews(
        bearerToken: String,
        page: Int = 0,
        pageSize: Int = 20,
    ): CourseEvalResult<OwnerReviewPageResponse> {
        val url = "$normalizedBaseUrl/api/v1/me/reviews".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("page", page.coerceAtLeast(0).toString())
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 50).toString())
            .build()
        return executeJson(
            Request.Builder().url(url).get().withBearer(bearerToken).build(),
            OwnerReviewPageResponse.serializer(),
        )
    }

    suspend fun setReviewLike(
        bearerToken: String,
        reviewId: String,
        like: Boolean,
    ): CourseEvalResult<ReviewLikeResponse> {
        val builder = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/reviews/$reviewId/like")
            .withBearer(bearerToken)
        if (like) builder.put("{}".toRequestBody(jsonMediaType)) else builder.delete()
        return executeJson(builder.build(), ReviewLikeResponse.serializer())
    }

    suspend fun reportReview(
        bearerToken: String,
        reviewId: String,
        reason: EvalReportReason,
        note: String = "",
        powToken: String? = null,
        powSolution: String? = null,
    ): CourseEvalResult<ReviewReportResponse> {
        val payload = json.encodeToString(
            ReportReviewPayload.serializer(),
            ReportReviewPayload(reason, note.trim()),
        )
        return executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/reviews/$reviewId/reports")
                .withPoW(powToken, powSolution)
                .withBearer(bearerToken)
                .post(payload.toRequestBody(jsonMediaType))
                .build(),
            ReviewReportResponse.serializer(),
        )
    }

    suspend fun createGovernanceRequest(
        bearerToken: String,
        requestType: GovernanceRequestType,
        targetTeacherId: String? = null,
        targetCourseId: String? = null,
        targetOfferingId: String? = null,
        targetReviewId: String? = null,
        statement: String,
        evidenceSummary: String = "",
        powToken: String? = null,
        powSolution: String? = null,
    ): CourseEvalResult<GovernanceRequestRecord> {
        val payload = json.encodeToString(
            CreateGovernancePayload.serializer(),
            CreateGovernancePayload(
                requestType = requestType,
                targetTeacherId = targetTeacherId,
                targetCourseId = targetCourseId,
                targetOfferingId = targetOfferingId,
                targetReviewId = targetReviewId,
                statement = statement.trim(),
                evidenceSummary = evidenceSummary.trim(),
            ),
        )
        return executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/governance/requests")
                .withPoW(powToken, powSolution)
                .withBearer(bearerToken)
                .post(payload.toRequestBody(jsonMediaType))
                .build(),
            GovernanceRequestRecord.serializer(),
        )
    }

    suspend fun listMyGovernanceRequests(bearerToken: String): CourseEvalResult<GovernanceListResponse> =
        executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/me/governance/requests")
                .get()
                .withBearer(bearerToken)
                .build(),
            GovernanceListResponse.serializer(),
        )

    suspend fun withdrawGovernanceRequest(bearerToken: String, requestId: String): CourseEvalResult<Unit> =
        executeUnit(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/governance/requests/$requestId/withdraw")
                .withBearer(bearerToken)
                .post("{}".toRequestBody(jsonMediaType))
                .build(),
        )

    private fun Request.Builder.withBearer(token: String?): Request.Builder {
        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
        return this
    }

    private fun Request.Builder.withPoW(token: String?, solution: String?): Request.Builder {
        if (!token.isNullOrBlank() && !solution.isNullOrBlank()) {
            header("X-PoW-Token", token)
            header("X-PoW-Solution", solution)
        }
        return this
    }

    private suspend fun <T> executeJson(
        request: Request,
        serializer: KSerializer<T>,
    ): CourseEvalResult<T> = withContext(ioDispatcher) {
        try {
            client.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CourseEvalResult.Failure(parseError(resp.code, bodyStr))
                }
                CourseEvalResult.Success(json.decodeFromString(serializer, bodyStr))
            }
        } catch (_: IOException) {
            CourseEvalResult.Failure(CourseEvalError("NETWORK_ERROR", courseEvalErrorMessage("NETWORK_ERROR")))
        } catch (_: Throwable) {
            CourseEvalResult.Failure(CourseEvalError("INVALID_RESPONSE", "服务返回异常"))
        }
    }

    private suspend fun executeUnit(request: Request): CourseEvalResult<Unit> =
        withContext(ioDispatcher) {
            try {
                client.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext CourseEvalResult.Failure(parseError(resp.code, bodyStr))
                    }
                    CourseEvalResult.Success(Unit)
                }
            } catch (_: IOException) {
                CourseEvalResult.Failure(CourseEvalError("NETWORK_ERROR", courseEvalErrorMessage("NETWORK_ERROR")))
            } catch (_: Throwable) {
                CourseEvalResult.Failure(CourseEvalError("INVALID_RESPONSE", "服务返回异常"))
            }
        }

    private fun parseError(httpStatus: Int, bodyStr: String): CourseEvalError {
        val env = runCatching {
            json.decodeFromString(EvalErrorEnvelope.serializer(), bodyStr)
        }.getOrNull()
        val code = env?.error?.code.orEmpty().ifBlank { "HTTP_$httpStatus" }
        val msg = courseEvalErrorMessage(code, env?.error?.message.orEmpty())
        return CourseEvalError(
            code = code,
            message = msg,
            retryAfterSeconds = env?.retryAfterSeconds ?: 0,
            httpStatus = httpStatus,
        )
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
