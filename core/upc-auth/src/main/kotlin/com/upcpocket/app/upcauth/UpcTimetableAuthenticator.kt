package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId

/** 课表在线接口已于 2026-12-08 闭源，公开版仅保留占位端点常量。 */
object UpcTimetableAuthEndpoints {
    const val CAS_HOST = "closed-source.invalid"
    const val APP_HOST = "closed-source.invalid"
    const val PAGE_URL = "https://closed-source.invalid"
    const val INDEX_URL = "https://closed-source.invalid"
    const val SERVICE = "https://closed-source.invalid"
    const val LOGIN_URL = "https://closed-source.invalid"
}

/** 公开版课表认证器固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcTimetableAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) : TimetableAuthenticator {
    override suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcAuthResult = UpcAuthResult.Failure(UpcAuthFailure.ACCESS_DENIED)
}
