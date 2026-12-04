package com.upcpocket.app.diagnostics

import com.upcpocket.app.data.prefs.UiPrefsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class DiagnosticSettingsState(
    val enabled: Boolean = false,
    val busy: Boolean = true,
    val pendingDisableSave: Boolean = false,
    val pendingDisableClear: Boolean = false,
    val message: String? = null,
)

/** Application-owned operations continue if the About screen leaves composition. */
internal class DiagnosticSettings(
    private val setCollection: (Boolean) -> Unit,
    private val readPreference: suspend () -> Boolean,
    private val savePreference: suspend (Boolean) -> Unit,
    private val clearRecords: suspend () -> Boolean,
    private val scope: CoroutineScope,
) {
    constructor(store: DiagnosticStore, prefs: UiPrefsStore) : this(
        store::setEnabled,
        { prefs.flow.first().diagnosticsEnabled },
        { prefs.setDiagnosticsEnabled(it); Unit },
        store::clearNow,
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    private val mutableState = MutableStateFlow(DiagnosticSettingsState())
    val state: StateFlow<DiagnosticSettingsState> = mutableState.asStateFlow()
    private var restoring = false

    fun restore() {
        if (restoring) return
        restoring = true
        mutableState.value = mutableState.value.copy(busy = true)
        scope.launch {
            try {
                val enabled = tryOperation { readPreference() }.getOrElse {
                    setCollection(false)
                    mutableState.value = DiagnosticSettingsState(
                        busy = false, message = "诊断设置读取失败，记录已暂停。",
                    )
                    return@launch
                }
                if (enabled) {
                    setCollection(true)
                    mutableState.value = DiagnosticSettingsState(enabled = true, busy = false)
                } else {
                    setCollection(false)
                    val cleared = tryOperation { clearRecords() }.getOrDefault(false)
                    mutableState.value = DiagnosticSettingsState(
                        busy = false, pendingDisableClear = !cleared,
                        message = if (cleared) null else "记录已关闭，清除未完成，请重试。",
                    )
                }
            } finally {
                restoring = false
            }
        }
    }

    private suspend fun <T> tryOperation(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    fun setEnabled(enabled: Boolean) {
        if (mutableState.value.busy) return
        if (enabled && (mutableState.value.pendingDisableSave || mutableState.value.pendingDisableClear)) return
        // Pause before any asynchronous persistence or cleanup.
        setCollection(false)
        val pendingBefore = mutableState.value.pendingDisableSave
        mutableState.value = DiagnosticSettingsState(busy = true, pendingDisableSave = pendingBefore || !enabled)
        scope.launch {
            val saved = tryOperation { savePreference(enabled) }.isSuccess
            val cleared = if (!enabled) tryOperation { clearRecords() }.getOrDefault(false) else true
            val active = enabled && saved
            val pendingDisableSave = if (saved) false else pendingBefore || !enabled
            setCollection(active)
            val message = when {
                pendingDisableSave && !cleared -> "停用偏好待保存，记录已暂停。清除未完成，请重试。"
                pendingDisableSave -> "停用偏好待保存，记录已暂停。请重试关闭并清除。"
                !saved -> "设置保存失败，记录已暂停。请重试。"
                !cleared -> "记录已关闭，清除未完成，请重试。"
                else -> null
            }
            mutableState.value = DiagnosticSettingsState(
                enabled = active, busy = false, pendingDisableSave = pendingDisableSave,
                pendingDisableClear = !enabled && !cleared, message = message,
            )
        }
    }

    fun clear() {
        if (mutableState.value.busy) return
        if (mutableState.value.pendingDisableSave) {
            setEnabled(false)
            return
        }
        mutableState.value = mutableState.value.copy(busy = true, message = null)
        scope.launch {
            val cleared = tryOperation { clearRecords() }.getOrDefault(false)
            mutableState.value = mutableState.value.copy(
                busy = false,
                pendingDisableClear = mutableState.value.pendingDisableClear && !cleared,
                message = if (cleared) "诊断记录已清除。" else "清除未完成，请稍后重试。",
            )
        }
    }
}
