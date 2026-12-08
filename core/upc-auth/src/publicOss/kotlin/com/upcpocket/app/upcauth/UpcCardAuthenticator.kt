package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.Diagnostics

enum class UpcCardAuthFailure {
    ACCOUNT_UNAVAILABLE, ACCOUNT_CHANGED, INTERACTION_REQUIRED, INVALID_CREDENTIALS,
    NETWORK_UNAVAILABLE, TLS_ERROR, PROTOCOL_ERROR, ACCESS_DENIED, UPSTREAM_ERROR,
}

sealed interface UpcCardAuthResult {
    class Success(val token: String) : UpcCardAuthResult {
        override fun toString() = "UpcCardAuthResult.Success([REDACTED])"
    }

    data class Failure(val reason: UpcCardAuthFailure) : UpcCardAuthResult
}

/** 校园卡平台认证已于 2026-12-08 闭源；公开版不读取账密、不发起网络请求。 */
class UpcCardAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) {
    suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcCardAuthResult {
        recordBlockedDiagnostic()
        return UpcCardAuthResult.Failure(UpcCardAuthFailure.ACCESS_DENIED)
    }

    suspend fun completeWebLoginResult(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
        @Suppress("UNUSED_PARAMETER") resultUrl: String,
        operation: DiagnosticOperation? = null,
    ): UpcCardAuthResult {
        recordBlockedDiagnostic(operation)
        return UpcCardAuthResult.Failure(UpcCardAuthFailure.ACCESS_DENIED)
    }

    private fun recordBlockedDiagnostic(operation: DiagnosticOperation? = null) {
        recordUpcAuthDiagnostic(
            operation = operation ?: Diagnostics.beginOperation(),
            module = DiagnosticModule.CARD,
            action = DiagnosticAction.AUTH_STOP,
            result = DiagnosticResult.BLOCKED,
            phase = DiagnosticPhase.AUTH,
            detail = DiagnosticDetail.AUTH_REQUIRED,
            reason = DiagnosticReason.POLICY,
        )
    }
}
