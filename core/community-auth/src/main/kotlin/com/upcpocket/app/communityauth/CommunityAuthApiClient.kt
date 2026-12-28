package com.upcpocket.app.communityauth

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
private data class CommunitySendCodeRequest(val email: String, val purpose: CommunityOTPPurpose)

@Serializable
private data class CommunityRegisterRequest(
    val email: String,
    val code: String,
    val nickname: String,
    val password: String,
    val deviceLabel: String = "Android",
)

@Serializable
private data class CommunityLoginRequest(
    val email: String,
    val password: String,
    val deviceLabel: String = "Android",
)

@Serializable
private data class CommunityResetPasswordRequest(
    val email: String,
    val code: String,
    val newPassword: String,
)

@Serializable
private data class CommunityUpdateProfileRequest(val nickname: String)

@Serializable
private data class CommunityDeleteAccountRequest(val password: String)

@Serializable
private data class CommunityLogoutAck(
    val loggedOut: Boolean = false,
    val allDevices: Boolean = false,
)

@Serializable
private data class CommunityErrorDetail(val code: String = "", val message: String = "")

@Serializable
private data class CommunityErrorEnvelope(
    val error: CommunityErrorDetail? = null,
    val retryAfterSeconds: Int = 0,
)

/**
 * Stateless HTTPS client for shared community campus-email authentication
 * hosted at https://dining.upcpocket.cn. Disables redirects and never attaches
 * school CAS credentials, cookies, or device identifiers.
 */
