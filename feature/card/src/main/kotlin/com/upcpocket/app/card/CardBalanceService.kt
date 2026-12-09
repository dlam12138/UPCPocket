package com.upcpocket.app.card

import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStudentIdentityReader
import com.upcpocket.app.data.cardhistory.CardHistoryClient
import com.upcpocket.app.data.cardhistory.CardHistoryMonthlySummary
import com.upcpocket.app.data.ecard.CachedRead
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.CardBindingStatus
import com.upcpocket.app.data.ecard.DirectCardCacheRead
import com.upcpocket.app.data.ecard.DirectCardBalanceSample
import com.upcpocket.app.data.ecard.DirectCardBalanceRepository
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.data.ecard.StoredCardMonthlySummary
import com.upcpocket.app.data.ecard.cardBindingStatus
import com.upcpocket.app.platform.RefreshInvalidatedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.YearMonth

/** RemoteViews 渲染所需的绑定 + 缓存状态；不包含账号密码或任意查询目标。 */
data class CardWidgetViewState(
    val status: CardBindingStatus,
    val snapshot: DirectCardSnapshot?,
)

/**
 * 组件发布的完整版本。
 *
 * [bindingToken] 只含内部 accountId + 凭据代次，不含学号；[businessEpoch] 覆盖清缓存，
 * [snapshotRevision] 覆盖查询/迁移/清除造成的快照替换。三者与可用状态一起变化。
 */
data class CardWidgetRevision(
    val availability: CardBindingAvailability,
    val bindingToken: String?,
    val businessEpoch: Long,
    val snapshotRevision: Long,
)

/** 一次可校验的组件读取；[state] 与 [revision] 必须来自同一次稳定读取。 */
data class CardWidgetRead(
    val state: CardWidgetViewState,
    val revision: CardWidgetRevision,
)

/** Persisted, account-bound monthly aggregate exposed to read-only host surfaces. */
data class CardMonthlySummary(
    val expenseFen: Long,
    val fetchedAt: Long,
    val incomeFen: Long,
    val transactionCount: Int?,
)

/** Read state for private card cache surfaces; Ready(null/empty) means a successful empty read. */
sealed interface CardCacheRead<out T> {
    data object NoBinding : CardCacheRead<Nothing>
    data object ClearPending : CardCacheRead<Nothing>
    data object ReadError : CardCacheRead<Nothing>
    data class Ready<T>(val value: T) : CardCacheRead<T>
}

internal data class CardMonthlySyncResult(
    val succeededMonths: Set<YearMonth>,
    val failedMonths: Set<YearMonth>,
)

private data class ActiveCardRefresh(
    val binding: CardBalanceBinding?,
    val businessEpoch: Long,
)

/** 首页总览等宿主展示面所需的只读校园卡与月汇总读取面。 */
interface CardOverviewReader {
    val snapshot: Flow<DirectCardSnapshot?>
    val bindingStatus: Flow<CardBindingStatus>
    fun bindingStatus(): CardBindingStatus
    fun observeMonthlySummaryRead(month: YearMonth): Flow<CardCacheRead<CardMonthlySummary?>>
    suspend fun cached(): DirectCardSnapshot?
    suspend fun cachedRead(): CardCacheRead<DirectCardSnapshot?> = CardCacheRead.Ready(cached())
    /** Optional bounded refresh; callers must separately enforce foreground and edition policy. */
    suspend fun refreshHomeIfCurrent(binding: CardBalanceBinding, snapshot: DirectCardSnapshot) = Unit
}

/** 宿主账号协同与桌面组件刷新所需的窄能力接口，不暴露明细或手动交互写操作。 */
interface CardHostAccess : CardOverviewReader {
    fun canRefreshNow(): Boolean
    fun bindingToken(): String?
    fun revisionNow(): CardWidgetRevision
    suspend fun readWidgetState(): CardWidgetRead
    fun readWidgetStateBlocking(): CardWidgetRead
    suspend fun prepare()
    suspend fun refreshCurrent(expectedBindingToken: String? = null): DirectCardSnapshot
    suspend fun clearForAccountChange()
}

