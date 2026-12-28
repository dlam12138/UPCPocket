package com.upcpocket.app.lostfound

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant

enum class LostFoundFeedState {
    IDLE,
    LOADING,
    READY,
    ERROR,
}

data class LostFoundUiState(
    val opened: Boolean = false,
    val showMyPosts: Boolean = false,
    val selectedType: LostFoundPostType? = null,
    val selectedCampus: LostFoundCampus? = null,
    val selectedCategory: LostFoundCategory? = null,
    val searchQuery: String = "",
    val meta: LostFoundMeta = LostFoundMeta(),
    val metaLoaded: Boolean = false,
    val feedState: LostFoundFeedState = LostFoundFeedState.IDLE,
    val feedError: String? = null,
    val items: List<LostFoundPostSummary> = emptyList(),
    val nextCursor: String = "",
    val loadingMore: Boolean = false,
    val refreshing: Boolean = false,
    val myPosts: List<LostFoundMyPostRecord> = emptyList(),
    val syncingMyPosts: Boolean = false,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val selectedDetail: LostFoundPostDetail? = null,
    val selectedDetailPostId: String? = null,
    val submittingPost: Boolean = false,
    val submittingReport: Boolean = false,
    val mutatingMyPostId: String? = null,
    val defaultPublishCampus: LostFoundCampus = LostFoundCampus.TANGDAOWAN,
)

/**
 * Coordinates on-demand network fetches, filters, PoW submissions, and local manageToken sync.
 * Performs zero I/O or network calls during construction.
 */
