package com.upcpocket.app.dining

import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.communityauth.CommunityAuthState
import com.upcpocket.app.communityauth.CommunitySession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

data class DiningUiState(
    val sessionKey: Any = Any(),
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
    val communityAuth: CommunityAuthRepository,
    private val favoritesStore: DiningFavoritesStore,
    private val catalogCacheStore: DiningCatalogCacheStore,
    private val onEvictImages: (Collection<String>) -> Unit = {},
    private val onClearReviewImages: () -> Unit = {},
) {
    private val _state = MutableStateFlow(DiningUiState())
    val state: StateFlow<DiningUiState> = _state.asStateFlow()
    val authState: StateFlow<CommunityAuthState> = communityAuth.state

    private val activateMutex = Mutex()
    private var localHydrated = false
    private var lastEtag: String = ""

    private val favoritesMutex = Mutex()
    @Volatile private var guestFavorites: Set<String> = emptySet()
    private val activeStallGen = AtomicLong(0L)

    init {
        communityAuth.addSessionListener { session ->
            activeStallGen.incrementAndGet()
            onClearReviewImages()
            _state.update {
                it.copy(
                    sessionKey = Any(),
                    favoriteStallIds = if (session.token == null) guestFavorites else emptySet(),
                    favoritesOnly = false,
                    searchQuery = "",
                    myReviews = emptyList(),
                    myReviewsLoading = false,
                    reviews = emptyList(),
                    reviewsCursor = "",
                    reviewsLoading = false,
                    activeStallId = null,
                    activeDetail = null,
                    detailLoading = false,
                    infoMessage = null,
                )
            }
        }
    }

    private inline fun updateFor(session: CommunitySession, transform: (DiningUiState) -> DiningUiState) {
        _state.update { if (communityAuth.session === session) transform(it) else it }
    }

    suspend fun activate(forceRefresh: Boolean = false) = activateMutex.withLock {
        if (!localHydrated) {
            localHydrated = true
            favoritesMutex.withLock {
                guestFavorites = favoritesStore.load()
                _state.update { if (communityAuth.session.token == null) it.copy(favoriteStallIds = guestFavorites) else it }
            }
            val cachedCatalog = catalogCacheStore.load()
            lastEtag = cachedCatalog?.etag.orEmpty()
            _state.update { s ->
                val snap = cachedCatalog?.snapshot ?: s.catalog
                val resolvedCanteen = snap?.canteens?.firstOrNull { it.id == s.selectedCanteenId }?.id
                    ?: snap?.canteens?.sortedBy { it.sortOrder }?.firstOrNull()?.id
                    ?: s.selectedCanteenId
                val defaultFloor = snap?.floors
                    ?.filter { it.canteenId == resolvedCanteen }
                    ?.sortedBy { it.sortOrder }
                    ?.firstOrNull()?.id
                    ?: snap?.floors?.sortedBy { it.sortOrder }?.firstOrNull()?.id.orEmpty()
                val resolvedFloor = s.selectedFloorId.takeIf { id ->
                    snap?.floors?.any { it.id == id && it.canteenId == resolvedCanteen } == true
                } ?: defaultFloor
                s.copy(
                    catalog = snap,
                    selectedCanteenId = resolvedCanteen,
                    selectedFloorId = resolvedFloor,
                    isUsingCachedCatalog = cachedCatalog != null,
                )
            }
        }

        if (forceRefresh) {
            onClearReviewImages()
        }
        if (forceRefresh || _state.value.catalog == null || _state.value.isUsingCachedCatalog) {
            refreshCatalogInternal()
        }
        refreshMetaInternal()
        communityAuth.hydrate(forceRefreshMeta = forceRefresh)
        refreshFavoritesIfSignedIn()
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
                    val canteenId = s.selectedCanteenId.takeIf { id -> res.snapshot.canteens.any { it.id == id } }
                        ?: res.snapshot.canteens.sortedBy { it.sortOrder }.firstOrNull()?.id
                        ?: s.selectedCanteenId
                    val floorId = s.selectedFloorId.takeIf { id ->
                        res.snapshot.floors.any { it.id == id && it.canteenId == canteenId }
                    }
                        ?: res.snapshot.floors.filter { it.canteenId == canteenId }.sortedBy { it.sortOrder }.firstOrNull()?.id
                        ?: res.snapshot.floors.sortedBy { it.sortOrder }.firstOrNull()?.id.orEmpty()
                    s.copy(
                        loadingCatalog = false,
                        catalog = res.snapshot,
                        selectedCanteenId = canteenId,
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

    suspend fun onAuthSuccessRefresh() {
        val session = communityAuth.session
        refreshFavoritesIfSignedIn()
        val stallId = _state.value.activeStallId ?: return
        val gen = activeStallGen.incrementAndGet()
        loadReviews(session, stallId, _state.value.reviewSort, reset = true, expectedGen = gen)
    }

    private suspend fun refreshFavoritesIfSignedIn() {
        val session = communityAuth.session
        val token = session.token ?: return
        favoritesMutex.withLock {
            if (session !== communityAuth.session) return
            when (val res = api.listFavorites(token)) {
                is DiningResult.Success -> updateFor(session) { it.copy(favoriteStallIds = res.value.stallIds.toSet()) }
                is DiningResult.Failure -> handleAuthFailure(session, res.error)
            }
        }
    }

    fun selectCanteen(canteenId: String) {
        activeStallGen.incrementAndGet()
        _state.update { s ->
            val firstFloor = s.catalog?.floors
                ?.filter { it.canteenId == canteenId }
                ?.sortedBy { it.sortOrder }
                ?.firstOrNull()?.id.orEmpty()
            s.copy(
                selectedCanteenId = canteenId,
                selectedFloorId = firstFloor,
                activeStallId = null,
                activeDetail = null,
                detailLoading = false,
                reviews = emptyList(),
                reviewsCursor = "",
                reviewsLoading = false,
            )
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

    suspend fun toggleFavorite(stallId: String, session: CommunitySession = communityAuth.session) {
        favoritesMutex.withLock {
            if (session !== communityAuth.session) return
            val token = session.token
            val current = if (token == null) guestFavorites else _state.value.favoriteStallIds
            val nextFav = stallId !in current
            val updated = if (nextFav) current + stallId else current - stallId
            if (token == null) {
                favoritesStore.save(updated)
                guestFavorites = updated
                _state.update { if (communityAuth.session.token == null) it.copy(favoriteStallIds = updated) else it }
            } else {
                when (val res = api.setFavorite(token, stallId, nextFav)) {
                    is DiningResult.Success -> updateFor(session) { it.copy(favoriteStallIds = updated) }
                    is DiningResult.Failure -> {
                        handleAuthFailure(session, res.error)
                        updateFor(session) { it.copy(infoMessage = res.error.message) }
                    }
                }
            }
        }
    }

    suspend fun openStall(stallId: String) {
        val session = communityAuth.session
        val gen = activeStallGen.incrementAndGet()
        updateFor(session) {
            if (activeStallGen.get() != gen) return@updateFor it
            it.copy(
                activeStallId = stallId,
                activeDetail = null,
                detailLoading = true,
                reviews = emptyList(),
                reviewsCursor = "",
                reviewsLoading = true,
            )
        }
        when (val res = api.fetchStallDetail(stallId)) {
            is DiningResult.Success -> updateFor(session) {
                if (activeStallGen.get() == gen && it.activeStallId == stallId) {
                    it.copy(activeDetail = res.value, detailLoading = false)
                } else it
            }
            is DiningResult.Failure -> updateFor(session) {
                if (activeStallGen.get() == gen && it.activeStallId == stallId) {
                    it.copy(detailLoading = false, infoMessage = res.error.message)
                } else it
            }
        }
        if (activeStallGen.get() != gen) return
        loadReviews(session, stallId, _state.value.reviewSort, reset = true, expectedGen = gen)
    }

    fun closeStall() {
        activeStallGen.incrementAndGet()
        _state.update {
            it.copy(
                activeStallId = null,
                activeDetail = null,
                detailLoading = false,
                reviews = emptyList(),
                reviewsCursor = "",
                reviewsLoading = false,
            )
        }
    }

    suspend fun switchReviewSort(sort: DiningReviewSort) {
        val session = communityAuth.session
        val stallId = _state.value.activeStallId ?: return
        val gen = activeStallGen.incrementAndGet()
        updateFor(session) {
            if (activeStallGen.get() == gen && it.activeStallId == stallId) {
                it.copy(reviewSort = sort)
            } else it
        }
        loadReviews(session, stallId, sort, reset = true, expectedGen = gen)
    }

    suspend fun loadMoreReviews() {
        val session = communityAuth.session
        val stallId = _state.value.activeStallId ?: return
        val cursor = _state.value.reviewsCursor
        val gen = activeStallGen.get()
        if (cursor.isBlank() || _state.value.reviewsLoading) return
        loadReviews(session, stallId, _state.value.reviewSort, reset = false, cursor = cursor, expectedGen = gen)
    }

    private suspend fun loadReviews(
        session: CommunitySession,
        stallId: String,
        sort: DiningReviewSort,
        reset: Boolean,
        cursor: String = "",
        expectedGen: Long = activeStallGen.get(),
    ) {
        if (session !== communityAuth.session || activeStallGen.get() != expectedGen) return
        updateFor(session) {
            if (activeStallGen.get() == expectedGen && it.activeStallId == stallId) {
                it.copy(reviewsLoading = true)
            } else it
        }
        when (val res = api.listStallReviews(stallId, sort, cursor = cursor, bearerToken = session.token)) {
            is DiningResult.Success -> updateFor(session) { s ->
                if (activeStallGen.get() != expectedGen || s.activeStallId != stallId) return@updateFor s
                val merged = if (reset) res.value.items else (s.reviews + res.value.items).distinctBy { it.id }
                s.copy(reviews = merged, reviewsCursor = res.value.nextCursor, reviewsLoading = false)
            }
            is DiningResult.Failure -> updateFor(session) { s ->
                if (activeStallGen.get() != expectedGen || s.activeStallId != stallId) return@updateFor s
                s.copy(reviewsLoading = false, infoMessage = res.error.message)
            }
        }
    }

    suspend fun submitReview(
        stallId: String,
        editingReviewId: String?,
        draft: DiningReviewDraft,
        images: List<DiningUploadImage>,
        session: CommunitySession = communityAuth.session,
    ): DiningResult<DiningReviewWriteResponse> {
        if (session !== communityAuth.session) return DiningResult.Failure(DiningError("SESSION_CHANGED", "账号已切换"))
        val token = session.token ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录校园评价账号"))
        val (errMsg, spent) = validateReviewDraft(draft, _state.value.meta.maxImages, images.size)
        if (errMsg != null) return DiningResult.Failure(DiningError("VALIDATION_FAILED", errMsg))
        val droppedImageUrls = if (editingReviewId != null) {
            val prev = _state.value.reviews.firstOrNull { it.id == editingReviewId }
                ?: _state.value.myReviews.firstOrNull { it.id == editingReviewId }
            val kept = draft.keepImageIds.toSet()
            prev?.images.orEmpty()
                .filterNot { it.id in kept }
                .flatMap { listOf(it.thumbUrl, it.fullUrl) }
                .filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        val res = if (editingReviewId == null) {
            api.createReview(token, stallId, draft, spent, images)
        } else {
            api.updateReview(token, editingReviewId, draft, spent, images)
        }
        return when (res) {
            is DiningResult.Success -> {
                if (droppedImageUrls.isNotEmpty()) {
                    onEvictImages(droppedImageUrls)
                }
                applyStallSummary(session, res.value.stallSummary)
                if (_state.value.activeStallId == stallId) {
                    val gen = activeStallGen.get()
                    loadReviews(session, stallId, _state.value.reviewSort, reset = true, expectedGen = gen)
                    when (val d = api.fetchStallDetail(stallId)) {
                        is DiningResult.Success -> updateFor(session) {
                            if (activeStallGen.get() == gen && it.activeStallId == stallId) {
                                it.copy(activeDetail = d.value)
                            } else it
                        }
                        is DiningResult.Failure -> Unit
                    }
                }
                updateFor(session) { it.copy(infoMessage = res.value.message.ifBlank { "评价已提交" }) }
                res
            }
            is DiningResult.Failure -> {
                handleAuthFailure(session, res.error)
                res
            }
        }
    }

    suspend fun deleteReview(reviewId: String, stallId: String, session: CommunitySession = communityAuth.session): DiningResult<Unit> {
        if (session !== communityAuth.session) return DiningResult.Failure(DiningError("SESSION_CHANGED", "账号已切换"))
        val token = session.token ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录"))
        val imageUrls = collectReviewImageUrls(reviewId)
        return when (val res = api.deleteReview(token, reviewId)) {
            is DiningResult.Success -> {
                if (imageUrls.isNotEmpty()) onEvictImages(imageUrls) else onClearReviewImages()
                applyStallSummary(session, res.value.stallSummary)
                updateFor(session) { s ->
                    s.copy(
                        reviews = s.reviews.filterNot { it.id == reviewId },
                        myReviews = s.myReviews.filterNot { it.id == reviewId },
                        infoMessage = "评价已删除",
                    )
                }
                if (_state.value.activeStallId == stallId) {
                    val gen = activeStallGen.get()
                    when (val d = api.fetchStallDetail(stallId)) {
                        is DiningResult.Success -> updateFor(session) {
                            if (activeStallGen.get() == gen && it.activeStallId == stallId) {
                                it.copy(activeDetail = d.value)
                            } else it
                        }
                        is DiningResult.Failure -> Unit
                    }
                }
                DiningResult.Success(Unit)
            }
            is DiningResult.Failure -> {
                handleAuthFailure(session, res.error)
                res
            }
        }
    }

    suspend fun loadMyReviews() {
        val session = communityAuth.session
        val token = session.token ?: return
        updateFor(session) { it.copy(myReviewsLoading = true) }
        when (val res = api.listMyReviews(token)) {
            is DiningResult.Success -> updateFor(session) { it.copy(myReviews = res.value.items, myReviewsLoading = false) }
            is DiningResult.Failure -> {
                handleAuthFailure(session, res.error)
                updateFor(session) { it.copy(myReviewsLoading = false, infoMessage = res.error.message) }
            }
        }
    }

    suspend fun toggleLike(reviewId: String, currentlyLiked: Boolean, session: CommunitySession = communityAuth.session): DiningResult<DiningLikeResponse> {
        if (session !== communityAuth.session) return DiningResult.Failure(DiningError("SESSION_CHANGED", "账号已切换"))
        val token = session.token ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.setReviewLike(token, reviewId, !currentlyLiked)) {
            is DiningResult.Success -> {
                updateFor(session) { s ->
                    s.copy(
                        reviews = s.reviews.map { r ->
                            if (r.id == reviewId) r.copy(likedByMe = res.value.liked, likeCount = res.value.likeCount) else r
                        },
                    )
                }
                res
            }
            is DiningResult.Failure -> {
                handleAuthFailure(session, res.error)
                res
            }
        }
    }

    suspend fun reportReview(reviewId: String, reason: DiningReportReason, note: String, session: CommunitySession = communityAuth.session): DiningResult<DiningReportResponse> {
        if (session !== communityAuth.session) return DiningResult.Failure(DiningError("SESSION_CHANGED", "账号已切换"))
        val token = session.token ?: return DiningResult.Failure(DiningError("AUTH_REQUIRED", "请先登录校园评价账号"))
        val imageUrls = collectReviewImageUrls(reviewId)
        return when (val res = api.reportReview(token, reviewId, reason, note)) {
            is DiningResult.Success -> {
                if (res.value.folded) {
                    if (imageUrls.isNotEmpty()) onEvictImages(imageUrls) else onClearReviewImages()
                    updateFor(session) { s ->
                        s.copy(
                            reviews = s.reviews.filterNot { it.id == reviewId },
                            infoMessage = "感谢反馈，该评价已折叠待管理员复核",
                        )
                    }
                    _state.value.activeStallId?.let { stallId ->
                        val gen = activeStallGen.get()
                        when (val d = api.fetchStallDetail(stallId)) {
                            is DiningResult.Success -> {
                                updateFor(session) {
                                    if (activeStallGen.get() == gen && it.activeStallId == stallId) {
                                        it.copy(activeDetail = d.value)
                                    } else it
                                }
                                applyStallSummary(
                                    session,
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
                handleAuthFailure(session, res.error)
                res
            }
        }
    }

    private fun applyStallSummary(session: CommunitySession, summary: DiningStallSummary) {
        updateFor(session) { s ->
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

    private fun collectReviewImageUrls(reviewId: String): List<String> {
        val snap = _state.value
        val matched = (snap.reviews + snap.myReviews).filter { it.id == reviewId }
        return matched.flatMap { rev ->
            rev.images.flatMap { listOf(it.thumbUrl, it.fullUrl) }
        }.filter { it.isNotBlank() }.distinct()
    }

    private suspend fun handleAuthFailure(session: CommunitySession, error: DiningError) {
        if (error.code == "AUTH_REQUIRED" || error.code == "USER_BANNED") {
            communityAuth.onSessionInvalidated(session)
        }
    }
}
