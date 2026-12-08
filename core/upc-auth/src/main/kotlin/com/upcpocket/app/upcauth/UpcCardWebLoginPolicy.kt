package com.upcpocket.app.upcauth

import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticCallbackState
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticNavigationFrame
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.Diagnostics

sealed class UpcCardWebNavigation {
    data object Allow : UpcCardWebNavigation()
    data object Block : UpcCardWebNavigation()

    class Upgrade(val url: String) : UpcCardWebNavigation() {
        override fun toString() = "UpcCardWebNavigation.Upgrade([REDACTED])"
    }

    class Complete(val url: String) : UpcCardWebNavigation() {
        override fun toString() = "UpcCardWebNavigation.Complete([REDACTED])"
    }
}

/** 校园卡 WebView 策略已于 2026-12-08 闭源；公开版固定拦截所有导航。 */
object UpcCardWebLoginPolicy {
    val entryUrl: String = "https://closed-source.invalid"

    fun inspect(
        @Suppress("UNUSED_PARAMETER") url: String,
        @Suppress("UNUSED_PARAMETER") method: String,
        isMainFrame: Boolean,
        operation: DiagnosticOperation? = null,
    ): UpcCardWebNavigation {
        operation?.let { active ->
            runCatching {
                Diagnostics.record(
                    module = DiagnosticModule.CARD,
                    action = DiagnosticAction.AUTH_STOP,
                    result = DiagnosticResult.BLOCKED,
                    reason = DiagnosticReason.POLICY,
                    phase = DiagnosticPhase.WEBVIEW_NAVIGATION,
                    detail = DiagnosticDetail.WEBVIEW_NAVIGATION_BLOCKED,
                    operation = active,
                    callbackState = DiagnosticCallbackState.NOT_APPLICABLE,
                    navigationFrame = if (isMainFrame) DiagnosticNavigationFrame.MAIN
                    else DiagnosticNavigationFrame.SUB,
                )
            }
        }
        return UpcCardWebNavigation.Block
    }
}
