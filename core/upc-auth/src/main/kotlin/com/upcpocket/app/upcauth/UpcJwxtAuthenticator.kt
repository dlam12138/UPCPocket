package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId

/** 公开版教务认证器已闭源并固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcJwxtAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) : JwxtAuthenticator {
    override suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcJwxtAuthResult = UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.ACCESS_DENIED)

    override fun clearSession() = Unit
}
