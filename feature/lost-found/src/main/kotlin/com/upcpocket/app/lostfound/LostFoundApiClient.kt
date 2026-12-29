package com.upcpocket.app.lostfound

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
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
private data class FeedApiEnvelope(
    val items: List<LostFoundPostSummary> = emptyList(),
    val nextCursor: String = "",
)

@Serializable
private data class MyPostStatusRequestEnvelope(
    val items: List<LostFoundMyPostStatusRequestItem>,
)

@Serializable
private data class MyPostStatusResponseEnvelope(
    val items: List<LostFoundMyPostStatusItem> = emptyList(),
)

@Serializable
private data class ReportRequestPayload(
    val reasonCode: LostFoundReportReason,
    val note: String = "",
)

@Serializable
private data class ErrorDetailPayload(
    val code: String = "",
    val message: String = "",
)

@Serializable
private data class ErrorEnvelope(
    val error: ErrorDetailPayload? = null,
    val retryAfterSeconds: Int = 0,
)

/**
 * Stateless HTTPS client for the standalone Go lost-found backend.
 * Disables redirects and never sends school credentials, cookies, or device identifiers.
 */
class LostFoundApiClient(
    baseUrl: String = LOST_FOUND_DEFAULT_BASE_URL,
    allowInsecureForTests: Boolean = false,
    internal val client: OkHttpClient = defaultClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal val normalizedBaseUrl: String = baseUrl.trimEnd('/').also { trimmed ->
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid lost-found base URL")
        if (parsed.scheme != "https" && !(allowInsecureForTests && parsed.scheme == "http")) {
            throw IllegalArgumentException("lost-found base URL must use HTTPS")
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchMeta(): LostFoundResult<LostFoundMeta> = executeJson(
        Request.Builder()
            .url("$normalizedBaseUrl/api/v1/meta")
            .get()
            .build(),
        LostFoundMeta.serializer(),
    )

    suspend fun fetchChallenge(): LostFoundResult<LostFoundChallenge> = executeJson(
        Request.Builder()
            .url("$normalizedBaseUrl/api/v1/challenge")
            .get()
            .build(),
        LostFoundChallenge.serializer(),
    )

    suspend fun listPosts(
        type: LostFoundPostType? = null,
        campus: LostFoundCampus? = null,
        category: LostFoundCategory? = null,
        query: String = "",
        cursor: String = "",
        limit: Int = 20,
    ): LostFoundResult<LostFoundFeedPage> {
        val urlBuilder = "$normalizedBaseUrl/api/v1/posts".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("limit", limit.coerceIn(1, 30).toString())
        if (type != null) urlBuilder.addQueryParameter("type", type.name)
        if (campus != null) urlBuilder.addQueryParameter("campus", campus.name)
        if (category != null) urlBuilder.addQueryParameter("category", category.name)
        val trimmedQ = query.trim()
        if (trimmedQ.isNotEmpty()) urlBuilder.addQueryParameter("q", trimmedQ)
        if (cursor.isNotBlank()) urlBuilder.addQueryParameter("cursor", cursor)

        return when (
            val res = executeJson(
                Request.Builder().url(urlBuilder.build()).get().build(),
                FeedApiEnvelope.serializer(),
            )
        ) {
            is LostFoundResult.Success ->
                LostFoundResult.Success(LostFoundFeedPage(res.value.items, res.value.nextCursor))
            is LostFoundResult.Failure -> res
        }
    }

    suspend fun getPostDetail(postId: String): LostFoundResult<LostFoundPostDetail> = executeJson(
        Request.Builder()
            .url("$normalizedBaseUrl/api/v1/posts/$postId")
            .get()
            .build(),
        LostFoundPostDetail.serializer(),
    )

    suspend fun createPost(
        draft: LostFoundCreateDraft,
        challengeToken: String,
        powSolution: String,
    ): LostFoundResult<LostFoundCreateResponse> {
        val payloadObj = LostFoundCreatePayload(
            type = draft.type,
            campus = draft.campus,
            category = draft.category,
            title = draft.title.trim(),
            description = draft.description.trim(),
            location = draft.location.trim(),
            contact = draft.contact.trim(),
            pickupLocation = if (draft.type == LostFoundPostType.FOUND) draft.pickupLocation.trim() else "",
            occurredAt = draft.occurredAt.trim(),
        )
        val payloadJson = json.encodeToString(payloadObj)
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("payload", payloadJson)
        draft.images.forEachIndexed { idx, img ->
            val mediaType = img.mimeType.toMediaType()
            multipart.addFormDataPart(
                "images",
                img.fileName.ifBlank { "image_${idx + 1}.webp" },
                img.bytes.toRequestBody(mediaType),
            )
        }
        val request = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/posts")
            .header("X-PoW-Challenge", challengeToken)
            .header("X-PoW-Solution", powSolution)
            .post(multipart.build())
            .build()
        return executeCreatePost(request)
    }

    private suspend fun executeCreatePost(request: Request): LostFoundResult<LostFoundCreateResponse> =
        withContext(ioDispatcher) {
            val unknownMsg = "网络中断或响应超时，无法确认是否已发布成功；请先刷新失物招领列表核对，确认未发布后再重试"
            try {
                client.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.code == 502 || resp.code == 504) {
                        return@withContext LostFoundResult.Failure(
                            LostFoundErrorCode.PUBLISH_RESULT_UNKNOWN,
                            unknownMsg,
                        )
                    }
                    if (!resp.isSuccessful) {
                        return@withContext parseFailure(resp.code, raw)
                    }
                    val parsed = json.decodeFromString(LostFoundCreateResponse.serializer(), raw)
                    LostFoundResult.Success(parsed)
                }
            } catch (_: IOException) {
                LostFoundResult.Failure(LostFoundErrorCode.PUBLISH_RESULT_UNKNOWN, unknownMsg)
            } catch (_: Exception) {
                LostFoundResult.Failure(LostFoundErrorCode.PUBLISH_RESULT_UNKNOWN, unknownMsg)
            }
        }

    suspend fun resolvePost(postId: String, manageToken: String): LostFoundResult<LostFoundResolveResponse> =
        executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/posts/$postId/resolve")
                .header("X-Manage-Token", manageToken)
                .post("{}".toRequestBody(jsonMediaType))
                .build(),
            LostFoundResolveResponse.serializer(),
        )

    suspend fun deletePost(postId: String, manageToken: String): LostFoundResult<Boolean> =
        withContext(ioDispatcher) {
            val request = Request.Builder()
                .url("$normalizedBaseUrl/api/v1/posts/$postId")
                .header("X-Manage-Token", manageToken)
                .delete()
                .build()
            try {
                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        LostFoundResult.Success(true)
                    } else {
                        parseFailure(resp.code, body)
                    }
                }
            } catch (_: IOException) {
                LostFoundResult.Failure(LostFoundErrorCode.NETWORK_ERROR, "无法连接失物招领服务，请检查网络")
            } catch (_: Exception) {
                LostFoundResult.Failure(LostFoundErrorCode.INVALID_RESPONSE, "服务响应异常")
            }
        }

    suspend fun reportPost(
        postId: String,
        reason: LostFoundReportReason,
        note: String,
        challengeToken: String,
        powSolution: String,
    ): LostFoundResult<LostFoundReportResult> {
        val body = json.encodeToString(ReportRequestPayload(reasonCode = reason, note = note.trim()))
        val request = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/posts/$postId/reports")
            .header("X-PoW-Challenge", challengeToken)
            .header("X-PoW-Solution", powSolution)
            .post(body.toRequestBody(jsonMediaType))
            .build()
        return executeJson(request, LostFoundReportResult.serializer())
    }

    suspend fun fetchMyPostsStatus(
        items: List<LostFoundMyPostStatusRequestItem>,
    ): LostFoundResult<List<LostFoundMyPostStatusItem>> {
        if (items.isEmpty()) return LostFoundResult.Success(emptyList())
        val payload = json.encodeToString(MyPostStatusRequestEnvelope(items.take(20)))
        val request = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/my-posts/status")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return when (val res = executeJson(request, MyPostStatusResponseEnvelope.serializer())) {
            is LostFoundResult.Success -> LostFoundResult.Success(res.value.items)
            is LostFoundResult.Failure -> res
        }
    }

    /** Resolves relative image API paths strictly against normalizedBaseUrl. */
    fun resolveImageUrl(relativePath: String): String? {
        val trimmed = relativePath.trim()
        if (!trimmed.startsWith("/api/v1/images/")) return null
        return "$normalizedBaseUrl$trimmed"
    }

    private suspend fun <T> executeJson(
        request: Request,
        serializer: KSerializer<T>,
    ): LostFoundResult<T> =
        withContext(ioDispatcher) {
            try {
                client.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext parseFailure(resp.code, raw)
                    }
                    val parsed = json.decodeFromString(serializer, raw)
                    LostFoundResult.Success(parsed)
                }
            } catch (_: IOException) {
                LostFoundResult.Failure(LostFoundErrorCode.NETWORK_ERROR, "无法连接失物招领服务，请检查网络")
            } catch (_: Exception) {
                LostFoundResult.Failure(LostFoundErrorCode.INVALID_RESPONSE, "服务响应格式无法识别")
            }
        }

    private fun parseFailure(httpStatus: Int, rawBody: String): LostFoundResult.Failure {
        val parsed = runCatching { json.decodeFromString<ErrorEnvelope>(rawBody) }.getOrNull()
        val detail = parsed?.error
        val code = LostFoundErrorCode.fromRaw(detail?.code)
        val fallbackMsg = when (httpStatus) {
            429 -> "操作过于频繁，请稍后再试"
            503 -> "服务暂时不可用或处于维护状态"
            404 -> "未找到对应信息"
            410 -> "该信息已超过 7 天并失效"
            403 -> "无权执行该操作"
            else -> "请求失败（$httpStatus）"
        }
        val msg = detail?.message?.takeIf { it.isNotBlank() } ?: fallbackMsg
        return LostFoundResult.Failure(
            code = code,
            message = msg,
            retryAfterSeconds = parsed?.retryAfterSeconds ?: 0,
        )
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
