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

/** Keep the Call cancellable until the bounded response body has been consumed. */
internal suspend fun Call.awaitCardReadResponse(
    trace: CardHistoryTransportTrace?,
    maximumBodyBytes: Int,
    onResponseStatus: (Int) -> Unit = {},
): CardReadHttpResponse = suspendCancellableCoroutine { continuation ->
    val activeCall = this
    continuation.invokeOnCancellation {
        runCatching { trace?.coroutineCancelled() }
        activeCall.cancel()
    }
    if (!continuation.isActive) return@suspendCancellableCoroutine
    enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            continuation.resumeWith(Result.failure(error))
        }

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                runCatching { onResponseStatus(response.code) }
                Result.success(response.use {
                    CardReadHttpResponse(
                        it.code,
                        it.readCardReadBody(trace, maximumBodyBytes),
                        it.header("Location"),
                    )
                })
            } catch (failure: Throwable) {
                if (failure is CardReadBodyTooLargeException) runCatching { trace?.responseTooLarge() }
                Result.failure(failure)
            }
            continuation.resumeWith(result)
        }
    })
}

private fun Response.readCardReadBody(
    trace: CardHistoryTransportTrace?,
    maximumBodyBytes: Int,
): String? {
    if (code != 200) return null
    val body = body ?: return null
    // OkHttp body events can arrive only after the first byte; keep an explicit interval around the bounded reader.
    runCatching { trace?.responseBodyReadStart() }
    try {
        val output = java.io.ByteArrayOutputStream()
        body.byteStream().use { stream ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                if (output.size() + count > maximumBodyBytes) {
                    throw CardReadBodyTooLargeException()
                }
                output.write(buffer, 0, count)
            }
        }
        return output.toString("UTF-8")
    } finally {
        runCatching { trace?.responseBodyReadEnd() }
    }
}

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

    fun beginInteractiveLogin(): CardHistoryInteractiveAttempt {
        val bridge = interactiveAuthenticator
            ?: throw CardHistoryException(CardHistoryFailure.INTERACTION_REQUIRED)
        val owner = identity()
        val generation = epoch.get()
        val entryUrl = bridge.entryUrl
        val operation = Diagnostics.beginOperation()
        recordCardInteractiveDiagnostic(
            operation, DiagnosticAction.AUTH_START, DiagnosticResult.PENDING,
            DiagnosticPhase.WEBVIEW_NAVIGATION, DiagnosticDetail.AUTH_REQUIRED,
            bindingSource = DiagnosticBindingSource.VERIFIED_WEB,
        )
        if (bridge.inspectNavigation(entryUrl, "GET", true, operation) != CardHistoryWebNavigation.Allow) {
            recordCardInteractiveDiagnostic(
                operation, DiagnosticAction.AUTH_STOP, DiagnosticResult.BLOCKED,
                DiagnosticPhase.WEBVIEW_NAVIGATION, DiagnosticDetail.WEBVIEW_NAVIGATION_BLOCKED,
                reason = DiagnosticReason.POLICY,
                navigationFrame = com.upcpocket.app.platform.diagnostics.DiagnosticNavigationFrame.MAIN,
                bindingSource = DiagnosticBindingSource.VERIFIED_WEB,
            )
            throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        }
        val previousLease = synchronized(stateLock) { activeWebView?.lease }
        previousLease?.dispose()
        val id = attemptIds.incrementAndGet()
        val next = InteractiveState(id, owner, generation, operation)
        synchronized(stateLock) {
            if (activeWebView != null) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            if (epoch.get() != generation || !isCurrent(owner)) {
                throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
            }
            interactiveState?.cancelled = true
            interactiveState = next
        }
        return CardHistoryInteractiveAttempt(id, entryUrl)
    }

    fun inspectInteractiveNavigation(url: String, method: String, isMainFrame: Boolean): CardHistoryWebNavigation {
        val operation = synchronized(stateLock) { interactiveState?.operation }
        return interactiveAuthenticator?.inspectNavigation(url, method, isMainFrame, operation)
            ?: CardHistoryWebNavigation.Block
    }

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
    suspend fun completeInteractiveLogin(attemptId: Long, resultUrl: String): Unit = withContext(Dispatchers.IO) {
        val bridge = interactiveAuthenticator
            ?: throw CardHistoryException(CardHistoryFailure.INTERACTION_REQUIRED)
        val initial = synchronized(stateLock) {
            interactiveState?.takeIf { it.id == attemptId && !it.cancelled && !it.consumed }
                ?: throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
        }
        val decision = bridge.inspectNavigation(resultUrl, "GET", true, initial.operation)
        if (decision !is CardHistoryWebNavigation.Complete || decision.url != resultUrl) {
            recordCardInteractiveDiagnostic(
                initial.operation, DiagnosticAction.AUTH_STOP, DiagnosticResult.FAIL,
                DiagnosticPhase.WEBVIEW_CALLBACK, DiagnosticDetail.WEBVIEW_CALLBACK_REJECTED,
                reason = DiagnosticReason.POLICY, callbackState = DiagnosticCallbackState.REJECTED,
                bindingSource = DiagnosticBindingSource.VERIFIED_WEB,
            )
            throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        }
        val state = synchronized(stateLock) {
            val active = interactiveState
                ?: throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
            if (active !== initial || active.id != attemptId || active.cancelled || active.consumed) {
                recordCardInteractiveDiagnostic(
                    initial.operation, DiagnosticAction.AUTH_STOP, DiagnosticResult.BLOCKED,
                    DiagnosticPhase.WEBVIEW_CALLBACK, DiagnosticDetail.WEBVIEW_CALLBACK_REJECTED,
                    reason = DiagnosticReason.STALE, callbackState = DiagnosticCallbackState.STALE,
                    bindingSource = DiagnosticBindingSource.VERIFIED_WEB,
                )
                throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
            }
            active.consumed = true
            active
        }
        recordCardInteractiveDiagnostic(
            state.operation, DiagnosticAction.AUTH_STAGE, DiagnosticResult.OK,
            DiagnosticPhase.WEBVIEW_CALLBACK, DiagnosticDetail.WEBVIEW_CALLBACK_CONSUMED,
            callbackState = DiagnosticCallbackState.CONSUMED,
            bindingSource = DiagnosticBindingSource.VERIFIED_WEB,
        )
        checkInteractiveCurrent(state)
        val token = bridge.completeResult(state.owner, resultUrl, state.operation)
        checkInteractiveCurrent(state)
        verifyAndCommit(state.owner, state.epoch, token, state)
    }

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

    suspend fun login(): Unit = withContext(Dispatchers.IO) {
        val diagnostic = CardDiagnostics.begin(DiagnosticDetail.CARD_IDENTITY_VERIFY, DiagnosticPhase.BUSINESS_SESSION)
        try {
            val owner = identity()
            val generation = epoch.get()
            val token = authenticator.authenticate(owner)
            currentCoroutineContext().ensureActive()
            verifyAndCommit(owner, generation, token, diagnostic = diagnostic)
        } catch (error: Throwable) {
            diagnostic.fail(error)
            throw error
        }
    }

    private suspend fun verifyAndCommit(
        owner: SchoolStudentIdentity,
        generation: Long,
        token: String,
        interactive: InteractiveState? = null,
        diagnostic: CardDiagnostics = CardDiagnostics.begin(DiagnosticDetail.CARD_IDENTITY_VERIFY, DiagnosticPhase.PERSONAL_VERIFY),
    ) {
        try {
            val coroutineContext = currentCoroutineContext()
            coroutineContext.ensureActive()
            diagnostic.phase = DiagnosticPhase.PERSONAL_VERIFY
            CardHistoryProtocol.verifyIdentity(
                get("/berserker-base/user?synAccessSource=h5", Session(owner, token, 0), diagnostic), owner.studentId,
            )
            synchronized(stateLock) {
                coroutineContext.ensureActive()
                if (!isCurrent(owner) || epoch.get() != generation ||
                    (interactive != null && (interactiveState !== interactive || interactive.cancelled))
                ) {
                    throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
                }
                // Every successful login is a new business session, even for the same account.
                epoch.incrementAndGet()
                session = Session(owner, token, monotonicNanos())
                if (interactive != null) interactiveState = null
            }
            diagnostic.finish()
        } catch (error: Throwable) {
            diagnostic.fail(error)
            throw error
        }
    }

    private fun checkInteractiveCurrent(state: InteractiveState) {
        val valid = synchronized(stateLock) {
            interactiveState === state && !state.cancelled && epoch.get() == state.epoch
        }
        if (!valid || !isCurrent(state.owner)) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
    }

    suspend fun page(month: YearMonth? = null, current: Int = 1, size: Int = 50): BoundCardHistoryPage = withContext(Dispatchers.IO) {
        val diagnostic = CardDiagnostics.begin(DiagnosticDetail.CARD_HISTORY_PAGE, DiagnosticPhase.BUSINESS_SESSION)
        try {
            val active = requireSession()
            val generation = epoch.get()
            diagnostic.phase = DiagnosticPhase.RESPONSE
            val body = get(
                "/berserker-search/search/personal/turnover?" + query(month, current, size), active, diagnostic,
            )
            diagnostic.phase = DiagnosticPhase.PARSE
            val actual = (CardHistoryProtocol.data(body)["current"] as? JsonPrimitive)?.intOrNull
            if (actual != null && actual != current) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            val parsed = CardHistoryProtocol.parseRows(body)
            checkCurrent(active, generation)
            BoundCardHistoryPage(active.owner, month, current, parsed).also { diagnostic.finish() }
        } catch (error: Throwable) {
            diagnostic.fail(error)
            throw error
        }
    }

    /** Explicit user action only. Failure never returns a partial list as a complete history. */
    suspend fun all(month: YearMonth? = null, onProgress: (Int, Int) -> Unit = { _, _ -> }): BoundCardHistoryPage {
        val diagnostic = CardDiagnostics.begin(DiagnosticDetail.CARD_HISTORY_PAGE, DiagnosticPhase.BUSINESS_SESSION)
        try {
            val owner = requireSession().owner
            val generation = epoch.get()
            val records = linkedMapOf<String, CardHistoryRow>()
            var current = 1
            do {
                diagnostic.phase = DiagnosticPhase.RESPONSE
                val result = page(month, current)
                diagnostic.phase = DiagnosticPhase.PARSE
                if (result.owner != owner || epoch.get() != generation) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
                val previous = records.size
                result.data.rows.forEach { records[it.id] = it }
                if (current > 1 && records.size == previous) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
                onProgress(records.size, result.data.total)
                if (current >= result.data.pages) {
                    if (!isCurrent(owner) || epoch.get() != generation) throw CardHistoryException(CardHistoryFailure.ACCOUNT_CHANGED)
                    if (records.size != result.data.total) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
                    diagnostic.finish()
                    return result.copy(data = result.data.copy(rows = records.values.toList()))
                }
                if (result.data.rows.isEmpty()) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
                current++
                delay(250)
            } while (true)
        } catch (error: Throwable) {
            diagnostic.fail(error)
            throw error
        }
    }

    suspend fun summary(month: YearMonth? = null): CardHistorySummary = withContext(Dispatchers.IO) {
        val diagnostic = CardDiagnostics.begin(DiagnosticDetail.CARD_HISTORY_SUMMARY, DiagnosticPhase.BUSINESS_SESSION)
        try {
            val active = requireSession()
            val generation = epoch.get()
            diagnostic.phase = DiagnosticPhase.RESPONSE
            val body = get(
                "/berserker-search/statistics/turnover/count?" + query(month, 1, 50), active, diagnostic,
            )
            diagnostic.phase = DiagnosticPhase.PARSE
            val data = CardHistoryProtocol.data(body)
            fun amount(key: String): Long = CardHistoryProtocol.fen(data[key])?.takeIf { it >= 0 }
                ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            val result = CardHistorySummary(amount("income"), amount("expenses"))
            checkCurrent(active, generation)
            result.also { diagnostic.finish() }
        } catch (error: Throwable) {
            diagnostic.fail(error)
            throw error
        }
    }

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
    internal suspend fun <T> withRechargeSession(block: suspend (CardRechargeSession) -> T): T {
        if (!hasSession()) login()
        val active = requireSession()
        val generation = epoch.get()
        val lease = CardRechargeSession(active.owner, active.token, valid = {
            synchronized(stateLock) { session === active && epoch.get() == generation && isCurrent(active.owner) }
        }, expire = {
            synchronized(stateLock) {
                if(session === active && epoch.get() == generation && isCurrent(active.owner)) {
                    session=null
                    epoch.incrementAndGet()
                }
            }
        })
        lease.checkCurrent()
        val result = block(lease)
        lease.checkCurrent()
        return result
    }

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
    private suspend fun get(path: String, active: Session, diagnostic: CardDiagnostics): String {
        val token = active.token
        if (token.isBlank() || token.length > 16384 || token.any { it <= ' ' || it == '\u007f' })
            throw CardHistoryException(CardHistoryFailure.AUTHENTICATION)
        val request = Request.Builder().url(CardHistoryProtocol.BASE + path)
            .header("Accept", "application/json").header("synAccessSource", "h5")
            .header("synjones-auth", "bearer $token").build()
        val prepared = readTransport.prepare(request)
        diagnostic.responseStatus(null)
        try {
            val response = prepared.client.newCall(prepared.request)
                .awaitCardReadResponse(prepared.trace, CARD_HISTORY_RESPONSE_LIMIT_BYTES, diagnostic::responseStatus)
            currentCoroutineContext().ensureActive()
            if (response.code == 401 || response.code == 403) {
                if (session === active) clearSession()
                throw CardHistoryException(CardHistoryFailure.LOGIN_REQUIRED)
            }
            if (response.code in 500..599) throw CardHistoryException(CardHistoryFailure.UPSTREAM)
            if (response.code != 200) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            val text = response.body ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            val code = runCatching {
                (Json.parseToJsonElement(text).jsonObject["code"] as? JsonPrimitive)?.intOrNull
            }.getOrNull()
            if (code == 401 || code == 403) {
                if (session === active) clearSession()
                throw CardHistoryException(CardHistoryFailure.LOGIN_REQUIRED)
            }
            return text
        } catch (known: CardHistoryException) { throw known }
        catch (_: CardHistoryRequestPolicyException) { throw CardHistoryException(CardHistoryFailure.PROTOCOL) }
        catch (_: CardReadBodyTooLargeException) { throw CardHistoryException(CardHistoryFailure.PROTOCOL) }
        catch (_: IOException) { throw CardHistoryException(CardHistoryFailure.NETWORK) }
        finally { prepared.trace?.let { observed -> runCatching { diagnostic.transport(observed.snapshot()) } } }
    }

    companion object {
        private const val VERIFICATION_MAX_AGE_NANOS = 15L * 60 * 1_000_000_000
        private const val CARD_HISTORY_RESPONSE_LIMIT_BYTES = 2 * 1024 * 1024
        private const val MAX_MONTHLY_BATCH_MONTHS = 12
        private const val MONTHLY_REQUEST_DELAY_MS = 200L

        internal fun query(month: YearMonth?, current: Int, size: Int): String {
            require(current > 0 && size in 1..100)
            val fields = linkedMapOf("size" to "$size", "current" to "$current", "synAccessSource" to "h5")
            if (month != null) { fields["timeFrom"] = month.atDay(1).toString(); fields["timeTo"] = month.atEndOfMonth().toString() }
            return fields.entries.joinToString("&") { "${it.key}=${java.net.URLEncoder.encode(it.value, "UTF-8")}" }
        }
    }
}
