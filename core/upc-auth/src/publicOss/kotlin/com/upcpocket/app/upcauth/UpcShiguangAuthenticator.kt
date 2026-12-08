package com.upcpocket.app.upcauth

import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticCallbackState
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticNavigationFrame
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult

/** 公开版石光认证器固定 fail-closed，不读取账密、不发起网络请求。 */
class UpcShiguangAuthenticator(
    @Suppress("UNUSED_PARAMETER") private val credentials: SchoolCredentialAccess,
) : ShiguangAuthenticator, ShiguangInteractiveAuthenticator {

    override val entryUrl: String get() = UpcShiguangWebLoginPolicy.entryUrl

    override fun inspectWebNavigation(
        url: String,
        method: String,
        isMainFrame: Boolean,
        kind: ShiguangWebRequestKind,
        operation: DiagnosticOperation?,
    ): UpcShiguangWebNavigation {
        operation?.let { active ->
            recordUpcAuthDiagnostic(
                active,
                DiagnosticModule.SHIGUANG,
                action = DiagnosticAction.AUTH_STAGE,
                result = DiagnosticResult.BLOCKED,
                phase = DiagnosticPhase.WEBVIEW_NAVIGATION,
                detail = DiagnosticDetail.WEBVIEW_NAVIGATION_BLOCKED,
                reason = DiagnosticReason.POLICY,
                callbackState = DiagnosticCallbackState.NOT_APPLICABLE,
                navigationFrame = if (isMainFrame) DiagnosticNavigationFrame.MAIN
                else DiagnosticNavigationFrame.SUB,
            )
        }
        return UpcShiguangWebNavigation.Block
    }

    override suspend fun authenticate(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
    ): UpcShiguangAuthResult = UpcShiguangAuthResult.Failure(UpcShiguangAuthFailure.ACCESS_DENIED)

    override suspend fun completeWebLoginResult(
        @Suppress("UNUSED_PARAMETER") expectedAccountId: SchoolAccountId,
        @Suppress("UNUSED_PARAMETER") expectedCredentialGeneration: Long,
        @Suppress("UNUSED_PARAMETER") callbackUrl: String,
        operation: DiagnosticOperation?,
    ): UpcShiguangAuthResult {
        operation?.let { active ->
            recordUpcAuthDiagnostic(
                active,
                DiagnosticModule.SHIGUANG,
                action = DiagnosticAction.AUTH_STOP,
                result = DiagnosticResult.BLOCKED,
                phase = DiagnosticPhase.WEBVIEW_CALLBACK,
                detail = DiagnosticDetail.AUTH_REQUIRED,
                reason = DiagnosticReason.POLICY,
                callbackState = DiagnosticCallbackState.REJECTED,
            )
        }
        return UpcShiguangAuthResult.Failure(UpcShiguangAuthFailure.ACCESS_DENIED)
    }
}
