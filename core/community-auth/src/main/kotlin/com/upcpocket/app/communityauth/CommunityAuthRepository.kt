package com.upcpocket.app.communityauth

import android.content.Context
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Reference identity is the generation. Never put this snapshot into UI state. */
class CommunitySession internal constructor(val token: String?)

/**
 * Shared singleton session controller for community features (dining reviews and course evals).
 * Completely isolated from school CAS credentials and AccountInvalidator.
 */
class CommunityAuthRepository(
    private val api: CommunityAuthApiClient,
    private val store: CommunityAuthStore,
) {
    constructor(
        context: Context,
        baseUrl: String = COMMUNITY_AUTH_DEFAULT_BASE_URL,
    ) : this(
        api = CommunityAuthApiClient(baseUrl = baseUrl),
        store = CommunityAuthStore(context.applicationContext),
    )

    private val _state = MutableStateFlow(CommunityAuthState())
    val state: StateFlow<CommunityAuthState> = _state.asStateFlow()

    @Volatile
    var session = CommunitySession(null)
        private set
    val currentToken: String? get() = session.token

    private val sessionMutex = Mutex()
    private var authAttempt = 0L
    private val listeners = CopyOnWriteArrayList<(CommunitySession) -> Unit>()

    /** For application-scoped services only. Clear old private state before publishing the new user. */
    fun addSessionListener(listener: (CommunitySession) -> Unit) {
        listeners.add(listener)
    }

    private fun publishSession(saved: CommunitySavedSession?) {
        localLoaded = true
        session = CommunitySession(saved?.token)
        listeners.forEach { it(session) }
        _state.update { it.copy(user = saved?.user, hydrated = true) }
    }

    // Only local commits run under this lock. Finish disk + memory publication together on cancellation.
    private suspend fun <T> commit(block: suspend () -> T): T =
        sessionMutex.withLock { withContext(NonCancellable) { block() } }

    private val hydrateMutex = Mutex()
    private var localLoaded = false
    private var metaFetched = false

    suspend fun hydrate(forceRefreshMeta: Boolean = false) = hydrateMutex.withLock {
        commit {
            if (!localLoaded) publishSession(store.load())
        }
        if (forceRefreshMeta || !metaFetched) {
            refreshMeta()
        }
        if (!currentToken.isNullOrBlank()) {
            refreshMe()
        }
    }

    suspend fun refreshMeta(): CommunityAuthResult<CommunityAuthMeta> {
        return when (val res = api.fetchMeta()) {
            is CommunityAuthResult.Success -> {
                metaFetched = true
                _state.update { it.copy(meta = res.value) }
                res
            }
            is CommunityAuthResult.Failure -> res
        }
    }

    suspend fun refreshMe(): CommunityAuthResult<CommunityUser> {
        return updateUser { api.fetchMe(it) }
    }

    suspend fun sendVerificationCode(
        email: String,
        purpose: CommunityOTPPurpose,
    ): CommunityAuthResult<Unit> {
        val emailErr = validateCommunityEmail(email, _state.value.meta.allowedEmailDomains)
        if (emailErr != null) {
            return CommunityAuthResult.Failure(CommunityAuthError("VALIDATION_FAILED", emailErr))
        }
        val challenge = when (val chRes = api.fetchChallenge()) {
            is CommunityAuthResult.Success -> chRes.value
            is CommunityAuthResult.Failure -> return chRes
        }
        val solution = runCatching {
            solveCommunityPoW(challenge.token, challenge.difficulty)
        }.getOrElse {
            return CommunityAuthResult.Failure(CommunityAuthError("POW_INVALID", "安全验证计算失败，请重试"))
        }
        return api.sendCode(email, purpose, challenge.token, solution)
    }

    suspend fun register(
        email: String,
        code: String,
        nickname: String,
        password: String,
    ): CommunityAuthResult<CommunityUser> {
        return authenticate { api.register(email, code, nickname, password) }
    }

    suspend fun login(
        email: String,
        password: String,
    ): CommunityAuthResult<CommunityUser> {
        return authenticate { api.login(email, password) }
    }

    suspend fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
    ): CommunityAuthResult<Unit> = api.resetPassword(email, code, newPassword)

    suspend fun updateNickname(nickname: String, expected: CommunitySession = session): CommunityAuthResult<CommunityUser> {
        val err = validateCommunityNickname(nickname)
        if (err != null) {
            return CommunityAuthResult.Failure(CommunityAuthError("VALIDATION_FAILED", err))
        }
        return updateUser(expected) { api.updateProfile(it, nickname) }
    }

    private fun sessionChanged() =
        CommunityAuthResult.Failure(CommunityAuthError("SESSION_CHANGED", "账号已切换，请重试"))

    private suspend fun authenticate(
        request: suspend () -> CommunityAuthResult<CommunityAuthResponse>,
    ): CommunityAuthResult<CommunityUser> {
        val (expected, attempt) = sessionMutex.withLock {
            authAttempt++
            session to authAttempt
        }
        val res = request()
        return commit {
            if (session !== expected || attempt != authAttempt) return@commit sessionChanged()
            when (res) {
                is CommunityAuthResult.Success -> {
                    val auth = res.value
                    val saved = CommunitySavedSession(auth.token, auth.expiresAt, auth.user)
                    store.save(saved)
                    publishSession(saved)
                    CommunityAuthResult.Success(auth.user)
                }
                is CommunityAuthResult.Failure -> res
            }
        }
    }

    private suspend fun updateUser(
        expected: CommunitySession = session,
        request: suspend (String) -> CommunityAuthResult<CommunityUser>,
    ): CommunityAuthResult<CommunityUser> {
        if (session !== expected) return sessionChanged()
        val token = expected.token
            ?: return CommunityAuthResult.Failure(CommunityAuthError("AUTH_REQUIRED", "请先登录校园评价账号"))
        val res = request(token)
        return commit {
            if (session !== expected) return@commit sessionChanged()
            when (res) {
                is CommunityAuthResult.Success -> {
                    val existing = store.load()
                    if (existing != null && existing.token == token) {
                        store.save(existing.copy(user = res.value))
                    }
                    _state.update { it.copy(user = res.value) }
                }
                is CommunityAuthResult.Failure -> {
                    if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") {
                        clearSessionLocked()
                    }
                }
            }
            res
        }
    }

    suspend fun logout(expected: CommunitySession = session) {
        onSessionInvalidated(expected)
        // Publishing the new session can dispose the initiating Compose scope.
        expected.token?.let { withContext(NonCancellable) { api.logout(it) } }
    }

    /**
     * Requests server-side fail-closed account deletion (which cascades purge to course-eval).
     * Clears the local session only if deletion succeeds or the token is already invalid.
     */
    suspend fun deleteAccount(password: String, expected: CommunitySession = session): CommunityAuthResult<Unit> {
        if (session !== expected) return sessionChanged()
        val token = expected.token
            ?: return CommunityAuthResult.Failure(CommunityAuthError("AUTH_REQUIRED", "请先登录校园评价账号"))
        if (password.isBlank()) {
            return CommunityAuthResult.Failure(CommunityAuthError("VALIDATION_FAILED", "请输入当前密码以确认注销"))
        }
        val res = api.deleteAccount(token, password)
        return commit {
            if (session !== expected) return@commit sessionChanged()
            if (res is CommunityAuthResult.Success ||
                res is CommunityAuthResult.Failure &&
                (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED")
            ) {
                clearSessionLocked()
            }
            res
        }
    }

    /** An old response must never log out a newer session. */
    suspend fun onSessionInvalidated(expected: CommunitySession) {
        commit {
            if (session === expected) clearSessionLocked()
        }
    }

    private suspend fun clearSessionLocked() {
        store.clear()
        publishSession(null)
    }
}
