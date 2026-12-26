package com.upcpocket.app.dining

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
private data class DiningSendCodeRequest(val email: String, val purpose: DiningOTPPurpose)

@Serializable
private data class DiningRegisterRequest(
    val email: String,
    val code: String,
    val nickname: String,
    val password: String,
    val deviceLabel: String = "Android",
)

@Serializable
private data class DiningLoginRequest(
    val email: String,
    val password: String,
    val deviceLabel: String = "Android",
)

@Serializable
private data class DiningResetPasswordRequest(
    val email: String,
    val code: String,
    val newPassword: String,
)

@Serializable
private data class DiningUpdateProfileRequest(val nickname: String)

@Serializable
private data class DiningReviewPayload(
    val tasteScore: Int,
    val valueScore: Int,
    val speedScore: Int,
    val content: String,
    val spentYuan: Double? = null,
    val recommendedDish: String = "",
    val keepImageIds: List<String> = emptyList(),
)

@Serializable
private data class DiningReportRequest(
    val reasonCode: DiningReportReason,
    val note: String = "",
)

@Serializable
private data class DiningErrorDetail(val code: String = "", val message: String = "")

@Serializable
private data class DiningErrorEnvelope(
    val error: DiningErrorDetail? = null,
    val retryAfterSeconds: Int = 0,
)

/**
 * Stateless HTTPS client for the standalone Go dining backend (dining.upcpocket.cn).
 * Disables redirects and never attaches school credentials, cookies, or device IDs.
 */
