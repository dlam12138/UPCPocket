package com.upcpocket.app.weizhen

import android.content.Context
import androidx.compose.ui.platform.LocalContext
import com.upcpocket.app.account.api.AccountDataScope
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginAppLifecycle
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.api.capabilityKey
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface WeizhenHostAccess {
    suspend fun invalidateForAccount(scope: AccountDataScope): Boolean
}

object WeizhenCapabilities {
    val read = capabilityKey<WeizhenHostAccess>("weizhen.read")
}

class WeizhenPlugin(
    context: Context,
    account: SchoolAccountReferenceReader,
) : Plugin, PluginUiContributor, PluginAppLifecycle {
    private val noBackupDir = context.noBackupFilesDir
    private val repository = WeizhenTodoRepository(account, noBackupDir)
    private val profile = WeizhenBrowserProfile(noBackupDir)
    private var session: WeizhenCourseSync? = null
    @Volatile private var deactivated = false
    private val browserLock = Mutex()
    private val browserCleanup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val hostAccess = object : WeizhenHostAccess {
        override suspend fun invalidateForAccount(scope: AccountDataScope): Boolean {
            val browserCleared = withContext(Dispatchers.Main.immediate) {
                browserLock.withLock {
                    session?.stop()
                    profile.discard()
                }
            }
            val progressCleared = scope != AccountDataScope.PERSONAL_DATA || repository.clearProgress()
            return browserCleared && progressCleared
        }
    }

    override val descriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id

    override fun capabilities() = listOf(PluginCapability(WeizhenCapabilities.read, hostAccess))

    override fun onAppDeactivated() {
        deactivated = true
        browserCleanup.launch {
            browserLock.withLock {
                session?.stop()
                profile.discard()
            }
        }
    }

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            val context = LocalContext.current
            WeizhenTodoScreen(
                repository = repository,
                openSync = { owner, canOpen -> startSync(context, owner, canOpen) },
                onBack = host::back,
                onOpenAccount = host::openSchoolAccountSettings,
            )
        })
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 45,
                title = "惟真学堂待办",
                subtitle = "课程进度与本地待办",
                icon = UiIcon.COURSE_PROGRESS,
                route = ROUTE,
                category = UiCategory.STUDY,
                keywords = "知到 智慧树 惟真学堂 课程进度 图谱 AI智课",
            ),
        )
    }

    private suspend fun startSync(
        context: Context,
        owner: SchoolAccountReference,
        canOpen: () -> Boolean,
    ): WeizhenCourseSync? =
        browserLock.withLock {
            if (deactivated || !canOpen() || !repository.isCurrent(owner) || session != null ||
                !profile.start()
            ) return@withLock null
            if (deactivated || !canOpen() || !repository.isCurrent(owner)) {
                profile.discard()
                return@withLock null
            }
            try {
                WeizhenCourseSync(context, repository, owner, profile, canOpen) { onCleared ->
                    browserCleanup.launch {
                        val cleared = browserLock.withLock {
                            session = null
                            profile.discard()
                        }
                        onCleared(cleared)
                    }
                }.also { session = it }
            } catch (_: Exception) {
                profile.discard()
                null
            }
        }

    companion object {
        val DESCRIPTOR = PluginDescriptor(
            id = PluginId.parse("weizhen"),
            version = "1.0.0",
            capabilities = setOf(WeizhenCapabilities.read.id),
        )
        val ROUTE = PluginRouteId.parse("weizhen.todo")

        suspend fun clearForAccount(context: Context, scope: AccountDataScope): Boolean {
            val noBackupDir = context.noBackupFilesDir
            val browserCleared = withContext(Dispatchers.Main.immediate) {
                WeizhenBrowserProfile(noBackupDir).discard()
            }
            val progressCleared = scope != AccountDataScope.PERSONAL_DATA || withContext(Dispatchers.IO) {
                WeizhenTodoFiles(noBackupDir).clearProgress()
            }
            return browserCleared && progressCleared
        }
    }
}
