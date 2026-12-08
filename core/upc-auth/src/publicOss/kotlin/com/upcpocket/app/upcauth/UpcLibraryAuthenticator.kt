package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId

/** 图书馆座位在线认证已于 2026-12-08 闭源，公开版仅保留占位端点。 */
object UpcLibraryAuthEndpoints {
    const val CAS_HOST = "closed-source.invalid"
    const val LIBRARY_HOST = "closed-source.invalid"
    const val ENTRY_URL = "https://closed-source.invalid"
    const val SERVICE = "https://closed-source.invalid"
    const val SSO_AUTH_URL = "https://closed-source.invalid"
    const val USER_URL = "https://closed-source.invalid"
    const val MAX_REDIRECT_HOPS = 0
}

data class UpcLibraryUser(
    val id: String,
    val username: String,
    val name: String,
)

enum class UpcLibraryAuthFailure {
    INVALID_CREDENTIALS,
    INTERACTION_REQUIRED,
    NETWORK_UNAVAILABLE,
    TLS_ERROR,
    UPSTREAM_ERROR,
    PROTOCOL_ERROR,
    ACCOUNT_UNAVAILABLE,
    ACCOUNT_CHANGED,
    ACCESS_DENIED,
    IDENTITY_MISMATCH,
}

sealed interface UpcLibraryAuthResult {
    data class Success(
        val seatToken: String,
        val user: UpcLibraryUser,
    ) : UpcLibraryAuthResult

    data class Failure(
        val reason: UpcLibraryAuthFailure,
        val interactionUrl: String? = null,
    ) : UpcLibraryAuthResult
}

/** 公开版图书馆认证器固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcLibraryAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) {
    suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcLibraryAuthResult = UpcLibraryAuthResult.Failure(UpcLibraryAuthFailure.ACCESS_DENIED)
}