class DiningApiClient(
    baseUrl: String = DINING_DEFAULT_BASE_URL,
    allowInsecureForTests: Boolean = false,
    internal val client: OkHttpClient = defaultClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal val normalizedBaseUrl: String = baseUrl.trimEnd('/').also { trimmed ->
        val parsed = trimmed.toHttpUrlOrNull() ?: throw IllegalArgumentException("Invalid dining base URL")
        if (parsed.scheme != "https" && !(allowInsecureForTests && parsed.scheme == "http")) {
            throw IllegalArgumentException("Dining base URL must use HTTPS")
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    internal fun resolveMediaUrl(relativePath: String): String? {
        if (!relativePath.startsWith("/api/v1/catalog/photos/") &&
            !relativePath.startsWith("/api/v1/review-images/")
        ) {
            return null
        }
        return "$normalizedBaseUrl$relativePath"
    }

    suspend fun fetchMeta(): DiningResult<DiningMeta> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/meta").get().build(),
        DiningMeta.serializer(),
    )

    suspend fun fetchChallenge(): DiningResult<DiningChallenge> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/challenge").get().build(),
        DiningChallenge.serializer(),
    )

    suspend fun fetchCatalog(ifNoneMatch: String? = null): DiningCatalogResult = withContext(ioDispatcher) {
        val builder = Request.Builder().url("$normalizedBaseUrl/api/v1/catalog").get()
        if (!ifNoneMatch.isNullOrBlank()) {
            builder.header("If-None-Match", ifNoneMatch)
        }
        try {
            client.newCall(builder.build()).execute().use { resp ->
                if (resp.code == 304) return@withContext DiningCatalogResult.NotModified
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext DiningCatalogResult.Failure(parseError(resp.code, bodyStr))
                }
                val snap = json.decodeFromString(DiningCatalogSnapshot.serializer(), bodyStr)
                DiningCatalogResult.Updated(snap, resp.header("ETag").orEmpty())
            }
        } catch (_: IOException) {
            DiningCatalogResult.Failure(DiningError("NETWORK_ERROR", "网络连接失败，请稍后重试"))
        } catch (_: Throwable) {
            DiningCatalogResult.Failure(DiningError("INVALID_RESPONSE", "服务返回异常"))
        }
    }

    suspend fun fetchStallDetail(stallId: String): DiningResult<DiningStallDetail> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/stalls/$stallId").get().build(),
        DiningStallDetail.serializer(),
    )

    suspend fun listStallReviews(
        stallId: String,
        sort: DiningReviewSort = DiningReviewSort.LATEST,
        cursor: String = "",
        limit: Int = 20,
        bearerToken: String? = null,
    ): DiningResult<DiningReviewPage> {
        val url = "$normalizedBaseUrl/api/v1/stalls/$stallId/reviews".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("sort", sort.wire)
            .addQueryParameter("limit", limit.coerceIn(1, 30).toString())
            .apply { if (cursor.isNotBlank()) addQueryParameter("cursor", cursor) }
            .build()
        val req = Request.Builder().url(url).get().withBearer(bearerToken).build()
        return executeJson(req, DiningReviewPage.serializer())
    }

    suspend fun sendCode(
        email: String,
        purpose: DiningOTPPurpose,
        powToken: String,
        powSolution: String,
    ): DiningResult<Unit> {
        val payload = json.encodeToString(DiningSendCodeRequest.serializer(), DiningSendCodeRequest(email.trim(), purpose))
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/auth/send-code")
            .header("X-PoW-Token", powToken)
            .header("X-PoW-Solution", powSolution)
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return executeUnit(req)
    }

    suspend fun register(
        email: String,
        code: String,
        nickname: String,
        password: String,
        deviceLabel: String = "Android",
    ): DiningResult<DiningAuthResponse> {
        val payload = json.encodeToString(
            DiningRegisterRequest.serializer(),
            DiningRegisterRequest(email.trim(), code.trim(), nickname.trim(), password, deviceLabel),
        )
        return executeJson(
            Request.Builder().url("$normalizedBaseUrl/api/v1/auth/register").post(payload.toRequestBody(jsonMediaType)).build(),
            DiningAuthResponse.serializer(),
        )
    }

    suspend fun login(
        email: String,
        password: String,
        deviceLabel: String = "Android",
    ): DiningResult<DiningAuthResponse> {
        val payload = json.encodeToString(
            DiningLoginRequest.serializer(),
            DiningLoginRequest(email.trim(), password, deviceLabel),
        )
        return executeJson(
            Request.Builder().url("$normalizedBaseUrl/api/v1/auth/login").post(payload.toRequestBody(jsonMediaType)).build(),
            DiningAuthResponse.serializer(),
        )
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String): DiningResult<Unit> {
        val payload = json.encodeToString(
            DiningResetPasswordRequest.serializer(),
            DiningResetPasswordRequest(email.trim(), code.trim(), newPassword),
        )
        return executeUnit(
            Request.Builder().url("$normalizedBaseUrl/api/v1/auth/reset-password").post(payload.toRequestBody(jsonMediaType)).build(),
        )
    }

    suspend fun logout(bearerToken: String): DiningResult<Unit> = executeUnit(
        Request.Builder().url("$normalizedBaseUrl/api/v1/auth/logout").post("{}".toRequestBody(jsonMediaType)).withBearer(bearerToken).build(),
    )

    suspend fun fetchMe(bearerToken: String): DiningResult<DiningUser> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/auth/me").get().withBearer(bearerToken).build(),
        DiningUser.serializer(),
    )

    suspend fun updateProfile(bearerToken: String, nickname: String): DiningResult<DiningUser> {
        val payload = json.encodeToString(DiningUpdateProfileRequest.serializer(), DiningUpdateProfileRequest(nickname.trim()))
        return executeJson(
            Request.Builder().url("$normalizedBaseUrl/api/v1/auth/profile").patch(payload.toRequestBody(jsonMediaType)).withBearer(bearerToken).build(),
            DiningUser.serializer(),
        )
    }

    suspend fun createReview(
        bearerToken: String,
        stallId: String,
        draft: DiningReviewDraft,
        spentYuan: Double?,
        images: List<DiningUploadImage>,
    ): DiningResult<DiningReviewWriteResponse> {
        val body = buildReviewMultipart(draft, spentYuan, images)
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/stalls/$stallId/reviews")
            .withBearer(bearerToken)
            .post(body)
            .build()
        return executeJson(req, DiningReviewWriteResponse.serializer())
    }

    suspend fun updateReview(
        bearerToken: String,
        reviewId: String,
        draft: DiningReviewDraft,
        spentYuan: Double?,
        images: List<DiningUploadImage>,
    ): DiningResult<DiningReviewWriteResponse> {
        val body = buildReviewMultipart(draft, spentYuan, images)
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/reviews/$reviewId")
            .withBearer(bearerToken)
            .put(body)
            .build()
        return executeJson(req, DiningReviewWriteResponse.serializer())
    }

    suspend fun deleteReview(bearerToken: String, reviewId: String): DiningResult<DiningDeleteResponse> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/reviews/$reviewId").withBearer(bearerToken).delete().build(),
        DiningDeleteResponse.serializer(),
    )

    suspend fun listMyReviews(bearerToken: String, cursor: String = ""): DiningResult<DiningReviewPage> {
        val url = "$normalizedBaseUrl/api/v1/me/reviews".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("limit", "20")
            .apply { if (cursor.isNotBlank()) addQueryParameter("cursor", cursor) }
            .build()
        return executeJson(Request.Builder().url(url).get().withBearer(bearerToken).build(), DiningReviewPage.serializer())
    }

    suspend fun setReviewLike(bearerToken: String, reviewId: String, like: Boolean): DiningResult<DiningLikeResponse> {
        val builder = Request.Builder().url("$normalizedBaseUrl/api/v1/reviews/$reviewId/like").withBearer(bearerToken)
        if (like) builder.post("{}".toRequestBody(jsonMediaType)) else builder.delete()
        return executeJson(builder.build(), DiningLikeResponse.serializer())
    }

    suspend fun listFavorites(bearerToken: String): DiningResult<DiningFavoritesResponse> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/me/favorites").get().withBearer(bearerToken).build(),
        DiningFavoritesResponse.serializer(),
    )

    suspend fun setFavorite(bearerToken: String, stallId: String, favorite: Boolean): DiningResult<Unit> {
        val builder = Request.Builder().url("$normalizedBaseUrl/api/v1/me/favorites/$stallId").withBearer(bearerToken)
        if (favorite) builder.put("{}".toRequestBody(jsonMediaType)) else builder.delete()
        return executeUnit(builder.build())
    }

    suspend fun reportReview(
        bearerToken: String,
        reviewId: String,
        reason: DiningReportReason,
        note: String = "",
    ): DiningResult<DiningReportResponse> {
        val payload = json.encodeToString(DiningReportRequest.serializer(), DiningReportRequest(reason, note.trim()))
        return executeJson(
            Request.Builder().url("$normalizedBaseUrl/api/v1/reviews/$reviewId/reports").withBearer(bearerToken).post(payload.toRequestBody(jsonMediaType)).build(),
            DiningReportResponse.serializer(),
        )
    }

    private fun buildReviewMultipart(
        draft: DiningReviewDraft,
        spentYuan: Double?,
        images: List<DiningUploadImage>,
    ): MultipartBody {
        val payloadJson = json.encodeToString(
            DiningReviewPayload.serializer(),
            DiningReviewPayload(
                tasteScore = draft.tasteScore,
                valueScore = draft.valueScore,
                speedScore = draft.speedScore,
                content = draft.content.trim(),
                spentYuan = spentYuan,
                recommendedDish = draft.recommendedDish.trim(),
                keepImageIds = draft.keepImageIds,
            ),
        )
        return MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("payload", payloadJson)
            .apply {
                for (img in images) {
                    addFormDataPart(
                        "images",
                        img.fileName,
                        img.bytes.toRequestBody(img.mimeType.toMediaType()),
                    )
                }
            }
            .build()
    }

    private fun Request.Builder.withBearer(token: String?): Request.Builder {
        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
        return this
    }

    private suspend fun <T> executeJson(request: Request, serializer: KSerializer<T>): DiningResult<T> =
        withContext(ioDispatcher) {
            try {
                client.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext DiningResult.Failure(parseError(resp.code, bodyStr))
                    }
                    DiningResult.Success(json.decodeFromString(serializer, bodyStr))
                }
            } catch (_: IOException) {
                DiningResult.Failure(DiningError("NETWORK_ERROR", "网络连接失败，请稍后重试"))
            } catch (_: Throwable) {
                DiningResult.Failure(DiningError("INVALID_RESPONSE", "服务返回异常"))
            }
        }

    private suspend fun executeUnit(request: Request): DiningResult<Unit> =
        withContext(ioDispatcher) {
            try {
                client.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext DiningResult.Failure(parseError(resp.code, bodyStr))
                    }
                    DiningResult.Success(Unit)
                }
            } catch (_: IOException) {
                DiningResult.Failure(DiningError("NETWORK_ERROR", "网络连接失败，请稍后重试"))
            } catch (_: Throwable) {
                DiningResult.Failure(DiningError("INVALID_RESPONSE", "服务返回异常"))
            }
        }

    private fun parseError(httpStatus: Int, bodyStr: String): DiningError {
        val env = runCatching { json.decodeFromString(DiningErrorEnvelope.serializer(), bodyStr) }.getOrNull()
        val code = env?.error?.code.orEmpty().ifBlank { "HTTP_$httpStatus" }
        val msg = diningErrorMessage(code, env?.error?.message.orEmpty())
        return DiningError(code = code, message = msg, retryAfterSeconds = env?.retryAfterSeconds ?: 0, httpStatus = httpStatus)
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
