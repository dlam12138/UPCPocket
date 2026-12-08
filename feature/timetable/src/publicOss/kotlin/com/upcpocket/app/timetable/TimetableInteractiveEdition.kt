package com.upcpocket.app.timetable

import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock

internal suspend fun TimetableService.beginEditionInteractiveLogin(): String? {
    commitMutex.withLock {
        interactiveContext = null
        _state.update { it.copy(interactionUrl = null, message = "该接口已闭源，公开版不提供网页登录。") }
    }
    return null
}

@Suppress("UNUSED_PARAMETER")
internal suspend fun TimetableService.adoptEditionInteractiveCookies(
    cookieHeader: String, operationId: String?, diagnosticOperation: DiagnosticOperation?,
): Boolean = false
