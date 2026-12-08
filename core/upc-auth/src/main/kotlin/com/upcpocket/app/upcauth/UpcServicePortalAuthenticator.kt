package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId

/** e站通在线入口已于 2026-12-08 闭源，公开版仅保留接口占位。 */
object UpcServicePortalAuthEndpoints {
    const val CAS_HOST = "closed-source.invalid"
    const val HOST = UpcServicePortalCookie.HOST
    const val REDIRECT_URL = "https://closed-source.invalid"
    const val CALLBACK_SERVICE_URL = "https://closed-source.invalid"
    const val SESSION_CHECK_URL = "https://closed-source.invalid"
    const val SERVICE = CALLBACK_SERVICE_URL
}

/** 公开版 e站通认证器固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcServicePortalAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val repository: SchoolCredentialAccess,
) : ServicePortalAuthenticator {
    override suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcServicePortalAuthResult =
        UpcServicePortalAuthResult.Failure(UpcServicePortalAuthFailure.ACCESS_DENIED)

    override fun clearSession() = Unit
}
