package com.upcpocket.app.dining

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DiningUiState(
    val loadingCatalog: Boolean = false,
    val catalog: DiningCatalogSnapshot? = null,
    val meta: DiningMeta = DiningMeta(),
    val selectedCanteenId: String = "zhushan",
    val selectedFloorId: String = "",
    val viewMode: DiningViewMode = DiningViewMode.FLOOR_PLAN,
    val selectedCategory: String? = null,
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val favoriteStallIds: Set<String> = emptySet(),
    val sessionUser: DiningUser? = null,
    val errorMessage: String? = null,
    val isUsingCachedCatalog: Boolean = false,
    val infoMessage: String? = null,
    val activeStallId: String? = null,
    val activeDetail: DiningStallDetail? = null,
    val detailLoading: Boolean = false,
    val reviewSort: DiningReviewSort = DiningReviewSort.LATEST,
    val reviews: List<DiningReview> = emptyList(),
    val reviewsCursor: String = "",
    val reviewsLoading: Boolean = false,
    val myReviews: List<DiningReview> = emptyList(),
    val myReviewsLoading: Boolean = false,
)

/**
 * Stateful dining feature controller. Zero network calls happen during construction;
 * callers invoke [activate] only when LocalPluginPageActive is true.
 */
class DiningService(
    private val api: DiningApiClient,
    private val sessionStore: DiningSessionStore,
    private val favoritesStore: DiningFavoritesStore,
    private val catalogCacheStore: DiningCatalogCacheStore,
) {
    private val _state = MutableStateFlow(DiningUiState())
    val state: StateFlow<DiningUiState> = _state.asStateFlow()

    private val activateMutex = Mutex()
    private var localHydrated = false
    private var lastEtag: String = ""
    private var currentToken: String? = null

    suspend fun activate(forceRefresh: Boolean = false) = activateMutex.withLock {
        if (!localHydrated) {
            localHydrated = true
            val savedFavs = favoritesStore.load()
            val savedSession = sessionStore.load()
            val cachedCatalog = catalogCacheStore.load()
            currentToken = savedSession?.token
            lastEtag = cachedCatalog?.etag.orEmpty()
            _state.update { s ->
                val defaultFloor = cachedCatalog?.snapshot?.floors
                    ?.firstOrNull { it.canteenId == s.selectedCanteenId }?.id
                    ?: cachedCatalog?.snapshot?.floors?.firstOrNull()?.id.orEmpty()
                s.copy(
                    favoriteStallIds = savedFavs,
                    sessionUser = savedSession?.user,
                    catalog = cachedCatalog?.snapshot ?: s.catalog,
                    selectedFloorId = s.selectedFloorId.ifBlank { defaultFloor },
                    isUsingCachedCatalog = cachedCatalog != null,
                )
            }
        }

        if (forceRefresh || _state.value.catalog == null || _state.value.isUsingCachedCatalog) {
            refreshCatalogInternal()
        }
        refreshMetaInternal()
        if (!currentToken.isNullOrBlank()) {
            refreshSessionAndFavorites()
        }
    }

    suspend fun refreshCatalog() {
        refreshCatalogInternal()
    }

    private suspend fun refreshCatalogInternal() {
        _state.update { it.copy(loadingCatalog = true, errorMessage = null) }
        val etagToSend = if (_state.value.catalog != null) lastEtag.ifBlank { null } else null
        when (val res = api.fetchCatalog(etagToSend)) {
            is DiningCatalogResult.Updated -> {
                lastEtag = res.etag
                catalogCacheStore.save(
                    DiningCatalogCacheEntry(
                        etag = res.etag,
                        snapshot = res.snapshot,
                        cachedAtMs = System.currentTimeMillis(),
                    ),
                )
                _state.update { s ->
                    val floorId = s.selectedFloorId.takeIf { id -> res.snapshot.floors.any { it.id == id } }
                        ?: res.snapshot.floors.firstOrNull { it.canteenId == s.selectedCanteenId }?.id
                        ?: res.snapshot.floors.firstOrNull()?.id.orEmpty()
                    s.copy(
                        loadingCatalog = false,
                        catalog = res.snapshot,
                        selectedFloorId = floorId,
                        isUsingCachedCatalog = false,
                        errorMessage = null,
                    )
                }
            }
            DiningCatalogResult.NotModified -> {
                _state.update { it.copy(loadingCatalog = false, isUsingCachedCatalog = false, errorMessage = null) }
            }
            is DiningCatalogResult.Failure -> {
                _state.update { s ->
                    s.copy(
                        loadingCatalog = false,
                        isUsingCachedCatalog = s.catalog != null,
                        errorMessage = res.error.message,
                    )
                }
            }
        }
    }

    private suspend fun refreshMetaInternal() {
        when (val res = api.fetchMeta()) {
            is DiningResult.Success -> _state.update { it.copy(meta = res.value) }
            is DiningResult.Failure -> Unit
        }
    }

    private suspend fun refreshSessionAndFavorites() {
        val token = currentToken ?: return
        when (val meRes = api.fetchMe(token)) {
            is DiningResult.Success -> _state.update { it.copy(sessionUser = meRes.value) }
            is DiningResult.Failure -> {
                if (meRes.error.code == "AUTH_REQUIRED" || meRes.error.code == "USER_BANNED") {
                    clearSessionLocally()
                    return
                }
            }
        }
        when (val favRes = api.listFavorites(token)) {
            is DiningResult.Success -> {
                val localOnly = _state.value.favoriteStallIds - favRes.value.stallIds.toSet()
                for (id in localOnly) {
                    api.setFavorite(token, id, true)
                }
                val merged = favRes.value.stallIds.toSet() + localOnly
                favoritesStore.save(merged)
                _state.update { it.copy(favoriteStallIds = merged) }
            }
            is DiningResult.Failure -> Unit
        }
    }

    fun selectFloor(floorId: String) {
        _state.update { it.copy(selectedFloorId = floorId) }
    }

    fun selectViewMode(mode: DiningViewMode) {
        _state.update { it.copy(viewMode = mode) }
    }

    fun selectCategory(category: String?) {
        _state.update { it.copy(selectedCategory = category) }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun toggleFavoritesOnly() {
        _state.update { it.copy(favoritesOnly = !it.favoritesOnly) }
    }

    fun clearMessages() {
        _state.update { it.copy(infoMessage = null, errorMessage = null) }
    }

    suspend fun toggleFavorite(stallId: String) {
        val nextFav = stallId !in _state.value.favoriteStallIds
        val updated = if (nextFav) _state.value.favoriteStallIds + stallId else _state.value.favoriteStallIds - stallId
        _state.update { it.copy(favoriteStallIds = updated) }
        favoritesStore.save(updated)
        val token = currentToken ?: return
        when (val res = api.setFavorite(token, stallId, nextFav)) {
            is DiningResult.Success -> Unit
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") {
                    clearSessionLocally()
                }
            }
        }
    }

    suspend fun openStall(stallId: String) {
        _state.update {
            it.copy(
                activeStallId = stallId,
                activeDetail = null,
                detailLoading = true,
                reviews = emptyList(),
                reviewsCursor = "",
            )
        }
        when (val res = api.fetchStallDetail(stallId)) {
            is DiningResult.Success -> _state.update { it.copy(activeDetail = res.value, detailLoading = false) }
            is DiningResult.Failure -> _state.update { it.copy(detailLoading = false, infoMessage = res.error.message) }
        }
        loadReviews(stallId, _state.value.reviewSort, reset = true)
    }

    fun closeStall() {
        _state.update { it.copy(activeStallId = null, activeDetail = null, reviews = emptyList(), reviewsCursor = "") }
    }

    suspend fun switchReviewSort(sort: DiningReviewSort) {
        val stallId = _state.value.activeStallId ?: return
        _state.update { it.copy(reviewSort = sort) }
        loadReviews(stallId, sort, reset = true)
    }

    suspend fun loadMoreReviews() {
        val stallId = _state.value.activeStallId ?: return
        val cursor = _state.value.reviewsCursor
        if (cursor.isBlank() || _state.value.reviewsLoading) return
        loadReviews(stallId, _state.value.reviewSort, reset = false, cursor = cursor)
    }

    private suspend fun loadReviews(stallId: String, sort: DiningReviewSort, reset: Boolean, cursor: String = "") {
        _state.update { it.copy(reviewsLoading = true) }
        when (val res = api.listStallReviews(stallId, sort, cursor = cursor, bearerToken = currentToken)) {
            is DiningResult.Success -> _state.update { s ->
                val merged = if (reset) res.value.items else (s.reviews + res.value.items).distinctBy { it.id }
                s.copy(reviews = merged, reviewsCursor = res.value.nextCursor, reviewsLoading = false)
            }
            is DiningResult.Failure -> _state.update { it.copy(reviewsLoading = false, infoMessage = res.error.message) }
        }
    }

    suspend fun sendVerificationCode(email: String, purpose: DiningOTPPurpose): DiningResult<Unit> {
        val emailErr = validateSchoolEmail(email, _state.value.meta.allowedEmailDomains)
        if (emailErr != null) return DiningResult.Failure(DiningError("VALIDATION_FAILED", emailErr))
        val challenge = when (val chRes = api.fetchChallenge()) {
            is DiningResult.Success -> chRes.value
            is DiningResult.Failure -> return chRes
        }
        val solution = runCatching { solveDiningPoW(challenge.token, challenge.difficulty) }
            .getOrElse { return DiningResult.Failure(DiningError("POW_INVALID", "安全验证计算失败，请重试")) }
        return api.sendCode(email, purpose, challenge.token, solution)
    }

    suspend fun register(email: String, code: String, nickname: String, password: String): DiningResult<DiningUser> {
        return when (val res = api.register(email, code, nickname, password)) {
            is DiningResult.Success -> {
                saveSession(res.value)
                refreshSessionAndFavorites()
                DiningResult.Success(res.value.user)
            }
            is DiningResult.Failure -> res
        }
    }

    suspend fun login(email: String, password: String): DiningResult<DiningUser> {
        return when (val res = api.login(email, password)) {
            is DiningResult.Success -> {
                saveSession(res.value)
                refreshSessionAndFavorites()
                _state.value.activeStallId?.let { loadReviews(it, _state.value.reviewSort, reset = true) }
                DiningResult.Success(res.value.user)
            }
            is DiningResult.Failure -> res
        }
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String): DiningResult<Unit> =
        api.resetPassword(email, code, newPassword)

    suspend fun updateNickname(nickname: String): DiningResult<DiningUser> {
        val token = currentToken ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录"))
        return when (val res = api.updateProfile(token, nickname)) {
            is DiningResult.Success -> {
                val existing = sessionStore.load()
                if (existing != null) sessionStore.save(existing.copy(user = res.value))
                _state.update { it.copy(sessionUser = res.value) }
                res
            }
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") clearSessionLocally()
                res
            }
        }
    }

    suspend fun logout() {
        val token = currentToken
        clearSessionLocally()
        if (!token.isNullOrBlank()) api.logout(token)
        _state.value.activeStallId?.let { loadReviews(it, _state.value.reviewSort, reset = true) }
    }

    suspend fun submitReview(
        stallId: String,
        editingReviewId: String?,
        draft: DiningReviewDraft,
        images: List<DiningUploadImage>,
    ): DiningResult<DiningReviewWriteResponse> {
        val token = currentToken ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录校园评价账号"))
        val (errMsg, spent) = validateReviewDraft(draft, _state.value.meta.maxImages, images.size)
        if (errMsg != null) return DiningResult.Failure(DiningError("VALIDATION_FAILED", errMsg))
        val res = if (editingReviewId == null) {
            api.createReview(token, stallId, draft, spent, images)
        } else {
            api.updateReview(token, editingReviewId, draft, spent, images)
        }
        return when (res) {
            is DiningResult.Success -> {
                applyStallSummary(res.value.stallSummary)
                if (_state.value.activeStallId == stallId) {
                    loadReviews(stallId, _state.value.reviewSort, reset = true)
                    when (val d = api.fetchStallDetail(stallId)) {
                        is DiningResult.Success -> _state.update { it.copy(activeDetail = d.value) }
                        is DiningResult.Failure -> Unit
                    }
                }
                _state.update { it.copy(infoMessage = res.value.message.ifBlank { "评价已提交" }) }
                res
            }
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") clearSessionLocally()
                res
            }
        }
    }

    suspend fun deleteReview(reviewId: String, stallId: String): DiningResult<Unit> {
        val token = currentToken ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录"))
        return when (val res = api.deleteReview(token, reviewId)) {
            is DiningResult.Success -> {
                applyStallSummary(res.value.stallSummary)
                _state.update { s ->
                    s.copy(
                        reviews = s.reviews.filterNot { it.id == reviewId },
                        myReviews = s.myReviews.filterNot { it.id == reviewId },
                        infoMessage = "评价已删除",
                    )
                }
                if (_state.value.activeStallId == stallId) {
                    when (val d = api.fetchStallDetail(stallId)) {
                        is DiningResult.Success -> _state.update { it.copy(activeDetail = d.value) }
                        is DiningResult.Failure -> Unit
                    }
                }
                DiningResult.Success(Unit)
            }
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") clearSessionLocally()
                res
            }
        }
    }

    suspend fun loadMyReviews() {
        val token = currentToken ?: return
        _state.update { it.copy(myReviewsLoading = true) }
        when (val res = api.listMyReviews(token)) {
            is DiningResult.Success -> _state.update { it.copy(myReviews = res.value.items, myReviewsLoading = false) }
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") clearSessionLocally()
                _state.update { it.copy(myReviewsLoading = false, infoMessage = res.error.message) }
            }
        }
    }

    suspend fun toggleLike(reviewId: String, currentlyLiked: Boolean): DiningResult<DiningLikeResponse> {
        val token = currentToken ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.setReviewLike(token, reviewId, !currentlyLiked)) {
            is DiningResult.Success -> {
                _state.update { s ->
                    s.copy(
                        reviews = s.reviews.map { r ->
                            if (r.id == reviewId) r.copy(likedByMe = res.value.liked, likeCount = res.value.likeCount) else r
                        },
                    )
                }
                res
            }
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") clearSessionLocally()
                res
            }
        }
    }

    suspend fun reportReview(reviewId: String, reason: DiningReportReason, note: String): DiningResult<DiningReportResponse> {
        val token = currentToken ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.reportReview(token, reviewId, reason, note)) {
            is DiningResult.Success -> {
                if (res.value.folded) {
                    _state.update { s ->
                        s.copy(
                            reviews = s.reviews.filterNot { it.id == reviewId },
                            infoMessage = "感谢反馈，该评价已折叠待管理员复核",
                        )
                    }
                    _state.value.activeStallId?.let { stallId ->
                        when (val d = api.fetchStallDetail(stallId)) {
                            is DiningResult.Success -> {
                                _state.update { it.copy(activeDetail = d.value) }
                                applyStallSummary(
                                    DiningStallSummary(
                                        id = d.value.id,
                                        avgScore = d.value.avgScore,
                                        avgTaste = d.value.avgTaste,
                                        avgValue = d.value.avgValue,
                                        avgSpeed = d.value.avgSpeed,
                                        reviewCount = d.value.reviewCount,
                                    ),
                                )
                            }
                            is DiningResult.Failure -> Unit
                        }
                    }
                }
                res
            }
            is DiningResult.Failure -> {
                if (res.error.code == "AUTH_REQUIRED" || res.error.code == "USER_BANNED") clearSessionLocally()
                res
            }
        }
    }

    private fun applyStallSummary(summary: DiningStallSummary) {
        _state.update { s ->
            val updatedCat = s.catalog?.let { cat ->
                cat.copy(
                    stalls = cat.stalls.map { st ->
                        if (st.id == summary.id) {
                            st.copy(
                                avgScore = summary.avgScore,
                                avgTaste = summary.avgTaste,
                                avgValue = summary.avgValue,
                                avgSpeed = summary.avgSpeed,
                                reviewCount = summary.reviewCount,
                                updatedAt = summary.updatedAt,
                            )
                        } else st
                    },
                )
            }
            s.copy(catalog = updatedCat)
        }
    }

    private suspend fun saveSession(auth: DiningAuthResponse) {
        currentToken = auth.token
        sessionStore.save(DiningSavedSession(auth.token, auth.expiresAt, auth.user))
        _state.update { it.copy(sessionUser = auth.user) }
    }

    private suspend fun clearSessionLocally() {
        currentToken = null
        sessionStore.clear()
        _state.update { it.copy(sessionUser = null, myReviews = emptyList()) }
    }
}
