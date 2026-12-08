package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId

/** 超星座位登录已于 2026-12-08 按安全要求闭源，公开版仅保留接口占位常量。 */
object UpcChaoxingAuthEndpoints {
    const val CAS_HOST = "closed-source.invalid"
    const val TYRZFW_HOST = "closed-source.invalid"
    const val PASSPORT2_API_HOST = "closed-source.invalid"
    const val OFFICE_HOST = "closed-source.invalid"
    const val I_CHAOXING_HOST = "closed-source.invalid"
    const val CHAOXING_COOKIE_DOMAIN = "closed-source.invalid"

    const val FID_ENC = ""
    const val MAPP_ID = ""

    const val SEAT_ENTRY = "https://closed-source.invalid"
    const val LEGACY_SEAT_ENTRY = "https://closed-source.invalid"
    const val TYRZFW_INIT_PATH = ""
    const val TYRZFW_CALLBACK_PATH = ""
    const val PASSPORT2_CASRECEIVE_PATH = ""
    const val OFFICE_SEAT_PATH = ""
    const val OFFICE_LEGACY_SEAT_PATH = ""
    const val CAS_SERVICE = "https://closed-source.invalid"
    const val MAX_REDIRECT_HOPS = 0
}

enum class UpcChaoxingAuthFailure {
    INVALID_CREDENTIALS,
    INTERACTION_REQUIRED,
    NETWORK_UNAVAILABLE,
    TLS_ERROR,
    UPSTREAM_ERROR,
    PROTOCOL_ERROR,
    ACCOUNT_UNAVAILABLE,
    ACCOUNT_CHANGED,
    ACCESS_DENIED,
}

sealed interface UpcChaoxingAuthResult {
    data class Success(val cookieHeader: String) : UpcChaoxingAuthResult {
        override fun toString(): String = "Success(cookieHeader=<redacted>)"
    }

    data class Failure(
        val reason: UpcChaoxingAuthFailure,
        val interactionUrl: String? = null,
    ) : UpcChaoxingAuthResult
}

/** 公开版超星认证器固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcChaoxingAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) {
    suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcChaoxingAuthResult = UpcChaoxingAuthResult.Failure(UpcChaoxingAuthFailure.ACCESS_DENIED)
}
