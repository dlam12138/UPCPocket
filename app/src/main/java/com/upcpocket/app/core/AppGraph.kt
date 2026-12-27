package com.upcpocket.app.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.upcpocket.app.BuildConfig
import com.upcpocket.app.MainActivity
import com.upcpocket.app.account.SchoolAccountRepository
import com.upcpocket.app.account.api.AccountDataScope
import com.upcpocket.app.account.api.AccountInvalidationFailure
import com.upcpocket.app.account.api.AccountInvalidationRequest
import com.upcpocket.app.account.api.AccountInvalidationResult
import com.upcpocket.app.account.api.SchoolAccountInvalidator
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.campusmap.CampusMapCapabilities
import com.upcpocket.app.campusmap.CampusMapPlugin
import com.upcpocket.app.campusmap.CampusId
import com.upcpocket.app.campusassistant.CampusAssistantConfigStore
import com.upcpocket.app.campusassistant.CampusAssistantPlugin
import com.upcpocket.app.campusassistant.AssistantIdentity
import com.upcpocket.app.campusassistant.ConversationStore
import com.upcpocket.app.card.CardHostAccess
import com.upcpocket.app.data.cardrecharge.CardRechargeService
import com.upcpocket.app.data.chaoxing.ChaoxingWebCookies
import com.upcpocket.app.card.CardCapabilities
import com.upcpocket.app.card.CardPlugin
import com.upcpocket.app.classroom.ClassroomPlugin
import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.courseeval.CourseEvalCapabilities
import com.upcpocket.app.courseeval.CourseEvalPlugin
import com.upcpocket.app.curriculum.CurriculumCapabilities
import com.upcpocket.app.curriculum.CurriculumCourseEval
import com.upcpocket.app.curriculum.CurriculumProgressLinks
import com.upcpocket.app.curriculum.CurriculumPlugin
import com.upcpocket.app.data.classroom.DataStoreFreeClassroomCampusStore
import com.upcpocket.app.data.prefs.UiPrefsStore
import com.upcpocket.app.data.ecard.DirectCardBalanceStore
import com.upcpocket.app.data.repo.CardInputRepository
import com.upcpocket.app.data.repo.PowerInputRepository
import com.upcpocket.app.diagnostics.DiagnosticSettings
import com.upcpocket.app.diagnostics.DiagnosticStore
import com.upcpocket.app.directory.DirectoryCampus
import com.upcpocket.app.directory.DirectoryCampusMap
import com.upcpocket.app.directory.DirectoryCourseEval
import com.upcpocket.app.directory.DirectoryPlugin
import com.upcpocket.app.dining.DiningPlugin
import com.upcpocket.app.floorplan.FloorPlanPlugin
import com.upcpocket.app.platform.diagnostics.Diagnostics
import com.upcpocket.app.focus.FocusPlugin
import com.upcpocket.app.grades.GradesCapabilities
import com.upcpocket.app.grades.GradesFiles
import com.upcpocket.app.grades.GradesPlugin
import com.upcpocket.app.jwxt.JwxtCapabilities
import com.upcpocket.app.jwxt.JwxtPlugin
import com.upcpocket.app.learning.LearningAssignmentAccess
import com.upcpocket.app.learning.LearningAssignmentCapabilities
import com.upcpocket.app.learning.LearningAssignmentsPlugin
import com.upcpocket.app.lostfound.LostFoundPlugin
import com.upcpocket.app.data.library.LibraryUser
import com.upcpocket.app.data.prefs.SchoolSessionStore
import com.upcpocket.app.library.ChaoxingAccountAuthResult
import com.upcpocket.app.library.ChaoxingAccountAuthenticator
import com.upcpocket.app.library.ChaoxingAuthFailure
import com.upcpocket.app.library.LibraryAccountAuthFailure
import com.upcpocket.app.library.LibraryAccountAuthResult
import com.upcpocket.app.library.LibraryAccountAuthenticator
import com.upcpocket.app.library.LibraryCapabilities
import com.upcpocket.app.library.LibraryPlugin
import com.upcpocket.app.library.SchoolWebCookies
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.runtime.ActivePlugins
import com.upcpocket.app.plugin.runtime.PluginDiagnostic
import com.upcpocket.app.plugin.runtime.PluginRuntime
import com.upcpocket.app.plugin.ui.PluginUiSnapshot
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.upcpocket.app.power.PowerCapabilities
import com.upcpocket.app.power.PowerHostAccess
import com.upcpocket.app.power.PowerPlugin
import com.upcpocket.app.timetable.TimetableCapabilities
import com.upcpocket.app.timetable.TimetableCampusMap
import com.upcpocket.app.timetable.TimetableCourseEval
import com.upcpocket.app.timetable.TimetableFiles
import com.upcpocket.app.timetable.TimetableHostAccess
import com.upcpocket.app.timetable.TimetablePlugin
import com.upcpocket.app.todo.PersonalScheduleStore
import com.upcpocket.app.todo.TodoCapabilities
import com.upcpocket.app.todo.TodoLaunchContract
import com.upcpocket.app.todo.TodoPlugin
import com.upcpocket.app.todo.TodoStore
import com.upcpocket.app.update.UpdateController
import com.upcpocket.app.update.UpdateControllerFactory
import com.upcpocket.app.ui.official.OfficialWebCatalog
import com.upcpocket.app.upcauth.UpcChaoxingAuthFailure
import com.upcpocket.app.upcauth.UpcChaoxingAuthResult
import com.upcpocket.app.upcauth.UpcChaoxingAuthenticator
import com.upcpocket.app.upcauth.UpcGradesAuthenticator
import com.upcpocket.app.upcauth.UpcJwxtAuthenticator
import com.upcpocket.app.upcauth.UpcLibraryAuthFailure
import com.upcpocket.app.upcauth.UpcLibraryAuthResult
import com.upcpocket.app.upcauth.UpcLibraryAuthenticator
import com.upcpocket.app.upcauth.UpcTimetableAuthenticator
import com.upcpocket.app.upcauth.UpcShiguangAuthenticator
import com.upcpocket.app.shiguang.ShiguangPlugin
import com.upcpocket.app.shiguang.ShiguangCapabilities
import com.upcpocket.app.upcauth.UpcServicePortalAuthenticator
import com.upcpocket.app.serviceportal.ServicePortalCapabilities
import com.upcpocket.app.serviceportal.ServicePortalPlugin
import com.upcpocket.app.widget.WidgetKind
import com.upcpocket.app.weizhen.WeizhenCapabilities
import com.upcpocket.app.weizhen.WeizhenPlugin
import com.upcpocket.app.widget.WidgetStateStore
import com.upcpocket.app.widget.WidgetUpdates
import com.upcpocket.app.widget.WidgetWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.upcpocket.app.data.cardhistory.CardHistoryAuthenticator
import com.upcpocket.app.data.cardhistory.CardHistoryException
import com.upcpocket.app.data.cardhistory.CardHistoryFailure
import com.upcpocket.app.data.cardhistory.CardHistoryInteractiveAuthenticator
import com.upcpocket.app.data.cardhistory.CardHistoryWebNavigation
import com.upcpocket.app.upcauth.UpcCardAuthFailure
import com.upcpocket.app.upcauth.UpcCardAuthResult
import com.upcpocket.app.upcauth.UpcCardAuthenticator
import com.upcpocket.app.upcauth.UpcCardWebLoginPolicy
import com.upcpocket.app.upcauth.UpcCardWebNavigation

