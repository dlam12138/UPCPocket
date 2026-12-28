package com.upcpocket.app.courseeval

import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.communityauth.CommunityAuthState
import com.upcpocket.app.communityauth.CommunitySession
import com.upcpocket.app.communityauth.solveCommunityPoW
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

private const val TEACHER_PAGE_SIZE = 20
private const val REVIEW_PAGE_SIZE = 20

data class CourseEvalUiState(
    val sessionGeneration: Long = 0,
    val meta: CourseEvalMeta = CourseEvalMeta(),
    val usingCachedMeta: Boolean = false,
    val loadingMeta: Boolean = false,
    val query: String = "",
    val selectedCollegeId: String = "",
    val onlyThisTerm: Boolean = false,
    val courseOnly: Boolean = false,
    val teachers: List<EvalTeacher> = emptyList(),
    val totalTeachers: Int = 0,
    val page: Int = 0,
    val loadingTeachers: Boolean = false,
    val loadingMoreTeachers: Boolean = false,
    val activeTeacherId: String? = null,
    val activeTeacher: EvalTeacher? = null,
    val loadingTeacherDetail: Boolean = false,
    val selectedCourseGroupKey: String? = null,
    val selectedOfferingFilterId: String? = null,
    val reviews: List<PublicEvalReview> = emptyList(),
    val totalReviews: Int = 0,
    val reviewsPage: Int = 0,
    val loadingReviews: Boolean = false,
    val myReviews: List<OwnerEvalReview> = emptyList(),
    val loadingMyReviews: Boolean = false,
    val myGovernance: List<GovernanceRequestRecord> = emptyList(),
    val loadingMyGovernance: Boolean = false,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
) {
    val hasMoreTeachers: Boolean get() = teachers.size < totalTeachers
    val hasMoreReviews: Boolean get() = reviews.size < totalReviews
}

/**
 * Stateful course-eval controller. Performs zero network I/O on construction;
 * callers invoke [activate] only when LocalPluginPageActive is true.
 */
