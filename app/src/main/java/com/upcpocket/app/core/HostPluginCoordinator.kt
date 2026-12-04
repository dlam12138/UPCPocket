package com.upcpocket.app.core

import android.util.Log
import com.upcpocket.app.plugin.api.PluginAppLifecycle
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.runtime.ActivePlugins
import com.upcpocket.app.plugin.runtime.PluginDiagnostic
import com.upcpocket.app.plugin.runtime.PluginDiagnosticCode
import com.upcpocket.app.plugin.runtime.PluginRuntime
import com.upcpocket.app.plugin.ui.PluginUiSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 宿主插件装配与生命周期隔离协调器。
 *
 * 覆盖注册后构造（[PluginRuntime.start]）、进程初始化（[notifyCreated]）与
 * 异步恢复（[restore]）三段故障隔离；任一插件在任意阶段失败时都会将其及其传递
 * 必需依赖从活动插件集合、能力与宿主 UI 快照中移除。
 */
internal class HostPluginCoordinator(
    private val runtimeProvider: () -> PluginRuntime,
    private val isDebug: Boolean,
    private val warnLog: (String) -> Unit = { Log.w(TAG, it) },
) {
    private val lock = Any()
    private val restoreMutex = Mutex()

    private val _resolution = MutableStateFlow<HostUiResolution?>(null)
    private val _diagnostics = MutableStateFlow<List<PluginDiagnostic>>(emptyList())
    private var uiStateSink: MutableStateFlow<PluginUiSnapshot>? = null

    private var startDiagnostics: List<PluginDiagnostic> = emptyList()
    private var uiDiagnosticsList: List<HostUiDiagnostic> = emptyList()

    private fun ensureStartedLocked(): HostUiResolution {
        _resolution.value?.let { return it }
        val startResult = runtimeProvider().start()
        val resolved = HostUiAssembly.resolve(startResult.plugins)
        startDiagnostics = startResult.diagnostics
        uiDiagnosticsList = resolved.assembly.diagnostics
        _diagnostics.value = startDiagnostics
        _resolution.value = resolved
        uiStateSink?.value = resolved.assembly.snapshot
        return resolved
    }

    private fun ensureStarted(): HostUiResolution = synchronized(lock) { ensureStartedLocked() }

    private fun applyIsolationLocked(
        prunedPlugins: ActivePlugins,
        newDiagnostics: List<PluginDiagnostic>,
    ) {
        val previous = ensureStartedLocked().activePlugins
        val reResolved = HostUiAssembly.resolve(prunedPlugins)
        val cleanupDiagnostics = previous.ordered.asReversed().mapNotNull { plugin ->
            val id = plugin.descriptor.id
            if (reResolved.activePlugins.plugin(id) != null) return@mapNotNull null
            try {
                (plugin as? PluginAppLifecycle)?.onAppDeactivated()
                null
            } catch (_: Throwable) {
                PluginDiagnostic(PluginDiagnosticCode.LIFECYCLE_FAILED, id.value, "插件停用清理失败")
            }
        }
        uiDiagnosticsList = (uiDiagnosticsList + reResolved.assembly.diagnostics).distinct()
        _diagnostics.value = (_diagnostics.value + newDiagnostics + cleanupDiagnostics).distinct()
        _resolution.value = reResolved
        uiStateSink?.value = reResolved.assembly.snapshot
    }

    val activePlugins: ActivePlugins
        get() = ensureStarted().activePlugins

    val ui: PluginUiSnapshot
        get() = ensureStarted().assembly.snapshot

    val uiState: StateFlow<PluginUiSnapshot> by lazy {
        synchronized(lock) {
            val existing = uiStateSink
            if (existing != null) return@synchronized existing
            val initial = ensureStartedLocked().assembly.snapshot
            MutableStateFlow(initial).also { uiStateSink = it }
        }
    }

    val pluginDiagnostics: List<PluginDiagnostic>
        get() {
            ensureStarted()
            return _diagnostics.value
        }

    val uiDiagnostics: List<HostUiDiagnostic>
        get() {
            ensureStarted()
            return uiDiagnosticsList
        }

    val failedPluginIds: Set<PluginId>
        get() = pluginDiagnostics.mapNotNull { it.pluginId?.let(PluginId::parse) }.toSet()

    fun isPluginActive(id: PluginId): Boolean = activePlugins.plugin(id) != null

    fun start() {
        ensureStarted()
        reportAndEnforcePolicy()
    }

    fun notifyCreated() {
        val isolation = synchronized(lock) {
            val current = ensureStartedLocked()
            val iso = current.activePlugins.isolateLifecycle("插件初始化失败") { plugin ->
                (plugin as? PluginAppLifecycle)?.onAppCreated()
            }
            if (iso.diagnostics.isNotEmpty()) {
                applyIsolationLocked(iso.plugins, iso.diagnostics)
            }
            iso
        }
        if (isolation.diagnostics.isNotEmpty()) {
            reportAndEnforcePolicy()
        }
    }

    suspend fun restore() {
        restoreMutex.withLock {
            val snapshotPlugins = synchronized(lock) { ensureStartedLocked().activePlugins }
            val isolation = snapshotPlugins.isolateLifecycle("插件恢复失败") { plugin ->
                (plugin as? PluginAppLifecycle)?.onAppStart()
            }
            if (isolation.diagnostics.isNotEmpty()) {
                synchronized(lock) {
                    val current = ensureStartedLocked()
                    val failed = isolation.diagnostics
                        .mapNotNull { it.pluginId?.let(PluginId::parse) }
                        .toSet()
                    val pruned = current.activePlugins.withoutPlugins(failed)
                    applyIsolationLocked(pruned, isolation.diagnostics)
                }
                reportAndEnforcePolicy()
            }
        }
    }

    private fun reportAndEnforcePolicy() {
        val plugins = pluginDiagnostics
        val uiDiags = uiDiagnostics
        if (plugins.isEmpty() && uiDiags.isEmpty()) return
        val summary = PluginStartupPolicy.summary(plugins, uiDiags)
        warnLog("插件降级：$summary")
        if (PluginStartupPolicy.shouldFailFast(isDebug, hasFailures = true)) {
            error(PluginStartupPolicy.failFastMessage(summary))
        }
    }

    private companion object {
        const val TAG = "PluginRuntime"
    }
}