class LostFoundService(
    private val api: LostFoundApiClient,
    private val localStore: LostFoundLocalStore,
    private val initialCampus: suspend () -> LostFoundCampus? = { null },
    private val nowEpochSec: () -> Long = { Instant.now().epochSecond },
    private val onEvictImages: (Collection<String>) -> Unit = {},
    private val onClearImageCache: () -> Unit = {},
) {
    private val _state = MutableStateFlow(LostFoundUiState())
    val state: StateFlow<LostFoundUiState> = _state.asStateFlow()

    suspend fun openIfNeeded() {
        if (_state.value.opened) return
        val preferred = runCatching { initialCampus() }.getOrNull()
        val now = nowEpochSec()
        val local = localStore.loadActive(now)
        _state.update {
            it.copy(
                opened = true,
                selectedCampus = preferred,
                defaultPublishCampus = preferred ?: LostFoundCampus.TANGDAOWAN,
                myPosts = local,
                feedState = LostFoundFeedState.LOADING,
                feedError = null,
            )
        }
        refreshAllInternal(isPullRefresh = false)
    }

    suspend fun refresh() {
        onClearImageCache()
        _state.update { it.copy(refreshing = true, feedError = null) }
        refreshAllInternal(isPullRefresh = true)
    }

    private suspend fun refreshAllInternal(isPullRefresh: Boolean) {
        val metaRes = api.fetchMeta()
        val nextMeta = (metaRes as? LostFoundResult.Success)?.value
        if (nextMeta != null) {
            _state.update { it.copy(meta = nextMeta, metaLoaded = true) }
        }
        loadFirstPage(keepExistingOnError = isPullRefresh)
        if (_state.value.showMyPosts) {
            syncMyPostsInternal()
        }
        _state.update { it.copy(refreshing = false) }
    }

    suspend fun setShowMyPosts(show: Boolean) {
        _state.update { it.copy(showMyPosts = show) }
        if (show) {
            syncMyPostsInternal()
        }
    }

    suspend fun setTypeFilter(type: LostFoundPostType?) {
        if (_state.value.selectedType == type) return
        _state.update { it.copy(selectedType = type, feedState = LostFoundFeedState.LOADING, feedError = null) }
        loadFirstPage(keepExistingOnError = false)
    }

    suspend fun setCampusFilter(campus: LostFoundCampus?) {
        if (_state.value.selectedCampus == campus) return
        _state.update {
            it.copy(
                selectedCampus = campus,
                defaultPublishCampus = campus ?: it.defaultPublishCampus,
                feedState = LostFoundFeedState.LOADING,
                feedError = null,
            )
        }
        loadFirstPage(keepExistingOnError = false)
    }

    suspend fun setCategoryFilter(category: LostFoundCategory?) {
        if (_state.value.selectedCategory == category) return
        _state.update { it.copy(selectedCategory = category, feedState = LostFoundFeedState.LOADING, feedError = null) }
        loadFirstPage(keepExistingOnError = false)
    }

    suspend fun applySearchQuery(query: String) {
        val trimmed = query.trim().take(32)
        if (_state.value.searchQuery == trimmed) return
        _state.update { it.copy(searchQuery = trimmed, feedState = LostFoundFeedState.LOADING, feedError = null) }
        loadFirstPage(keepExistingOnError = false)
    }

    suspend fun loadMore() {
        val cur = _state.value
        if (cur.loadingMore || cur.nextCursor.isBlank() || cur.feedState != LostFoundFeedState.READY) return
        _state.update { it.copy(loadingMore = true) }
        when (
            val res = api.listPosts(
                type = cur.selectedType,
                campus = cur.selectedCampus,
                category = cur.selectedCategory,
                query = cur.searchQuery,
                cursor = cur.nextCursor,
            )
        ) {
            is LostFoundResult.Success -> _state.update {
                val existingIds = it.items.mapTo(HashSet()) { item -> item.id }
                val merged = it.items + res.value.items.filterNot { item -> item.id in existingIds }
                it.copy(items = merged, nextCursor = res.value.nextCursor, loadingMore = false)
            }
            is LostFoundResult.Failure -> _state.update {
                it.copy(loadingMore = false, feedError = res.message)
            }
        }
    }

    suspend fun openDetail(postId: String) {
        _state.update {
            it.copy(
                selectedDetailPostId = postId,
                selectedDetail = null,
                detailLoading = true,
                detailError = null,
            )
        }
        when (val res = api.getPostDetail(postId)) {
            is LostFoundResult.Success -> _state.update { cur ->
                if (cur.selectedDetailPostId == postId) {
                    cur.copy(selectedDetail = res.value, detailLoading = false, detailError = null)
                } else {
                    cur
                }
            }
            is LostFoundResult.Failure -> _state.update { cur ->
                if (cur.selectedDetailPostId == postId) {
                    cur.copy(detailLoading = false, detailError = res.message)
                } else {
                    cur
                }
            }
        }
    }

    fun closeDetail() {
        _state.update {
            it.copy(
                selectedDetailPostId = null,
                selectedDetail = null,
                detailLoading = false,
                detailError = null,
            )
        }
    }

    suspend fun submitPost(draft: LostFoundCreateDraft): LostFoundResult<LostFoundCreateResponse> {
        val localError = validateCreateDraft(draft)
        if (localError != null) {
            return LostFoundResult.Failure(LostFoundErrorCode.VALIDATION_FAILED, localError)
        }
        _state.update { it.copy(submittingPost = true) }
        return try {
            val challenge = when (val chRes = api.fetchChallenge()) {
                is LostFoundResult.Success -> chRes.value
                is LostFoundResult.Failure -> return chRes
            }
            val solution = solvePoW(challenge.token, challenge.difficulty)
            val created = when (val postRes = api.createPost(draft, challenge.token, solution)) {
                is LostFoundResult.Success -> postRes.value
                is LostFoundResult.Failure -> return postRes
            }
            val record = LostFoundMyPostRecord(
                id = created.id,
                manageToken = created.manageToken,
                type = draft.type,
                campus = draft.campus,
                category = draft.category,
                title = draft.title.trim(),
                status = created.status,
                createdAt = created.createdAt,
                expiresAt = created.expiresAt,
            )
            val updatedLocal = localStore.saveNew(record, nowEpochSec())
            _state.update { it.copy(myPosts = updatedLocal) }
            if (created.status == LostFoundPostStatus.PUBLISHED) {
                loadFirstPage(keepExistingOnError = true)
            }
            LostFoundResult.Success(created)
        } finally {
            _state.update { it.copy(submittingPost = false) }
        }
    }

    suspend fun submitReport(
        postId: String,
        reason: LostFoundReportReason,
        note: String,
    ): LostFoundResult<LostFoundReportResult> {
        _state.update { it.copy(submittingReport = true) }
        return try {
            val challenge = when (val chRes = api.fetchChallenge()) {
                is LostFoundResult.Success -> chRes.value
                is LostFoundResult.Failure -> return chRes
            }
            val solution = solvePoW(challenge.token, challenge.difficulty)
            val res = api.reportPost(postId, reason, note, challenge.token, solution)
            if (res is LostFoundResult.Success && res.value.folded) {
                val urls = collectKnownImageUrls(postId)
                if (urls.isNotEmpty()) onEvictImages(urls) else onClearImageCache()
                _state.update { cur ->
                    cur.copy(
                        items = cur.items.filterNot { it.id == postId },
                        selectedDetailPostId = if (cur.selectedDetailPostId == postId) null else cur.selectedDetailPostId,
                        selectedDetail = if (cur.selectedDetailPostId == postId) null else cur.selectedDetail,
                    )
                }
            }
            res
        } finally {
            _state.update { it.copy(submittingReport = false) }
        }
    }

    suspend fun resolveMyPost(postId: String): LostFoundResult<Unit> {
        val token = _state.value.myPosts.firstOrNull { it.id == postId }?.manageToken
            ?: return LostFoundResult.Failure(LostFoundErrorCode.INVALID_MANAGE_TOKEN, "未找到本机管理凭证")
        _state.update { it.copy(mutatingMyPostId = postId) }
        return try {
            when (val res = api.resolvePost(postId, token)) {
                is LostFoundResult.Success -> {
                    onClearImageCache()
                    val updated = localStore.markResolved(postId, nowEpochSec())
                    _state.update { cur ->
                        cur.copy(
                            myPosts = updated,
                            items = cur.items.filterNot { it.id == postId },
                            selectedDetailPostId = if (cur.selectedDetailPostId == postId) null else cur.selectedDetailPostId,
                            selectedDetail = if (cur.selectedDetailPostId == postId) null else cur.selectedDetail,
                        )
                    }
                    LostFoundResult.Success(Unit)
                }
                is LostFoundResult.Failure -> res
            }
        } finally {
            _state.update { it.copy(mutatingMyPostId = null) }
        }
    }

    suspend fun deleteMyPost(postId: String): LostFoundResult<Unit> {
        val token = _state.value.myPosts.firstOrNull { it.id == postId }?.manageToken
            ?: return LostFoundResult.Failure(LostFoundErrorCode.INVALID_MANAGE_TOKEN, "未找到本机管理凭证")
        _state.update { it.copy(mutatingMyPostId = postId) }
        return try {
            when (val res = api.deletePost(postId, token)) {
                is LostFoundResult.Success -> {
                    onClearImageCache()
                    val updated = localStore.remove(postId, nowEpochSec())
                    _state.update { cur ->
                        cur.copy(
                            myPosts = updated,
                            items = cur.items.filterNot { it.id == postId },
                            selectedDetailPostId = if (cur.selectedDetailPostId == postId) null else cur.selectedDetailPostId,
                            selectedDetail = if (cur.selectedDetailPostId == postId) null else cur.selectedDetail,
                        )
                    }
                    LostFoundResult.Success(Unit)
                }
                is LostFoundResult.Failure -> res
            }
        } finally {
            _state.update { it.copy(mutatingMyPostId = null) }
        }
    }

    fun ownRecordFor(postId: String): LostFoundMyPostRecord? =
        _state.value.myPosts.firstOrNull { it.id == postId }

    private fun collectKnownImageUrls(postId: String): List<String> {
        val snap = _state.value
        val urls = mutableListOf<String>()
        snap.selectedDetail?.takeIf { it.id == postId }?.images?.forEach { img ->
            if (img.thumbUrl.isNotBlank()) urls += img.thumbUrl
            if (img.fullUrl.isNotBlank()) urls += img.fullUrl
        }
        snap.items.firstOrNull { it.id == postId }?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let {
            urls += it
        }
        return urls.distinct()
    }

    private suspend fun loadFirstPage(keepExistingOnError: Boolean) {
        val snapshot = _state.value
        val reqType = snapshot.selectedType
        val reqCampus = snapshot.selectedCampus
        val reqCategory = snapshot.selectedCategory
        val reqQuery = snapshot.searchQuery

        when (
            val res = api.listPosts(
                type = reqType,
                campus = reqCampus,
                category = reqCategory,
                query = reqQuery,
                cursor = "",
            )
        ) {
            is LostFoundResult.Success -> _state.update { cur ->
                if (
                    cur.selectedType != reqType ||
                    cur.selectedCampus != reqCampus ||
                    cur.selectedCategory != reqCategory ||
                    cur.searchQuery != reqQuery
                ) {
                    cur
                } else {
                    cur.copy(
                        feedState = LostFoundFeedState.READY,
                        items = res.value.items,
                        nextCursor = res.value.nextCursor,
                        feedError = null,
                    )
                }
            }
            is LostFoundResult.Failure -> _state.update { cur ->
                if (keepExistingOnError && cur.items.isNotEmpty()) {
                    cur.copy(feedError = res.message)
                } else {
                    cur.copy(
                        feedState = LostFoundFeedState.ERROR,
                        items = emptyList(),
                        nextCursor = "",
                        feedError = res.message,
                    )
                }
            }
        }
    }

    private suspend fun syncMyPostsInternal() {
        val now = nowEpochSec()
        val active = localStore.loadActive(now)
        _state.update { it.copy(myPosts = active, syncingMyPosts = true) }
        try {
            if (active.isEmpty()) return
            val allUpdates = mutableListOf<LostFoundMyPostStatusItem>()
            for (chunk in active.chunked(20)) {
                val reqItems = chunk.map { LostFoundMyPostStatusRequestItem(it.id, it.manageToken) }
                when (val res = api.fetchMyPostsStatus(reqItems)) {
                    is LostFoundResult.Success -> allUpdates += res.value
                    is LostFoundResult.Failure -> return
                }
            }
            val merged = localStore.syncStatuses(allUpdates, nowEpochSec())
            _state.update { it.copy(myPosts = merged) }
        } finally {
            _state.update { it.copy(syncingMyPosts = false) }
        }
    }
}