class CommunityAuthApiClient(
    baseUrl: String = COMMUNITY_AUTH_DEFAULT_BASE_URL,
    allowInsecureForTests: Boolean = false,
    private val client: OkHttpClient = defaultClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val normalizedBaseUrl: String = baseUrl.trimEnd('/').also { trimmed ->
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid community auth base URL")
        if (parsed.scheme != "https" && !(allowInsecureForTests && parsed.scheme == "http")) {
            throw IllegalArgumentException("Community auth base URL must use HTTPS")
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchMeta(): CommunityAuthResult<CommunityAuthMeta> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/meta").get().build(),
        CommunityAuthMeta.serializer(),
    )

    suspend fun fetchChallenge(): CommunityAuthResult<CommunityChallenge> = executeJson(
        Request.Builder().url("$normalizedBaseUrl/api/v1/challenge").get().build(),
        CommunityChallenge.serializer(),
    )

    suspend fun sendCode(
        email: String,
        purpose: CommunityOTPPurpose,
        powToken: String,
        powSolution: String,
    ): CommunityAuthResult<Unit> {
        val payload = json.encodeToString(
            CommunitySendCodeRequest.serializer(),
            CommunitySendCodeRequest(email.trim(), purpose),
        )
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
    ): CommunityAuthResult<CommunityAuthResponse> {
        val payload = json.encodeToString(
            CommunityRegisterRequest.serializer(),
            CommunityRegisterRequest(email.trim(), code.trim(), nickname.trim(), password, deviceLabel),
        )
        return executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/auth/register")
                .post(payload.toRequestBody(jsonMediaType))
                .build(),
            CommunityAuthResponse.serializer(),
        )
    }

    suspend fun login(
        email: String,
        password: String,
        deviceLabel: String = "Android",
    ): CommunityAuthResult<CommunityAuthResponse> {
        val payload = json.encodeToString(
            CommunityLoginRequest.serializer(),
            CommunityLoginRequest(email.trim(), password, deviceLabel),
        )
        return executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/auth/login")
                .post(payload.toRequestBody(jsonMediaType))
                .build(),
            CommunityAuthResponse.serializer(),
        )
    }

    suspend fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
    ): CommunityAuthResult<Unit> {
        val payload = json.encodeToString(
            CommunityResetPasswordRequest.serializer(),
            CommunityResetPasswordRequest(email.trim(), code.trim(), newPassword),
        )
        return executeUnit(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/auth/reset-password")
                .post(payload.toRequestBody(jsonMediaType))
                .build(),
        )
    }

    suspend fun logout(bearerToken: String): CommunityAuthResult<Unit> {
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/auth/logout")
            .post("{}".toRequestBody(jsonMediaType))
            .withBearer(bearerToken)
            .build()
        return when (val res = executeJson(req, CommunityLogoutAck.serializer())) {
            is CommunityAuthResult.Success -> {
                if (res.value.loggedOut) CommunityAuthResult.Success(Unit)
                else CommunityAuthResult.Failure(CommunityAuthError("INVALID_RESPONSE", "服务端未确认退出"))
            }
            is CommunityAuthResult.Failure -> res
        }
    }

    suspend fun logoutAll(bearerToken: String): CommunityAuthResult<Unit> {
        val req = Request.Builder()
            .url("$normalizedBaseUrl/api/v1/auth/logout-all")
            .post("{}".toRequestBody(jsonMediaType))
            .withBearer(bearerToken)
            .build()
        return when (val res = executeJson(req, CommunityLogoutAck.serializer())) {
            is CommunityAuthResult.Success -> {
                if (res.value.loggedOut && res.value.allDevices) CommunityAuthResult.Success(Unit)
                else CommunityAuthResult.Failure(CommunityAuthError("INVALID_RESPONSE", "服务端未确认退出全部设备"))
            }
            is CommunityAuthResult.Failure -> res
        }
    }

    suspend fun fetchMe(bearerToken: String): CommunityAuthResult<CommunityUser> = executeJson(
        Request.Builder()
            .url("$normalizedBaseUrl/api/v1/auth/me")
            .get()
            .withBearer(bearerToken)
            .build(),
        CommunityUser.serializer(),
    )

    suspend fun updateProfile(
        bearerToken: String,
        nickname: String,
    ): CommunityAuthResult<CommunityUser> {
        val payload = json.encodeToString(
            CommunityUpdateProfileRequest.serializer(),
            CommunityUpdateProfileRequest(nickname.trim()),
        )
        return executeJson(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/auth/profile")
                .patch(payload.toRequestBody(jsonMediaType))
                .withBearer(bearerToken)
                .build(),
            CommunityUser.serializer(),
        )
    }

    suspend fun deleteAccount(
        bearerToken: String,
        password: String,
    ): CommunityAuthResult<Unit> {
        val payload = json.encodeToString(
            CommunityDeleteAccountRequest.serializer(),
            CommunityDeleteAccountRequest(password),
        )
        return executeUnit(
            Request.Builder()
                .url("$normalizedBaseUrl/api/v1/auth/me")
                .delete(payload.toRequestBody(jsonMediaType))
                .withBearer(bearerToken)
                .build(),
        )
    }

    private fun Request.Builder.withBearer(token: String?): Request.Builder {
        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
        return this
    }

    private suspend fun <T> executeJson(
        request: Request,
        serializer: KSerializer<T>,
    ): CommunityAuthResult<T> = withContext(ioDispatcher) {
        try {
            client.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CommunityAuthResult.Failure(parseError(resp.code, bodyStr))
                }
                CommunityAuthResult.Success(json.decodeFromString(serializer, bodyStr))
            }
        } catch (_: IOException) {
            CommunityAuthResult.Failure(CommunityAuthError("NETWORK_ERROR", communityAuthErrorMessage("NETWORK_ERROR")))
        } catch (_: Throwable) {
            CommunityAuthResult.Failure(CommunityAuthError("INVALID_RESPONSE", "服务返回异常"))
        }
    }

    private suspend fun executeUnit(request: Request): CommunityAuthResult<Unit> =
        withContext(ioDispatcher) {
            try {
                client.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext CommunityAuthResult.Failure(parseError(resp.code, bodyStr))
                    }
                    CommunityAuthResult.Success(Unit)
                }
            } catch (_: IOException) {
                CommunityAuthResult.Failure(CommunityAuthError("NETWORK_ERROR", communityAuthErrorMessage("NETWORK_ERROR")))
            } catch (_: Throwable) {
                CommunityAuthResult.Failure(CommunityAuthError("INVALID_RESPONSE", "服务返回异常"))
            }
        }

    private fun parseError(httpStatus: Int, bodyStr: String): CommunityAuthError {
        val env = runCatching {
            json.decodeFromString(CommunityErrorEnvelope.serializer(), bodyStr)
        }.getOrNull()
        val code = env?.error?.code.orEmpty().ifBlank { "HTTP_$httpStatus" }
        val msg = communityAuthErrorMessage(code, env?.error?.message.orEmpty())
        return CommunityAuthError(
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