/**
 * 宿主手动装配容器。
 *
 * 只保留插件注册、宿主偏好/输入适配器、组件回调与稳定能力解析；业务协议、页面、
 * Room/DataStore 与计时引擎分别归各自 feature 插件。校园能力仍是：
 *  - 专注：数据库、偏好、前台计时；
 *  - 空闲教室：公开查询；
 *  - 图书馆座位：学校官方 CAS 登录后的内存会话；
 *  - 校园卡余额：按当前统一账号受控学号直接读取学校余额接口，不需要平台登录；
 *  - 课表：正常 CAS 建立的独立只读业务会话与账号归属周缓存；
 *  - 唐岛湾宿舍剩余电量：无需登录的只读页面查询。
 *
 * 旧课表编辑/导入/旧学校同步与桌面组件已整体删除；M3 新增的是只读课表插件，
 * 不读写 Room 五张旧表。应用启动只恢复账号并让插件做轻量状态恢复，不遍历整学期、
 * 不写种子数据、不发起周期性网络请求。
 */
object AppGraph {

    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val updateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * 应用内更新只由宿主拥有：网络、清单验签、下载和系统安装都不经过校园插件。
     * 构造本身不联网。开启自动检查时，应用进入前台会检查元数据；下载需要用户确认。
     */
    val updates: UpdateController by lazy {
        UpdateControllerFactory.create(appContext, updateScope)
    }

    fun onAppForeground() {
        updates.onForeground()
    }

    val uiPrefsStore: UiPrefsStore by lazy { UiPrefsStore(appContext) }

    val campusAssistantConfigStore: CampusAssistantConfigStore by lazy { CampusAssistantConfigStore(appContext) }

    private val campusAssistantAssembly: CampusAssistantAssembly by lazy {
        CampusAssistantAssembly(appContext, account) { activePlugins }
    }

    val customBackgroundStore: com.upcpocket.app.data.prefs.CustomBackgroundStore by lazy {
        com.upcpocket.app.data.prefs.CustomBackgroundStore(appContext)
    }

    val customCardBackgroundStore: com.upcpocket.app.data.prefs.CustomBackgroundStore by lazy {
        com.upcpocket.app.data.prefs.CustomBackgroundStore(
            context = appContext,
            fileName = com.upcpocket.app.data.prefs.CustomBackgroundStore.CARD_FILE_NAME,
            tempFileName = com.upcpocket.app.data.prefs.CustomBackgroundStore.CARD_TEMP_FILE_NAME,
            maxEdgePx = com.upcpocket.app.data.prefs.CustomBackgroundStore.CARD_MAX_EDGE_PX,
        )
    }

    /**
     * 本机诊断存储：只在私有 noBackup 目录滚动保存固定码事件，由用户在“关于”
     * 主动导出。它不参与业务事务，任何失败都必须被吞掉。
     */
    val diagnostics: DiagnosticStore by lazy { DiagnosticStore(appContext) }
    internal val diagnosticSettings: DiagnosticSettings by lazy {
        DiagnosticSettings(diagnostics, uiPrefsStore)
    }

    fun installDiagnostics() {
        Diagnostics.install(diagnostics)
    }

