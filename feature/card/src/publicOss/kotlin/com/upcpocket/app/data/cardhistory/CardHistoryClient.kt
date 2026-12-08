package com.upcpocket.app.data.cardhistory

import com.upcpocket.app.account.api.SchoolAccountStudentIdentityReader
import com.upcpocket.app.account.api.SchoolStudentIdentity
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.data.card.CardDiagnostics
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticBindingSource
import com.upcpocket.app.platform.diagnostics.DiagnosticCallbackState
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticNavigationFrame
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.Diagnostics
import java.io.IOException
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class CardReadHttpResponse(val code: Int, val body: String?, val location: String?)
internal class CardReadBodyTooLargeException : IOException()

/** 公开构建保留调用契约，调用前拒绝，不发送请求或读取响应。 */
@Suppress("UNUSED_PARAMETER")
internal suspend fun Call.awaitCardReadResponse(
    trace: CardHistoryTransportTrace?,
    maximumBodyBytes: Int,
    onResponseStatus: (Int) -> Unit = {},
): CardReadHttpResponse = throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED)

/** Implemented by the host's restricted auth adapter, never by a password-reading feature. */
fun interface CardHistoryAuthenticator {
    suspend fun authenticate(identity: SchoolStudentIdentity): String
}

private fun recordCardInteractiveDiagnostic(
    operation: DiagnosticOperation,
    action: DiagnosticAction,
    result: DiagnosticResult,
    phase: DiagnosticPhase,
    detail: DiagnosticDetail,
    reason: DiagnosticReason? = null,
    callbackState: DiagnosticCallbackState? = null,
    navigationFrame: DiagnosticNavigationFrame? = null,
    bindingSource: DiagnosticBindingSource? = null,
) {
    runCatching {
        Diagnostics.record(
            module = DiagnosticModule.CARD,
            action = action,
            result = result,
            reason = reason,
            phase = phase,
            detail = detail,
            operation = operation,
            callbackState = callbackState,
            navigationFrame = navigationFrame,
            bindingSource = bindingSource,
        )
    }
}

enum class CardHistoryFailure {
    ACCOUNT_UNAVAILABLE, ACCOUNT_CHANGED, IDENTITY_MISMATCH, LOGIN_REQUIRED, NETWORK, PROTOCOL, AUTHENTICATION,
    INTERACTION_REQUIRED, INVALID_CREDENTIALS, ACCESS_DENIED, UPSTREAM,
}
class CardHistoryException(val reason: CardHistoryFailure) : IOException(reason.name)
data class CardHistorySummary(val incomeFen: Long, val expenseFen: Long)
data class BoundCardHistoryPage(val owner: SchoolStudentIdentity, val month: YearMonth?, val current: Int, val data: CardHistoryPage)
internal data class CardHistoryMonthlySummary(
    val yearMonth: YearMonth,
    val incomeFen: Long,
    val expenseFen: Long,
    val transactionCount: Int?,
    val fetchedAt: Long,
)
internal data class CardHistoryMonthlyBatch(
    val owner: SchoolStudentIdentity,
    val sessionEpoch: Long,
    val summaries: Map<YearMonth, CardHistoryMonthlySummary>,
    val failedMonths: Set<YearMonth>,
)

internal class CardRechargeSession(val owner: SchoolStudentIdentity, val token: String, private val valid: () -> Boolean, private val expire: () -> Unit = {}) {
    fun checkCurrent() { if (!valid()) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED) }
    fun expireIfCurrent() = expire()
    override fun toString() = "CardRechargeSession([REDACTED])"
}

