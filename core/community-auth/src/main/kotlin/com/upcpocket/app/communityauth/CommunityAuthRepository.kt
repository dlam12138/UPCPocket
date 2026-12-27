package com.upcpocket.app.communityauth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    var currentToken: String? = null
        private set

    private val hydrateMutex = Mutex()
    private var localLoaded = false
    private var metaFetched = false

    suspend fun hydrate(forceRefreshMeta: Boolean = false) = hydrateMutex.withLock {
        if (!localLoaded) {
            localLoaded = true
            val saved = store.load()
            currentToken = saved?.token
            _state.update {
                it.copy(user = saved?.user, hydrated = true)
            }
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
        val token = currentToken
            ?: return CommunityAuthResult.Failure(CommunityAuthError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.fetchMe(token)) {
            is CommunityAuthResult.Success -> {
                val existing = store.load()
                if (existing != null && existing.token == token) {
                    store.save(existing.copy(user = res.value))
                }
                _state.update { it.copy(user = res.value) }
                res
            }
            is CommunityAuthResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") {
                    clearSessionLocally()
                }
                res
            }
        }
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
        return when (val res = api.register(email, code, nickname, password)) {
            is CommunityAuthResult.Success -> {
                persistSession(res.value)
                CommunityAuthResult.Success(res.value.user)
            }
            is CommunityAuthResult.Failure -> res
        }
    }

    suspend fun login(
        email: String,
        password: String,
    ): CommunityAuthResult<CommunityUser> {
        return when (val res = api.login(email, password)) {
            is CommunityAuthResult.Success -> {
                persistSession(res.value)
                CommunityAuthResult.Success(res.value.user)
            }
            is CommunityAuthResult.Failure -> res
        }
    }

    suspend fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
    ): CommunityAuthResult<Unit> = api.resetPassword(email, code, newPassword)

    suspend fun updateNickname(nickname: String): CommunityAuthResult<CommunityUser> {
        val err = validateCommunityNickname(nickname)
        if (err != null) {
            return CommunityAuthResult.Failure(CommunityAuthError("VALIDATION_FAILED", err))
        }
        val token = currentToken
            ?: return CommunityAuthResult.Failure(CommunityAuthError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.updateProfile(token, nickname)) {
            is CommunityAuthResult.Success -> {
                val existing = store.load()
                if (existing != null && existing.token == token) {
                    store.save(existing.copy(user = res.value))
                }
                _state.update { it.copy(user = res.value) }
                res
            }
            is CommunityAuthResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") {
                    clearSessionLocally()
                }
                res
            }
        }
    }

    suspend fun logout() {
        val token = currentToken
        clearSessionLocally()
        if (!token.isNullOrBlank()) {
            api.logout(token)
        }
    }

    /**
     * Requests server-side fail-closed account deletion (which cascades purge to course-eval).
     * Clears the local session only if deletion succeeds or the token is already invalid.
     */
    suspend fun deleteAccount(password: String): CommunityAuthResult<Unit> {
        val token = currentToken
            ?: return CommunityAuthResult.Failure(CommunityAuthError("AUTH_REQUIRED", "请先登录校园评价账号"))
        if (password.isBlank()) {
            return CommunityAuthResult.Failure(CommunityAuthError("VALIDATION_FAILED", "请输入当前密码以确认注销"))
        }
        return when (val res = api.deleteAccount(token, password)) {
            is CommunityAuthResult.Success -> {
                clearSessionLocally()
                res
            }
            is CommunityAuthResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") {
                    clearSessionLocally()
                }
                res
            }
        }
    }

    /** Called by downstream community modules when a server reports AUTH_REQUIRED or USER_BANNED. */
    suspend fun onSessionInvalidated() {
        clearSessionLocally()
    }

    private suspend fun persistSession(auth: CommunityAuthResponse) {
        currentToken = auth.token
        store.save(CommunitySavedSession(auth.token, auth.expiresAt, auth.user))
        _state.update { it.copy(user = auth.user, hydrated = true) }
    }

    private suspend fun clearSessionLocally() {
        currentToken = null
        store.clear()
        _state.update { it.copy(user = null) }
    }
}