class CourseEvalService(
    private val api: CourseEvalApiClient,
    val communityAuth: CommunityAuthRepository,
    private val cacheStore: CourseEvalCacheStore,
) {
    private val _state = MutableStateFlow(CourseEvalUiState())
    val state: StateFlow<CourseEvalUiState> = _state.asStateFlow()
    val authState: StateFlow<CommunityAuthState> = communityAuth.state

    private val activateMutex = Mutex()
    private val searchGeneration = AtomicLong(0L)
    private var localHydrated = false
    private var lastEtag: String = ""

    init {
        communityAuth.addSessionListener {
            _state.update { state ->
                state.copy(
                    sessionGeneration = state.sessionGeneration + 1,
                    myReviews = emptyList(),
                    loadingMyReviews = false,
                    myGovernance = emptyList(),
                    loadingMyGovernance = false,
                    reviews = emptyList(),
                    reviewsPage = 0,
                    totalReviews = 0,
                    loadingReviews = false,
                    infoMessage = null,
                )
            }
        }
    }

    private fun updateForSession(expected: CommunitySession, transform: (CourseEvalUiState) -> CourseEvalUiState) {
        // Check inside the CAS loop so a concurrent account reset also invalidates retries.
        _state.update { if (communityAuth.session === expected) transform(it) else it }
    }

    suspend fun activate(
        forceRefresh: Boolean = false,
        skipInitialSearch: Boolean = false,
    ) = activateMutex.withLock {
        if (!localHydrated) {
            localHydrated = true
            val cached = cacheStore.load()
            if (cached != null) {
                lastEtag = cached.etag
                _state.update { s ->
                    s.copy(
                        meta = cached.meta,
                        usingCachedMeta = true,
                        teachers = if (s.teachers.isEmpty()) cached.defaultTeachers else s.teachers,
                        totalTeachers = if (s.teachers.isEmpty()) cached.defaultTotalTeachers else s.totalTeachers,
                    )
                }
            }
        }
        communityAuth.hydrate(forceRefreshMeta = forceRefresh)
        refreshMetaInternal()
        if (!skipInitialSearch && (forceRefresh || _state.value.teachers.isEmpty() || _state.value.usingCachedMeta)) {
            searchTeachers(reset = true)
        }
    }

    private suspend fun refreshMetaInternal() {
        _state.update { it.copy(loadingMeta = true) }
        val etagToSend = if (_state.value.meta.catalogVersion > 0L) lastEtag.ifBlank { null } else null
        when (val res = api.fetchMeta(etagToSend)) {
            is CourseEvalMetaResult.Updated -> {
                lastEtag = res.etag
                _state.update {
                    it.copy(
                        meta = res.meta,
                        usingCachedMeta = false,
                        loadingMeta = false,
                        errorMessage = null,
                    )
                }
                cacheStore.save(
                    CourseEvalMetaCacheEntry(
                        etag = res.etag,
                        meta = res.meta,
                        cachedAtMs = System.currentTimeMillis(),
                        defaultTeachers = _state.value.teachers.take(TEACHER_PAGE_SIZE),
                        defaultTotalTeachers = _state.value.totalTeachers,
                    ),
                )
            }
            CourseEvalMetaResult.NotModified -> {
                _state.update { it.copy(usingCachedMeta = false, loadingMeta = false) }
            }
            is CourseEvalMetaResult.Failure -> {
                _state.update { s ->
                    s.copy(
                        loadingMeta = false,
                        usingCachedMeta = s.meta.catalogVersion > 0L,
                        errorMessage = res.error.message,
                    )
                }
            }
        }
    }

    fun updateQuery(query: String) {
        _state.update { it.copy(query = query) }
    }

    suspend fun selectCollege(collegeId: String) {
        _state.update { it.copy(selectedCollegeId = collegeId) }
        searchTeachers(reset = true)
    }

    suspend fun toggleOnlyThisTerm() {
        _state.update { it.copy(onlyThisTerm = !it.onlyThisTerm) }
        searchTeachers(reset = true)
    }

    suspend fun setCourseOnly(courseOnly: Boolean) {
        if (_state.value.courseOnly == courseOnly) return
        _state.update { it.copy(courseOnly = courseOnly) }
        if (_state.value.query.isNotBlank()) {
            searchTeachers(reset = true)
        }
    }

    suspend fun applyExternalSearch(query: String, courseOnly: Boolean) {
        _state.update {
            it.copy(
                activeTeacherId = null,
                activeTeacher = null,
                selectedCourseGroupKey = null,
                selectedOfferingFilterId = null,
                reviews = emptyList(),
                totalReviews = 0,
                query = query.trim(),
                courseOnly = courseOnly,
                selectedCollegeId = "",
                onlyThisTerm = false,
            )
        }
        searchTeachers(reset = true)
    }

    suspend fun searchTeachers(reset: Boolean = true) {
        val gen = if (reset) searchGeneration.incrementAndGet() else searchGeneration.get()
        val snap = _state.value
        val nextPage = if (reset) 0 else snap.page + 1
        _state.update {
            it.copy(
                loadingTeachers = reset,
                loadingMoreTeachers = !reset,
                errorMessage = if (reset) null else it.errorMessage,
            )
        }
        when (
            val res = api.listTeachers(
                query = snap.query,
                collegeId = snap.selectedCollegeId,
                onlyThisTerm = snap.onlyThisTerm,
                courseOnly = snap.courseOnly,
                page = nextPage,
                pageSize = TEACHER_PAGE_SIZE,
            )
        ) {
            is CourseEvalResult.Success -> {
                if (gen != searchGeneration.get()) return
                val isDefaultFirstPage = reset &&
                    snap.query.isBlank() &&
                    snap.selectedCollegeId.isBlank() &&
                    !snap.onlyThisTerm &&
                    !snap.courseOnly
                _state.update { s ->
                    val merged = if (reset) res.value.items else (s.teachers + res.value.items).distinctBy { it.id }
                    s.copy(
                        teachers = merged,
                        totalTeachers = res.value.total,
                        page = nextPage,
                        loadingTeachers = false,
                        loadingMoreTeachers = false,
                        errorMessage = null,
                    )
                }
                if (isDefaultFirstPage && _state.value.meta.catalogVersion > 0L) {
                    cacheStore.save(
                        CourseEvalMetaCacheEntry(
                            etag = lastEtag,
                            meta = _state.value.meta,
                            cachedAtMs = System.currentTimeMillis(),
                            defaultTeachers = res.value.items.take(TEACHER_PAGE_SIZE),
                            defaultTotalTeachers = res.value.total,
                        ),
                    )
                }
            }
            is CourseEvalResult.Failure -> {
                if (gen != searchGeneration.get()) return
                _state.update {
                    it.copy(
                        loadingTeachers = false,
                        loadingMoreTeachers = false,
                        errorMessage = res.error.message,
                    )
                }
            }
        }
    }

    suspend fun loadMoreTeachers() {
        val s = _state.value
        if (s.loadingTeachers || s.loadingMoreTeachers || !s.hasMoreTeachers) return
        searchTeachers(reset = false)
    }

    suspend fun openTeacher(teacherId: String) {
        val existing = _state.value.teachers.firstOrNull { it.id == teacherId }
        _state.update {
            it.copy(
                activeTeacherId = teacherId,
                activeTeacher = existing,
                loadingTeacherDetail = true,
                selectedCourseGroupKey = null,
                selectedOfferingFilterId = null,
                reviews = emptyList(),
                totalReviews = 0,
                reviewsPage = 0,
            )
        }
        when (val res = api.getTeacher(teacherId)) {
            is CourseEvalResult.Success -> _state.update {
                it.copy(activeTeacher = res.value, loadingTeacherDetail = false)
            }
            is CourseEvalResult.Failure -> _state.update {
                it.copy(loadingTeacherDetail = false, infoMessage = res.error.message)
            }
        }
        loadReviewsInternal(teacherId, courseId = "", courseName = "", termId = "", reset = true)
    }

    fun closeTeacher() {
        _state.update {
            it.copy(
                activeTeacherId = null,
                activeTeacher = null,
                selectedCourseGroupKey = null,
                selectedOfferingFilterId = null,
                reviews = emptyList(),
                totalReviews = 0,
                reviewsPage = 0,
            )
        }
    }

    suspend fun selectCourseGroup(group: GroupedCourseOfferings?) {
        val teacher = _state.value.activeTeacher ?: return
        val nextKey = if (group == null || (_state.value.selectedCourseGroupKey == group.groupKey && _state.value.selectedOfferingFilterId == null)) {
            null
        } else {
            group.groupKey
        }
        _state.update { it.copy(selectedCourseGroupKey = nextKey, selectedOfferingFilterId = null) }
        loadReviewsInternal(
            teacherId = teacher.id,
            courseId = "",
            courseName = if (nextKey != null) group!!.courseName else "",
            termId = "",
            reset = true,
        )
    }

    suspend fun selectOfferingFilter(offeringId: String?) {
        val teacher = _state.value.activeTeacher ?: return
        val nextId = if (_state.value.selectedOfferingFilterId == offeringId) null else offeringId
        val off = teacher.offerings.firstOrNull { it.id == nextId }
        val groupKey = off?.let { normalizeCourseName(it.courseName).ifBlank { it.courseId } }
        _state.update { it.copy(selectedCourseGroupKey = groupKey, selectedOfferingFilterId = nextId) }
        loadReviewsInternal(
            teacherId = teacher.id,
            courseId = off?.courseId.orEmpty(),
            courseName = "",
            termId = off?.termId.orEmpty(),
            reset = true,
        )
    }

    suspend fun loadMoreReviews() {
        val s = _state.value
        val teacher = s.activeTeacher ?: return
        if (s.loadingReviews || !s.hasMoreReviews) return
        val off = teacher.offerings.firstOrNull { it.id == s.selectedOfferingFilterId }
        val groupCourseName = if (off == null && s.selectedCourseGroupKey != null) {
            groupOfferingsByCourse(teacher.offerings)
                .firstOrNull { it.groupKey == s.selectedCourseGroupKey }
                ?.courseName.orEmpty()
        } else ""
        loadReviewsInternal(
            teacherId = teacher.id,
            courseId = off?.courseId.orEmpty(),
            courseName = groupCourseName,
            termId = off?.termId.orEmpty(),
            reset = false,
        )
    }

    private suspend fun loadReviewsInternal(
        teacherId: String,
        courseId: String,
        courseName: String,
        termId: String,
        reset: Boolean,
    ) {
        val expected = communityAuth.session
        val nextPage = if (reset) 0 else _state.value.reviewsPage + 1
        updateForSession(expected) { it.copy(loadingReviews = true) }
        when (
            val res = api.listTeacherReviews(
                teacherId = teacherId,
                courseId = courseId,
                courseName = courseName,
                termId = termId,
                page = nextPage,
                pageSize = REVIEW_PAGE_SIZE,
                bearerToken = expected.token,
            )
        ) {
            is CourseEvalResult.Success -> updateForSession(expected) { s ->
                val merged = if (reset) res.value.items else (s.reviews + res.value.items).distinctBy { it.id }
                s.copy(
                    reviews = merged,
                    totalReviews = res.value.total,
                    reviewsPage = nextPage,
                    loadingReviews = false,
                )
            }
            is CourseEvalResult.Failure -> updateForSession(expected) {
                it.copy(loadingReviews = false, infoMessage = res.error.message)
            }
        }
    }

    suspend fun submitReview(
        teacherId: String,
        courseId: String,
        termId: String,
        editingReviewId: String?,
        ticks: SixDimensionsTicks,
        assessmentMode: EvalAssessmentMode? = null,
        comment: String? = null,
        expected: CommunitySession = communityAuth.session,
    ): CourseEvalResult<ReviewWriteResponse> {
        if (expected !== communityAuth.session) {
            return CourseEvalResult.Failure(CourseEvalError("SESSION_CHANGED", "账号已切换，请重新操作"))
        }
        val token = expected.token
            ?: return CourseEvalResult.Failure(CourseEvalError("AUTH_REQUIRED", "请先登录校园评价账号"))
        if (!ticks.isValid()) {
            return CourseEvalResult.Failure(CourseEvalError("VALIDATION_FAILED", "评分须在 4.0 到 5.0 之间且最多一位小数"))
        }
        val cleanComment = if (_state.value.meta.commentsEnabled) {
            comment?.trim()?.takeIf(String::isNotEmpty)
        } else {
            null
        }
        val dims = ticks.toSixDimensions()
        val res = executeWithPoW { powTok, powSol ->
            if (editingReviewId == null) {
                api.createReview(token, teacherId, courseId, termId, dims, assessmentMode, cleanComment, powTok, powSol)
            } else {
                api.updateReview(token, editingReviewId, dims, assessmentMode, cleanComment, powTok, powSol)
            }
        }
        return when (res) {
            is CourseEvalResult.Success -> {
                val defaultMsg = if (res.value.review.status == "APPROVED") "评价已生效并计入统计。" else "已提交，等待审核。"
                updateForSession(expected) { it.copy(infoMessage = res.value.message.ifBlank { defaultMsg }) }
                loadMyReviews()
                val activeTid = _state.value.activeTeacherId
                if (activeTid == teacherId && (res.value.review.status == "APPROVED" || editingReviewId != null)) {
                    when (val d = api.getTeacher(activeTid)) {
                        is CourseEvalResult.Success -> updateForSession(expected) { it.copy(activeTeacher = d.value) }
                        is CourseEvalResult.Failure -> Unit
                    }
                    val off = _state.value.activeTeacher?.offerings?.firstOrNull { it.id == _state.value.selectedOfferingFilterId }
                    val groupCourseName = if (off == null && _state.value.selectedCourseGroupKey != null) {
                        groupOfferingsByCourse(_state.value.activeTeacher?.offerings.orEmpty())
                            .firstOrNull { it.groupKey == _state.value.selectedCourseGroupKey }
                            ?.courseName.orEmpty()
                    } else ""
                    loadReviewsInternal(activeTid, off?.courseId.orEmpty(), groupCourseName, off?.termId.orEmpty(), reset = true)
                }
                res
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                res
            }
        }
    }

    suspend fun withdrawReview(reviewId: String, expected: CommunitySession = communityAuth.session): CourseEvalResult<Unit> {
        if (expected !== communityAuth.session) {
            return CourseEvalResult.Failure(CourseEvalError("SESSION_CHANGED", "账号已切换，请重新操作"))
        }
        val token = expected.token
            ?: return CourseEvalResult.Failure(CourseEvalError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.withdrawReview(token, reviewId)) {
            is CourseEvalResult.Success -> {
                updateForSession(expected) { s ->
                    s.copy(
                        myReviews = s.myReviews.map { r ->
                            if (r.id == reviewId) r.copy(status = "WITHDRAWN") else r
                        },
                        infoMessage = "评价已撤回",
                    )
                }
                _state.value.activeTeacherId?.let { openTeacher(it) }
                res
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                res
            }
        }
    }

    suspend fun toggleLike(reviewId: String, currentlyLiked: Boolean, expected: CommunitySession = communityAuth.session): CourseEvalResult<ReviewLikeResponse> {
        if (expected !== communityAuth.session) {
            return CourseEvalResult.Failure(CourseEvalError("SESSION_CHANGED", "账号已切换，请重新操作"))
        }
        val token = expected.token
            ?: return CourseEvalResult.Failure(CourseEvalError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.setReviewLike(token, reviewId, !currentlyLiked)) {
            is CourseEvalResult.Success -> {
                updateForSession(expected) { s ->
                    s.copy(
                        reviews = s.reviews.map { r ->
                            if (r.id == reviewId) r.copy(likedByMe = res.value.liked, likeCount = res.value.likeCount) else r
                        },
                    )
                }
                res
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                res
            }
        }
    }

    suspend fun reportReview(
        reviewId: String,
        reason: EvalReportReason,
        note: String,
        expected: CommunitySession = communityAuth.session,
    ): CourseEvalResult<ReviewReportResponse> {
        if (expected !== communityAuth.session) {
            return CourseEvalResult.Failure(CourseEvalError("SESSION_CHANGED", "账号已切换，请重新操作"))
        }
        val token = expected.token
            ?: return CourseEvalResult.Failure(CourseEvalError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (
            val res = executeWithPoW { powTok, powSol ->
                api.reportReview(token, reviewId, reason, note, powTok, powSol)
            }
        ) {
            is CourseEvalResult.Success -> {
                if (res.value.folded) {
                    updateForSession(expected) { s ->
                        s.copy(
                            reviews = s.reviews.filterNot { it.id == reviewId },
                            infoMessage = "感谢反馈，该评价已折叠待复核",
                        )
                    }
                    _state.value.activeTeacherId?.let { tid ->
                        when (val d = api.getTeacher(tid)) {
                            is CourseEvalResult.Success -> updateForSession(expected) { it.copy(activeTeacher = d.value) }
                            is CourseEvalResult.Failure -> Unit
                        }
                    }
                } else {
                    updateForSession(expected) { it.copy(infoMessage = "举报已受理，感谢反馈") }
                }
                res
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                res
            }
        }
    }

    suspend fun submitGovernanceRequest(
        requestType: GovernanceRequestType,
        targetTeacherId: String?,
        targetCourseId: String? = null,
        targetOfferingId: String? = null,
        targetReviewId: String? = null,
        statement: String,
        evidenceSummary: String = "",
        expected: CommunitySession = communityAuth.session,
    ): CourseEvalResult<GovernanceRequestRecord> {
        if (expected !== communityAuth.session) {
            return CourseEvalResult.Failure(CourseEvalError("SESSION_CHANGED", "账号已切换，请重新操作"))
        }
        val token = expected.token
            ?: return CourseEvalResult.Failure(CourseEvalError("AUTH_REQUIRED", "请先登录校园评价账号"))
        val trimmed = statement.trim()
        val len = trimmed.codePointCount(0, trimmed.length)
        if (len !in 5..1000) {
            return CourseEvalResult.Failure(CourseEvalError("VALIDATION_FAILED", "说明长度需在 5–1000 字之间"))
        }
        return when (
            val res = executeWithPoW { powTok, powSol ->
                api.createGovernanceRequest(
                    bearerToken = token,
                    requestType = requestType,
                    targetTeacherId = targetTeacherId,
                    targetCourseId = targetCourseId,
                    targetOfferingId = targetOfferingId,
                    targetReviewId = targetReviewId,
                    statement = trimmed,
                    evidenceSummary = evidenceSummary.trim(),
                    powToken = powTok,
                    powSolution = powSol,
                )
            }
        ) {
            is CourseEvalResult.Success -> {
                updateForSession(expected) { it.copy(infoMessage = "纠错工单已提交，管理员将在后台核实") }
                loadMyGovernanceRequests()
                res
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                res
            }
        }
    }

    suspend fun withdrawGovernanceRequest(requestId: String, expected: CommunitySession = communityAuth.session): CourseEvalResult<Unit> {
        if (expected !== communityAuth.session) {
            return CourseEvalResult.Failure(CourseEvalError("SESSION_CHANGED", "账号已切换，请重新操作"))
        }
        val token = expected.token
            ?: return CourseEvalResult.Failure(CourseEvalError("AUTH_REQUIRED", "请先登录校园评价账号"))
        return when (val res = api.withdrawGovernanceRequest(token, requestId)) {
            is CourseEvalResult.Success -> {
                updateForSession(expected) { s ->
                    s.copy(
                        myGovernance = s.myGovernance.map { g ->
                            if (g.id == requestId) g.copy(status = "withdrawn") else g
                        },
                        infoMessage = "工单已撤回",
                    )
                }
                res
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                res
            }
        }
    }

    suspend fun loadMyReviews() {
        val expected = communityAuth.session
        val token = expected.token ?: return
        updateForSession(expected) { it.copy(loadingMyReviews = true) }
        when (val res = api.listMyReviews(token)) {
            is CourseEvalResult.Success -> updateForSession(expected) {
                it.copy(myReviews = res.value.items, loadingMyReviews = false)
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                updateForSession(expected) { it.copy(loadingMyReviews = false, infoMessage = res.error.message) }
            }
        }
    }

    suspend fun loadMyGovernanceRequests() {
        val expected = communityAuth.session
        val token = expected.token ?: return
        updateForSession(expected) { it.copy(loadingMyGovernance = true) }
        when (val res = api.listMyGovernanceRequests(token)) {
            is CourseEvalResult.Success -> updateForSession(expected) {
                it.copy(myGovernance = res.value.items, loadingMyGovernance = false)
            }
            is CourseEvalResult.Failure -> {
                handleAuthFailureIfNeeded(expected, res.error.code)
                updateForSession(expected) { it.copy(loadingMyGovernance = false, infoMessage = res.error.message) }
            }
        }
    }

    suspend fun onAuthChanged() {
        val activeTid = _state.value.activeTeacherId
        val off = _state.value.activeTeacher?.offerings?.firstOrNull { it.id == _state.value.selectedOfferingFilterId }
        if (activeTid != null) {
            val groupCourseName = if (off == null && _state.value.selectedCourseGroupKey != null) {
                groupOfferingsByCourse(_state.value.activeTeacher?.offerings.orEmpty())
                    .firstOrNull { it.groupKey == _state.value.selectedCourseGroupKey }
                    ?.courseName.orEmpty()
            } else ""
            loadReviewsInternal(activeTid, off?.courseId.orEmpty(), groupCourseName, off?.termId.orEmpty(), reset = true)
        }
    }

    fun clearMessages() {
        _state.update { it.copy(infoMessage = null, errorMessage = null) }
    }

    private suspend fun acquirePoW(): CourseEvalResult<Pair<String, String>> {
        val chal = when (val c = api.fetchChallenge()) {
            is CourseEvalResult.Success -> c.value
            is CourseEvalResult.Failure -> return c
        }
        return try {
            val sol = solveCommunityPoW(chal.token, chal.difficulty)
            CourseEvalResult.Success(chal.token to sol)
        } catch (_: Throwable) {
            CourseEvalResult.Failure(CourseEvalError("POW_INVALID", "安全验证计算失败，请重试。"))
        }
    }

    private suspend fun <T> executeWithPoW(
        block: suspend (powToken: String?, powSolution: String?) -> CourseEvalResult<T>,
    ): CourseEvalResult<T> {
        var powTok: String? = null
        var powSol: String? = null
        if (_state.value.meta.powRequired) {
            when (val p = acquirePoW()) {
                is CourseEvalResult.Success -> {
                    powTok = p.value.first
                    powSol = p.value.second
                }
                is CourseEvalResult.Failure -> return p
            }
        }
        val first = block(powTok, powSol)
        if (first is CourseEvalResult.Failure &&
            (first.error.code == "POW_INVALID" || first.error.code == "POW_EXPIRED") &&
            powTok == null
        ) {
            val p = when (val chal = acquirePoW()) {
                is CourseEvalResult.Success -> chal.value
                is CourseEvalResult.Failure -> return first
            }
            return block(p.first, p.second)
        }
        return first
    }

    private suspend fun handleAuthFailureIfNeeded(expected: CommunitySession, code: String) {
        if (code == "AUTH_REQUIRED" || code == "USER_BANNED") {
            communityAuth.onSessionInvalidated(expected)
        }
    }
}
