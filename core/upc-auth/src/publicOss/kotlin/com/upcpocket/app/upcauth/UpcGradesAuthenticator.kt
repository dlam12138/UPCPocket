package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId

/** 成绩在线接口已于 2026-12-08 按安全要求闭源，公开版仅保留接口占位常量。 */
object UpcGradesAuthEndpoints {
    const val CAS_HOST = "closed-source.invalid"
    const val APP_HOST = "closed-source.invalid"
    const val PAGE_URL = "https://closed-source.invalid"
    const val INDEX_URL = "https://closed-source.invalid"
    const val SERVICE = "https://closed-source.invalid"
    const val LOGIN_URL = "https://closed-source.invalid"
}

interface GradesAuthenticator {
    suspend fun authenticate(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: Long,
    ): UpcAuthResult
}

/** 公开版成绩认证器固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcGradesAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) : GradesAuthenticator {
    override suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcAuthResult = UpcAuthResult.Failure(UpcAuthFailure.ACCESS_DENIED)
}