/**
 * 余额插件对页面与桌面组件暴露的唯一业务入口。
 *
 * 页面、组件和 Worker 不各存学号，也不接受外部目标；所有查询都从当前统一账号的
 * 受控学号读取。成功/清除后由插件通过 [onSnapshotChanged] 通知宿主刷新 RemoteViews。
 */
class CardBalanceService(
    repositoryProvider: () -> DirectCardBalanceRepository,
    private val account: SchoolAccountStudentIdentityReader,
    private val legacyInput: CardInputStore,
    private val onSnapshotChanged: () -> Unit,
) : CardHostAccess {
    // 插件注册阶段只创建服务对象；首次读取快照/查询时才碰文件和锁。
    private val repository: DirectCardBalanceRepository by lazy(repositoryProvider)
    private val refreshMutex = Mutex()
    private val mutableRefreshInProgress = MutableStateFlow(false)
    private val mutableActiveRefresh = MutableStateFlow<ActiveCardRefresh?>(null)

    /** Shared page/worker refresh status, including a request currently waiting on the repository. */
    val refreshInProgress: StateFlow<Boolean> = mutableRefreshInProgress

    override val snapshot: Flow<DirectCardSnapshot?> get() = repository.snapshot

    /** Host-facing subscription: null until the current bound account has a usable cached month. */
    fun observeMonthlySummary(month: YearMonth): Flow<CardMonthlySummary?> =
        observeMonthlySummaryRead(month).map { read ->
            when (read) {
                is CardCacheRead.Ready -> read.value
                else -> null
            }
        }

    override fun observeMonthlySummaryRead(month: YearMonth): Flow<CardCacheRead<CardMonthlySummary?>> =
        repository.observeMonthlySummariesRead(listOf(month)).map { result ->
            result.mapRead { values -> values[month]?.toPublic() }
        }

    internal fun observeMonthlySummariesRead(
        months: List<YearMonth>,
    ): Flow<CardCacheRead<Map<YearMonth, CardMonthlySummary>>> =
        repository.observeMonthlySummariesRead(months).map { result ->
            result.mapRead { values -> values.mapValues { it.value.toPublic() } }
        }

    internal fun observeMonthlySummaries(months: List<YearMonth>): Flow<Map<YearMonth, CardMonthlySummary>> =
        observeMonthlySummariesRead(months).map { read ->
            when (read) {
                is CardCacheRead.Ready -> read.value
                else -> emptyMap()
            }
        }

    internal fun observeBalanceHistoryRead(): Flow<CardCacheRead<List<DirectCardBalanceSample>>> =
        repository.observeBalanceHistoryRead().map { it.mapRead { values -> values } }

    internal fun observeBalanceHistory(): Flow<List<DirectCardBalanceSample>> =
        observeBalanceHistoryRead().map { read ->
            when (read) {
                is CardCacheRead.Ready -> read.value
                else -> emptyList()
            }
        }

    /** Called only from the explicit month-sync action in the balance detail UI. */
    internal suspend fun syncMonthlySummaries(
        client: CardHistoryClient,
        months: List<YearMonth>,
        expectedBinding: CardBalanceBinding,
        expectedBusinessEpoch: Long,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): CardMonthlySyncResult {
        val syncBinding = repository.captureMonthlySyncBinding(expectedBinding, expectedBusinessEpoch)
        val binding = syncBinding.binding
        val expectedEpoch = syncBinding.businessEpoch
        val batch = client.fetchMonthlySummaries(
            months = months,
            beforeStart = { repository.requireCurrentMonthlySync(syncBinding) },
            onProgress = onProgress,
        )
        val ownerMatches = batch.owner.accountId.value == binding.accountId.value &&
            batch.owner.studentId == binding.studentId &&
            batch.owner.credentialGeneration.value == binding.credentialGeneration.value
        if (!ownerMatches ||
            repository.currentBinding() != binding || repository.businessEpochNow() != expectedEpoch
        ) throw RefreshInvalidatedException()
        client.requireCurrent(batch)

        val records = batch.summaries.mapValues { (_, summary) -> summary.toStored() }
        if (records.isNotEmpty()) {
            repository.saveMonthlySummaries(binding, expectedEpoch, records) {
                client.requireCurrent(batch)
                true
            }
        } else {
            repository.requireCurrentMonthlySync(syncBinding)
            client.requireCurrent(batch)
        }
        return CardMonthlySyncResult(
            succeededMonths = records.keys,
            failedMonths = batch.failedMonths,
        )
    }

    val accountState: StateFlow<SchoolAccountState> get() = account.state

    override val bindingStatus: Flow<CardBindingStatus> = combine(
        account.state,
        account.studentIdentity,
    ) { state, identity -> cardBindingStatus(state, identity) }

    override fun bindingStatus(): CardBindingStatus = cardBindingStatus(account)

    override fun canRefreshNow(): Boolean = bindingStatus().binding != null

    /**
     * 组件排队任务的绑定指纹：只有内部 accountId + 凭据代次，不含学号/密码。
     * 旧任务可据此在换号/改密后退出，而不是把新账号当作旧点击目标。
     */
    override fun bindingToken(): String? = token(bindingStatus().binding)

    /** 旧版本已排队任务没有 token 时保持兼容，执行时仍会读取当前绑定并再次核对。 */
    fun isBindingTokenCurrent(token: String?): Boolean =
        token == null || token == bindingToken()

    /** 当前发布版本；组件在真正 updateAppWidget 前必须与读取时的版本比较。 */
    override fun revisionNow(): CardWidgetRevision = revisionFor(bindingStatus())

    /**
     * 稳定读取组件状态：读取前后 status/业务代次/快照版本必须一致；任何变化重读，
     * 重试仍不稳定时退回“当前绑定 + 空快照”，绝不发布读到的旧值。
     */
    override suspend fun readWidgetState(): CardWidgetRead {
        repeat(WIDGET_READ_ATTEMPTS) {
            val status = bindingStatus()
            val epoch = repository.businessEpochNow()
            val read = status.binding?.let { repository.cachedForWidget(it) }
                ?: CachedRead(
                    snapshot = null,
                    valid = true,
                    snapshotRevision = repository.snapshotRevisionNow(),
                )
            if (!read.valid) return@repeat
            val statusAfter = bindingStatus()
            val epochAfter = repository.businessEpochNow()
            val revisionAfter = repository.snapshotRevisionNow()
            if (statusAfter == status &&
                epochAfter == epoch &&
                revisionAfter == read.snapshotRevision
            ) {
                return CardWidgetRead(
                    state = CardWidgetViewState(status, read.snapshot),
                    revision = CardWidgetRevision(
                        availability = status.availability,
                        bindingToken = token(status.binding),
                        businessEpoch = epoch,
                        snapshotRevision = read.snapshotRevision,
                    ),
                )
            }
        }
        return fallbackWidgetRead()
    }

    /**
     * 同步读取（RemoteViews onUpdate/点击）。不迁移、不联网；只做 8 KB 内存/文件
     * 读取，读取后同样复核，失败退回空快照。
     */
    override fun readWidgetStateBlocking(): CardWidgetRead {
        val status = bindingStatus()
        val epoch = repository.businessEpochNow()
        val read = status.binding?.let { repository.cachedBlockingForWidget(it) }
            ?: CachedRead(
                snapshot = null,
                valid = true,
                snapshotRevision = repository.snapshotRevisionNow(),
            )
        val statusAfter = bindingStatus()
        val epochAfter = repository.businessEpochNow()
        val revisionAfter = repository.snapshotRevisionNow()
        if (read.valid &&
            statusAfter == status &&
            epochAfter == epoch &&
            revisionAfter == read.snapshotRevision
        ) {
            return CardWidgetRead(
                state = CardWidgetViewState(status, read.snapshot),
                revision = CardWidgetRevision(
                    availability = status.availability,
                    bindingToken = token(status.binding),
                    businessEpoch = epoch,
                    snapshotRevision = read.snapshotRevision,
                ),
            )
        }
        return fallbackWidgetRead()
    }

    fun widgetStateNow(): CardWidgetViewState = readWidgetStateBlocking().state

    private fun fallbackWidgetRead(): CardWidgetRead {
        val status = bindingStatus()
        return CardWidgetRead(
            state = CardWidgetViewState(status, snapshot = null),
            revision = revisionFor(status),
        )
    }

    private fun revisionFor(status: CardBindingStatus): CardWidgetRevision = CardWidgetRevision(
        availability = status.availability,
        bindingToken = token(status.binding),
        businessEpoch = repository.businessEpochNow(),
        snapshotRevision = repository.snapshotRevisionNow(),
    )

    private fun token(binding: CardBalanceBinding?): String? = binding?.let {
        "${it.accountId.value}:${it.credentialGeneration.value}"
    }

    private fun StoredCardMonthlySummary.toPublic() = CardMonthlySummary(
        expenseFen = expenseFen,
        fetchedAt = fetchedAt,
        incomeFen = incomeFen,
        transactionCount = transactionCount,
    )

    private fun CardHistoryMonthlySummary.toStored() = StoredCardMonthlySummary(
        yearMonth = yearMonth,
        expenseFen = expenseFen,
        incomeFen = incomeFen,
        transactionCount = transactionCount,
        fetchedAt = fetchedAt,
    )

    private inline fun <T, R> DirectCardCacheRead<T>.mapRead(transform: (T) -> R): CardCacheRead<R> = when (this) {
        DirectCardCacheRead.NoBinding -> CardCacheRead.NoBinding
        DirectCardCacheRead.ClearPending -> CardCacheRead.ClearPending
        DirectCardCacheRead.ReadError -> CardCacheRead.ReadError
        is DirectCardCacheRead.Ready -> CardCacheRead.Ready(transform(value))
    }

    /**
     * 账号变化或页面打开时调用：迁移同号旧快照并清除旧明文草稿。
     * 只读写本机文件，不联网；无绑定/清理中不做任何事。
     */
    override suspend fun prepare() {
        val binding = repository.currentBinding() ?: return
        repository.prepareAccountBinding()
        if (repository.currentBinding() == binding) {
            // 草稿清理失败不应阻止余额缓存展示；账号层会在启动/状态变化时继续尝试。
            runCatching { withContext(Dispatchers.IO) { legacyInput.clear() } }
        }
    }

    override suspend fun cached(): DirectCardSnapshot? {
        prepare()
        return repository.cached()
    }

    override suspend fun cachedRead(): CardCacheRead<DirectCardSnapshot?> {
        prepare()
        return repository.cachedRead().mapRead { it }
    }

    override suspend fun refreshHomeIfCurrent(binding: CardBalanceBinding, snapshot: DirectCardSnapshot) {
        if (bindingStatus().binding != binding || !snapshot.sameOwnerAs(binding)) return
        val expectedToken = bindingToken() ?: return
        if (bindingStatus().binding != binding) return
        refreshCurrent(expectedToken)
    }

    /** Waits for a different-owner refresh; an active read of this binding already satisfies entry. */
    suspend fun awaitRefreshIdleFor(
        expectedBinding: CardBalanceBinding,
        expectedBusinessEpoch: Long,
    ): Boolean {
        while (true) {
            val active = mutableActiveRefresh.value ?: return true
            if (active.binding == expectedBinding && active.businessEpoch == expectedBusinessEpoch) return false
            mutableActiveRefresh.first { it == null }
        }
    }

    fun isCacheClearPending(): Boolean = repository.isCacheClearPending()

    /**
     * Refreshes the binding captured before waiting for the service gate. A null token keeps
     * cold-start component work valid by capturing the current binding, while a supplied token
     * prevents a queued task from switching to a newer account after it starts waiting.
     */
    override suspend fun refreshCurrent(expectedBindingToken: String?): DirectCardSnapshot {
        val binding = repository.currentBinding() ?: throw RefreshInvalidatedException()
        val expectedBusinessEpoch = repository.businessEpochNow()
        if (expectedBindingToken != null && expectedBindingToken != token(binding)) {
            throw RefreshInvalidatedException()
        }
        return withRefreshLock(ActiveCardRefresh(binding, expectedBusinessEpoch)) {
            refreshCurrentFor(binding, expectedBusinessEpoch)
        }
    }

    /** Refreshes only if [expectedBinding] and its cache epoch are still current at request start. */
    suspend fun refreshCurrent(
        expectedBinding: CardBalanceBinding,
        expectedBusinessEpoch: Long,
    ): DirectCardSnapshot = withRefreshLock(ActiveCardRefresh(expectedBinding, expectedBusinessEpoch)) {
        refreshCurrentFor(expectedBinding, expectedBusinessEpoch)
    }

    /** Starts one page refresh only when no other page/worker refresh owns the service gate. */
    suspend fun refreshCurrentIfIdle(
        expectedBinding: CardBalanceBinding,
        expectedBusinessEpoch: Long,
    ): DirectCardSnapshot? {
        if (!refreshMutex.tryLock()) return null
        return try {
            runTrackedRefresh(ActiveCardRefresh(expectedBinding, expectedBusinessEpoch)) {
                refreshCurrentFor(expectedBinding, expectedBusinessEpoch)
            }
        } finally {
            refreshMutex.unlock()
        }
    }

    private suspend fun withRefreshLock(
        context: ActiveCardRefresh,
        block: suspend () -> DirectCardSnapshot,
    ): DirectCardSnapshot =
        refreshMutex.withLock {
            runTrackedRefresh(context, block)
        }

    private suspend fun runTrackedRefresh(
        context: ActiveCardRefresh,
        block: suspend () -> DirectCardSnapshot,
    ): DirectCardSnapshot {
        mutableActiveRefresh.value = context
        mutableRefreshInProgress.value = true
        return try {
            block()
        } finally {
            mutableRefreshInProgress.value = false
            mutableActiveRefresh.value = null
        }
    }

    private suspend fun refreshCurrentFor(
        expectedBinding: CardBalanceBinding,
        expectedBusinessEpoch: Long,
    ): DirectCardSnapshot = refreshCurrentAndNotify {
        repository.refreshCurrent(expectedBinding, expectedBusinessEpoch)
    }

    private suspend fun refreshCurrentAndNotify(
        request: suspend () -> DirectCardSnapshot,
    ): DirectCardSnapshot {
        val value = request()
        // 余额已经成功落盘；草稿清理失败不能把本次查询误报为失败。
        runCatching { withContext(Dispatchers.IO) { legacyInput.clear() } }
        onSnapshotChanged()
        return value
    }

    /** 仅清除余额缓存，不删除学校账号、密码或其他业务状态。 */
    suspend fun clearCache(
        expectedBinding: CardBalanceBinding? = null,
        expectedBusinessEpoch: Long? = null,
    ) {
        // 内存旧值先撤下并立即重绘；门闩提交失败也不能让组件继续发布旧余额。
        repository.clearCache(expectedBinding, expectedBusinessEpoch, onStarted = onSnapshotChanged)
        onSnapshotChanged()
    }

    /**
     * 换号/删号失效器专用：清缓存和旧学号草稿，但不反向读取账号仓库。
     * 否则账号锁内回调会与账号状态读取互相等待。
     */
    override suspend fun clearForAccountChange() {
        try {
            repository.clearForAccountChange(onStarted = onSnapshotChanged)
        } finally {
            // 即使余额文件删除失败，也要先删除明文旧草稿；失败仍由失效器返回。
            withContext(Dispatchers.IO) { legacyInput.clear() }
            onSnapshotChanged()
        }
    }

    private companion object {
        const val WIDGET_READ_ATTEMPTS = 3
    }
}