    /**
     * 统一学校账号是共享核心能力，不属于某个业务插件。
     *
     * 账号层只持有密文与代次；换号/删号通过下面的失效器清理图书馆会话、
     * WebView 学校 Cookie 与校园卡个人缓存。恢复在 Application 启动时执行，
     * 先完成半途清理，再恢复业务插件。
     */
    val account: SchoolAccountRepository by lazy {
        SchoolAccountRepository(
            context = appContext,
            invalidators = listOf(
                SchoolAccountInvalidator { request -> invalidateSchoolAccountData(request) },
            ),
        )
    }

    private val assistantIdentity: StateFlow<AssistantIdentity> by lazy {
        fun current() = AssistantIdentity(account.accountReference.value?.accountId?.value,
            account.state.value.generation.value, account.state.value.blocksPersonalSessions)
        combine(account.state, account.accountReference) { state, reference ->
            AssistantIdentity(reference?.accountId?.value, state.generation.value, state.blocksPersonalSessions)
        }.stateIn(updateScope, SharingStarted.Eagerly, current())
    }

    internal suspend fun invalidateSchoolAccountData(
        request: AccountInvalidationRequest,
    ): AccountInvalidationResult {
        // 诊断事件不含 PII，但账号前后操作不应串联；先递增清理代次，
        // 旧队列在写入前被丢弃。清理失败不能阻塞退出。
        runCatching { diagnostics.clearForAccountChange() }
        var failure: AccountInvalidationFailure? = null
        if (runCatching { ConversationStore.clearPersonal(appContext) }.isFailure) {
            failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
        }
        val recharge = activePlugins.capability(CardCapabilities.recharge)
        val rechargeCleared = if (recharge != null) recharge.invalidateForAccountChange(request.scope)
            else request.scope != AccountDataScope.PERSONAL_DATA || CardRechargeService.clearStoredData(appContext.noBackupFilesDir)
        if (!rechargeCleared) failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
        val shiguangBrowserStopped = activePlugins.capability(ShiguangCapabilities.read)?.invalidateForAccountChange() ?: true
        val servicePortalStopped = activePlugins.capability(ServicePortalCapabilities.read)?.invalidateForAccountChange() ?: true
        val cardBrowserStopped = activePlugins.capability(CardCapabilities.history)
            ?.invalidateForAccountChange() ?: true
        val library = activePlugins.capability(LibraryCapabilities.seat)
        val chaoxing = activePlugins.capability(LibraryCapabilities.chaoxing)
        val libraryFailure = invalidateLibraryAccountData(
            schoolBrowsersStopped = cardBrowserStopped && shiguangBrowserStopped && servicePortalStopped,
            signOutLibrary = library?.let { it::signOutForAccountChange },
            signOutChaoxing = chaoxing?.let { it::signOutForAccountChange },
            clearPersistedSession = { SchoolSessionStore(appContext).clear() },
            clearSchoolCookies = { SchoolWebCookies.clearAllSchoolCookiesAndAwait() },
            clearChaoxingCookies = { ChaoxingWebCookies.clearAllAndAwait() },
        )
        if (libraryFailure != null) failure = libraryFailure
        val timetable = activePlugins.capability(TimetableCapabilities.week)
        val timetableCleared = if (timetable != null) {
            timetable.invalidateForAccount(request.scope)
        } else if (request.scope == AccountDataScope.PERSONAL_DATA) {
            // 插件被隔离时也必须清掉可恢复的旧个人数据；不能因 UI 不可见而遗留。
            TimetableFiles.clearAll(appContext)
        } else {
            TimetableFiles.clearSession(appContext)
        }
        if (!timetableCleared) {
            failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
        }
        val grades = activePlugins.capability(GradesCapabilities.read)
        val gradesCleared = grades?.invalidateForAccount(request.scope)
            ?: (request.scope != AccountDataScope.PERSONAL_DATA ||
                GradesFiles.clearAll(appContext.noBackupFilesDir))
        if (!gradesCleared) {
            failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
        }
        val jwxt = activePlugins.capability(JwxtCapabilities.read)
        val jwxtCleared = jwxt?.invalidateForAccount(request.scope) ?: true
        if (!jwxtCleared) {
            failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
        }
        val weizhen = activePlugins.capability(WeizhenCapabilities.read)
        val weizhenCleared = weizhen?.invalidateForAccount(request.scope)
            ?: WeizhenPlugin.clearForAccount(appContext, request.scope)
        if (!weizhenCleared) {
            failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
        }
        if (request.scope == AccountDataScope.PERSONAL_DATA) {
            // 先取消旧组件的排队任务并清掉旧刷新状态，再删除个人缓存。
            WidgetWork.cancel(appContext, WidgetKind.CARD)
            WidgetStateStore(appContext).clear(WidgetKind.CARD)
            val card = cardServiceOrNull
            if (card != null) {
                if (runCatching { card.clearForAccountChange() }.isFailure) {
                    failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
                }
            } else {
                // 插件未激活时仍要清掉已安装组件的旧缓存；否则重新启用后会看到旧号数据。
                if (runCatching {
                        DirectCardBalanceStore(appContext.noBackupFilesDir).clearAll()
                    }.isFailure
                ) {
                    failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
                }
            }
            if (runCatching { cardInputRepository.clear() }.isFailure) {
                failure = AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
            }
            WidgetWork.cancel(appContext, WidgetKind.TIMETABLE)
            WidgetStateStore(appContext).clear(WidgetKind.TIMETABLE)
            WidgetUpdates.requestCard(appContext)
            WidgetUpdates.requestTimetable(appContext)
        }
        return failure?.let(AccountInvalidationResult::failure)
            ?: AccountInvalidationResult.Success
    }

