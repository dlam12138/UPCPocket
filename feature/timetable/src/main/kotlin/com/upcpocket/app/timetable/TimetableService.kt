package com.upcpocket.app.timetable

import com.upcpocket.app.account.api.AccountDataScope
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountErrorCode
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticBodyType
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticExceptionType
import com.upcpocket.app.platform.diagnostics.DiagnosticMediaType
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.Diagnostics
import com.upcpocket.app.upcauth.TimetableAuthenticator
import com.upcpocket.app.upcauth.UpcAuthFailure
import com.upcpocket.app.upcauth.UpcAuthResult
import com.upcpocket.app.upcauth.UpcTimetableAuthEndpoints
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first

private const val ACCOUNT_RESTORE_BUDGET_MS = 3_000L
// Leaves time within the host tool deadline to publish a valid cached week.
private const val ASSISTANT_LIVE_BUDGET_MS = 12_000L

/** 宿主应用、账号协同和桌面组件消费的课表窄接口；不暴露学期选周、强制同步或交互认证动作。 */
interface TimetableHostAccess {
    val state: StateFlow<TimetableUiState>
    suspend fun open()
    suspend fun refreshToday()
    fun readWidgetSnapshot(): TimetableWidgetSnapshot
    fun weekWidgetPlaceholderNow(): TimetableWeekWidgetSnapshot
    fun weekWidgetPlaceholderNow(weekOffset: Int): TimetableWeekWidgetSnapshot = weekWidgetPlaceholderNow()
    fun todayTomorrowWidgetPlaceholderNow(): TimetableTodayTomorrowWidgetSnapshot
    suspend fun readCalendarWidgetSnapshots(
        includeWeek: Boolean,
        includeTodayTomorrow: Boolean,
    ): TimetableCalendarWidgetSnapshots
    suspend fun readWeekWidgetSnapshot(weekOffset: Int = 0): TimetableWeekWidgetSnapshot =
        readCalendarWidgetSnapshots(includeWeek = true, includeTodayTomorrow = false).week
            ?: weekWidgetPlaceholderNow(weekOffset)
    fun isWeekWidgetSnapshotCurrent(snapshot: TimetableWeekWidgetSnapshot): Boolean
    fun isTodayTomorrowWidgetSnapshotCurrent(snapshot: TimetableTodayTomorrowWidgetSnapshot): Boolean
    suspend fun invalidateForAccount(scope: AccountDataScope): Boolean
}

/**
 * 课表只读业务服务。
 *
 * - 所有会话、索引和周查询捕获 (accountId, credentialGeneration, businessEpoch)；
 *   切换账号、清理、选周变化后迟到结果不再发布/落盘。
 * - 缺会话或明确 10013 才认证；一次操作最多恢复一次，不循环提交密码。
 * - 首入只查当前需要的周，切换周按需查询；无自动整学期遍历或轮询。
 * - 缓存只保存完整成功周；协议矛盾不覆盖上一次成功缓存。
 */
