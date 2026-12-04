package com.upcpocket.app.focus

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.upcpocket.app.data.db.AppDatabase
import com.upcpocket.app.data.prefs.FocusPrefsStore
import com.upcpocket.app.data.repo.FocusRepository
import com.upcpocket.app.domain.FocusRecord
import com.upcpocket.app.domain.FocusStats
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json

/**
 * 专注插件对页面、通知和前台服务暴露的唯一业务入口。
 *
 * 字段全部惰性创建：插件装配阶段只构造这个对象，不打开数据库、不读 DataStore。
 * 第一次进入专注页或恢复上一轮计时时才创建 Repository/Engine；数据库文件名、
 * 版本、实体全限定名与 schema 均保持迁移前不变。
 */
class FocusService(
    context: Context,
    openAppIntent: () -> PendingIntent,
) {
    private val appContext = context.applicationContext

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    val notifications: PomodoroNotifications by lazy {
        PomodoroNotifications(appContext, openAppIntent)
    }

    val prefs: FocusPrefsStore by lazy { FocusPrefsStore(appContext, json) }

    private val database: AppDatabase by lazy { AppDatabase.get(appContext) }

    val repository: FocusRepository by lazy { FocusRepository(database) }

    /** 页面交接期间复用最近一次真实记录；无订阅时停止 Room 查询。 */
    val records: StateFlow<List<FocusRecord>> by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        flow {
            val since = FocusStats.dayStart(FocusStats.dayKey(System.currentTimeMillis()).minusDays(400))
            emitAll(repository.observeRecords(since))
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())
    }

    private val engineDelegate = lazy {
        PomodoroEngine(
            context = appContext,
            prefs = prefs,
            repo = repository,
            notifier = notifications,
        )
    }
    val engine: PomodoroEngine by engineDelegate

    fun ensureChannels() = notifications.ensureChannels()

    suspend fun restore() = engine.restore()

    internal fun deactivate() {
        if (engineDelegate.isInitialized()) engine.shutdown()
        appContext.stopService(Intent(appContext, PomodoroService::class.java))
    }
}

/**
 * 前台服务与插件实例之间的进程内桥。
 *
 * Application 先完成插件装配，再由系统创建/恢复 PomodoroService；服务只在这里
 * 查询当前已激活的实例。插件未激活时不落盘、不联网，直接停止服务，避免绕过
 * 插件的停用状态继续执行计时。
 */
object FocusRuntime {
    private val active = AtomicReference<FocusService?>()

    fun install(service: FocusService) {
        active.set(service)
    }

    internal fun uninstall(service: FocusService): Boolean = active.compareAndSet(service, null)

    fun serviceOrNull(): FocusService? = active.get()

    /** 仅用于单元测试隔离进程内桥，不参与生产装配。 */
    internal fun clearForTest() {
        active.set(null)
    }
}