    private fun UpcCardAuthResult.Failure.toCardHistoryFailure(): CardHistoryFailure = when (reason) {
        UpcCardAuthFailure.ACCOUNT_CHANGED -> CardHistoryFailure.ACCOUNT_CHANGED
        UpcCardAuthFailure.ACCOUNT_UNAVAILABLE -> CardHistoryFailure.ACCOUNT_UNAVAILABLE
        UpcCardAuthFailure.INTERACTION_REQUIRED -> CardHistoryFailure.INTERACTION_REQUIRED
        UpcCardAuthFailure.INVALID_CREDENTIALS -> CardHistoryFailure.INVALID_CREDENTIALS
        UpcCardAuthFailure.NETWORK_UNAVAILABLE, UpcCardAuthFailure.TLS_ERROR -> CardHistoryFailure.NETWORK
        UpcCardAuthFailure.PROTOCOL_ERROR -> CardHistoryFailure.PROTOCOL
        UpcCardAuthFailure.ACCESS_DENIED -> CardHistoryFailure.ACCESS_DENIED
        UpcCardAuthFailure.UPSTREAM_ERROR -> CardHistoryFailure.UPSTREAM
    }

    /**
     * 校园卡余额插件。
     *
     * 插件自己持有协议、快照与 Repository；宿主只提供受控账号身份、旧学号草稿清理
     * 和组件刷新回调。余额快照使用带账号归属的 v2，并保留对旧 v1 的同号迁移。
     */
    private fun createCardPlugin(): CardPlugin =
        CardPlugin(
            context = appContext,
            account = account,
            inputStore = cardInputRepository,
            onSnapshotChanged = { WidgetUpdates.requestCard(appContext) },
            historyAuthenticator = CardHistoryAuthenticator { identity ->
                when (val result = UpcCardAuthenticator(account).authenticate(identity.accountId, identity.credentialGeneration.value)) {
                    is UpcCardAuthResult.Success -> result.token
                    is UpcCardAuthResult.Failure -> throw CardHistoryException(result.toCardHistoryFailure())
                }
            },
            interactiveHistoryAuthenticator = object : CardHistoryInteractiveAuthenticator {
                override val entryUrl: String = UpcCardWebLoginPolicy.entryUrl

                override fun inspectNavigation(
                    url: String,
                    method: String,
                    isMainFrame: Boolean,
                ): CardHistoryWebNavigation = inspectNavigation(url, method, isMainFrame, null)

                override fun inspectNavigation(
                    url: String,
                    method: String,
                    isMainFrame: Boolean,
                    operation: com.upcpocket.app.platform.diagnostics.DiagnosticOperation?,
                ): CardHistoryWebNavigation = when (
                    val decision = UpcCardWebLoginPolicy.inspect(url, method, isMainFrame, operation)
                ) {
                    UpcCardWebNavigation.Allow -> CardHistoryWebNavigation.Allow
                    UpcCardWebNavigation.Block -> CardHistoryWebNavigation.Block
                    is UpcCardWebNavigation.Upgrade -> CardHistoryWebNavigation.Upgrade(decision.url)
                    is UpcCardWebNavigation.Complete -> CardHistoryWebNavigation.Complete(decision.url)
                }

                override suspend fun completeResult(
                    identity: com.upcpocket.app.account.api.SchoolStudentIdentity,
                    resultUrl: String,
                ): String = completeResult(identity, resultUrl, null)

                override suspend fun completeResult(
                    identity: com.upcpocket.app.account.api.SchoolStudentIdentity,
                    resultUrl: String,
                    operation: com.upcpocket.app.platform.diagnostics.DiagnosticOperation?,
                ): String =
                    when (val result = UpcCardAuthenticator(account).completeWebLoginResult(
                        identity.accountId,
                        identity.credentialGeneration.value,
                        resultUrl,
                        operation,
                    )) {
                        is UpcCardAuthResult.Success -> result.token
                        is UpcCardAuthResult.Failure -> throw CardHistoryException(result.toCardHistoryFailure())
                    }
            },
        )

    /**
     * 宿舍电量插件（支持唐岛湾与古镇口西区本科生）。
     *
     * 插件自己持有协议、快照与 Repository；宿主只提供输入持久化和组件刷新回调。
     * 快照文件仍是既有的 `power-reading-v1.json`。
     */
    private fun createPowerPlugin(): PowerPlugin =
        PowerPlugin(
            context = appContext,
            inputStore = powerInputRepository,
            onSnapshotChanged = { WidgetUpdates.requestPower(appContext) },
            preferredCampus = uiPrefsStore.powerCampusPreference(),
            guzhenkouInputStore = com.upcpocket.app.data.repo.GuzhenkouPowerInputRepository(uiPrefsStore),
        )

    private fun createClassroomPlugin(): ClassroomPlugin =
        ClassroomPlugin(
            campusStore = DataStoreFreeClassroomCampusStore(appContext),
            preferredCampus = uiPrefsStore.classroomPreferredCampus(),
        )