class TimetableService(
    internal val account: SchoolAccountReferenceReader,
    private val authenticator: TimetableAuthenticator,
    internal val api: TimetableApi,
    internal val sessionStore: TimetableSessionStore,
    internal val cacheStore: TimetableCacheStore,
    internal val clock: () -> Long = System::currentTimeMillis,
    private val todayProvider: () -> LocalDate = { LocalDate.now(TIMETABLE_ZONE) },
    /** 测试用提交屏障：仅在短提交锁内、最后复核之后调用。 */
    internal val commitBarrier: suspend (String) -> Unit = {},
    internal val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val colorStore: TimetableColorStore = TimetableColorStore.inMemory(),
    private val customCourseStore: TimetableCustomCourseStore = TimetableCustomCourseStore.inMemory(),
    private val builtInTermsProvider: () -> List<TimetableTerm> = { UpcBuiltInTimetableTerms.DEFAULT },
    private val onLocalCoursesChanged: () -> Unit = {},
) : TimetableHostAccess {
    internal val _state = MutableStateFlow(TimetableUiState())
    override val state: StateFlow<TimetableUiState> = _state.asStateFlow()
    private val _todayState = MutableStateFlow(TimetableTodayUiState())
    val todayState: StateFlow<TimetableTodayUiState> = _todayState.asStateFlow()
    private val _homeWeekCacheRevision = MutableStateFlow(0L)
    internal val homeWeekCacheRevision: StateFlow<Long> = _homeWeekCacheRevision.asStateFlow()
    private val _homeWeekSnapshot = MutableStateFlow<TimetableHomeWeekSnapshot?>(null)
    internal val homeWeekSnapshot: StateFlow<TimetableHomeWeekSnapshot?> = _homeWeekSnapshot.asStateFlow()

    internal val operationMutex = Mutex()
    private val authMutex = Mutex()
    internal val commitMutex = Mutex()
    private val colorMutex = Mutex()
    internal val businessEpoch = AtomicLong(0)
    internal val selectionEpoch = AtomicLong(0)
    private val todayReadGeneration = AtomicLong(0)
    private val homeWeekReadGeneration = AtomicLong(0)
    private val weekReadGeneration = AtomicLong(0)
    private val todayTomorrowReadGeneration = AtomicLong(0)
    private val weekSnapshotRevision = AtomicLong(0)
    private val todayTomorrowSnapshotRevision = AtomicLong(0)

    /** 每次成功写入本地课表缓存后递增；读取期间发生写入时旧快照不得再发布。 */
    private val widgetCacheEpoch = AtomicLong(0)
    @Volatile
    private var latestHomeWeekVersion: HomeWeekReadVersion? = null
    @Volatile
    private var latestWeekWidgetVersion: WeekWidgetVersion? = null
    @Volatile
    private var latestTodayTomorrowWidgetVersion: TodayTomorrowWidgetVersion? = null
    @Volatile
    private var cachedCustomCourses: List<CustomTimetableCourse> = emptyList()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    internal val adopting = AtomicLong(0)
    private var currentBinding: SchoolAccountReference? = null
    internal var lastIndex: TimetableIndex? = null
    internal var interactiveContext: InteractiveContext? = null
    internal var explicitSelection = false
    private var accountEpochValue = 0L

    init {
        // 先取一次同步快照，避免页面在首次收集 Flow 之前打开时被迟到的
        // “账号已恢复”回调清空刚查到的学期/周。
        currentBinding = account.accountReference.value?.takeIf { reference ->
            val state = account.state.value
            state.status == SchoolAccountStatus.SAVED_UNVERIFIED &&
                !state.blocksPersonalSessions &&
                state.generation == reference.credentialGeneration
        }
        scope.launch {
            account.state.collect { state ->
                commitMutex.withLock { applyAccountStateLocked(state) }
            }
        }
        scope.launch {
            account.accountReference.collect {
                commitMutex.withLock {
                    applyAccountStateLocked(account.state.value)
                }
            }
        }
    }

    internal data class InteractiveContext(
        val binding: SchoolAccountReference,
        val businessEpoch: Long,
        val diagnosticOperation: DiagnosticOperation,
    )

    private data class TodayReadVersion(
        val businessEpoch: Long,
        val generation: Long,
        val date: LocalDate,
    )

    private data class HomeWeekReadVersion(
        val binding: SchoolAccountReference,
        val businessEpoch: Long,
        val accountEpoch: Long,
        val generation: Long,
        val anchorDate: LocalDate,
        val cacheEpoch: Long,
    )

    private data class WeekWidgetVersion(
        val binding: SchoolAccountReference?,
        val businessEpoch: Long,
        val today: LocalDate,
        val weekStart: LocalDate,
        val revision: Long,
        val cacheEpoch: Long,
    )

    private data class TodayTomorrowWidgetVersion(
        val binding: SchoolAccountReference?,
        val businessEpoch: Long,
        val today: LocalDate,
        val revision: Long,
        val cacheEpoch: Long,
    )

    private data class CalendarReadVersion(
        val binding: SchoolAccountReference?,
        val businessEpoch: Long,
        val weekToken: Long?,
        val todayTomorrowToken: Long?,
        val today: LocalDate,
        val weekStart: LocalDate,
        val cacheEpoch: Long,
    )

    internal class ServiceFailure(
        val connection: TimetableConnection,
        val displayMessage: String,
        val interactionUrl: String? = null,
        val detail: DiagnosticDetail? = null,
        val httpStatus: Int? = null,
        val responseBytes: Int? = null,
        val exceptionType: DiagnosticExceptionType? = null,
        val mediaType: DiagnosticMediaType? = null,
        val bodyType: DiagnosticBodyType? = null,
        val phase: DiagnosticPhase = DiagnosticPhase.INDEX,
    ) : Exception(null, null, false, false)

    // ── public operations ─────────────────────────────────────────────────

    /**
     * 页面首次打开：仅读取当前受控账号的本机缓存，不自动联网、不触发 CAS 登录；
     * 有缓存时优先定位覆盖「今天（上海日期）」的已缓存教学周，无缓存时引导用户手动点右上角刷新同步。
     */
    override suspend fun open() {
        val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
        val builtInTerms = builtInTermsProvider()
        cachedCustomCourses = customCourses
        val binding = bindingOrNull()
        if (binding == null) {
            commitMutex.withLock {
                applyAccountStateLocked(account.state.value, customCourses, builtInTerms)
            }
            return
        }
        operationMutex.withLock {
            val business = businessEpoch.get()
            if (!isBindingCurrent(binding)) {
                commitMutex.withLock {
                    applyAccountStateLocked(account.state.value, customCourses, builtInTerms)
                }
                return
            }
            val cached = loadCache(binding.accountId.value)
            commitBarrier("open-cache")
            commitMutex.withLock {
                if (!isBindingCurrent(binding) || businessEpoch.get() != business) {
                    return@withLock
                }
                lastIndex = cached.index
                explicitSelection = false
                applyCacheOnlySelectionLocked(cached, customCourses, builtInTerms)
            }
        }
    }

    /** 主动刷新：索引也必须重取，才能更新 currentTerm/currentWeek。 */
    suspend fun refresh() {
        val binding = bindingOrNull() ?: return publishAccountState()
        val diagnosticOperation = Diagnostics.beginOperation()
        operationMutex.withLock {
            if (!isBindingCurrent(binding)) {
                publishAccountState()
                return
            }
            loadIndexLocked(binding, selectionEpoch.get(), diagnosticOperation)
        }
    }

    /** 按需联网拉取当前选中的未缓存教学周（仅由用户显式操作触发）。 */
    suspend fun fetchSelectedWeek() {
        val binding = bindingOrNull() ?: return publishAccountState()
        val term = selectedTermLocked() ?: return refresh()
        val week = _state.value.selectedWeek?.takeIf { it in 1..term.totalWeeks } ?: return refresh()
        val diagnosticOperation = Diagnostics.beginOperation()
        val token = selectionEpoch.incrementAndGet()
        operationMutex.withLock {
            if (!isBindingCurrent(binding)) {
                publishAccountState()
                return
            }
            loadWeekLocked(
                binding = binding,
                term = term,
                week = week,
                token = token,
                business = businessEpoch.get(),
                operationId = diagnosticOperation.id,
                diagnosticOperation = diagnosticOperation,
            )
        }
    }

    /**
     * 按上海实际日期从本机缓存恢复今日课程，不调用 open()、不查询学校接口，也不改变
     * 正在查看的学期/周。账号启动恢复有界等待；缓存磁盘读取在 IO dispatcher 完成。
     */
    override suspend fun refreshToday() = restoreTodayFromCache()

    suspend fun restoreTodayFromCache() {
        if (account.state.value.status == SchoolAccountStatus.LOADING) {
            publishTodayAccountState()
            withTimeoutOrNull(ACCOUNT_RESTORE_BUDGET_MS) {
                account.state.first { it.status != SchoolAccountStatus.LOADING }
            }
            if (account.state.value.status == SchoolAccountStatus.LOADING) {
                publishTodayAccountState()
                return
            }
        }

        val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
        val builtInTerms = builtInTermsProvider()
        cachedCustomCourses = customCourses
        val binding = bindingOrNull()
        if (binding == null) {
            publishTodayAccountState(customCourses, builtInTerms)
            return
        }
        val readVersion = commitMutex.withLock {
            if (!isBindingCurrent(binding)) return@withLock null
            // A cold-start account can finish restoring just before its collector adopts the
            // new reference. Adopt it here before capturing businessEpoch so this cache-only
            // read is not mistaken for stale work on its first attempt.
            applyAccountStateLocked(account.state.value)
            if (!isBindingCurrent(binding)) return@withLock null
            val today = todayProvider()
            val version = TodayReadVersion(
                businessEpoch = businessEpoch.get(),
                generation = todayReadGeneration.incrementAndGet(),
                date = today,
            )
            _todayState.update { current ->
                // Keep an already loaded day visible while checking the same account's cache.
                if (current.todayLoaded && current.today == today &&
                    current.accountEpoch == accountEpochValue
                ) {
                    return@update current
                }
                TimetableTodayUiState(
                    accountEpoch = accountEpochValue,
                    accountSavedUnverified = true,
                    accountBlocked = false,
                    today = today,
                    todayState = TimetableTodayState.READING_CACHE,
                    todayMessage = null,
                )
            }
            version
        } ?: return

        val cached = withContext(ioDispatcher) {
            cacheStore.loadResult(binding.accountId.value)
        }
        commitBarrier("today-cache")
        val requested = resolveTodayCache(cached, readVersion.date, customCourses, builtInTerms)
        val colors = requested.week?.let { week ->
            colorMutex.withLock {
                if (!isBindingCurrent(binding) ||
                    businessEpoch.get() != readVersion.businessEpoch ||
                    todayReadGeneration.get() != readVersion.generation
                ) {
                    emptyMap()
                } else {
                    withContext(ioDispatcher) {
                        runCatching {
                            colorStore.assign(
                                accountId = binding.accountId.value,
                                termKey = "${week.term.year}|${week.term.term}",
                                identities = (week.meetings + requested.meetings).map(::courseColorKey).distinct(),
                            )
                        }.getOrDefault(emptyMap())
                    }
                }
            }
        }.orEmpty()
        commitMutex.withLock {
            if (!isBindingCurrent(binding) ||
                businessEpoch.get() != readVersion.businessEpoch ||
                todayReadGeneration.get() != readVersion.generation ||
                todayProvider() != readVersion.date
            ) {
                return@withLock
            }
            publishTodayLocked(
                resolution = requested,
                today = readVersion.date,
                colorSlots = colors,
            )
        }
    }

    /**
     * 纯本机读取首页所在的上海周一至周日缓存窗口。逐日解析真实覆盖该日期的完整教学周，
     * 允许跨周拼接；不调用 open()/CAS、不读写课表页选中周，也不写缓存或颜色注册表。
     * 账号、凭据、业务、缓存、并发读取或上海日期变化时，旧结果一律撤下。
     */
    suspend fun readHomeWeekCache(anchorDate: LocalDate): TimetableHomeWeekSnapshot {
        if (account.state.value.status == SchoolAccountStatus.LOADING) {
            withTimeoutOrNull(ACCOUNT_RESTORE_BUDGET_MS) {
                account.state.first { it.status != SchoolAccountStatus.LOADING }
            }
        }

        val dates = timetableHomeWeekDates(anchorDate)
        val builtInTerms = builtInTermsProvider()
        val binding = bindingOrNull()
        if (binding == null) {
            _homeWeekSnapshot.value = null
            val status = homeAccountUnavailableStatus()
            if (status == TimetableHomeDayStatus.ACCOUNT_REQUIRED) {
                val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
                cachedCustomCourses = customCourses
                if (customCourses.isNotEmpty()) {
                    return TimetableHomeWeekSnapshot(
                        anchorDate = anchorDate,
                        accountEpoch = _todayState.value.accountEpoch,
                        days = dates.map { date ->
                            val custom = resolveTermWeekForDate(date, builtInTerms)?.let { (term, week) ->
                                projectCustomCoursesForDate(customCourses, date, term, week)
                            }.orEmpty().sortedWith(meetingComparator())
                            TimetableHomeDayState(date = date, status = status, meetings = custom)
                        },
                    )
                }
            }
            return homeWeekUnavailable(anchorDate, status)
        }
        val version = commitMutex.withLock {
            if (!isBindingCurrent(binding)) return@withLock null
            HomeWeekReadVersion(
                binding = binding,
                businessEpoch = businessEpoch.get(),
                accountEpoch = accountEpochValue,
                generation = homeWeekReadGeneration.incrementAndGet(),
                anchorDate = anchorDate,
                cacheEpoch = widgetCacheEpoch.get(),
            )
        } ?: run {
            _homeWeekSnapshot.value = null
            return homeWeekUnavailable(anchorDate, homeAccountUnavailableStatus())
        }

        val dayStates = withContext(ioDispatcher) {
            val result = cacheStore.loadResult(version.binding.accountId.value)
            val customCourses = customCourseStore.load()
            cachedCustomCourses = customCourses
            buildHomeWeekDays(result, dates, version.binding.accountId.value, customCourses, builtInTerms)
        }
        commitBarrier("home-week-cache")
        return commitMutex.withLock {
            val current = isBindingCurrent(version.binding) &&
                businessEpoch.get() == version.businessEpoch &&
                accountEpochValue == version.accountEpoch &&
                homeWeekReadGeneration.get() == version.generation &&
                widgetCacheEpoch.get() == version.cacheEpoch &&
                todayProvider() == version.anchorDate
            if (current) {
                latestHomeWeekVersion = version
                TimetableHomeWeekSnapshot(
                    anchorDate = version.anchorDate,
                    accountEpoch = version.accountEpoch,
                    days = dayStates,
                    cacheReadGeneration = version.generation,
                    cacheRevision = version.cacheEpoch,
                ).also { snapshot ->
                    _homeWeekSnapshot.value = snapshot
                }
            } else {
                if (!isBindingCurrent(version.binding) ||
                    businessEpoch.get() != version.businessEpoch ||
                    accountEpochValue != version.accountEpoch ||
                    todayProvider() != version.anchorDate
                ) {
                    _homeWeekSnapshot.value = null
                }
                homeWeekUnavailable(
                    anchorDate = todayProvider(),
                    status = TimetableHomeDayStatus.ACCOUNT_RESTORING,
                )
            }
        }
    }

    /** 已发布的首页缓存快照在账号、业务、缓存或上海日期变化后立即失效。 */
    fun isHomeWeekSnapshotCurrent(snapshot: TimetableHomeWeekSnapshot): Boolean {
        val snapshotGeneration = snapshot.cacheReadGeneration ?: return false
        val snapshotCacheRevision = snapshot.cacheRevision ?: return false
        val latest = latestHomeWeekVersion ?: return false
        return latest.anchorDate == snapshot.anchorDate &&
            latest.accountEpoch == snapshot.accountEpoch &&
            latest.generation == snapshotGeneration &&
            latest.cacheEpoch == snapshotCacheRevision &&
            latest.generation == homeWeekReadGeneration.get() &&
            latest.businessEpoch == businessEpoch.get() &&
            latest.cacheEpoch == widgetCacheEpoch.get() &&
            todayProvider() == snapshot.anchorDate &&
            isBindingCurrent(latest.binding)
    }

    private fun homeAccountUnavailableStatus(): TimetableHomeDayStatus {
        val state = account.state.value
        return when {
            state.status == SchoolAccountStatus.LOADING ->
                TimetableHomeDayStatus.ACCOUNT_RESTORING
            state.blocksPersonalSessions -> TimetableHomeDayStatus.ACCOUNT_BLOCKED
            !state.isCredentialSaved -> TimetableHomeDayStatus.ACCOUNT_REQUIRED
            else -> TimetableHomeDayStatus.ACCOUNT_RESTORING
        }
    }

    private fun homeWeekUnavailable(
        anchorDate: LocalDate,
        status: TimetableHomeDayStatus,
    ): TimetableHomeWeekSnapshot {
        val dates = timetableHomeWeekDates(anchorDate)
        return TimetableHomeWeekSnapshot(
            anchorDate = anchorDate,
            accountEpoch = _todayState.value.accountEpoch,
            days = dates.map { date -> TimetableHomeDayState(date = date, status = status) },
        )
    }

    private fun buildHomeWeekDays(
        result: TimetableCacheReadResult,
        dates: List<LocalDate>,
        accountId: String,
        customCourses: List<CustomTimetableCourse> = emptyList(),
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ): List<TimetableHomeDayState> {
        fun customFor(date: LocalDate, terms: List<TimetableTerm>): List<TimetableMeeting> =
            resolveTermWeekForDate(date, terms)?.let { (term, week) ->
                projectCustomCoursesForDate(customCourses, date, term, week)
            }.orEmpty().sortedWith(meetingComparator())

        return when (result) {
            TimetableCacheReadResult.Missing -> dates.map { date ->
                TimetableHomeDayState(
                    date = date,
                    status = TimetableHomeDayStatus.NOT_SYNCED,
                    meetings = customFor(date, builtInTerms),
                )
            }

            TimetableCacheReadResult.Corrupted,
            TimetableCacheReadResult.Unreadable,
            TimetableCacheReadResult.WrongAccount,
            -> dates.map { date ->
                TimetableHomeDayState(
                    date = date,
                    status = TimetableHomeDayStatus.READ_ERROR,
                    meetings = customFor(date, builtInTerms),
                )
            }

            is TimetableCacheReadResult.Available -> {
                val cache = result.cache
                val effectiveTerms = mergeTimetableTerms(cache.index?.terms.orEmpty(), builtInTerms)
                val coverageByDate = dates.associateWith { date ->
                    findCachedWeekCoveringDate(cache, date)
                }
                val colorSlotsByTerm = coverageByDate.values
                    .filterIsInstance<CachedWeekCoverage.Found>()
                    .map { it.week }
                    .distinctBy { it.term.year to it.term.term to it.week }
                    .groupBy { it.term.year to it.term.term }
                    .mapValues { (termKey, weeks) ->
                        runCatching {
                            colorStore.lookup(
                                accountId = accountId,
                                termKey = "${termKey.first}|${termKey.second}",
                                identities = weeks.flatMap { week ->
                                    week.meetings.map(::courseColorKey)
                                }.distinct(),
                            )
                        }.getOrDefault(emptyMap())
                    }
                dates.map { date ->
                    when (val coverage = coverageByDate.getValue(date)) {
                        is CachedWeekCoverage.Found -> {
                            val week = coverage.week
                            val customMeetings = projectCustomCoursesForDate(
                                customCourses, date, week.term, week.week,
                            )
                            val meetings = (week.meetings.filter { it.date == date } + customMeetings)
                                .sortedWith(meetingComparator())
                            TimetableHomeDayState(
                                date = date,
                                status = if (meetings.isEmpty()) {
                                    TimetableHomeDayStatus.EMPTY
                                } else {
                                    TimetableHomeDayStatus.READY
                                },
                                meetings = meetings,
                                fetchedAtEpochMillis = week.fetchedAtEpochMillis,
                                courseColorSlots = colorSlotsByTerm[
                                    week.term.year to week.term.term
                                ].orEmpty(),
                            )
                        }

                        CachedWeekCoverage.Conflict ->
                            TimetableHomeDayState(
                                date = date,
                                status = TimetableHomeDayStatus.READ_ERROR,
                                meetings = customFor(date, effectiveTerms),
                            )

                        CachedWeekCoverage.Missing -> {
                            val inTerm = cache.index?.terms.orEmpty().any { it.contains(date) }
                            TimetableHomeDayState(
                                date = date,
                                status = if (inTerm || cache.index == null) {
                                    TimetableHomeDayStatus.NOT_SYNCED
                                } else {
                                    TimetableHomeDayStatus.OUTSIDE_TERM
                                },
                                meetings = customFor(date, effectiveTerms),
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * 供桌面组件冷启动读取：只读账号归属的本地缓存，不登录、不发网络、不依赖 Activity。
     * 账号切换/清理中、未绑定、当前周未缓存都必须返回真实状态，不能伪装成“今天无课”。
     */
    override fun readWidgetSnapshot(): TimetableWidgetSnapshot {
        val accountState = account.state.value
        if (accountState.blocksPersonalSessions) {
            return TimetableWidgetSnapshot(TimetableWidgetStatus.CLEANUP, null)
        }
        if (accountState.status == SchoolAccountStatus.LOADING) {
            return TimetableWidgetSnapshot(TimetableWidgetStatus.ACCOUNT_LOADING, null)
        }
        val today = todayProvider()
        val customCourses = customCourseStore.load()
        cachedCustomCourses = customCourses
        val builtInTerms = builtInTermsProvider()
        fun mapWidgetCourses(
            meetings: List<TimetableMeeting>,
            slots: Map<String, Int>,
        ): List<TimetableWidgetCourse> = meetings.sortedWith(meetingComparator()).map { meeting ->
            val range = UpcTimetableSchedule.range(meeting)
            TimetableWidgetCourse(
                name = meeting.courseName,
                location = meeting.location,
                timeLabel = range?.label,
                startMinute = range?.startMinute,
                endMinute = range?.endMinute,
                periodLabel = if (meeting.startPeriod == meeting.endPeriod) {
                    "第${meeting.startPeriod}节"
                } else {
                    "第${meeting.startPeriod}–${meeting.endPeriod}节"
                },
                colorSlot = slots[courseColorKey(meeting)],
            )
        }
        fun customOnlySnapshot(terms: List<TimetableTerm>): TimetableWidgetSnapshot? {
            val customMeetings = resolveTermWeekForDate(today, terms)?.let { (term, week) ->
                projectCustomCoursesForDate(customCourses, today, term, week)
            }.orEmpty()
            if (customMeetings.isEmpty()) return null
            return TimetableWidgetSnapshot(
                status = TimetableWidgetStatus.OK,
                date = today,
                courses = mapWidgetCourses(customMeetings, emptyMap()),
                fetchedAtEpochMillis = null,
                customOnly = true,
            )
        }

        val binding = if (!accountState.isCredentialSaved) null else bindingOrNull()
        if (binding == null) {
            return customOnlySnapshot(builtInTerms)
                ?: TimetableWidgetSnapshot(TimetableWidgetStatus.NO_ACCOUNT, null)
        }
        val cache = cacheStore.load(binding.accountId.value)
        val effectiveTerms = mergeTimetableTerms(cache.index?.terms.orEmpty(), builtInTerms)
        val week = when (val coverage = findCachedWeekCoveringDate(cache, today)) {
            is CachedWeekCoverage.Found -> coverage.week
            CachedWeekCoverage.Conflict ->
                return customOnlySnapshot(effectiveTerms)
                    ?: TimetableWidgetSnapshot(TimetableWidgetStatus.NEEDS_SYNC, today)
            CachedWeekCoverage.Missing -> {
                customOnlySnapshot(effectiveTerms)?.let { return it }
                val index = cache.index
                    ?: return TimetableWidgetSnapshot(TimetableWidgetStatus.NEEDS_SYNC, today)
                val inTerm = index.terms.any { it.contains(today) }
                return TimetableWidgetSnapshot(
                    if (inTerm) {
                        TimetableWidgetStatus.NEEDS_SYNC
                    } else {
                        TimetableWidgetStatus.OUTSIDE_TERM
                    },
                    today,
                )
            }
        }
        val customToday = projectCustomCoursesForDate(customCourses, today, week.term, week.week)
        val allToday = week.meetings.filter { it.date == today } + customToday
        val slots = runCatching {
            colorStore.assign(
                accountId = binding.accountId.value,
                termKey = "${week.term.year}|${week.term.term}",
                identities = (week.meetings + customToday).map(::courseColorKey).distinct(),
            )
        }.getOrDefault(emptyMap())
        return TimetableWidgetSnapshot(
            status = TimetableWidgetStatus.OK,
            date = today,
            courses = mapWidgetCourses(allToday, slots),
            fetchedAtEpochMillis = week.fetchedAtEpochMillis,
        )
    }

    /**
     * 立即撤下本周内容的占位快照。只读账号状态，不读缓存、不联网，可在组件
     * Receiver 线程调用；账号仍可用时返回 [TimetableWeekWidgetStatus.READING]，
     * 由异步读取替换，而不是继续展示旧账号或旧日期的课程。
     */
    override fun weekWidgetPlaceholderNow(): TimetableWeekWidgetSnapshot =
        weekWidgetPlaceholderNow(weekOffset = 0)

    override fun weekWidgetPlaceholderNow(weekOffset: Int): TimetableWeekWidgetSnapshot {
        val accountState = account.state.value
        val today = todayProvider()
        val weekStart = TimetableWeekWidgetSnapshot.weekStartOf(today).plusWeeks(weekOffset.toLong())
        val status = when {
            accountState.blocksPersonalSessions -> TimetableWeekWidgetStatus.CLEANUP
            accountState.status == SchoolAccountStatus.LOADING ->
                TimetableWeekWidgetStatus.ACCOUNT_LOADING
            !accountState.isCredentialSaved || bindingOrNull() == null ->
                if (customCourseStore.hasAny()) {
                    TimetableWeekWidgetStatus.READING
                } else {
                    TimetableWeekWidgetStatus.NO_ACCOUNT
                }
            else -> TimetableWeekWidgetStatus.READING
        }
        return TimetableWeekWidgetSnapshot(
            status = status,
            weekStart = weekStart,
            today = today,
            weekOffset = weekOffset,
        )
    }

    /**
     * 「今明课表」的立即占位：与周版共用账号/清理/恢复判断，但携带今天与次日，
     * 让 Receiver 在后台读取前就能撤下旧课程而不虚构无课。
     */
    override fun todayTomorrowWidgetPlaceholderNow(): TimetableTodayTomorrowWidgetSnapshot {
        val accountState = account.state.value
        val today = todayProvider()
        val status = when {
            accountState.blocksPersonalSessions -> TimetableTodayTomorrowWidgetStatus.CLEANUP
            accountState.status == SchoolAccountStatus.LOADING ->
                TimetableTodayTomorrowWidgetStatus.ACCOUNT_LOADING
            !accountState.isCredentialSaved || bindingOrNull() == null ->
                if (customCourseStore.hasAny()) {
                    TimetableTodayTomorrowWidgetStatus.READING
                } else {
                    TimetableTodayTomorrowWidgetStatus.NO_ACCOUNT
                }
            else -> TimetableTodayTomorrowWidgetStatus.READING
        }
        return TimetableTodayTomorrowWidgetSnapshot(status, today, today.plusDays(1))
    }

    /**
     * 读取上海时区实际今天所在周日至周六的缓存周。一次读取当前受控账号的
     * [TimetableCacheStore.loadResult]，逐日复用 [findCachedWeekCoveringDate]
     * 选择成功周，允许相邻缓存周拼接覆盖；只有七日全覆盖且无课才返回
     * [TimetableWeekWidgetStatus.EMPTY]。
     *
     * 读取完成后在提交锁内复核绑定、凭据代次、业务代次、读取代次和日期/周起点；
     * 任一变化都返回占位状态，旧读取不能把已撤下的内容画回去。
     */
    /** 按周偏移只读本地缓存（零联网/零 CAS）；offset == 0 复用常规周版快照，其余偏移独立校验后返回。 */
    override suspend fun readWeekWidgetSnapshot(weekOffset: Int): TimetableWeekWidgetSnapshot {
        if (weekOffset == 0) {
            return readCalendarWidgetSnapshots(includeWeek = true, includeTodayTomorrow = false).week
                ?: weekWidgetPlaceholderNow(0)
        }
        if (account.state.value.status == SchoolAccountStatus.LOADING) {
            withTimeoutOrNull(ACCOUNT_RESTORE_BUDGET_MS) {
                account.state.first { it.status != SchoolAccountStatus.LOADING }
            }
        }
        val initial = weekWidgetPlaceholderNow(weekOffset)
        if (initial.status != TimetableWeekWidgetStatus.READING) return initial
        val binding = bindingOrNull()
        val version = commitMutex.withLock {
            if (!isWidgetBindingCurrent(binding)) return@withLock null
            CalendarReadVersion(
                binding = binding,
                businessEpoch = businessEpoch.get(),
                weekToken = weekReadGeneration.incrementAndGet(),
                todayTomorrowToken = null,
                today = initial.today,
                weekStart = initial.weekStart,
                cacheEpoch = widgetCacheEpoch.get(),
            )
        } ?: return weekWidgetPlaceholderNow(weekOffset)

        val (result, customCourses) = withContext(ioDispatcher) {
            val cache = version.binding?.let { cacheStore.loadResult(it.accountId.value) }
            val custom = customCourseStore.load()
            cachedCustomCourses = custom
            cache to custom
        }
        val builtInTerms = builtInTermsProvider()
        commitBarrier("week-widget-offset-cache")
        return commitMutex.withLock {
            val finalToday = todayProvider()
            val expectedWeekStart = TimetableWeekWidgetSnapshot.weekStartOf(finalToday).plusWeeks(weekOffset.toLong())
            val current = isWidgetBindingCurrent(version.binding) &&
                businessEpoch.get() == version.businessEpoch &&
                finalToday == version.today &&
                expectedWeekStart == version.weekStart &&
                widgetCacheEpoch.get() == version.cacheEpoch &&
                weekReadGeneration.get() == version.weekToken
            if (!current) {
                weekWidgetPlaceholderNow(weekOffset)
            } else {
                val snapshot = buildWeekWidgetSnapshot(
                    result = result,
                    today = version.today,
                    weekStart = version.weekStart,
                    accountId = version.binding?.accountId?.value,
                    weekOffset = weekOffset,
                    customCourses = customCourses,
                    builtInTerms = builtInTerms,
                )
                val revision = weekSnapshotRevision.incrementAndGet()
                snapshot.assignRevision(revision)
                snapshot
            }
        }
    }

    /** 今明版单独读取；与周版同时存在时由宿主调用 [readCalendarWidgetSnapshots] 共用一次缓存读取。 */
    suspend fun readTodayTomorrowWidgetSnapshot(): TimetableTodayTomorrowWidgetSnapshot =
        readCalendarWidgetSnapshots(includeWeek = false, includeTodayTomorrow = true).todayTomorrow
            ?: todayTomorrowWidgetPlaceholderNow()

    /**
     * 一次读取当前受控账号的缓存，按需产出周版和/或今明版。
     *
     * 周版保持原有七日与修订语义；今明版只用同一份读取结果分别投影今天和次日，
     * 周六的明天可以落在另一教学周，不要求与周版整体状态一致。读取完成后在同一
     * 提交锁内分别复核绑定、业务代次、读取代次、实际日期和缓存写入代次；未通过
     * 的一组退回占位，另一组不影响。
     */
    override suspend fun readCalendarWidgetSnapshots(
        includeWeek: Boolean,
        includeTodayTomorrow: Boolean,
    ): TimetableCalendarWidgetSnapshots {
        require(includeWeek || includeTodayTomorrow) { "至少请求一种课表组件快照" }
        if (account.state.value.status == SchoolAccountStatus.LOADING) {
            withTimeoutOrNull(ACCOUNT_RESTORE_BUDGET_MS) {
                account.state.first { it.status != SchoolAccountStatus.LOADING }
            }
        }
        fun placeholders() = TimetableCalendarWidgetSnapshots(
            week = if (includeWeek) weekWidgetPlaceholderNow() else null,
            todayTomorrow = if (includeTodayTomorrow) todayTomorrowWidgetPlaceholderNow() else null,
        )

        val initial = placeholders()
        val weekNeedsRead = includeWeek &&
            initial.week?.status == TimetableWeekWidgetStatus.READING
        val todayTomorrowNeedsRead = includeTodayTomorrow &&
            initial.todayTomorrow?.status == TimetableTodayTomorrowWidgetStatus.READING
        if (!weekNeedsRead && !todayTomorrowNeedsRead) return initial
        val binding = bindingOrNull()
        val version = commitMutex.withLock {
            if (!isWidgetBindingCurrent(binding)) return@withLock null
            CalendarReadVersion(
                binding = binding,
                businessEpoch = businessEpoch.get(),
                weekToken = if (weekNeedsRead) weekReadGeneration.incrementAndGet() else null,
                todayTomorrowToken = if (todayTomorrowNeedsRead) {
                    todayTomorrowReadGeneration.incrementAndGet()
                } else {
                    null
                },
                today = initial.week?.today ?: requireNotNull(initial.todayTomorrow).today,
                weekStart = initial.week?.weekStart ?: TimetableWeekWidgetSnapshot.weekStartOf(
                    requireNotNull(initial.todayTomorrow).today,
                ),
                cacheEpoch = widgetCacheEpoch.get(),
            )
        } ?: return placeholders()

        val (result, customCourses) = withContext(ioDispatcher) {
            val cache = version.binding?.let { cacheStore.loadResult(it.accountId.value) }
            val custom = customCourseStore.load()
            cachedCustomCourses = custom
            cache to custom
        }
        val builtInTerms = builtInTermsProvider()
        commitBarrier(
            when {
                weekNeedsRead && todayTomorrowNeedsRead -> "calendar-widget-cache"
                weekNeedsRead -> "week-widget-cache"
                else -> "today-tomorrow-widget-cache"
            },
        )
        return commitMutex.withLock {
            val finalToday = todayProvider()
            val current = isWidgetBindingCurrent(version.binding) &&
                businessEpoch.get() == version.businessEpoch &&
                finalToday == version.today &&
                widgetCacheEpoch.get() == version.cacheEpoch
            val weekSnapshot = when {
                !includeWeek -> null
                !weekNeedsRead -> weekWidgetPlaceholderNow()
                !current ||
                    weekReadGeneration.get() != version.weekToken ||
                    TimetableWeekWidgetSnapshot.weekStartOf(finalToday) != version.weekStart ->
                    weekWidgetPlaceholderNow()
                else -> {
                    val snapshot = buildWeekWidgetSnapshot(
                        result = result,
                        today = version.today,
                        weekStart = version.weekStart,
                        accountId = version.binding?.accountId?.value,
                        weekOffset = 0,
                        customCourses = customCourses,
                        builtInTerms = builtInTerms,
                    )
                    val revision = weekSnapshotRevision.incrementAndGet()
                    snapshot.assignRevision(revision)
                    latestWeekWidgetVersion = WeekWidgetVersion(
                        binding = version.binding,
                        businessEpoch = version.businessEpoch,
                        today = version.today,
                        weekStart = version.weekStart,
                        revision = revision,
                        cacheEpoch = version.cacheEpoch,
                    )
                    snapshot
                }
            }
            val todayTomorrowSnapshot = when {
                !includeTodayTomorrow -> null
                !todayTomorrowNeedsRead -> todayTomorrowWidgetPlaceholderNow()
                !current || todayTomorrowReadGeneration.get() != version.todayTomorrowToken ->
                    todayTomorrowWidgetPlaceholderNow()
                else -> {
                    val snapshot = buildTodayTomorrowWidgetSnapshot(
                        result = result,
                        today = version.today,
                        accountId = version.binding?.accountId?.value,
                        customCourses = customCourses,
                        builtInTerms = builtInTerms,
                    )
                    val revision = todayTomorrowSnapshotRevision.incrementAndGet()
                    snapshot.assignRevision(revision)
                    latestTodayTomorrowWidgetVersion = TodayTomorrowWidgetVersion(
                        binding = version.binding,
                        businessEpoch = version.businessEpoch,
                        today = version.today,
                        revision = revision,
                        cacheEpoch = version.cacheEpoch,
                    )
                    snapshot
                }
            }
            TimetableCalendarWidgetSnapshots(weekSnapshot, todayTomorrowSnapshot)
        }
    }

    /** 发布前复核：只接受仍属于当前绑定、业务代次、今天与周起点的最后一次读取。 */
    override fun isWeekWidgetSnapshotCurrent(snapshot: TimetableWeekWidgetSnapshot): Boolean {
        if (!snapshot.isReadResult) return false
        val latest = latestWeekWidgetVersion ?: return false
        if (latest.revision != snapshot.revision) return false
        val today = todayProvider()
        if (today != snapshot.today || TimetableWeekWidgetSnapshot.weekStartOf(today) != snapshot.weekStart) {
            return false
        }
        if (latest.today != snapshot.today || latest.weekStart != snapshot.weekStart) return false
        if (businessEpoch.get() != latest.businessEpoch) return false
        if (widgetCacheEpoch.get() != latest.cacheEpoch) return false
        return isWidgetBindingCurrent(latest.binding)
    }

    /**
     * 发布前复核今明版：读取后被成功写缓存、账号/代次变化或上海日期跨日，
     * 都拒绝旧快照。日期比较同时保证周六 → 周日只显示读取当时的两天。
     */
    override fun isTodayTomorrowWidgetSnapshotCurrent(
        snapshot: TimetableTodayTomorrowWidgetSnapshot,
    ): Boolean {
        if (!snapshot.isReadResult) return false
        val latest = latestTodayTomorrowWidgetVersion ?: return false
        if (latest.revision != snapshot.revision) return false
        val today = todayProvider()
        if (today != snapshot.today || snapshot.tomorrow != today.plusDays(1)) return false
        if (latest.today != snapshot.today) return false
        if (businessEpoch.get() != latest.businessEpoch) return false
        if (widgetCacheEpoch.get() != latest.cacheEpoch) return false
        return isWidgetBindingCurrent(latest.binding)
    }

    private fun buildWeekWidgetSnapshot(
        result: TimetableCacheReadResult?,
        today: LocalDate,
        weekStart: LocalDate,
        accountId: String?,
        weekOffset: Int,
        customCourses: List<CustomTimetableCourse> = emptyList(),
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ): TimetableWeekWidgetSnapshot {
        fun snapshot(
            status: TimetableWeekWidgetStatus,
            days: List<TimetableWeekWidgetDay> = emptyList(),
            fetchedAt: Long? = null,
            weekNumber: Int? = null,
        ) = TimetableWeekWidgetSnapshot(
            status = status,
            weekStart = weekStart,
            today = today,
            days = days,
            fetchedAtEpochMillis = fetchedAt,
            weekNumber = weekNumber,
            weekOffset = weekOffset,
        )

        fun customCoursesFor(date: LocalDate, terms: List<TimetableTerm>): List<TimetableWeekWidgetCourse> =
            resolveTermWeekForDate(date, terms)?.let { (term, week) ->
                projectCustomCoursesForDate(customCourses, date, term, week)
            }.orEmpty().sortedWith(meetingComparator()).map { meeting ->
                val key = courseColorKey(meeting)
                TimetableWeekWidgetCourse(
                    name = meeting.courseName,
                    startPeriod = meeting.startPeriod,
                    endPeriod = meeting.endPeriod,
                    location = meeting.location?.trim()?.takeIf { it.isNotEmpty() },
                    colorSlot = coursePaletteIndex(key),
                )
            }

        fun customOnlyWeekSnapshot(emptyStatus: TimetableWeekWidgetStatus): TimetableWeekWidgetSnapshot {
            val dates = (0L..6L).map(weekStart::plusDays)
            val customByDate = dates.associateWith { customCoursesFor(it, builtInTerms) }
            if (customByDate.values.all { it.isEmpty() }) return snapshot(emptyStatus)
            val weekNumber = dates.mapNotNull { resolveTermWeekForDate(it, builtInTerms)?.second }
                .distinct().singleOrNull()
            val days = dates.map { date ->
                val courses = customByDate.getValue(date)
                when {
                    courses.isNotEmpty() -> TimetableWeekWidgetDay(
                        date = date,
                        state = TimetableWeekWidgetDayState.COURSES,
                        courses = courses,
                    )
                    resolveTermWeekForDate(date, builtInTerms) == null ->
                        TimetableWeekWidgetDay(date, TimetableWeekWidgetDayState.OUTSIDE_TERM)
                    else -> TimetableWeekWidgetDay(date, TimetableWeekWidgetDayState.UNSYNCED)
                }
            }
            return snapshot(TimetableWeekWidgetStatus.PARTIAL, days, null, weekNumber)
        }

        return when (result) {
            null -> customOnlyWeekSnapshot(TimetableWeekWidgetStatus.NO_ACCOUNT)
            TimetableCacheReadResult.Missing -> customOnlyWeekSnapshot(TimetableWeekWidgetStatus.NEEDS_SYNC)
            TimetableCacheReadResult.Corrupted,
            TimetableCacheReadResult.Unreadable,
            TimetableCacheReadResult.WrongAccount,
            -> snapshot(TimetableWeekWidgetStatus.READ_ERROR)
            is TimetableCacheReadResult.Available -> {
                val cache = result.cache
                val effectiveTerms = mergeTimetableTerms(cache.index?.terms.orEmpty(), builtInTerms)
                var coveredDays = 0
                var customOnlyDays = 0
                var conflictDays = 0
                var outsideDays = 0
                var newestFetchedAt: Long? = null
                val projections = (0L..6L).map { offset ->
                    val date = weekStart.plusDays(offset)
                    date to projectWidgetDay(cache, date)
                }
                val colorSlotsByTerm = if (accountId != null) {
                    lookupWidgetColorSlots(
                        accountId = accountId,
                        foundWeeks = projections.mapNotNull { (_, proj) ->
                            (proj.coverage as? CachedWeekCoverage.Found)?.week
                        },
                    )
                } else {
                    emptyMap()
                }
                val weekNumbers = projections.mapNotNull { (_, proj) ->
                    (proj.coverage as? CachedWeekCoverage.Found)?.week?.week
                }.distinct()
                val weekNumber = weekNumbers.singleOrNull()
                val days = projections.map { (date, projection) ->
                    when (val coverage = projection.coverage) {
                        is CachedWeekCoverage.Found -> {
                            coveredDays += 1
                            val week = coverage.week
                            val fetched = week.fetchedAtEpochMillis
                            newestFetchedAt = newestFetchedAt
                                ?.let { maxOf(it, fetched) }
                                ?: fetched
                            val termSlots = colorSlotsByTerm[week.term.year to week.term.term].orEmpty()
                            val customMeetings = projectCustomCoursesForDate(
                                customCourses, date, week.term, week.week,
                            )
                            val courses = (week.meetings.filter { it.date == date } + customMeetings)
                                .sortedWith(meetingComparator())
                                .map { meeting ->
                                    val key = courseColorKey(meeting)
                                    TimetableWeekWidgetCourse(
                                        name = meeting.courseName,
                                        startPeriod = meeting.startPeriod,
                                        endPeriod = meeting.endPeriod,
                                        location = meeting.location?.trim()?.takeIf { it.isNotEmpty() },
                                        colorSlot = termSlots[key] ?: coursePaletteIndex(key),
                                    )
                                }
                            TimetableWeekWidgetDay(
                                date = date,
                                state = if (courses.isEmpty()) {
                                    TimetableWeekWidgetDayState.EMPTY
                                } else {
                                    TimetableWeekWidgetDayState.COURSES
                                },
                                courses = courses,
                            )
                        }
                        CachedWeekCoverage.Conflict -> {
                            conflictDays += 1
                            TimetableWeekWidgetDay(date, TimetableWeekWidgetDayState.CONFLICT)
                        }
                        CachedWeekCoverage.Missing -> {
                            val customCoursesForDay = customCoursesFor(date, effectiveTerms)
                            when {
                                customCoursesForDay.isNotEmpty() -> {
                                    customOnlyDays += 1
                                    TimetableWeekWidgetDay(
                                        date = date,
                                        state = TimetableWeekWidgetDayState.COURSES,
                                        courses = customCoursesForDay,
                                    )
                                }
                                cache.index != null && !projection.inTerm -> {
                                    outsideDays += 1
                                    TimetableWeekWidgetDay(date, TimetableWeekWidgetDayState.OUTSIDE_TERM)
                                }
                                else -> TimetableWeekWidgetDay(date, TimetableWeekWidgetDayState.UNSYNCED)
                            }
                        }
                    }
                }
                val status = when {
                    coveredDays == 7 && days.all { it.state == TimetableWeekWidgetDayState.EMPTY } ->
                        TimetableWeekWidgetStatus.EMPTY
                    coveredDays == 7 -> TimetableWeekWidgetStatus.OK
                    coveredDays + customOnlyDays > 0 -> TimetableWeekWidgetStatus.PARTIAL
                    conflictDays > 0 -> TimetableWeekWidgetStatus.CONFLICT
                    outsideDays == 7 -> TimetableWeekWidgetStatus.OUTSIDE_TERM
                    else -> TimetableWeekWidgetStatus.NEEDS_SYNC
                }
                snapshot(status, days, newestFetchedAt, weekNumber)
            }
        }
    }

    private fun lookupWidgetColorSlots(
        accountId: String,
        foundWeeks: List<TimetableWeek>,
    ): Map<Pair<String, String>, Map<String, Int>> =
        foundWeeks
            .distinctBy { Triple(it.term.year, it.term.term, it.week) }
            .groupBy { it.term.year to it.term.term }
            .mapValues { (termKey, weeks) ->
                runCatching {
                    colorStore.lookup(
                        accountId = accountId,
                        termKey = "${termKey.first}|${termKey.second}",
                        identities = weeks.flatMap { week ->
                            week.meetings.map(::courseColorKey)
                        }.distinct(),
                    )
                }.getOrDefault(emptyMap())
            }

    /**
     * 今明版按同一上海日期分别投影，互不借用周版的整体状态：
     * - 缓存完全缺失：两天都是未同步；
     * - 缓存损坏/不可读/账号不匹配：保留两天日期，各显示读取失败；
     * - 某天有成功周覆盖：按真实课程列出，空列表才是已同步无课；
     * - 某天无覆盖但索引存在且不在任何学期：学期外；
     * - 其余无覆盖：该日未同步；同一天多个不同的最新周：冲突。
     */
    private fun buildTodayTomorrowWidgetSnapshot(
        result: TimetableCacheReadResult?,
        today: LocalDate,
        accountId: String?,
        customCourses: List<CustomTimetableCourse> = emptyList(),
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ): TimetableTodayTomorrowWidgetSnapshot {
        val tomorrow = today.plusDays(1)
        fun day(
            date: LocalDate,
            state: TimetableTodayTomorrowWidgetDayState,
            courses: List<TimetableTodayTomorrowWidgetCourse> = emptyList(),
        ) = TimetableTodayTomorrowWidgetDay(date, state, courses)

        fun snapshot(
            status: TimetableTodayTomorrowWidgetStatus,
            days: List<TimetableTodayTomorrowWidgetDay> = emptyList(),
        ) = TimetableTodayTomorrowWidgetSnapshot(status, today, tomorrow, days)

        fun customFor(date: LocalDate, terms: List<TimetableTerm>): List<TimetableTodayTomorrowWidgetCourse> =
            resolveTermWeekForDate(date, terms)?.let { (term, week) ->
                projectCustomCoursesForDate(customCourses, date, term, week)
            }.orEmpty().sortedWith(meetingComparator()).map { meeting ->
                val key = courseColorKey(meeting)
                TimetableTodayTomorrowWidgetCourse(
                    name = meeting.courseName,
                    startPeriod = meeting.startPeriod,
                    endPeriod = meeting.endPeriod,
                    location = meeting.location?.trim()?.takeIf { it.isNotEmpty() },
                    colorSlot = coursePaletteIndex(key),
                )
            }

        return when (result) {
            null -> {
                val todayCourses = customFor(today, builtInTerms)
                val tomorrowCourses = customFor(tomorrow, builtInTerms)
                if (todayCourses.isEmpty() && tomorrowCourses.isEmpty()) {
                    snapshot(TimetableTodayTomorrowWidgetStatus.NO_ACCOUNT)
                } else {
                    snapshot(
                        TimetableTodayTomorrowWidgetStatus.OK,
                        listOf(
                            if (todayCourses.isNotEmpty()) {
                                day(today, TimetableTodayTomorrowWidgetDayState.COURSES, todayCourses)
                            } else {
                                day(today, TimetableTodayTomorrowWidgetDayState.UNSYNCED)
                            },
                            if (tomorrowCourses.isNotEmpty()) {
                                day(tomorrow, TimetableTodayTomorrowWidgetDayState.COURSES, tomorrowCourses)
                            } else {
                                day(tomorrow, TimetableTodayTomorrowWidgetDayState.UNSYNCED)
                            },
                        ),
                    )
                }
            }
            TimetableCacheReadResult.Missing -> {
                val todayCourses = customFor(today, builtInTerms)
                val tomorrowCourses = customFor(tomorrow, builtInTerms)
                snapshot(
                    TimetableTodayTomorrowWidgetStatus.OK,
                    listOf(
                        if (todayCourses.isNotEmpty()) {
                            day(today, TimetableTodayTomorrowWidgetDayState.COURSES, todayCourses)
                        } else {
                            day(today, TimetableTodayTomorrowWidgetDayState.UNSYNCED)
                        },
                        if (tomorrowCourses.isNotEmpty()) {
                            day(tomorrow, TimetableTodayTomorrowWidgetDayState.COURSES, tomorrowCourses)
                        } else {
                            day(tomorrow, TimetableTodayTomorrowWidgetDayState.UNSYNCED)
                        },
                    ),
                )
            }
            TimetableCacheReadResult.Corrupted,
            TimetableCacheReadResult.Unreadable,
            TimetableCacheReadResult.WrongAccount,
            -> snapshot(
                TimetableTodayTomorrowWidgetStatus.READ_ERROR,
                listOf(
                    day(today, TimetableTodayTomorrowWidgetDayState.READ_ERROR),
                    day(tomorrow, TimetableTodayTomorrowWidgetDayState.READ_ERROR),
                ),
            )
            is TimetableCacheReadResult.Available -> {
                val cache = result.cache
                val effectiveTerms = mergeTimetableTerms(cache.index?.terms.orEmpty(), builtInTerms)
                val projections = listOf(today, tomorrow).map { date ->
                    date to projectWidgetDay(cache, date)
                }
                val colorSlotsByTerm = if (accountId != null) {
                    lookupWidgetColorSlots(
                        accountId = accountId,
                        foundWeeks = projections.mapNotNull { (_, proj) ->
                            (proj.coverage as? CachedWeekCoverage.Found)?.week
                        },
                    )
                } else {
                    emptyMap()
                }
                val days = projections.map { (date, projection) ->
                    when (val coverage = projection.coverage) {
                        is CachedWeekCoverage.Found -> {
                            val week = coverage.week
                            val termSlots = colorSlotsByTerm[week.term.year to week.term.term].orEmpty()
                            val customMeetings = projectCustomCoursesForDate(
                                customCourses, date, week.term, week.week,
                            )
                            val courses = (week.meetings.filter { it.date == date } + customMeetings)
                                .sortedWith(meetingComparator())
                                .map { meeting ->
                                    val key = courseColorKey(meeting)
                                    TimetableTodayTomorrowWidgetCourse(
                                        name = meeting.courseName,
                                        startPeriod = meeting.startPeriod,
                                        endPeriod = meeting.endPeriod,
                                        location = meeting.location?.trim()?.takeIf { it.isNotEmpty() },
                                        colorSlot = termSlots[key] ?: coursePaletteIndex(key),
                                    )
                                }
                            day(
                                date = date,
                                state = if (courses.isEmpty()) {
                                    TimetableTodayTomorrowWidgetDayState.EMPTY
                                } else {
                                    TimetableTodayTomorrowWidgetDayState.COURSES
                                },
                                courses = courses,
                            )
                        }
                        CachedWeekCoverage.Conflict ->
                            day(date, TimetableTodayTomorrowWidgetDayState.CONFLICT)
                        CachedWeekCoverage.Missing -> {
                            val customForDay = customFor(date, effectiveTerms)
                            when {
                                customForDay.isNotEmpty() ->
                                    day(date, TimetableTodayTomorrowWidgetDayState.COURSES, customForDay)
                                cache.index != null && !projection.inTerm ->
                                    day(date, TimetableTodayTomorrowWidgetDayState.OUTSIDE_TERM)
                                else -> day(date, TimetableTodayTomorrowWidgetDayState.UNSYNCED)
                            }
                        }
                    }
                }
                snapshot(
                    status = TimetableTodayTomorrowWidgetStatus.OK,
                    days = days,
                )
            }
        }
    }

    private data class WidgetDayProjection(
        val coverage: CachedWeekCoverage,
        val inTerm: Boolean,
    )

    private fun projectWidgetDay(cache: TimetableCache, date: LocalDate): WidgetDayProjection =
        WidgetDayProjection(
            coverage = findCachedWeekCoveringDate(cache, date),
            inTerm = cache.index?.terms?.any { it.contains(date) } == true,
        )

    /** Reads only an already synchronized week, without touching authentication or UI state. */
    suspend fun readDayCache(date: LocalDate): TimetableDayResult {
        val binding = bindingOrNull() ?: return TimetableDayResult.AccountChanged
        val version = commitMutex.withLock {
            if (!isBindingCurrent(binding)) return@withLock null
            businessEpoch.get() to widgetCacheEpoch.get()
        } ?: return TimetableDayResult.AccountChanged
        val cached = withContext(ioDispatcher) { cacheStore.loadResult(binding.accountId.value, binding.credentialGeneration.value, includeLegacy = true) }
        commitBarrier("assistant-day-cache")
        return commitMutex.withLock {
            if (!isBindingCurrent(binding) || businessEpoch.get() != version.first ||
                widgetCacheEpoch.get() != version.second) return@withLock TimetableDayResult.AccountChanged
            val resolved = resolveTodayCache(cached, date)
            val week = resolved.week
            when {
                resolved.state == TimetableTodayState.READ_ERROR -> TimetableDayResult.ReadError
                week == null || !week.complete -> TimetableDayResult.NotSynced
                else -> TimetableDayResult.Ready(resolved.meetings, week.fetchedAtEpochMillis)
            }
        }
    }

    /** User-initiated live query; does not alter the selected term or week on the timetable page. */
    suspend fun queryDay(date: LocalDate): TimetableDayResult {
        val binding = bindingOrNull() ?: return TimetableDayResult.Unavailable(TimetableDayFailure.AUTH_REQUIRED)
        val business = commitMutex.withLock {
            if (!isBindingCurrent(binding)) return@withLock null
            businessEpoch.get()
        } ?: return TimetableDayResult.AccountChanged
        val cached = withContext(ioDispatcher) {
            cacheStore.loadResult(binding.accountId.value, binding.credentialGeneration.value, includeLegacy = true)
        }
        val cachedIndex = (cached as? TimetableCacheReadResult.Available)?.cache?.index
        val operation = Diagnostics.beginOperation()
        try {
            val live = withTimeoutOrNull(ASSISTANT_LIVE_BUDGET_MS) {
                withSession(
                binding = binding,
                hasCache = cached is TimetableCacheReadResult.Available,
                operationId = operation.id,
                phase = DiagnosticPhase.WEEK,
                diagnosticOperation = operation,
                recoverLoginPage = true,
            ) { cookies ->
                val index = cachedIndex?.takeIf { it.terms.any { term -> term.contains(date) } }
                    ?: api.getIndex(cookies, operation.id, operation)
                val terms = index.terms.filter { it.contains(date) }
                // Ambiguous overlapping terms are not a reliable empty timetable.
                if (terms.size > 1) throw ServiceFailure(TimetableConnection.PROTOCOL_ERROR, "学期信息存在冲突")
                val term = terms.singleOrNull()
                val week = term?.let {
                    val number = (java.time.temporal.ChronoUnit.DAYS.between(it.startDay, date) / 7).toInt() + 1
                    api.getWeek(cookies, it, number, operation.id, operation)
                }
                index to week
                }
            } ?: throw ServiceFailure(TimetableConnection.NETWORK_UNAVAILABLE, "课表实时查询超时")
            val (index, week) = live
            return commitMutex.withLock {
                if (!isBindingCurrent(binding) || businessEpoch.get() != business) return@withLock TimetableDayResult.AccountChanged
                val stamped = week?.copy(fetchedAtEpochMillis = clock())
                commitBarrier("assistant-day-live-cache")
                if (!isBindingCurrent(binding) || businessEpoch.get() != business) return@withLock TimetableDayResult.AccountChanged
                val saved = withContext(ioDispatcher) {
                    cacheStore.save(binding.accountId.value, index, stamped, clock(), binding.credentialGeneration.value)
                }
                if (saved) markTimetableCacheChanged()
                if (stamped == null) TimetableDayResult.OutOfTerm
                else TimetableDayResult.Ready(
                    stamped.meetings.filter { it.date == date }.sortedWith(meetingComparator()),
                    stamped.fetchedAtEpochMillis,
                    TimetableDayFreshness.LIVE,
                    cacheSaved = saved,
                )
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val reason = when ((failure as? ServiceFailure)?.connection) {
                TimetableConnection.INTERACTION_REQUIRED -> TimetableDayFailure.INTERACTION_REQUIRED
                TimetableConnection.NOT_CONFIGURED, TimetableConnection.AUTH_FAILED,
                TimetableConnection.SESSION_EXPIRED -> TimetableDayFailure.AUTH_REQUIRED
                TimetableConnection.NETWORK_UNAVAILABLE -> TimetableDayFailure.NETWORK_UNAVAILABLE
                else -> if (failure is java.io.IOException) TimetableDayFailure.NETWORK_UNAVAILABLE else TimetableDayFailure.OTHER
            }
            return commitMutex.withLock {
                if (!isBindingCurrent(binding) || businessEpoch.get() != business) return@withLock TimetableDayResult.AccountChanged
                val resolution = resolveTodayCache(cached, date)
                val week = resolution.week
                if (week != null && week.complete) {
                    TimetableDayResult.Ready(resolution.meetings, week.fetchedAtEpochMillis, TimetableDayFreshness.STALE, reason)
                } else TimetableDayResult.Unavailable(reason)
            }
        }
    }

    private data class TodayCacheResolution(
        val state: TimetableTodayState,
        val week: TimetableWeek? = null,
        val meetings: List<TimetableMeeting> = emptyList(),
        val message: String? = null,
    )

    private sealed interface CachedWeekCoverage {
        data object Missing : CachedWeekCoverage

        data class Found(val week: TimetableWeek) : CachedWeekCoverage

        data object Conflict : CachedWeekCoverage
    }

    private fun resolveTodayCache(
        result: TimetableCacheReadResult,
        today: LocalDate,
        customCourses: List<CustomTimetableCourse> = emptyList(),
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ): TodayCacheResolution {
        fun customFor(terms: List<TimetableTerm>): List<TimetableMeeting> =
            resolveTermWeekForDate(today, terms)?.let { (term, week) ->
                projectCustomCoursesForDate(customCourses, today, term, week)
            }.orEmpty().sortedWith(meetingComparator())

        return when (result) {
            TimetableCacheReadResult.Missing ->
                TodayCacheResolution(
                    state = TimetableTodayState.NOT_SYNCED,
                    meetings = customFor(builtInTerms),
                )
            TimetableCacheReadResult.Corrupted,
            TimetableCacheReadResult.Unreadable,
            -> TodayCacheResolution(
                state = TimetableTodayState.READ_ERROR,
                meetings = customFor(builtInTerms),
                message = "本机课表读取失败，请前往课表页重试。",
            )
            TimetableCacheReadResult.WrongAccount -> TodayCacheResolution(
                state = TimetableTodayState.READ_ERROR,
                meetings = customFor(builtInTerms),
                message = "本机课表缓存与当前账号不匹配。",
            )
            is TimetableCacheReadResult.Available -> {
                val cache = result.cache
                val effectiveTerms = mergeTimetableTerms(cache.index?.terms.orEmpty(), builtInTerms)
                val week = when (val coverage = findCachedWeekCoveringDate(cache, today)) {
                    CachedWeekCoverage.Conflict -> return TodayCacheResolution(
                        state = TimetableTodayState.READ_ERROR,
                        meetings = customFor(effectiveTerms),
                        message = "本机课表在今天存在冲突，请前往课表页刷新。",
                    )
                    CachedWeekCoverage.Missing -> {
                        val inTerm = cache.index?.terms.orEmpty().any { it.contains(today) }
                        return TodayCacheResolution(
                            state = if (inTerm || cache.index == null) {
                                TimetableTodayState.NOT_SYNCED
                            } else {
                                TimetableTodayState.OUTSIDE_TERM
                            },
                            meetings = customFor(effectiveTerms),
                        )
                    }
                    is CachedWeekCoverage.Found -> coverage.week
                }
                val customToday = projectCustomCoursesForDate(customCourses, today, week.term, week.week)
                val meetings = (week.meetings.filter { it.date == today } + customToday)
                    .sortedWith(meetingComparator())
                TodayCacheResolution(
                    state = if (meetings.isEmpty()) {
                        TimetableTodayState.EMPTY
                    } else {
                        TimetableTodayState.READY
                    },
                    week = week,
                    meetings = meetings,
                )
            }
        }
    }

    private fun findCachedWeekCoveringDate(
        cache: TimetableCache,
        date: LocalDate,
    ): CachedWeekCoverage {
        val matchingWeeks = cache.weeks.filter { week ->
            date in week.dates
        }
        if (matchingWeeks.isEmpty()) return CachedWeekCoverage.Missing

        val weeksByTerm = matchingWeeks.groupBy { it.term.year to it.term.term }
        // week.dates is the coverage source. Term ranges and the cached current term only
        // disambiguate overlapping candidates; currentWeek is deliberately never consulted.
        val datedTerms = weeksByTerm.filterValues { weeks ->
            weeks.any { it.term.contains(date) }
        }.keys
        val indexedTerm = cache.index?.current()
            ?.takeIf { it.contains(date) }
            ?.let { it.year to it.term }
        val selectedTerm = when {
            datedTerms.size == 1 -> datedTerms.single()
            datedTerms.size > 1 -> indexedTerm?.takeIf { it in datedTerms }
                ?: return CachedWeekCoverage.Conflict
            indexedTerm != null && indexedTerm in weeksByTerm -> indexedTerm
            weeksByTerm.size == 1 -> weeksByTerm.keys.single()
            else -> return CachedWeekCoverage.Conflict
        }
        val selectedWeeks = weeksByTerm.getValue(selectedTerm)
        if (selectedWeeks.map { it.week }.distinct().size > 1) {
            return CachedWeekCoverage.Conflict
        }
        val fetchedAt = selectedWeeks.maxOf { it.fetchedAtEpochMillis }
        val newestWeeks = selectedWeeks.filter { it.fetchedAtEpochMillis == fetchedAt }.distinct()
        // Equal timestamps with different contents have no safe freshness ordering.
        if (newestWeeks.size > 1) return CachedWeekCoverage.Conflict
        return CachedWeekCoverage.Found(newestWeeks.single())
    }

    private fun TimetableTerm.contains(date: LocalDate): Boolean {
        val end = startDay.plusWeeks(totalWeeks.toLong()).minusDays(1)
        return date in startDay..end
    }

    private fun publishTodayLocked(
        resolution: TodayCacheResolution,
        today: LocalDate,
        colorSlots: Map<String, Int>,
    ) {
        _todayState.update {
            it.copy(
                today = today,
                todayMeetings = resolution.meetings,
                todayCourseColorSlots = colorSlots,
                todayState = resolution.state,
                todayMessage = resolution.message,
                todayLoaded = resolution.state == TimetableTodayState.READY ||
                    resolution.state == TimetableTodayState.EMPTY,
                todayFetchedAtEpochMillis = resolution.week?.fetchedAtEpochMillis,
            )
        }
    }

    suspend fun selectTerm(term: TimetableTerm) {
        val accountState = account.state.value
        if (accountState.blocksPersonalSessions || accountState.status == SchoolAccountStatus.LOADING) {
            return publishAccountState()
        }
        val binding = bindingOrNull()
        selectionEpoch.incrementAndGet()
        operationMutex.withLock {
            val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
            cachedCustomCourses = customCourses
            val builtInTerms = builtInTermsProvider()
            val week = defaultWeekLocked(term)
            val cached = binding?.takeIf(::isBindingCurrent)?.let { loadCache(it.accountId.value) }
            val token = selectionEpoch.get()
            commitMutex.withLock {
                if (selectionEpoch.get() != token) return@withLock
                if (binding != null && !isBindingCurrent(binding)) {
                    applyAccountStateLocked(account.state.value, customCourses, builtInTerms)
                    return@withLock
                }
                explicitSelection = true
                lastIndex = cached?.index ?: lastIndex
                val cachedWeek = cached?.week(term, week)
                if (cachedWeek != null) {
                    _state.update {
                        it.copy(
                            selectedYear = term.year,
                            selectedTerm = term.term,
                            selectedWeek = week,
                            builtInTerms = builtInTerms,
                            customCourses = customCourses,
                            connection = TimetableConnection.DEGRADED_CACHE,
                            message = null,
                            isBusy = false,
                            canRetry = true,
                        )
                    }
                    publishCachedWeekLocked(cachedWeek, customCourses, builtInTerms)
                } else {
                    val dates = termWeekDates(term, week)
                    val customMeetings = projectCustomCoursesForWeek(customCourses, term, week, dates)
                        .sortedWith(meetingComparator())
                    _state.update {
                        it.copy(
                            selectedYear = term.year,
                            selectedTerm = term.term,
                            selectedWeek = week,
                            weekDates = if (customMeetings.isNotEmpty() || binding == null) dates else emptyList(),
                            meetings = customMeetings,
                            builtInTerms = builtInTerms,
                            customCourses = customCourses,
                            customConflicts = emptyList(),
                            hasCustomOnlyWeek = customMeetings.isNotEmpty(),
                            weekState = TimetableWeekState.NOT_QUERIED,
                            weekFetchedAtEpochMillis = null,
                            connection = if (it.connection == TimetableConnection.LOADING) {
                                TimetableConnection.IDLE
                            } else {
                                it.connection
                            },
                            message = if (binding == null) it.message else null,
                            isBusy = false,
                            canRetry = binding != null,
                        )
                    }
                }
            }
        }
    }

    suspend fun selectWeek(week: Int) {
        val accountState = account.state.value
        if (accountState.blocksPersonalSessions || accountState.status == SchoolAccountStatus.LOADING) {
            return publishAccountState()
        }
        val binding = bindingOrNull()
        val term = selectedTermLocked() ?: return
        if (week !in 1..term.totalWeeks) return
        selectionEpoch.incrementAndGet()
        operationMutex.withLock {
            val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
            cachedCustomCourses = customCourses
            val builtInTerms = builtInTermsProvider()
            val cachedWeek = binding?.takeIf(::isBindingCurrent)?.let {
                loadCache(it.accountId.value).week(term, week)
            }
            val token = selectionEpoch.get()
            commitMutex.withLock {
                if (selectionEpoch.get() != token) return@withLock
                if (binding != null && !isBindingCurrent(binding)) {
                    applyAccountStateLocked(account.state.value, customCourses, builtInTerms)
                    return@withLock
                }
                explicitSelection = true
                if (cachedWeek != null) {
                    _state.update {
                        it.copy(
                            selectedWeek = week,
                            builtInTerms = builtInTerms,
                            customCourses = customCourses,
                            connection = TimetableConnection.DEGRADED_CACHE,
                            message = null,
                            isBusy = false,
                            canRetry = true,
                        )
                    }
                    publishCachedWeekLocked(cachedWeek, customCourses, builtInTerms)
                } else {
                    val dates = termWeekDates(term, week)
                    val customMeetings = projectCustomCoursesForWeek(customCourses, term, week, dates)
                        .sortedWith(meetingComparator())
                    _state.update {
                        it.copy(
                            selectedWeek = week,
                            weekDates = if (customMeetings.isNotEmpty() || binding == null) dates else emptyList(),
                            meetings = customMeetings,
                            builtInTerms = builtInTerms,
                            customCourses = customCourses,
                            customConflicts = emptyList(),
                            hasCustomOnlyWeek = customMeetings.isNotEmpty(),
                            weekState = TimetableWeekState.NOT_QUERIED,
                            weekFetchedAtEpochMillis = null,
                            connection = if (it.connection == TimetableConnection.LOADING) {
                                TimetableConnection.IDLE
                            } else {
                                it.connection
                            },
                            message = if (binding == null) it.message else null,
                            isBusy = false,
                            canRetry = binding != null,
                        )
                    }
                }
            }
        }
    }

    // ── custom local courses ──────────────────────────────────────────────

    fun findCustomCourse(id: String?): CustomTimetableCourse? {
        val target = id?.takeIf { it.isNotBlank() } ?: return null
        return cachedCustomCourses.firstOrNull { it.id == target }
            ?: _state.value.customCourses.firstOrNull { it.id == target }
    }

    suspend fun addCustomCourse(draft: CustomTimetableCourseDraft): CustomTimetableCourse? {
        val clean = draft.normalized() ?: return null
        val now = clock()
        val course = CustomTimetableCourse(
            id = UUID.randomUUID().toString(),
            termYear = clean.termYear,
            term = clean.term,
            courseName = clean.courseName,
            weekday = clean.weekday,
            startPeriod = clean.startPeriod,
            endPeriod = clean.endPeriod,
            weeks = clean.weeks,
            teacher = clean.teacher,
            location = clean.location,
            note = clean.note,
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        val saved = withContext(ioDispatcher) { customCourseStore.upsert(course) }
        if (!saved) return null
        refreshAfterLocalCourseMutation(preferCourse = course)
        return course
    }

    suspend fun updateCustomCourse(
        courseId: String,
        draft: CustomTimetableCourseDraft,
    ): CustomTimetableCourse? {
        val clean = draft.normalized() ?: return null
        var updatedCourse: CustomTimetableCourse? = null
        val saved = withContext(ioDispatcher) {
            customCourseStore.update(courseId) { old ->
                val timeChanged = old.termYear != clean.termYear ||
                    old.term != clean.term ||
                    old.weekday != clean.weekday ||
                    old.startPeriod != clean.startPeriod ||
                    old.endPeriod != clean.endPeriod ||
                    old.weeks != clean.weeks ||
                    old.courseName != clean.courseName
                old.copy(
                    termYear = clean.termYear,
                    term = clean.term,
                    courseName = clean.courseName,
                    weekday = clean.weekday,
                    startPeriod = clean.startPeriod,
                    endPeriod = clean.endPeriod,
                    weeks = clean.weeks,
                    teacher = clean.teacher,
                    location = clean.location,
                    note = clean.note,
                    ignoredConflictSignatures = if (timeChanged) emptySet() else old.ignoredConflictSignatures,
                    updatedAtEpochMillis = clock(),
                ).also { updatedCourse = it }
            }
        }
        val result = updatedCourse?.takeIf { saved } ?: return null
        refreshAfterLocalCourseMutation(preferCourse = result)
        return result
    }

    suspend fun deleteCustomCourse(courseId: String): Boolean {
        val deleted = withContext(ioDispatcher) { customCourseStore.delete(courseId) }
        if (!deleted) return false
        refreshAfterLocalCourseMutation(preferCourse = null)
        return true
    }

    suspend fun removeCustomCourseWeeks(courseId: String, weeksToRemove: Set<Int>): Boolean {
        if (weeksToRemove.isEmpty()) return false
        val updated = withContext(ioDispatcher) {
            customCourseStore.update(courseId) { old ->
                val remaining = old.weeks.filterNot { it in weeksToRemove }
                if (remaining.isEmpty()) {
                    null
                } else {
                    old.copy(
                        weeks = remaining,
                        ignoredConflictSignatures = old.ignoredConflictSignatures.filterNot { sig ->
                            val week = sig.split('|').getOrNull(1)?.toIntOrNull()
                            week != null && week in weeksToRemove
                        }.toSet(),
                        updatedAtEpochMillis = clock(),
                    )
                }
            }
        }
        if (!updated) return false
        refreshAfterLocalCourseMutation(preferCourse = null)
        return true
    }

    suspend fun ignoreCustomCourseConflict(courseId: String, signature: String): Boolean {
        if (signature.isBlank()) return false
        val updated = withContext(ioDispatcher) {
            customCourseStore.update(courseId) { old ->
                old.copy(
                    ignoredConflictSignatures = old.ignoredConflictSignatures + signature,
                    updatedAtEpochMillis = clock(),
                )
            }
        }
        if (!updated) return false
        refreshAfterLocalCourseMutation(preferCourse = null)
        return true
    }

    private suspend fun refreshAfterLocalCourseMutation(preferCourse: CustomTimetableCourse?) {
        val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
        cachedCustomCourses = customCourses
        val builtInTerms = builtInTermsProvider()
        val binding = bindingOrNull()
        val cacheResult = binding?.let {
            withContext(ioDispatcher) { cacheStore.loadResult(it.accountId.value) }
        }
        val officialCache = (cacheResult as? TimetableCacheReadResult.Available)?.cache
        val today = todayProvider()
        val todayResolution = cacheResult?.let {
            resolveTodayCache(it, today, customCourses, builtInTerms)
        }
        val todayColors = if (binding != null && todayResolution?.week != null) {
            colorMutex.withLock {
                if (!isBindingCurrent(binding)) {
                    emptyMap()
                } else {
                    withContext(ioDispatcher) {
                        runCatching {
                            colorStore.assign(
                                accountId = binding.accountId.value,
                                termKey = "${todayResolution.week.term.year}|${todayResolution.week.term.term}",
                                identities = (todayResolution.week.meetings + todayResolution.meetings)
                                    .map(::courseColorKey).distinct(),
                            )
                        }.getOrDefault(emptyMap())
                    }
                }
            }
        } else {
            emptyMap()
        }
        commitMutex.withLock {
            val accountState = account.state.value
            val blockedOrLoading = accountState.blocksPersonalSessions ||
                accountState.status == SchoolAccountStatus.LOADING
            if (!blockedOrLoading) {
                val effectiveTerms = mergeTimetableTerms(
                    officialCache?.index?.terms.orEmpty().ifEmpty { _state.value.terms },
                    builtInTerms,
                )
                val targetSelection = chooseSelectionAfterCustomMutation(
                    currentYear = _state.value.selectedYear,
                    currentTerm = _state.value.selectedTerm,
                    currentWeek = _state.value.selectedWeek,
                    terms = effectiveTerms,
                    customCourses = customCourses,
                    preferCourse = preferCourse,
                    today = today,
                )
                if (targetSelection != null) {
                    val (term, week) = targetSelection
                    val cachedWeek = officialCache?.week(term, week)
                    if (cachedWeek != null) {
                        _state.update {
                            it.copy(
                                selectedYear = term.year,
                                selectedTerm = term.term,
                                selectedWeek = week,
                                builtInTerms = builtInTerms,
                                customCourses = customCourses,
                            )
                        }
                        publishCachedWeekLocked(cachedWeek, customCourses, builtInTerms)
                    } else {
                        val dates = termWeekDates(term, week)
                        val customMeetings = projectCustomCoursesForWeek(customCourses, term, week, dates)
                            .sortedWith(meetingComparator())
                        _state.update {
                            it.copy(
                                selectedYear = term.year,
                                selectedTerm = term.term,
                                selectedWeek = week,
                                weekDates = if (customMeetings.isNotEmpty() || binding == null) dates else it.weekDates,
                                meetings = customMeetings,
                                builtInTerms = builtInTerms,
                                customCourses = customCourses,
                                customConflicts = emptyList(),
                                hasCustomOnlyWeek = customMeetings.isNotEmpty(),
                                weekState = if (it.weekState == TimetableWeekState.ERROR) {
                                    TimetableWeekState.ERROR
                                } else {
                                    TimetableWeekState.NOT_QUERIED
                                },
                                weekFetchedAtEpochMillis = null,
                            )
                        }
                    }
                } else {
                    _state.update {
                        it.copy(
                            builtInTerms = builtInTerms,
                            customCourses = customCourses,
                            meetings = it.meetings.filterNot { m -> m.isCustom },
                            customConflicts = emptyList(),
                            hasCustomOnlyWeek = false,
                        )
                    }
                }

                if (binding != null && isBindingCurrent(binding) && todayResolution != null) {
                    todayReadGeneration.incrementAndGet()
                    publishTodayLocked(todayResolution, today, todayColors)
                } else if (binding == null) {
                    publishTodayUnavailableLocked(accountState, customCourses, builtInTerms)
                }
            }
            markTimetableCacheChanged()
        }
        onLocalCoursesChanged()
    }

    private fun chooseSelectionAfterCustomMutation(
        currentYear: String?,
        currentTerm: String?,
        currentWeek: Int?,
        terms: List<TimetableTerm>,
        customCourses: List<CustomTimetableCourse>,
        preferCourse: CustomTimetableCourse?,
        today: LocalDate,
    ): Pair<TimetableTerm, Int>? {
        if (terms.isEmpty()) return null
        if (preferCourse != null) {
            val targetTerm = terms.firstOrNull {
                it.year == preferCourse.termYear && it.term == preferCourse.term
            }
            if (targetTerm != null) {
                val alreadyShowing = currentYear == targetTerm.year &&
                    currentTerm == targetTerm.term &&
                    currentWeek != null && currentWeek in preferCourse.weeks
                if (alreadyShowing) return targetTerm to currentWeek
                val todayWeek = resolveTermWeekForDate(today, listOf(targetTerm))?.second
                val week = todayWeek?.takeIf { it in preferCourse.weeks }
                    ?: preferCourse.weeks.first().coerceIn(1, targetTerm.totalWeeks)
                return targetTerm to week
            }
        }
        val current = if (currentYear != null && currentTerm != null) {
            terms.firstOrNull { it.year == currentYear && it.term == currentTerm }
        } else {
            null
        }
        if (current != null && currentWeek != null && currentWeek in 1..current.totalWeeks) {
            return current to currentWeek
        }
        return defaultTermAndWeekForCustom(terms, customCourses, today)
    }

    private fun defaultTermAndWeekForCustom(
        terms: List<TimetableTerm>,
        customCourses: List<CustomTimetableCourse>,
        today: LocalDate,
    ): Pair<TimetableTerm, Int>? {
        if (terms.isEmpty()) return null
        val todayEntry = resolveTermWeekForDate(today, terms)
        if (todayEntry != null && customCourses.any {
                it.termYear == todayEntry.first.year && it.term == todayEntry.first.term
            }
        ) {
            return todayEntry
        }
        if (todayEntry != null && customCourses.isEmpty()) {
            return todayEntry
        }
        val firstWithCourse = customCourses.firstNotNullOfOrNull { course ->
            terms.firstOrNull { it.year == course.termYear && it.term == course.term }?.let { term ->
                val week = course.weeks.first().coerceIn(1, term.totalWeeks)
                term to week
            }
        }
        return firstWithCourse ?: todayEntry ?: (terms.first() to 1)
    }

    // ── interactive login ─────────────────────────────────────────────────

    suspend fun beginInteractiveLogin(): String? = beginEditionInteractiveLogin()

    suspend fun cancelInteractiveLogin() {
        commitMutex.withLock {
            interactiveContext = null
            _state.update { it.copy(interactionUrl = null) }
        }
    }

    suspend fun adoptInteractiveCookies(
        cookieHeader: String,
        operationId: String? = null,
        diagnosticOperation: DiagnosticOperation? = null,
    ): Boolean = adoptEditionInteractiveCookies(cookieHeader, operationId, diagnosticOperation)

    // ── invalidation ──────────────────────────────────────────────────────

    /**
     * 账号失效清理；不读取账号状态，避免与账号锁形成环。
     *
     * SESSIONS_ONLY 保留同账号历史周；PERSONAL_DATA 连课表缓存一起删除。
     */
    override suspend fun invalidateForAccount(scope: AccountDataScope): Boolean =
        commitMutex.withLock {
            businessEpoch.incrementAndGet()
            selectionEpoch.incrementAndGet()
            todayReadGeneration.incrementAndGet()
            invalidateCalendarWidgetSnapshotsLocked()
            accountEpochValue += 1
            explicitSelection = false
            interactiveContext = null
            lastIndex = null
            currentBinding = null
            _state.update {
                it.copy(
                    accountEpoch = accountEpochValue,
                    terms = emptyList(),
                    selectedYear = null,
                    selectedTerm = null,
                    selectedWeek = null,
                    weekDates = emptyList(),
                    meetings = emptyList(),
                    courseColorSlots = emptyMap(),
                    customConflicts = emptyList(),
                    hasCustomOnlyWeek = false,
                    weekState = TimetableWeekState.NOT_QUERIED,
                    weekFetchedAtEpochMillis = null,
                    connection = TimetableConnection.IDLE,
                    message = null,
                    interactionUrl = null,
                    isBusy = false,
                    canRetry = false,
                )
            }
            _todayState.value = TimetableTodayUiState(
                accountEpoch = accountEpochValue,
                accountSavedUnverified = false,
                accountBlocked = true,
                today = todayProvider(),
                todayState = TimetableTodayState.ACCOUNT_BLOCKED,
                todayMessage = "学校账号正在切换，今日课程已隐藏。",
            )
            val sessionCleared = withContext(ioDispatcher) { sessionStore.clear() }
            val cacheCleared = if (scope == AccountDataScope.PERSONAL_DATA) {
                withContext(ioDispatcher) { cacheStore.clear() }
            } else {
                true
            }
            val colorsCleared = if (scope == AccountDataScope.PERSONAL_DATA) {
                colorMutex.withLock {
                    withContext(ioDispatcher) { colorStore.clear() }
                }
            } else {
                true
            }
            sessionCleared && cacheCleared && colorsCleared
        }

    // ── index / week ──────────────────────────────────────────────────────

    private suspend fun loadCache(accountId: String): TimetableCache =
        withContext(ioDispatcher) { cacheStore.load(accountId) }

    private suspend fun loadIndexLocked(
        binding: SchoolAccountReference,
        token: Long,
        diagnosticOperation: DiagnosticOperation,
    ) {
        val operationId = diagnosticOperation.id
        val business = businessEpoch.get()
        val startedAt = clock()
        val started = commitMutex.withLock {
            if (!isBindingCurrent(binding) || businessEpoch.get() != business ||
                selectionEpoch.get() != token
            ) {
                false
            } else {
                _state.update {
                    it.copy(
                        isBusy = true,
                        connection = TimetableConnection.CONNECTING,
                        weekState = TimetableWeekState.LOADING,
                        message = null,
                        interactionUrl = null,
                    )
                }
                true
            }
        }
        if (!started) return
        recordQueryStart(
            DiagnosticPhase.INDEX,
            DiagnosticDetail.INDEX_REQUEST,
            operationId,
            diagnosticOperation,
        )
        try {
            val index = withSession(
                binding = binding,
                hasCache = currentHasCache(),
                operationId = operationId,
                phase = DiagnosticPhase.INDEX,
                diagnosticOperation = diagnosticOperation,
            ) { cookies -> api.getIndex(cookies, operationId, diagnosticOperation) }
            recordCompatibility(index.compatibility, operationId, diagnosticOperation)
            recordQueryComplete(
                phase = DiagnosticPhase.INDEX,
                detail = DiagnosticDetail.INDEX_OK,
                result = DiagnosticResult.OK,
                operationId = operationId,
                itemCount = index.terms.size,
                durationMs = elapsed(startedAt),
                diagnosticOperation = diagnosticOperation,
            )
            val next = commitMutex.withLock {
                if (!isBindingCurrent(binding) || businessEpoch.get() != business ||
                    selectionEpoch.get() != token
                ) {
                    recordQueryComplete(
                        phase = DiagnosticPhase.INDEX,
                        detail = DiagnosticDetail.STALE_DISCARDED,
                        result = DiagnosticResult.PARTIAL,
                        operationId = operationId,
                        reason = DiagnosticReason.STALE,
                        diagnosticOperation = diagnosticOperation,
                    )
                    return@withLock null
                }
                lastIndex = index
                applyIndexSelectionLocked(index, preserveSelection = explicitSelection)
                commitBarrier("index-cache")
                val cached = withContext(ioDispatcher) {
                    cacheStore.save(binding.accountId.value, index, null, clock(), binding.credentialGeneration.value)
                }
                if (cached) {
                    markTimetableCacheChanged()
                    recordQueryComplete(
                        phase = DiagnosticPhase.CACHE,
                        detail = DiagnosticDetail.CACHE_SAVED,
                        result = DiagnosticResult.OK,
                        operationId = operationId,
                        itemCount = index.terms.size,
                        diagnosticOperation = diagnosticOperation,
                    )
                } else {
                    recordQueryFail(
                        phase = DiagnosticPhase.CACHE,
                        detail = DiagnosticDetail.CACHE_SAVE_FAILED,
                        operationId = operationId,
                        reason = DiagnosticReason.STORAGE,
                        diagnosticOperation = diagnosticOperation,
                    )
                }
                val term = selectedTermLocked() ?: throw ServiceFailure(
                    TimetableConnection.PROTOCOL_ERROR,
                    "学校未返回可用学期。",
                    detail = DiagnosticDetail.INDEX_PARSE_CURRENT,
                )
                val week = _state.value.selectedWeek ?: defaultWeekLocked(term)
                term to week
            } ?: return
            loadWeekLocked(
                binding = binding,
                term = next.first,
                week = next.second,
                token = selectionEpoch.get(),
                business = businessEpoch.get(),
                operationId = operationId,
                diagnosticOperation = diagnosticOperation,
            )
        } catch (failure: ServiceFailure) {
            commitMutex.withLock {
                if (isBindingCurrent(binding) && businessEpoch.get() == business &&
                    selectionEpoch.get() == token
                ) {
                    publishFailure(failure, operationId, diagnosticOperation)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            commitMutex.withLock {
                if (isBindingCurrent(binding) && businessEpoch.get() == business &&
                    selectionEpoch.get() == token
                ) {
                    publishFailure(
                        ServiceFailure(
                            TimetableConnection.PROTOCOL_ERROR,
                            unreadableDataMessage(currentHasCache()),
                            detail = DiagnosticDetail.RESPONSE_NON_JSON,
                            exceptionType = Diagnostics.classify(failure),
                        ),
                        operationId,
                        diagnosticOperation,
                    )
                }
            }
        }
    }

    internal suspend fun loadWeekLocked(
        binding: SchoolAccountReference,
        term: TimetableTerm,
        week: Int,
        token: Long,
        business: Long,
        operationId: String,
        diagnosticOperation: DiagnosticOperation,
    ) {
        val startedAt = clock()
        val started = commitMutex.withLock {
            if (!isBindingCurrent(binding) || businessEpoch.get() != business ||
                selectionEpoch.get() != token ||
                _state.value.selectedWeek != week ||
                _state.value.selectedYear != term.year ||
                _state.value.selectedTerm != term.term
            ) {
                false
            } else {
                _state.update {
                    it.copy(
                        isBusy = true,
                        connection = TimetableConnection.CONNECTING,
                        weekState = TimetableWeekState.LOADING,
                        message = null,
                        interactionUrl = null,
                    )
                }
                true
            }
        }
        if (!started) return
        recordQueryStart(
            DiagnosticPhase.WEEK,
            DiagnosticDetail.WEEK_REQUEST,
            operationId,
            diagnosticOperation,
        )
        try {
            val result = withSession(
                binding = binding,
                hasCache = currentHasCache(),
                operationId = operationId,
                phase = DiagnosticPhase.WEEK,
                diagnosticOperation = diagnosticOperation,
            ) { cookies -> api.getWeek(cookies, term, week, operationId, diagnosticOperation) }
            recordCompatibility(result.compatibility, operationId, diagnosticOperation)
            recordQueryComplete(
                phase = DiagnosticPhase.WEEK,
                detail = if (result.meetings.isEmpty()) {
                    DiagnosticDetail.WEEK_EMPTY
                } else {
                    DiagnosticDetail.WEEK_OK
                },
                result = DiagnosticResult.OK,
                operationId = operationId,
                itemCount = result.meetings.size,
                durationMs = elapsed(startedAt),
                diagnosticOperation = diagnosticOperation,
            )
            commitMutex.withLock {
                if (!isBindingCurrent(binding) || businessEpoch.get() != business ||
                    selectionEpoch.get() != token ||
                    _state.value.selectedWeek != week ||
                    _state.value.selectedYear != term.year ||
                    _state.value.selectedTerm != term.term
                ) {
                    recordQueryComplete(
                        phase = DiagnosticPhase.WEEK,
                        detail = DiagnosticDetail.STALE_DISCARDED,
                        result = DiagnosticResult.PARTIAL,
                        operationId = operationId,
                        reason = DiagnosticReason.STALE,
                        diagnosticOperation = diagnosticOperation,
                    )
                    return@withLock
                }
                val stamped = result.copy(fetchedAtEpochMillis = clock())
                commitBarrier("week-cache")
                val cached = withContext(ioDispatcher) {
                    cacheStore.save(binding.accountId.value, lastIndex, stamped, clock(), binding.credentialGeneration.value)
                }
                if (cached) {
                    markTimetableCacheChanged()
                    recordQueryComplete(
                        phase = DiagnosticPhase.CACHE,
                        detail = DiagnosticDetail.CACHE_SAVED,
                        result = DiagnosticResult.OK,
                        operationId = operationId,
                        itemCount = stamped.meetings.size,
                        diagnosticOperation = diagnosticOperation,
                    )
                } else {
                    recordQueryFail(
                        phase = DiagnosticPhase.CACHE,
                        detail = DiagnosticDetail.CACHE_SAVE_FAILED,
                        operationId = operationId,
                        reason = DiagnosticReason.STORAGE,
                        diagnosticOperation = diagnosticOperation,
                    )
                }
                commitBarrier("week-publish")
                val customCourses = withContext(ioDispatcher) { customCourseStore.load() }
                cachedCustomCourses = customCourses
                publishWeekLocked(stamped, customCourses, builtInTermsProvider())
            }
        } catch (failure: ServiceFailure) {
            commitMutex.withLock {
                if (isBindingCurrent(binding) && businessEpoch.get() == business &&
                    selectionEpoch.get() == token
                ) {
                    publishFailure(failure, operationId, diagnosticOperation)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            commitMutex.withLock {
                if (isBindingCurrent(binding) && businessEpoch.get() == business &&
                    selectionEpoch.get() == token
                ) {
                    publishFailure(
                        ServiceFailure(
                            TimetableConnection.PROTOCOL_ERROR,
                            unreadableDataMessage(currentHasCache()),
                            detail = DiagnosticDetail.RESPONSE_NON_JSON,
                            exceptionType = Diagnostics.classify(failure),
                            phase = DiagnosticPhase.WEEK,
                        ),
                        operationId,
                        diagnosticOperation,
                    )
                }
            }
        }
    }

    private suspend fun <T> withSession(
        binding: SchoolAccountReference,
        hasCache: Boolean,
        operationId: String,
        phase: DiagnosticPhase,
        diagnosticOperation: DiagnosticOperation,
        recoverLoginPage: Boolean = false,
        operation: suspend (List<TimetableCookie>) -> T,
    ): T {
        var authAttempted = false
        var retriedAfterAuth = false
        while (true) {
            val session = withContext(ioDispatcher) {
                sessionStore.load(
                    binding.accountId.value,
                    binding.credentialGeneration.value,
                )
            }
            if (session != null) {
                if (!isBindingCurrent(binding)) {
                    throw ServiceFailure(
                        TimetableConnection.NOT_CONFIGURED,
                        "学校账号已变化，请重新打开课表。",
                    )
                }
                try {
                    return operation(session.cookies)
                } catch (failure: TimetableApiException) {
                    if (failure.code == TimetableErrorCode.AUTH_REQUIRED ||
                        (recoverLoginPage && failure.code == TimetableErrorCode.LOGIN_PAGE)) {
                        if (retriedAfterAuth) {
                            throw ServiceFailure(
                                TimetableConnection.SESSION_EXPIRED,
                                "登录已失效，请重新登录。",
                                detail = DiagnosticDetail.AUTH_REQUIRED,
                                phase = phase,
                            )
                        }
                        // 旧会话明确失效：清掉后最多按当前凭据认证一次。
                        withContext(ioDispatcher) { sessionStore.clear() }
                    } else {
                        throw mapApiFailure(failure, hasCache, phase)
                    }
                }
            } else if (retriedAfterAuth) {
                throw ServiceFailure(
                    TimetableConnection.SESSION_EXPIRED,
                    "登录已失效，请重新登录。",
                    detail = DiagnosticDetail.AUTH_REQUIRED,
                    phase = phase,
                )
            }
            if (authAttempted) {
                throw ServiceFailure(
                    TimetableConnection.SESSION_EXPIRED,
                    "登录已失效，请重新登录。",
                    detail = DiagnosticDetail.AUTH_REQUIRED,
                    phase = phase,
                )
            }
            authenticate(binding, phase, diagnosticOperation)
            authAttempted = true
            retriedAfterAuth = true
        }
    }

    private suspend fun authenticate(
        binding: SchoolAccountReference,
        phase: DiagnosticPhase,
        diagnosticOperation: DiagnosticOperation,
    ) {
        authMutex.withLock {
            if (!isBindingCurrent(binding)) {
                throw ServiceFailure(
                    TimetableConnection.NOT_CONFIGURED,
                    "学校账号已变化，请重新打开课表。",
                    phase = phase,
                )
            }
            val existing = withContext(ioDispatcher) {
                sessionStore.load(
                    binding.accountId.value,
                    binding.credentialGeneration.value,
                )
            }
            if (existing != null) return
            val business = businessEpoch.get()
            val started = clock()
            Diagnostics.record(
                module = DiagnosticModule.TIMETABLE,
                action = DiagnosticAction.AUTH_START,
                result = DiagnosticResult.PENDING,
                phase = DiagnosticPhase.AUTH,
                operation = diagnosticOperation,
            )
            val result = try {
                authenticator.authenticate(
                    expectedAccountId = binding.accountId,
                    expectedCredentialGeneration = binding.credentialGeneration.value,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                Diagnostics.record(
                    module = DiagnosticModule.TIMETABLE,
                    action = DiagnosticAction.AUTH_COMPLETE,
                phase = DiagnosticPhase.AUTH,
                    result = DiagnosticResult.CANCELLED,
                    durationMs = (clock() - started).coerceAtLeast(0),
                    operation = diagnosticOperation,
                )
                throw cancelled
            } catch (failure: Exception) {
                Diagnostics.recordException(
                    module = DiagnosticModule.TIMETABLE,
                    action = DiagnosticAction.AUTH_COMPLETE,
                phase = DiagnosticPhase.AUTH,
                    result = DiagnosticResult.FAIL,
                    reason = DiagnosticReason.UNKNOWN,
                    failure = failure,
                    durationMs = (clock() - started).coerceAtLeast(0),
                    operation = diagnosticOperation,
                )
                throw failure
            }
            val duration = (clock() - started).coerceAtLeast(0)
            when (result) {
                is UpcAuthResult.Failure -> {
                    val reason = diagnosticAuthReason(result.reason)
                    Diagnostics.record(
                        module = DiagnosticModule.TIMETABLE,
                        action = DiagnosticAction.AUTH_COMPLETE,
                phase = DiagnosticPhase.AUTH,
                        result = DiagnosticResult.FAIL,
                        reason = reason,
                        durationMs = duration,
                        operation = diagnosticOperation,
                    )
                    if (result.reason == UpcAuthFailure.INTERACTION_REQUIRED) {
                        Diagnostics.record(
                            module = DiagnosticModule.TIMETABLE,
                            action = DiagnosticAction.AUTH_INTERACTION,
                            result = DiagnosticResult.BLOCKED,
                            reason = DiagnosticReason.INTERACTION,
                            phase = DiagnosticPhase.AUTH,
                            durationMs = duration,
                            operation = diagnosticOperation,
                        )
                    }
                }
                is UpcAuthResult.Success -> Diagnostics.record(
                    module = DiagnosticModule.TIMETABLE,
                    action = DiagnosticAction.AUTH_COMPLETE,
                phase = DiagnosticPhase.AUTH,
                    result = DiagnosticResult.OK,
                    durationMs = duration,
                    operation = diagnosticOperation,
                )
            }
            when (result) {
                is UpcAuthResult.Failure -> throw when (result.reason) {
                    UpcAuthFailure.INVALID_CREDENTIALS -> ServiceFailure(
                        TimetableConnection.AUTH_FAILED,
                        "账号或密码不正确，请重新保存。",
                        detail = DiagnosticDetail.AUTH_INVALID,
                        phase = phase,
                    )
                    UpcAuthFailure.INTERACTION_REQUIRED -> ServiceFailure(
                        TimetableConnection.INTERACTION_REQUIRED,
                        "请在学校页面继续登录。",
                        result.interactionUrl
                            ?.takeIf(TimetableLoginPolicy::isAllowedEntry)
                            ?: UpcTimetableAuthEndpoints.LOGIN_URL,
                        detail = DiagnosticDetail.AUTH_INTERACTION,
                        phase = phase,
                    )
                    UpcAuthFailure.NETWORK_UNAVAILABLE, UpcAuthFailure.TLS_ERROR ->
                        ServiceFailure(
                            TimetableConnection.NETWORK_UNAVAILABLE,
                            "网络不可用，请稍后重试。",
                            phase = phase,
                        )
                    UpcAuthFailure.ACCOUNT_UNAVAILABLE -> ServiceFailure(
                        TimetableConnection.NOT_CONFIGURED,
                        "账号不可用，请重新保存。",
                        phase = phase,
                    )
                    UpcAuthFailure.ACCOUNT_CHANGED -> ServiceFailure(
                        TimetableConnection.NOT_CONFIGURED,
                        "账号已更换，请重新登录。",
                        phase = phase,
                    )
                    UpcAuthFailure.ACCESS_DENIED -> ServiceFailure(
                        TimetableConnection.PROTOCOL_ERROR,
                        TimetableEdition.deniedMessage,
                        detail = TimetableEdition.deniedDetail,
                        phase = phase,
                    )
                    UpcAuthFailure.UPSTREAM_ERROR,
                    UpcAuthFailure.PROTOCOL_ERROR,
                    -> ServiceFailure(
                        TimetableConnection.PROTOCOL_ERROR,
                        "登录没有完成，请稍后重试。",
                        detail = DiagnosticDetail.AUTH_REQUIRED,
                        phase = phase,
                    )
                }
                is UpcAuthResult.Success -> {
                    commitMutex.withLock {
                        if (!isBindingCurrent(binding) || businessEpoch.get() != business) {
                            throw ServiceFailure(
                                TimetableConnection.NOT_CONFIGURED,
                                "账号已更换，请重新登录。",
                                detail = DiagnosticDetail.AUTH_INVALID,
                                phase = phase,
                            )
                        }
                        val cookies = result.cookies.map {
                            TimetableCookie(
                                name = it.name,
                                value = it.value,
                                domain = it.domain,
                                path = it.path,
                                secure = it.secure,
                                httpOnly = it.httpOnly,
                                expiresAtEpochSeconds = it.expiresAtEpochSeconds,
                            )
                        }
                        val session = TimetableSession(
                            accountId = binding.accountId.value,
                            credentialGeneration = binding.credentialGeneration.value,
                            businessGeneration = business,
                            savedAtEpochMillis = clock(),
                            cookies = cookies,
                        )
                        commitBarrier("auth-session")
                        if (!withContext(ioDispatcher) { sessionStore.save(session) }) {
                            throw ServiceFailure(
                                TimetableConnection.PROTOCOL_ERROR,
                                "登录成功，但本机保存失败；请重试。",
                                detail = DiagnosticDetail.COOKIE_SAVE_FAILED,
                                phase = DiagnosticPhase.SESSION,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun diagnosticAuthReason(reason: UpcAuthFailure): DiagnosticReason = when (reason) {
        UpcAuthFailure.INVALID_CREDENTIALS,
        UpcAuthFailure.ACCESS_DENIED,
        -> DiagnosticReason.AUTH
        UpcAuthFailure.INTERACTION_REQUIRED -> DiagnosticReason.INTERACTION
        UpcAuthFailure.NETWORK_UNAVAILABLE -> DiagnosticReason.NETWORK
        UpcAuthFailure.TLS_ERROR -> DiagnosticReason.TLS
        UpcAuthFailure.ACCOUNT_UNAVAILABLE,
        UpcAuthFailure.ACCOUNT_CHANGED,
        -> DiagnosticReason.ACCOUNT
        UpcAuthFailure.UPSTREAM_ERROR -> DiagnosticReason.UNKNOWN
        UpcAuthFailure.PROTOCOL_ERROR -> DiagnosticReason.SCHEMA
    }

    internal fun mapApiFailure(
        failure: TimetableApiException,
        hasCache: Boolean,
        phase: DiagnosticPhase,
    ): ServiceFailure = when {
        failure.code == TimetableErrorCode.ACCESS_DENIED -> ServiceFailure(
            TimetableConnection.PROTOCOL_ERROR,
            TimetableEdition.deniedMessage,
            phase = phase,
        )
        failure.code == TimetableErrorCode.AUTH_REQUIRED -> ServiceFailure(
            TimetableConnection.SESSION_EXPIRED,
            "登录已失效，请重新登录。",
            detail = failure.detail ?: DiagnosticDetail.AUTH_REQUIRED,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            mediaType = failure.mediaType,
            bodyType = failure.bodyType,
            phase = phase,
        )
        failure.code == TimetableErrorCode.LOGIN_PAGE -> ServiceFailure(
            TimetableConnection.SESSION_EXPIRED,
            "登录状态已失效，请重新网页登录。",
            detail = DiagnosticDetail.RESPONSE_LOGIN_PAGE,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            mediaType = failure.mediaType,
            bodyType = failure.bodyType,
            phase = phase,
        )
        failure.exceptionType == DiagnosticExceptionType.TLS -> ServiceFailure(
            TimetableConnection.NETWORK_UNAVAILABLE,
            "无法安全连接学校服务，请稍后重试。",
            detail = failure.detail ?: DiagnosticDetail.TRANSPORT_TLS,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            phase = phase,
        )
        failure.exceptionType == DiagnosticExceptionType.TIMEOUT -> ServiceFailure(
            TimetableConnection.NETWORK_UNAVAILABLE,
            "连接学校服务超时，请稍后重试。",
            detail = failure.detail ?: DiagnosticDetail.TRANSPORT_TIMEOUT,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            phase = phase,
        )
        failure.network -> ServiceFailure(
            TimetableConnection.NETWORK_UNAVAILABLE,
            "网络不可用，请稍后重试。",
            detail = failure.detail ?: DiagnosticDetail.TRANSPORT_NETWORK,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            phase = phase,
        )
        failure.code == TimetableErrorCode.SCHEMA_CHANGED ||
            failure.code == TimetableErrorCode.RESPONSE_TOO_LARGE -> ServiceFailure(
            TimetableConnection.PROTOCOL_ERROR,
            responseMessage(failure, hasCache),
            detail = failure.detail,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            mediaType = failure.mediaType,
            bodyType = failure.bodyType,
            phase = phase,
        )
        else -> ServiceFailure(
            TimetableConnection.PROTOCOL_ERROR,
            upstreamMessage(hasCache),
            detail = failure.detail,
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            mediaType = failure.mediaType,
            bodyType = failure.bodyType,
            phase = phase,
        )
    }

    private fun responseMessage(failure: TimetableApiException, hasCache: Boolean): String {
        val cache = if (hasCache) {
            "已保留上次缓存。"
        } else {
            "暂无可用的旧缓存。"
        }
        return when (failure.detail) {
            DiagnosticDetail.RESPONSE_HTML -> "课表返回了网页内容；$cache"
            DiagnosticDetail.RESPONSE_TOO_LARGE -> "课表响应过大；$cache"
            else -> "课表响应格式异常；$cache"
        }
    }

    private fun unreadableDataMessage(hasCache: Boolean): String =
        if (hasCache) {
            "课表响应格式异常；已保留上次缓存。"
        } else {
            "课表响应格式异常；暂无可用的旧缓存。"
        }

    private fun upstreamMessage(hasCache: Boolean): String =
        if (hasCache) {
            "学校服务暂时不可用；已保留上次缓存。"
        } else {
            "学校服务暂时不可用；暂无可用的旧缓存。"
        }

    internal fun currentHasCache(): Boolean {
        val current = _state.value
        return current.weekFetchedAtEpochMillis != null ||
            current.weekState == TimetableWeekState.CACHED ||
            current.weekState == TimetableWeekState.READY ||
            current.weekState == TimetableWeekState.EMPTY
    }

    // ── diagnostics ───────────────────────────────────────────────────────

    internal fun recordQueryStart(
        phase: DiagnosticPhase,
        detail: DiagnosticDetail?,
        operationId: String,
        diagnosticOperation: DiagnosticOperation? = null,
    ) {
        Diagnostics.record(
            module = DiagnosticModule.TIMETABLE,
            action = DiagnosticAction.QUERY_START,
            result = DiagnosticResult.PENDING,
            phase = phase,
            detail = detail,
            operationId = operationId,
            operation = diagnosticOperation?.takeIf { it.id == operationId },
        )
    }

    internal fun recordQueryComplete(
        phase: DiagnosticPhase,
        detail: DiagnosticDetail,
        result: DiagnosticResult,
        operationId: String,
        reason: DiagnosticReason? = null,
        itemCount: Int? = null,
        durationMs: Long? = null,
        diagnosticOperation: DiagnosticOperation? = null,
    ) {
        Diagnostics.record(
            module = DiagnosticModule.TIMETABLE,
            action = if (result == DiagnosticResult.OK) {
                DiagnosticAction.QUERY_COMPLETE
            } else {
                DiagnosticAction.QUERY_CHANGED
            },
            result = result,
            reason = reason,
            phase = phase,
            detail = detail,
            itemCount = itemCount,
            durationMs = durationMs,
            operationId = operationId,
            operation = diagnosticOperation?.takeIf { it.id == operationId },
        )
    }

    internal fun recordQueryFail(
        phase: DiagnosticPhase,
        detail: DiagnosticDetail,
        operationId: String,
        reason: DiagnosticReason,
        httpStatus: Int? = null,
        responseBytes: Int? = null,
        exceptionType: DiagnosticExceptionType? = null,
        mediaType: DiagnosticMediaType? = null,
        bodyType: DiagnosticBodyType? = null,
        durationMs: Long? = null,
        diagnosticOperation: DiagnosticOperation? = null,
    ) {
        Diagnostics.record(
            module = DiagnosticModule.TIMETABLE,
            action = DiagnosticAction.QUERY_FAIL,
            result = DiagnosticResult.FAIL,
            reason = reason,
            phase = phase,
            detail = detail,
            httpStatus = httpStatus,
            responseBytes = responseBytes,
            exceptionType = exceptionType,
            mediaType = mediaType,
            bodyType = bodyType,
            durationMs = durationMs,
            operationId = operationId,
            operation = diagnosticOperation?.takeIf { it.id == operationId },
        )
    }

    internal fun recordQueryException(
        phase: DiagnosticPhase,
        detail: DiagnosticDetail,
        operationId: String,
        failure: Throwable,
        durationMs: Long? = null,
        diagnosticOperation: DiagnosticOperation? = null,
    ) {
        Diagnostics.recordException(
            module = DiagnosticModule.TIMETABLE,
            action = DiagnosticAction.QUERY_FAIL,
            result = DiagnosticResult.FAIL,
            reason = DiagnosticReason.UNKNOWN,
            failure = failure,
            durationMs = durationMs,
            operationId = operationId,
            phase = phase,
            detail = detail,
            operation = diagnosticOperation?.takeIf { it.id == operationId },
        )
    }

    internal fun recordCompatibility(
        notes: List<TimetableCompatibility>,
        operationId: String,
        diagnosticOperation: DiagnosticOperation? = null,
    ) {
        notes.forEach { note ->
            Diagnostics.record(
                module = DiagnosticModule.TIMETABLE,
                action = DiagnosticAction.QUERY_CHANGED,
                result = DiagnosticResult.OK,
                reason = DiagnosticReason.SCHEMA,
                phase = DiagnosticPhase.PARSE,
                detail = when (note) {
                    TimetableCompatibility.WEEKDAY_IGNORED ->
                        DiagnosticDetail.COMPAT_WEEKDAY_IGNORED
                    TimetableCompatibility.ORDER_IGNORED ->
                        DiagnosticDetail.COMPAT_ORDER_IGNORED
                    TimetableCompatibility.TOTAL_LENGTH_IGNORED ->
                        DiagnosticDetail.COMPAT_TOTAL_LENGTH_IGNORED
                    TimetableCompatibility.CELL_START_IGNORED ->
                        DiagnosticDetail.COMPAT_CELL_START_IGNORED
                    TimetableCompatibility.INTEGRAL_FLOAT_ACCEPTED ->
                        DiagnosticDetail.COMPAT_INTEGRAL_FLOAT
                    TimetableCompatibility.DUPLICATE_PERIODS_DEDUPED ->
                        DiagnosticDetail.COMPAT_DUPLICATE_PERIODS
                    TimetableCompatibility.INDEX_TERM_SKIPPED ->
                        DiagnosticDetail.COMPAT_INDEX_TERM_SKIPPED
                    TimetableCompatibility.INDEX_CURRENT_IGNORED ->
                        DiagnosticDetail.COMPAT_INDEX_CURRENT_IGNORED
                },
                operationId = operationId,
                operation = diagnosticOperation?.takeIf { it.id == operationId },
            )
        }
    }

    internal fun elapsed(started: Long): Long = (clock() - started).coerceAtLeast(0)

    // ── state helpers ─────────────────────────────────────────────────────

    private fun publishWeekLocked(
        week: TimetableWeek,
        customCourses: List<CustomTimetableCourse> = cachedCustomCourses,
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ) {
        val today = todayProvider()
        val customMeetings = projectCustomCoursesForWeek(customCourses, week.term, week.week, week.dates)
        val mergedMeetings = (week.meetings + customMeetings).sortedWith(meetingComparator())
        val conflicts = detectCustomCourseConflicts(week.meetings, customCourses, week.term, week.week, week.dates)
        val colorSlots = colorSlotsFor(week.term, mergedMeetings)
        publishTodayFromWeekLocked(week, mergedMeetings, today, colorSlots)
        _state.update {
            it.copy(
                terms = termsOf(lastIndex).ifEmpty { it.terms },
                builtInTerms = builtInTerms,
                customCourses = customCourses,
                customConflicts = conflicts,
                hasCustomOnlyWeek = false,
                selectedYear = week.term.year,
                selectedTerm = week.term.term,
                selectedWeek = week.week,
                weekDates = week.dates,
                meetings = mergedMeetings,
                courseColorSlots = colorSlots,
                weekState = if (week.complete && mergedMeetings.isEmpty()) {
                    TimetableWeekState.EMPTY
                } else {
                    TimetableWeekState.READY
                },
                weekFetchedAtEpochMillis = week.fetchedAtEpochMillis,
                connection = TimetableConnection.CONNECTED,
                message = null,
                interactionUrl = null,
                isBusy = false,
                canRetry = false,
                accountBlocked = false,
            )
        }
    }

    private fun publishCachedWeekLocked(
        week: TimetableWeek,
        customCourses: List<CustomTimetableCourse> = cachedCustomCourses,
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ) {
        val today = todayProvider()
        val customMeetings = projectCustomCoursesForWeek(customCourses, week.term, week.week, week.dates)
        val mergedMeetings = (week.meetings + customMeetings).sortedWith(meetingComparator())
        val conflicts = detectCustomCourseConflicts(week.meetings, customCourses, week.term, week.week, week.dates)
        val colorSlots = colorSlotsFor(week.term, mergedMeetings)
        publishTodayFromWeekLocked(week, mergedMeetings, today, colorSlots)
        _state.update {
            it.copy(
                builtInTerms = builtInTerms,
                customCourses = customCourses,
                customConflicts = conflicts,
                hasCustomOnlyWeek = false,
                selectedYear = week.term.year,
                selectedTerm = week.term.term,
                selectedWeek = week.week,
                weekDates = week.dates,
                meetings = mergedMeetings,
                courseColorSlots = colorSlots,
                weekState = if (week.complete && mergedMeetings.isEmpty()) {
                    TimetableWeekState.EMPTY
                } else {
                    TimetableWeekState.CACHED
                },
                weekFetchedAtEpochMillis = week.fetchedAtEpochMillis,
                message = null,
                interactionUrl = null,
                isBusy = false,
                canRetry = true,
                accountBlocked = false,
            )
        }
    }

    private fun publishTodayFromWeekLocked(
        week: TimetableWeek,
        mergedMeetings: List<TimetableMeeting>,
        today: LocalDate,
        colorSlots: Map<String, Int>,
    ) {
        if (today !in week.dates) return
        // This helper runs under commitMutex. Advance before publishing so any in-flight
        // cache-only read cannot later replace a newer online result for the same date.
        todayReadGeneration.incrementAndGet()
        val meetings = mergedMeetings
            .filter { it.date == today }
            .sortedWith(meetingComparator())
        _todayState.update {
            it.copy(
                accountEpoch = accountEpochValue,
                accountSavedUnverified = true,
                accountBlocked = false,
                today = today,
                todayMeetings = meetings,
                todayCourseColorSlots = colorSlots,
                todayState = if (meetings.isEmpty()) {
                    TimetableTodayState.EMPTY
                } else {
                    TimetableTodayState.READY
                },
                todayMessage = null,
                todayLoaded = true,
                todayFetchedAtEpochMillis = week.fetchedAtEpochMillis,
            )
        }
    }

    private fun colorSlotsFor(term: TimetableTerm, meetings: List<TimetableMeeting>): Map<String, Int> {
        val accountId = currentBinding?.accountId?.value ?: return emptyMap()
        val identities = meetings.map(::courseColorKey).distinct()
        if (identities.isEmpty()) return emptyMap()
        return runCatching {
            colorStore.assign(
                accountId = accountId,
                termKey = "${term.year}|${term.term}",
                identities = identities,
            )
        }.getOrDefault(emptyMap())
    }

    private fun failureReason(failure: ServiceFailure): DiagnosticReason = when {
        failure.connection == TimetableConnection.AUTH_FAILED ||
            failure.connection == TimetableConnection.SESSION_EXPIRED ||
            failure.connection == TimetableConnection.INTERACTION_REQUIRED ->
            DiagnosticReason.AUTH
        failure.exceptionType == DiagnosticExceptionType.TLS -> DiagnosticReason.TLS
        failure.exceptionType == DiagnosticExceptionType.TIMEOUT -> DiagnosticReason.NETWORK
        failure.connection == TimetableConnection.NETWORK_UNAVAILABLE ->
            DiagnosticReason.NETWORK
        failure.detail == DiagnosticDetail.RESPONSE_LOGIN_PAGE -> DiagnosticReason.AUTH
        failure.detail == DiagnosticDetail.RESPONSE_MIME_MISMATCH -> DiagnosticReason.MIME
        failure.detail == DiagnosticDetail.RESPONSE_BUSINESS -> DiagnosticReason.HTTP
        failure.detail == DiagnosticDetail.RESPONSE_NON_JSON ||
            failure.detail == DiagnosticDetail.RESPONSE_HTML ||
            failure.detail == DiagnosticDetail.RESPONSE_MALFORMED_JSON ||
            failure.detail == DiagnosticDetail.RESPONSE_EMPTY ||
            failure.detail == DiagnosticDetail.INDEX_PARSE_TERM_INFO ||
            failure.detail == DiagnosticDetail.INDEX_PARSE_TERM_DATE ||
            failure.detail == DiagnosticDetail.INDEX_PARSE_TERM_WEEKS ||
            failure.detail == DiagnosticDetail.INDEX_PARSE_CURRENT ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_CLASSES ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_DATES ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_DATE_ALIGN ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_CELL_KEY ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_LESS_ARR ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_NAME ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_WEEK_LABEL ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_WEEKDAY ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_ORDER ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_TOTAL_LENGTH ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_PERIOD_RANGE ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_ENTRY_TYPE ||
            failure.detail == DiagnosticDetail.WEEK_PARSE_DAY_TYPE ->
            DiagnosticReason.SCHEMA
        failure.httpStatus != null -> DiagnosticReason.HTTP
        failure.connection == TimetableConnection.PROTOCOL_ERROR -> DiagnosticReason.SCHEMA
        else -> DiagnosticReason.UNKNOWN
    }

    internal fun publishFailure(
        failure: ServiceFailure,
        operationId: String,
        diagnosticOperation: DiagnosticOperation? = null,
    ) {
        val current = _state.value
        val hasData = current.weekFetchedAtEpochMillis != null
        recordQueryFail(
            phase = failure.phase,
            detail = failure.detail ?: DiagnosticDetail.PUBLISH_FAIL,
            operationId = operationId,
            reason = failureReason(failure),
            httpStatus = failure.httpStatus,
            responseBytes = failure.responseBytes,
            exceptionType = failure.exceptionType,
            mediaType = failure.mediaType,
            bodyType = failure.bodyType,
            diagnosticOperation = diagnosticOperation,
        )
        _state.update {
            it.copy(
                connection = failure.connection,
                message = failure.displayMessage,
                interactionUrl = failure.interactionUrl,
                isBusy = false,
                canRetry = true,
                weekState = when {
                    hasData && current.meetings.isEmpty() -> TimetableWeekState.EMPTY
                    hasData -> TimetableWeekState.CACHED
                    else -> TimetableWeekState.ERROR
                },
            )
        }
    }

    internal fun applyIndexSelectionLocked(index: TimetableIndex, preserveSelection: Boolean) {
        val current = _state.value
        val existing = if (preserveSelection) selectedTermLocked() else null
        val selected = existing?.takeIf { old ->
            index.terms.any { it.year == old.year && it.term == old.term }
        } ?: index.current() ?: index.terms.firstOrNull()
        val preferred = if (preserveSelection && existing != null) {
            current.selectedWeek
        } else if (selected != null &&
            index.currentYear == selected.year && index.currentTerm == selected.term
        ) {
            index.currentWeek
        } else {
            null
        }
        val week = selected?.let {
            (preferred ?: defaultWeekLocked(it)).coerceIn(1, it.totalWeeks)
        }
        val changed = current.selectedYear != selected?.year ||
            current.selectedTerm != selected?.term ||
            current.selectedWeek != week
        _state.update {
            it.copy(
                terms = index.terms,
                selectedYear = selected?.year,
                selectedTerm = selected?.term,
                selectedWeek = week,
                weekDates = if (changed) emptyList() else it.weekDates,
                meetings = if (changed) emptyList() else it.meetings,
                weekState = if (changed) TimetableWeekState.NOT_QUERIED else it.weekState,
                weekFetchedAtEpochMillis = if (changed) null else it.weekFetchedAtEpochMillis,
                // 今日卡片按真实上海日期独立保留：查看其他教学周不能把它清空或
                // 伪装成“今天无课”；换号/清理才由账号失效路径清空。
            )
        }
    }

    private fun applyCacheOnlySelectionLocked(
        cached: TimetableCache,
        customCourses: List<CustomTimetableCourse> = cachedCustomCourses,
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ) {
        val today = todayProvider()
        val todayWeek = when (val coverage = findCachedWeekCoveringDate(cached, today)) {
            is CachedWeekCoverage.Found -> coverage.week
            else -> null
        }
        if (todayWeek != null) {
            val terms = termsOf(cached.index).ifEmpty {
                cached.weeks.map { it.term }.distinctBy { it.year to it.term }
            }.ifEmpty { listOf(todayWeek.term) }
            _state.update {
                it.copy(
                    terms = terms,
                    builtInTerms = builtInTerms,
                    customCourses = customCourses,
                    selectedYear = todayWeek.term.year,
                    selectedTerm = todayWeek.term.term,
                    selectedWeek = todayWeek.week,
                    connection = TimetableConnection.DEGRADED_CACHE,
                    isBusy = false,
                )
            }
            publishCachedWeekLocked(todayWeek, customCourses, builtInTerms)
            return
        }

        val indexTerms = termsOf(cached.index)
        if (cached.index != null) {
            val current = cached.index.current()
            val term = current ?: indexTerms.firstOrNull()
                ?: cached.weeks.maxByOrNull { it.fetchedAtEpochMillis }?.term
            if (term != null) {
                val week = defaultWeekLocked(term)
                val cachedWeek = cached.week(term, week)
                val dates = termWeekDates(term, week)
                val customMeetings = if (cachedWeek == null) {
                    projectCustomCoursesForWeek(customCourses, term, week, dates).sortedWith(meetingComparator())
                } else {
                    emptyList()
                }
                _state.update {
                    it.copy(
                        terms = indexTerms.ifEmpty { listOf(term) },
                        builtInTerms = builtInTerms,
                        customCourses = customCourses,
                        customConflicts = emptyList(),
                        hasCustomOnlyWeek = customMeetings.isNotEmpty(),
                        selectedYear = term.year,
                        selectedTerm = term.term,
                        selectedWeek = week,
                        weekDates = if (customMeetings.isNotEmpty()) dates else emptyList(),
                        meetings = customMeetings,
                        weekState = TimetableWeekState.NOT_QUERIED,
                        weekFetchedAtEpochMillis = null,
                        connection = if (cached.weeks.isNotEmpty() || cachedWeek != null) {
                            TimetableConnection.DEGRADED_CACHE
                        } else {
                            TimetableConnection.IDLE
                        },
                        message = null,
                        isBusy = false,
                        canRetry = true,
                    )
                }
                if (cachedWeek != null) {
                    publishCachedWeekLocked(cachedWeek, customCourses, builtInTerms)
                }
                return
            }
        }

        val latestCachedWeek = cached.weeks.maxByOrNull { it.fetchedAtEpochMillis }
        if (latestCachedWeek != null) {
            val terms = cached.weeks.map { it.term }.distinctBy { it.year to it.term }
            _state.update {
                it.copy(
                    terms = terms,
                    builtInTerms = builtInTerms,
                    customCourses = customCourses,
                    selectedYear = latestCachedWeek.term.year,
                    selectedTerm = latestCachedWeek.term.term,
                    selectedWeek = latestCachedWeek.week,
                    connection = TimetableConnection.DEGRADED_CACHE,
                    isBusy = false,
                )
            }
            publishCachedWeekLocked(latestCachedWeek, customCourses, builtInTerms)
            return
        }

        val customSelection = if (customCourses.isNotEmpty()) {
            defaultTermAndWeekForCustom(builtInTerms, customCourses, today)
        } else {
            null
        }
        if (customSelection != null) {
            val (term, week) = customSelection
            val dates = termWeekDates(term, week)
            val customMeetings = projectCustomCoursesForWeek(customCourses, term, week, dates)
                .sortedWith(meetingComparator())
            _state.update {
                it.copy(
                    terms = emptyList(),
                    builtInTerms = builtInTerms,
                    customCourses = customCourses,
                    customConflicts = emptyList(),
                    hasCustomOnlyWeek = customMeetings.isNotEmpty(),
                    selectedYear = term.year,
                    selectedTerm = term.term,
                    selectedWeek = week,
                    weekDates = dates,
                    meetings = customMeetings,
                    weekState = TimetableWeekState.NOT_QUERIED,
                    weekFetchedAtEpochMillis = null,
                    connection = TimetableConnection.IDLE,
                    message = null,
                    isBusy = false,
                    canRetry = true,
                )
            }
            return
        }

        _state.update {
            it.copy(
                terms = emptyList(),
                builtInTerms = builtInTerms,
                customCourses = emptyList(),
                customConflicts = emptyList(),
                hasCustomOnlyWeek = false,
                selectedYear = null,
                selectedTerm = null,
                selectedWeek = null,
                weekDates = emptyList(),
                meetings = emptyList(),
                weekState = TimetableWeekState.NOT_QUERIED,
                weekFetchedAtEpochMillis = null,
                connection = TimetableConnection.IDLE,
                message = null,
                isBusy = false,
                canRetry = true,
            )
        }
    }

    private fun defaultWeekLocked(term: TimetableTerm): Int {
        val index = lastIndex
        // 只使用学校响应里显式给出的 currentWeek；没有时不按开学日推算。
        // 非当前学期从第 1 周开始，用户可再明确选周。
        if (index?.currentYear == term.year && index.currentTerm == term.term &&
            index.currentWeek != null && index.currentWeek in 1..term.totalWeeks
        ) {
            return index.currentWeek
        }
        return 1
    }

    private fun selectedTermLocked(): TimetableTerm? {
        val state = _state.value
        val year = state.selectedYear ?: return null
        val term = state.selectedTerm ?: return null
        return lastIndex?.find(year, term)
            ?: state.availableTerms.firstOrNull { it.year == year && it.term == term }
    }

    private fun isWidgetBindingCurrent(expected: SchoolAccountReference?): Boolean =
        if (expected != null) {
            isBindingCurrent(expected)
        } else {
            val state = account.state.value
            bindingOrNull() == null &&
                !state.blocksPersonalSessions &&
                state.status != SchoolAccountStatus.LOADING
        }

    private fun termsOf(index: TimetableIndex?): List<TimetableTerm> =
        index?.terms.orEmpty()

    internal fun bindingOrNull(): SchoolAccountReference? =
        account.accountReference.value?.takeIf { isBindingCurrent(it) }

    internal fun isBindingCurrent(binding: SchoolAccountReference): Boolean {
        val state = account.state.value
        val reference = account.accountReference.value
        return state.status == SchoolAccountStatus.SAVED_UNVERIFIED &&
            !state.blocksPersonalSessions &&
            state.generation == binding.credentialGeneration &&
            reference?.accountId == binding.accountId &&
            reference.credentialGeneration == binding.credentialGeneration
    }

    private fun invalidateCalendarWidgetSnapshotsLocked() {
        homeWeekReadGeneration.incrementAndGet()
        latestHomeWeekVersion = null
        _homeWeekSnapshot.value = null
        weekReadGeneration.incrementAndGet()
        todayTomorrowReadGeneration.incrementAndGet()
        latestWeekWidgetVersion = null
        latestTodayTomorrowWidgetVersion = null
    }

    /** 缓存写入后让首页立即丢弃旧快照并读取新版本。 */
    internal fun markTimetableCacheChanged() {
        widgetCacheEpoch.incrementAndGet()
        _homeWeekCacheRevision.update { it + 1 }
    }

    internal fun applyAccountStateLocked(
        state: SchoolAccountState,
        customCourses: List<CustomTimetableCourse> = cachedCustomCourses,
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ) {
        val reference = account.accountReference.value
            ?.takeIf {
                state.status == SchoolAccountStatus.SAVED_UNVERIFIED &&
                    !state.blocksPersonalSessions &&
                    state.generation == it.credentialGeneration
            }
        val label = when {
            state.status == SchoolAccountStatus.LOADING -> "正在恢复学校账号"
            state.cleanupRequired || state.blocksPersonalSessions -> "学校账号正在清理或切换"
            state.status == SchoolAccountStatus.NOT_CONFIGURED -> "未设置学校账号"
            state.status == SchoolAccountStatus.NEEDS_RECONFIGURATION -> "需要重新保存学校账号"
            else -> state.maskedAccount?.let { "$it · 已保存" } ?: "已保存"
        }
        val previous = currentBinding
        if (reference == null) {
            invalidateCalendarWidgetSnapshotsLocked()
            if (previous != null) {
                businessEpoch.incrementAndGet()
                selectionEpoch.incrementAndGet()
                todayReadGeneration.incrementAndGet()
                accountEpochValue += 1
            }
            currentBinding = null
            lastIndex = null
            explicitSelection = false
            interactiveContext = null
            val blockedOrLoading = state.blocksPersonalSessions ||
                state.status == SchoolAccountStatus.LOADING
            val customSelection = if (!blockedOrLoading && customCourses.isNotEmpty()) {
                defaultTermAndWeekForCustom(builtInTerms, customCourses, todayProvider())
            } else {
                null
            }
            val customDates = customSelection?.let { (term, week) -> termWeekDates(term, week) }.orEmpty()
            val customMeetings = if (customSelection != null) {
                projectCustomCoursesForWeek(customCourses, customSelection.first, customSelection.second, customDates)
                    .sortedWith(meetingComparator())
            } else {
                emptyList()
            }
            _state.update {
                it.copy(
                    accountEpoch = accountEpochValue,
                    accountStatusLabel = label,
                    maskedAccount = state.maskedAccount,
                    accountSavedUnverified = state.isCredentialSaved,
                    accountBlocked = blockedOrLoading,
                    connection = when {
                        state.status == SchoolAccountStatus.LOADING ->
                            TimetableConnection.LOADING
                        state.blocksPersonalSessions ->
                            TimetableConnection.BLOCKED_BY_CLEANUP
                        state.status == SchoolAccountStatus.NEEDS_RECONFIGURATION ->
                            TimetableConnection.NOT_CONFIGURED
                        else -> TimetableConnection.NOT_CONFIGURED
                    },
                    terms = emptyList(),
                    builtInTerms = if (blockedOrLoading) emptyList() else builtInTerms,
                    customCourses = if (blockedOrLoading) emptyList() else customCourses,
                    customConflicts = emptyList(),
                    hasCustomOnlyWeek = customMeetings.isNotEmpty(),
                    selectedYear = customSelection?.first?.year,
                    selectedTerm = customSelection?.first?.term,
                    selectedWeek = customSelection?.second,
                    weekDates = customDates,
                    meetings = customMeetings,
                    weekState = TimetableWeekState.NOT_QUERIED,
                    weekFetchedAtEpochMillis = null,
                    message = when {
                        state.status == SchoolAccountStatus.LOADING ->
                            "正在恢复本机账号；完成前不会查询个人课表。"
                        state.blocksPersonalSessions ->
                            "学校账号正在清理或切换；完成前不会登录或显示旧课表。"
                        state.status == SchoolAccountStatus.NEEDS_RECONFIGURATION ->
                            "学校账号密文不可用，请重新保存后再使用课表。"
                        else -> "请先在“首页 → 设置 → 学校账号”保存学校账号。"
                    },
                    interactionUrl = null,
                    isBusy = false,
                    canRetry = false,
                )
            }
            publishTodayUnavailableLocked(state, customCourses, builtInTerms)
            return
        }
        if (previous?.accountId != reference.accountId ||
            previous.credentialGeneration != reference.credentialGeneration
        ) {
            businessEpoch.incrementAndGet()
            selectionEpoch.incrementAndGet()
            todayReadGeneration.incrementAndGet()
            invalidateCalendarWidgetSnapshotsLocked()
            accountEpochValue += 1
            explicitSelection = false
            lastIndex = null
            interactiveContext = null
            _state.update {
                it.copy(
                    accountEpoch = accountEpochValue,
                    terms = emptyList(),
                    builtInTerms = builtInTerms,
                    customCourses = customCourses,
                    customConflicts = emptyList(),
                    hasCustomOnlyWeek = false,
                    selectedYear = null,
                    selectedTerm = null,
                    selectedWeek = null,
                    weekDates = emptyList(),
                    meetings = emptyList(),
                    courseColorSlots = emptyMap(),
                    weekState = TimetableWeekState.NOT_QUERIED,
                    weekFetchedAtEpochMillis = null,
                    interactionUrl = null,
                    isBusy = false,
                    message = null,
                )
            }
            _todayState.value = TimetableTodayUiState(
                accountEpoch = accountEpochValue,
                accountSavedUnverified = true,
                accountBlocked = false,
                today = todayProvider(),
                todayState = TimetableTodayState.NOT_SYNCED,
            )
        }
        currentBinding = reference
        _state.update {
            it.copy(
                accountStatusLabel = label,
                maskedAccount = state.maskedAccount,
                accountSavedUnverified = state.isCredentialSaved,
                accountBlocked = false,
                builtInTerms = builtInTerms,
                customCourses = customCourses,
                connection = if (it.weekState == TimetableWeekState.NOT_QUERIED) {
                    TimetableConnection.IDLE
                } else {
                    it.connection
                },
            )
        }
        _todayState.update {
            it.copy(
                accountEpoch = accountEpochValue,
                accountSavedUnverified = state.isCredentialSaved,
                accountBlocked = false,
            )
        }
    }

    internal suspend fun publishAccountState() {
        commitMutex.withLock { applyAccountStateLocked(account.state.value) }
    }

    private suspend fun publishTodayAccountState(
        customCourses: List<CustomTimetableCourse> = cachedCustomCourses,
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ) {
        commitMutex.withLock {
            if (bindingOrNull() != null) return@withLock
            publishTodayUnavailableLocked(account.state.value, customCourses, builtInTerms)
        }
    }

    private fun publishTodayUnavailableLocked(
        state: SchoolAccountState,
        customCourses: List<CustomTimetableCourse> = cachedCustomCourses,
        builtInTerms: List<TimetableTerm> = builtInTermsProvider(),
    ) {
        todayReadGeneration.incrementAndGet()
        val blockedOrLoading = state.blocksPersonalSessions ||
            state.status == SchoolAccountStatus.LOADING
        val today = todayProvider()
        val todayCustom = if (!blockedOrLoading && customCourses.isNotEmpty()) {
            resolveTermWeekForDate(today, builtInTerms)?.let { (term, week) ->
                projectCustomCoursesForDate(customCourses, today, term, week)
            }.orEmpty().sortedWith(meetingComparator())
        } else {
            emptyList()
        }
        val todayState = when {
            state.status == SchoolAccountStatus.LOADING ->
                TimetableTodayState.ACCOUNT_RESTORING
            state.blocksPersonalSessions -> TimetableTodayState.ACCOUNT_BLOCKED
            else -> TimetableTodayState.ACCOUNT_REQUIRED
        }
        val message = when {
            state.status == SchoolAccountStatus.LOADING ->
                "正在恢复学校账号。"
            state.cleanupRequired && state.errorCode in setOf(
                SchoolAccountErrorCode.CLEANUP_FAILED,
                SchoolAccountErrorCode.CLEANUP_REQUIRED,
            ) -> "账号清理未完成，今日课程已隐藏。"
            state.blocksPersonalSessions ->
                "学校账号正在清理或切换，今日课程暂不可用。"
            state.status == SchoolAccountStatus.NEEDS_RECONFIGURATION ->
                "学校账号密文不可用，请重新保存。"
            else -> "请先保存学校账号。"
        }
        _todayState.value = TimetableTodayUiState(
            accountEpoch = accountEpochValue,
            accountSavedUnverified = state.isCredentialSaved,
            accountBlocked = blockedOrLoading,
            today = today,
            todayMeetings = todayCustom,
            todayState = todayState,
            todayMessage = message,
        )
    }

    internal fun parseCookieHeader(header: String): List<TimetableCookie> =
        header.split(';')
            .mapNotNull { part ->
                val trimmed = part.trim()
                val index = trimmed.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val name = trimmed.substring(0, index).trim()
                val value = trimmed.substring(index + 1).trim()
                runCatching {
                    TimetableCookie(
                        name = name,
                        value = value,
                        domain = TimetableEdition.host,
                        path = "/",
                        secure = true,
                        httpOnly = true,
                    )
                }.getOrNull()
            }
            .distinctBy { it.name }
            .take(TimetableStorage.MAX_COOKIES)

    internal fun meetingComparator(): Comparator<TimetableMeeting> =
        compareBy<TimetableMeeting>(
            { it.date },
            { it.startPeriod },
            { it.endPeriod },
            { it.courseName },
            { it.location.orEmpty() },
            { it.teacher.orEmpty() },
            { it.instanceId },
        )
}