/** Only fixed HTTPS, read-only endpoints; a session is checked against the current account generation. */
class CardHistoryClient(
    private val account: SchoolAccountStudentIdentityReader,
    private val authenticator: CardHistoryAuthenticator,
    http: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build(),
    private val interactiveAuthenticator: CardHistoryInteractiveAuthenticator? = null,
    private val monotonicNanos: () -> Long = System::nanoTime,
) {
    private val readTransport = CardHistoryReadTransport(http)

    private class Session(val owner: SchoolStudentIdentity, val token: String, val verifiedAtNanos: Long)
    internal data class VerificationProof(val owner: SchoolStudentIdentity, val epoch: Long, val verifiedAtNanos: Long)
    private class InteractiveState(
        val id: Long,
        val owner: SchoolStudentIdentity,
        val epoch: Long,
        val operation: DiagnosticOperation,
    ) {
        var consumed = false
        var cancelled = false
    }
    private class ActiveWebView(val attemptId: Long, val lease: CardHistoryWebViewLease)

    @Volatile private var session: Session? = null
    private val epoch = AtomicLong()
    private val stateLock = Any()
    private val attemptIds = AtomicLong()
    private var interactiveState: InteractiveState? = null
    private var activeWebView: ActiveWebView? = null
    val studentIdentity get() = account.studentIdentity
    val accountState get() = account.state
    val supportsInteractiveLogin get() = interactiveAuthenticator != null
    fun hasSession(): Boolean = session?.let { isCurrent(it.owner) } == true

    internal fun recentVerification(): VerificationProof? = synchronized(stateLock) {
        val active = session ?: return@synchronized null
        val age = monotonicNanos() - active.verifiedAtNanos
        if (!isCurrent(active.owner) || age < 0 || age > VERIFICATION_MAX_AGE_NANOS) return@synchronized null
        VerificationProof(active.owner, epoch.get(), active.verifiedAtNanos)
    }

    internal fun isVerificationCurrent(proof: VerificationProof): Boolean = recentVerification() == proof

    fun clearSession() {
        invalidateState()?.dispose()
    }

    /** Account invalidation is a barrier: the active browser is destroyed before cookie cleanup. */
    suspend fun invalidateForAccountChange(): Boolean {
        val lease = invalidateState() ?: return true
        val stopped = runCatching { lease.disposeAndAwait() }.getOrDefault(false)
        if (stopped) synchronized(stateLock) {
            if (activeWebView?.lease === lease) activeWebView = null
        }
        return stopped
    }

    private fun invalidateState(): CardHistoryWebViewLease? = synchronized(stateLock) {
        epoch.incrementAndGet()
        session = null
        interactiveState?.cancelled = true
        interactiveState = null
        activeWebView?.lease
    }

    fun beginInteractiveLogin(): CardHistoryInteractiveAttempt { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    fun inspectInteractiveNavigation(url: String, method: String, isMainFrame: Boolean): CardHistoryWebNavigation { return CardHistoryWebNavigation.Block }

    fun isInteractiveLoginCurrent(attemptId: Long): Boolean = synchronized(stateLock) {
        interactiveState?.let { it.id == attemptId && !it.cancelled } == true
    }

    /** The returned handle unregisters only; the client owns immediate destruction on invalidation. */
    fun registerInteractiveWebView(attemptId: Long, lease: CardHistoryWebViewLease): AutoCloseable? {
        val accepted = synchronized(stateLock) {
            if (interactiveState?.id != attemptId || interactiveState?.cancelled == true || activeWebView != null) {
                false
            } else {
                activeWebView = ActiveWebView(attemptId, lease)
                true
            }
        }
        if (!accepted) {
            lease.dispose()
            return null
        }
        return AutoCloseable {
            synchronized(stateLock) {
                if (activeWebView?.attemptId == attemptId && activeWebView?.lease === lease) {
                    activeWebView = null
                }
            }
        }
    }

    fun cancelInteractiveLogin(attemptId: Long) {
        synchronized(stateLock) {
            val active = interactiveState
            if (active?.id != attemptId) return
            active.cancelled = true
            interactiveState = null
        }
        synchronized(stateLock) { activeWebView?.takeIf { it.attemptId == attemptId }?.lease }?.dispose()
    }

    /** Captured results are single-use, then go through the same identity check and session commit as native login. */
    suspend fun completeInteractiveLogin(attemptId: Long, resultUrl: String): Unit { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    private fun identity(): SchoolStudentIdentity = account.studentIdentity.value
        ?.takeIf(::isCurrent)
        ?: throw CardHistoryException(CardHistoryFailure.ACCOUNT_UNAVAILABLE)
    fun isCurrent(owner: SchoolStudentIdentity): Boolean {
        val state = account.state.value
        return !state.blocksPersonalSessions && state.isCredentialSaved &&
            state.generation == owner.credentialGeneration && account.studentIdentity.value == owner
    }

    internal fun isCurrent(batch: CardHistoryMonthlyBatch): Boolean =
        epoch.get() == batch.sessionEpoch && isCurrent(batch.owner)

    internal fun requireCurrent(batch: CardHistoryMonthlyBatch) =
        requireCurrent(batch.owner, batch.sessionEpoch)

    suspend fun login(): Unit { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    private suspend fun verifyAndCommit(
        owner: SchoolStudentIdentity,
        generation: Long,
        token: String,
        interactive: InteractiveState? = null,
        diagnostic: CardDiagnostics = CardDiagnostics.begin(DiagnosticDetail.CARD_IDENTITY_VERIFY, DiagnosticPhase.PERSONAL_VERIFY),
    ): Unit { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    private fun checkInteractiveCurrent(state: InteractiveState) {
        val valid = synchronized(stateLock) {
            interactiveState === state && !state.cancelled && epoch.get() == state.epoch
        }
        if (!valid || !isCurrent(state.owner)) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
    }

    suspend fun page(month: YearMonth? = null, current: Int = 1, size: Int = 50): BoundCardHistoryPage { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    /** Explicit user action only. Failure never returns a partial list as a complete history. */
    suspend fun all(month: YearMonth? = null, onProgress: (Int, Int) -> Unit = { _, _ -> }): BoundCardHistoryPage { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    suspend fun summary(month: YearMonth? = null): CardHistorySummary { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    /** Explicit, cancellable month aggregation. No caller invokes this during page opening. */
    internal suspend fun fetchMonthlySummaries(
        months: List<YearMonth>,
        beforeStart: suspend () -> Unit = {},
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): CardHistoryMonthlyBatch {
        val requested = months.distinct().sorted()
        require(requested.size <= MAX_MONTHLY_BATCH_MONTHS) { "月度同步范围超出限制" }
        beforeStart()
        if (requested.isEmpty()) {
            val owner = identity()
            return CardHistoryMonthlyBatch(owner, epoch.get(), emptyMap(), emptySet())
        }
        if (!hasSession()) login()

        beforeStart()
        val active = requireSession()
        val owner = active.owner
        val startEpoch = epoch.get()
        val succeeded = linkedMapOf<YearMonth, CardHistoryMonthlySummary>()
        val failed = linkedSetOf<YearMonth>()

        for (index in requested.indices) {
            currentCoroutineContext().ensureActive()
            if (!isCurrent(owner) || epoch.get() != startEpoch) {
                throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
            }
            val month = requested[index]
            var summaryResult: CardHistorySummary? = null
            try {
                summaryResult = summary(month)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: CardHistoryException) {
                if (!isCurrent(owner) || error.reason in setOf(
                        CardHistoryFailure.ACCOUNT_CHANGED,
                        CardHistoryFailure.ACCOUNT_UNAVAILABLE,
                        CardHistoryFailure.LOGIN_REQUIRED,
                        CardHistoryFailure.INTERACTION_REQUIRED,
                        CardHistoryFailure.AUTHENTICATION,
                    )
                ) throw error
                failed += month
                onProgress(index + 1, requested.size)
            } catch (_: Exception) {
                failed += month
                onProgress(index + 1, requested.size)
            }

            if (summaryResult != null) {
                if (!isCurrent(owner)) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
                var transactionCount: Int? = null
                delay(MONTHLY_REQUEST_DELAY_MS)
                try {
                    val firstPage = page(month, current = 1, size = 1)
                    if (firstPage.owner != owner) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
                    transactionCount = firstPage.data.total
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: CardHistoryException) {
                    if (!isCurrent(owner) || error.reason in setOf(
                            CardHistoryFailure.ACCOUNT_CHANGED,
                            CardHistoryFailure.ACCOUNT_UNAVAILABLE,
                            CardHistoryFailure.LOGIN_REQUIRED,
                            CardHistoryFailure.INTERACTION_REQUIRED,
                            CardHistoryFailure.AUTHENTICATION,
                        )
                    ) throw error
                } catch (_: Exception) {
                }
                succeeded[month] = CardHistoryMonthlySummary(
                    yearMonth = month,
                    incomeFen = summaryResult.incomeFen,
                    expenseFen = summaryResult.expenseFen,
                    transactionCount = transactionCount,
                    fetchedAt = System.currentTimeMillis(),
                )
                onProgress(index + 1, requested.size)
            }
            if (index < requested.lastIndex) delay(MONTHLY_REQUEST_DELAY_MS)
        }
        requireCurrent(owner, startEpoch)
        return CardHistoryMonthlyBatch(owner, startEpoch, succeeded, failed)
    }

    /** Restricted to this feature's recharge adapter; no credential or token reaches a page. */
    internal suspend fun <T> withRechargeSession(block: suspend (CardRechargeSession) -> T): T { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    private fun requireSession(): Session {
        val active = session ?: throw CardHistoryException(CardHistoryFailure.LOGIN_REQUIRED)
        if (!isCurrent(active.owner)) { clearSession(); throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED) }
        return active
    }
    private fun checkCurrent(active: Session, generation: Long) {
        if (!isCurrent(active.owner) || epoch.get() != generation) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
    }

    private fun requireCurrent(owner: SchoolStudentIdentity, generation: Long) {
        if (!isCurrent(owner)) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
        if (epoch.get() != generation) throw CardHistoryException(CardHistoryFailure.LOGIN_REQUIRED)
    }
    private suspend fun get(path: String, active: Session, diagnostic: CardDiagnostics): String { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }

    companion object {
        private const val VERIFICATION_MAX_AGE_NANOS = 15L * 60 * 1_000_000_000
        private const val CARD_HISTORY_RESPONSE_LIMIT_BYTES = 2 * 1024 * 1024
        private const val MAX_MONTHLY_BATCH_MONTHS = 12
        private const val MONTHLY_REQUEST_DELAY_MS = 200L

        internal fun query(month: YearMonth?, current: Int, size: Int): String { throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED) }
    }
}