    /**
     * 本机待办与提醒。通知点击只通过固定 Action + 本地 UUID 打开对应条目。
     */
    private fun createTodoPlugin(): TodoPlugin =
        TodoPlugin(
            context = appContext,
            onTasksChanged = { WidgetUpdates.requestTodo(appContext) },
            openAppIntent = { taskId -> todoOpenIntent(taskId) },
        )

    internal fun todoOpenIntent(taskId: String): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            action = TodoLaunchContract.ACTION_OPEN
            data = Uri.Builder()
                .scheme("upcpocket")
                .authority("todo")
                .appendPath("open")
                .appendPath(taskId)
                .build()
            putExtra(TodoLaunchContract.EXTRA_TASK_ID, taskId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 图书馆认证适配：只有这里通过 core 的受控凭据完成 libseat 正常 CAS。
     * 插件只拿到核验后的 seat token 与本人标识，不依赖 core:account、不读密码。
     */
    private val libraryAuthenticator: LibraryAccountAuthenticator by lazy {
        val core = UpcLibraryAuthenticator(account)
        LibraryAccountAuthenticator { accountId, generation ->
            when (val result = core.authenticate(accountId, generation)) {
                is UpcLibraryAuthResult.Success -> LibraryAccountAuthResult.Success(
                    seatToken = result.seatToken,
                    user = LibraryUser(
                        id = result.user.id,
                        username = result.user.username,
                        name = result.user.name,
                    ),
                )
                is UpcLibraryAuthResult.Failure -> LibraryAccountAuthResult.Failure(
                    reason = result.reason.toFeatureFailure(),
                    interactionUrl = result.interactionUrl,
                )
            }
        }
    }

    /**
     * 超星认证适配：只在这里通过 core 的受控凭据和公共 CAS 引擎取得 office Cookie。
     * 插件只拿到内存 Cookie 头，不依赖 core:account、不读密码。
     */
    private val chaoxingAuthenticator: ChaoxingAccountAuthenticator by lazy {
        val core = UpcChaoxingAuthenticator(account)
        ChaoxingAccountAuthenticator { accountId, generation ->
            when (val result = core.authenticate(accountId, generation)) {
                is UpcChaoxingAuthResult.Success ->
                    ChaoxingAccountAuthResult.Success(result.cookieHeader)
                is UpcChaoxingAuthResult.Failure ->
                    ChaoxingAccountAuthResult.Failure(
                        reason = result.reason.toFeatureFailure(),
                        interactionUrl = result.interactionUrl,
                    )
            }
        }
    }

    /**
     * 图书馆座位插件：内存会话归插件，持久副本用原有 Keystore 加密存储；
     * 宿主只提供“记住登录”偏好、受控认证适配和账号引用。
     */
    private fun createLibraryPlugin(): LibraryPlugin =
        LibraryPlugin(
            context = appContext,
            accountSettings = HostLibraryAccountSettings(uiPrefsStore),
            account = account,
            identityVerifier = account,
            authenticator = libraryAuthenticator,
            chaoxingAuthenticator = chaoxingAuthenticator,
            preferredCampus = uiPrefsStore.libraryCampusPreference(),
        )

    private fun UpcLibraryAuthFailure.toFeatureFailure(): LibraryAccountAuthFailure = when (this) {
        UpcLibraryAuthFailure.INVALID_CREDENTIALS ->
            LibraryAccountAuthFailure.INVALID_CREDENTIALS
        UpcLibraryAuthFailure.INTERACTION_REQUIRED ->
            LibraryAccountAuthFailure.INTERACTION_REQUIRED
        UpcLibraryAuthFailure.NETWORK_UNAVAILABLE ->
            LibraryAccountAuthFailure.NETWORK_UNAVAILABLE
        UpcLibraryAuthFailure.TLS_ERROR -> LibraryAccountAuthFailure.TLS_ERROR
        UpcLibraryAuthFailure.UPSTREAM_ERROR -> LibraryAccountAuthFailure.UPSTREAM_ERROR
        UpcLibraryAuthFailure.PROTOCOL_ERROR -> LibraryAccountAuthFailure.PROTOCOL_ERROR
        UpcLibraryAuthFailure.ACCOUNT_UNAVAILABLE ->
            LibraryAccountAuthFailure.ACCOUNT_UNAVAILABLE
        UpcLibraryAuthFailure.ACCOUNT_CHANGED -> LibraryAccountAuthFailure.ACCOUNT_CHANGED
        UpcLibraryAuthFailure.ACCESS_DENIED -> LibraryAccountAuthFailure.ACCESS_DENIED
        UpcLibraryAuthFailure.IDENTITY_MISMATCH -> LibraryAccountAuthFailure.IDENTITY_MISMATCH
    }

    private fun UpcChaoxingAuthFailure.toFeatureFailure(): ChaoxingAuthFailure = when (this) {
        UpcChaoxingAuthFailure.INVALID_CREDENTIALS -> ChaoxingAuthFailure.INVALID_CREDENTIALS
        UpcChaoxingAuthFailure.INTERACTION_REQUIRED -> ChaoxingAuthFailure.INTERACTION_REQUIRED
        UpcChaoxingAuthFailure.NETWORK_UNAVAILABLE -> ChaoxingAuthFailure.NETWORK_UNAVAILABLE
        UpcChaoxingAuthFailure.TLS_ERROR -> ChaoxingAuthFailure.TLS_ERROR
        UpcChaoxingAuthFailure.UPSTREAM_ERROR -> ChaoxingAuthFailure.UPSTREAM_ERROR
        UpcChaoxingAuthFailure.PROTOCOL_ERROR -> ChaoxingAuthFailure.PROTOCOL_ERROR
        UpcChaoxingAuthFailure.ACCOUNT_UNAVAILABLE -> ChaoxingAuthFailure.ACCOUNT_UNAVAILABLE
        UpcChaoxingAuthFailure.ACCOUNT_CHANGED -> ChaoxingAuthFailure.ACCOUNT_CHANGED
        UpcChaoxingAuthFailure.ACCESS_DENIED -> ChaoxingAuthFailure.ACCESS_DENIED
    }

    /**
     * 专注插件：数据库、偏好快照、计时引擎与前台服务都在 `feature:focus`。
     * 宿主只提供“打开应用”的 PendingIntent，避免业务模块反向引用 MainActivity。
     */
    private fun createFocusPlugin(): FocusPlugin =
        FocusPlugin(
            context = appContext,
            openAppIntent = { openAppPendingIntent() },
        )

    /**
     * 课表认证适配：只有这里读取统一账号凭据；课表插件只拿到业务 Cookie。
     * 构造不联网，真正认证由用户进入课表或主动刷新触发。
     */
    private val timetableAuthenticator: UpcTimetableAuthenticator by lazy {
        UpcTimetableAuthenticator(account)
    }

    private fun createTimetablePlugin(): TimetablePlugin =
        TimetablePlugin(
            context = appContext,
            account = account,
            authenticator = timetableAuthenticator,
            resolveCampusMap = {
                activePlugins.capability(CampusMapCapabilities.PLACE_REQUESTS)?.let { requests ->
                    TimetableCampusMap { location ->
                        requests.offer(location)
                        CampusMapPlugin.ROUTE
                    }
                }
            },
            resolveCourseEval = {
                activePlugins.capability(CourseEvalCapabilities.searchRequests)?.let { requests ->
                    TimetableCourseEval { query, courseOnly ->
                        requests.offer(query, courseOnly = courseOnly)
                        CourseEvalPlugin.ROUTE
                    }
                }
            },
            builtInTermsProvider = { loadBuiltInTimetableTerms(appContext) },
            onLocalCoursesChanged = { WidgetUpdates.requestTimetable(appContext) },
        )

    private fun loadBuiltInTimetableTerms(context: Context): List<com.upcpocket.app.timetable.TimetableTerm> =
        runCatching {
            val calendar = com.upcpocket.app.ui.calendar.loadCalendar(context)
            calendar.terms.mapNotNull { term ->
                if (term.kind != "semester" && term.kind != "short_term") return@mapNotNull null
                val termCode = when (term.id) {
                    "first" -> "1"
                    "second" -> "2"
                    "summer_term" -> "3"
                    else -> return@mapNotNull null
                }
                com.upcpocket.app.timetable.TimetableTerm(
                    year = calendar.academicYear,
                    term = termCode,
                    startDay = term.start,
                    totalWeeks = term.weeks.coerceIn(1, 30),
                    label = "${calendar.academicYear} ${term.title}",
                )
            }.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: com.upcpocket.app.timetable.UpcBuiltInTimetableTerms.DEFAULT

    private fun createShiguangPlugin(): ShiguangPlugin {
        val authenticator = UpcShiguangAuthenticator(account)
        return ShiguangPlugin(account = account, authenticator = authenticator, interactiveAuthenticator = authenticator)
    }

    private fun createGradesPlugin(): GradesPlugin =
        GradesPlugin(appContext, account, UpcGradesAuthenticator(account), creditProgress = { host ->
            activePlugins.capability(CurriculumCapabilities.progress)?.Summary(
                onSelectTarget = { host.open(CurriculumPlugin.ROUTE) },
                onViewTarget = { host.open(CurriculumPlugin.TARGET_ROUTE) },
            )
        }) { context ->
            OfficialWebCatalog.open(context, OfficialWebCatalog.academicScores)
        }

    private fun createServicePortalPlugin(): ServicePortalPlugin =
        ServicePortalPlugin(account = account, authenticator = UpcServicePortalAuthenticator(account))

    private fun createCampusMapPlugin(): CampusMapPlugin =
        CampusMapPlugin(initialCampus = { uiPrefsStore.initialCampusMapCampus() })

    private fun createDirectoryPlugin(): DirectoryPlugin =
        DirectoryPlugin(
            context = appContext,
            initialCampus = { uiPrefsStore.initialDirectoryCampus() },
            resolveCampusMap = {
                activePlugins.capability(CampusMapCapabilities.PLACE_REQUESTS)?.let { requests ->
                    DirectoryCampusMap { target ->
                        val campus = when (target.campus) {
                            DirectoryCampus.TANGDAOWAN -> CampusId.TDW
                            DirectoryCampus.GUZHENKOU -> CampusId.GZK
                            DirectoryCampus.DONGYING -> null
                        }
                        campus?.let { requests.offer(it, target.placeId) }
                        CampusMapPlugin.ROUTE
                    }
                }
            },
            resolveCourseEval = {
                activePlugins.capability(CourseEvalCapabilities.searchRequests)?.let { requests ->
                    DirectoryCourseEval { teacherName ->
                        requests.offer(teacherName, courseOnly = false)
                        CourseEvalPlugin.ROUTE
                    }
                }
            },
        )

    private fun createFloorPlanPlugin(): FloorPlanPlugin =
        FloorPlanPlugin(appContext)

    private fun createLostFoundPlugin(): LostFoundPlugin =
        LostFoundPlugin(
            context = appContext,
            initialCampus = { uiPrefsStore.initialLostFoundCampus() },
        )

    val communityAuth: CommunityAuthRepository by lazy {
        CommunityAuthRepository(appContext)
    }

    private fun createDiningPlugin(): DiningPlugin =
        DiningPlugin(context = appContext, communityAuth = communityAuth)

    private fun createCourseEvalPlugin(): CourseEvalPlugin =
        CourseEvalPlugin(context = appContext, communityAuth = communityAuth)

    private fun createCurriculumPlugin(): CurriculumPlugin =
        CurriculumPlugin(
            appContext,
            progressLinks = CurriculumProgressLinks(
                target = uiPrefsStore.curriculumTarget,
                saveTarget = { uiPrefsStore.saveCurriculumTarget(it) },
                clearTarget = { uiPrefsStore.clearCurriculumTarget() },
                manualAssignments = uiPrefsStore.curriculumManualAssignments,
                saveManualAssignment = { target, courseKey, moduleKey ->
                    uiPrefsStore.setCurriculumManualAssignment(target, courseKey, moduleKey)
                },
                grades = { curriculumGradeCache(account, activePlugins.capability(GradesCapabilities.read)) },
                gradesRoute = { activePlugins.capability(GradesCapabilities.read)?.let { GradesPlugin.ROUTE } },
            ),
            resolveCourseEval = {
                activePlugins.capability(CourseEvalCapabilities.searchRequests)?.let { requests ->
                    CurriculumCourseEval { courseName ->
                        requests.offer(courseName, courseOnly = true)
                        CourseEvalPlugin.ROUTE
                    }
                }
            },
        )

    private fun createJwxtPlugin(): JwxtPlugin =
        JwxtPlugin(
            account = account,
            authenticator = UpcJwxtAuthenticator(account),
            identityVerifier = account,
        ) { context ->
            OfficialWebCatalog.open(context, OfficialWebCatalog.academicSystem)
        }

    internal fun createHostPluginRuntime(): PluginRuntime =
        PluginRuntime().also { runtime ->
            runtime.register(CardPlugin.DESCRIPTOR) { createCardPlugin() }
            runtime.register(PowerPlugin.DESCRIPTOR) { createPowerPlugin() }
            runtime.register(ClassroomPlugin.DESCRIPTOR) { createClassroomPlugin() }
            runtime.register(LibraryPlugin.DESCRIPTOR) { createLibraryPlugin() }
            runtime.register(FocusPlugin.DESCRIPTOR) { createFocusPlugin() }
            runtime.register(TodoPlugin.DESCRIPTOR) { createTodoPlugin() }
            runtime.register(TimetablePlugin.DESCRIPTOR) { createTimetablePlugin() }
            runtime.register(GradesPlugin.DESCRIPTOR) { createGradesPlugin() }
            runtime.register(JwxtPlugin.DESCRIPTOR) { createJwxtPlugin() }
            runtime.register(ShiguangPlugin.DESCRIPTOR) { createShiguangPlugin() }
            runtime.register(ServicePortalPlugin.DESCRIPTOR) { createServicePortalPlugin() }
            runtime.register(CampusMapPlugin.DESCRIPTOR) { createCampusMapPlugin() }
            runtime.register(DirectoryPlugin.DESCRIPTOR) { createDirectoryPlugin() }
            runtime.register(CampusAssistantPlugin.DESCRIPTOR) {
                val assembly = campusAssistantAssembly
                CampusAssistantPlugin(campusAssistantConfigStore, assembly.registry, assembly.scheduler, assistantIdentity,
                    assembly::confirmMeter, assembly.meterDirectory, assembly::clearMeter,
                    onResetMeter = assembly::resetMeter,
                    libraryDirectory = assembly.libraryDirectory,
                    isIdentityCurrent = { expected ->
                        val state = account.state.value
                        !state.blocksPersonalSessions && !expected.blocked &&
                            state.generation.value == expected.generation &&
                            account.accountReference.value?.accountId?.value == expected.accountId
                    })
            }
            runtime.register(FloorPlanPlugin.DESCRIPTOR) { createFloorPlanPlugin() }
            runtime.register(CurriculumPlugin.DESCRIPTOR) { createCurriculumPlugin() }
            runtime.register(WeizhenPlugin.DESCRIPTOR) { WeizhenPlugin(appContext, account) }
            runtime.register(LearningAssignmentsPlugin.DESCRIPTOR) { LearningAssignmentsPlugin(appContext) }
            runtime.register(LostFoundPlugin.DESCRIPTOR) { createLostFoundPlugin() }
            runtime.register(DiningPlugin.DESCRIPTOR) { createDiningPlugin() }
            runtime.register(CourseEvalPlugin.DESCRIPTOR) { createCourseEvalPlugin() }
        }

    private val pluginCoordinator: HostPluginCoordinator by lazy {
        HostPluginCoordinator(
            runtimeProvider = { createHostPluginRuntime() },
            isDebug = BuildConfig.DEBUG,
        )
    }

    val activePlugins: ActivePlugins get() = pluginCoordinator.activePlugins

    val pluginDiagnostics: List<PluginDiagnostic> get() = pluginCoordinator.pluginDiagnostics

    val uiState: StateFlow<PluginUiSnapshot> get() = pluginCoordinator.uiState

    val ui: PluginUiSnapshot get() = pluginCoordinator.ui

    internal val uiDiagnostics: List<HostUiDiagnostic> get() = pluginCoordinator.uiDiagnostics

    internal val failedPluginIds: Set<PluginId> get() = pluginCoordinator.failedPluginIds

    fun isPluginActive(id: PluginId): Boolean = pluginCoordinator.isPluginActive(id)

    /**
     * 组件的可选能力。插件未激活时返回 null，Provider/Worker 必须走“不可用”
     * 或空状态路径，不能直接调用能力 getter 抛错。
     */
    val cardServiceOrNull: CardHostAccess?
        get() = activePlugins.capability(CardCapabilities.balance)

    /**
     * 账号状态变化后只做余额缓存归属迁移与组件重绘，不联网。
     * 无绑定/清理中时服务自身会拒绝读取旧目标。
     */
    suspend fun prepareCardForAccount() {
        cardServiceOrNull?.prepare()
    }

    fun requestCardWidgetUpdate() {
        WidgetUpdates.requestCard(appContext)
    }

    fun requestTimetableWidgetUpdate() {
        WidgetUpdates.requestTimetable(appContext)
    }

    val powerServiceOrNull: PowerHostAccess?
        get() = activePlugins.capability(PowerCapabilities.tangdaowan)

    /** 课表组件只读本地缓存；插件未激活时返回 null，组件显示未同步而不是伪造空课。 */
    val timetableServiceOrNull: TimetableHostAccess?
        get() = activePlugins.capability(TimetableCapabilities.week)

    /** 通知点击/待办页共享的本地数据源；插件未激活时不打开任何任务。 */
    val todoStoreOrNull: TodoStore?
        get() = activePlugins.capability(TodoCapabilities.store)

    /** 个人日程仅由待办插件提供；缺失时课表与首页不显示本机日程入口。 */
    val personalScheduleStoreOrNull: PersonalScheduleStore?
        get() = activePlugins.capability(TodoCapabilities.personalSchedule)

    /** 本机作业由学习平台插件提供；缺失时新建菜单、待办页与首页时间轴省略作业。 */
    val learningAssignmentsOrNull: LearningAssignmentAccess?
        get() = activePlugins.capability(LearningAssignmentCapabilities.store)

    /**
     * 启动装配；由 Application 在设置 Context 后调用。
     *
     * 开发/测试构建遇到任何插件或 UI 失败直接抛错；发行构建记录脱敏诊断后，
     * 继续使用健康插件。这样可选 feature 的缺依赖/API 不兼容/工厂失败不会让
     * 整个 App 无法启动。
     */
    fun startPlugins() = pluginCoordinator.start()

    /** 通知已激活插件做轻量 Application 初始化；失败插件及其依赖会被立刻降级移除。 */
    fun notifyPluginsCreated() = pluginCoordinator.notifyCreated()

    /** 恢复已激活插件的进程状态；未激活或初始化已失败的插件不会收到回调，恢复失败也会隔离降级。 */
    suspend fun restorePlugins() = pluginCoordinator.restore()

    /**
     * 电费输入（楼号＋房间号）与旧版校园卡学号草稿的持久层。
     *
     * 旧学号草稿只用于账号设置提示/迁移清理，不再是余额查询来源；余额查询只读
     * 当前统一账号的受控学号。
     */
    val powerInputRepository: PowerInputRepository by lazy {
        PowerInputRepository(uiPrefsStore)
    }

    val cardInputRepository: CardInputRepository by lazy {
        CardInputRepository(uiPrefsStore)
    }

    /**
     * 通知点击打开应用。请求码仍为 0，flags 与迁移前一致；MainActivity 的解析逻辑不变。
     */
    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

internal suspend fun invalidateLibraryAccountData(
    schoolBrowsersStopped: Boolean,
    signOutLibrary: (suspend () -> Boolean)?,
    signOutChaoxing: (suspend () -> Boolean)?,
    clearPersistedSession: () -> Boolean,
    clearSchoolCookies: suspend () -> Boolean,
    clearChaoxingCookies: suspend () -> Boolean,
): AccountInvalidationFailure? {
    suspend fun attempt(clear: suspend () -> Boolean): Boolean = try {
        clear()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    val libraryFailure = when {
        // 共享学校 Cookie 等使用它的 WebView 停止后再清理。
        !schoolBrowsersStopped -> AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT
        signOutLibrary != null ->
            if (attempt(signOutLibrary)) null else AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT
        else -> {
            val sessionCleared = attempt { clearPersistedSession() }
            val cookiesCleared = attempt(clearSchoolCookies)
            when {
                !sessionCleared -> AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED
                !cookiesCleared -> AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT
                else -> null
            }
        }
    }

    // 超星 Cookie 有独立的域和清理屏障，插件未激活时也可能留在 WebView 中。
    val chaoxingCleared = attempt(signOutChaoxing ?: clearChaoxingCookies)
    return libraryFailure ?: if (chaoxingCleared) null else AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT
}
