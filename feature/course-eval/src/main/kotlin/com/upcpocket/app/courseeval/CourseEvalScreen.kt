package com.upcpocket.app.courseeval

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.communityauth.CommunityAuthDialog
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.launch

private const val COURSE_EVAL_AUTH_NOTICE =
    "提交课程评价须使用学生邮箱（@s.upc.edu.cn）；教职工邮箱仅支持浏览与提交资料纠错。"

private fun isCourseEvalSessionSnapshotCurrent(
    service: CourseEvalService,
    session: com.upcpocket.app.communityauth.CommunitySession,
    state: CourseEvalUiState,
    user: com.upcpocket.app.communityauth.CommunityUser?,
): Boolean =
    session === service.communityAuth.session &&
        state.sessionGeneration == service.state.value.sessionGeneration &&
        user == service.authState.value.user

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CourseEvalScreen(
    service: CourseEvalService,
    searchRequests: CourseEvalSearchRequests,
    onBack: () -> Unit,
) {
    val active = LocalPluginPageActive.current
    val state by service.state.collectAsStateWithLifecycle()
    val authState by service.authState.collectAsStateWithLifecycle()
    val pendingRequest by searchRequests.pending.collectAsStateWithLifecycle()
    val sessionUser = authState.user
    val session = remember(state.sessionGeneration) { service.communityAuth.session }
    if (!isCourseEvalSessionSnapshotCurrent(service, session, state, sessionUser)) return
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current

    var showAuthDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember(state.sessionGeneration) { mutableStateOf(false) }
    var composingOffering by remember(state.sessionGeneration) { mutableStateOf<EvalOffering?>(null) }
    var showComposer by remember(state.sessionGeneration) { mutableStateOf(false) }
    var editingReview by remember(state.sessionGeneration) { mutableStateOf<OwnerEvalReview?>(null) }
    var reportingReviewId by remember(state.sessionGeneration) { mutableStateOf<String?>(null) }
    var showGovernanceDialog by remember(state.sessionGeneration) { mutableStateOf(false) }

    LaunchedEffect(active) {
        if (active) {
            val req = searchRequests.consume()
            service.activate(skipInitialSearch = req != null)
            if (req != null) {
                service.applyExternalSearch(req.query, req.courseOnly)
            }
        }
    }

    LaunchedEffect(active, pendingRequest) {
        if (active && pendingRequest != null) {
            searchRequests.consume()?.let { req ->
                service.applyExternalSearch(req.query, req.courseOnly)
            }
        }
    }

    LaunchedEffect(state.infoMessage) {
        val msg = state.infoMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        service.clearMessages()
    }

    LaunchedEffect(authState.statusNotice) {
        val msg = authState.statusNotice ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        service.communityAuth.clearStatusNotice()
    }

    BackHandler(enabled = state.activeTeacherId != null) {
        service.closeTeacher()
    }

    val activeTeacher = state.activeTeacher

    LodyGlassScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
        ),
        topBar = {
            CampusTopAppBar(
                title = {
                    Column {
                        Text(
                            text = activeTeacher?.name ?: "课程评价",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (activeTeacher != null) {
                                listOfNotNull(activeTeacher.collegeName.takeIf(String::isNotBlank), activeTeacher.title).joinToString(" · ")
                            } else {
                                "教师与课堂六维反馈"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    CampusIconButton(onClick = {
                        if (state.activeTeacherId != null) service.closeTeacher() else onBack()
                    }) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = {
                        if (sessionUser == null) showAuthDialog = true else showAccountDialog = true
                    }) {
                        Text(
                            text = sessionUser?.nickname ?: "登录",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CampusIconButton(onClick = {
                        scope.launch {
                            val tid = state.activeTeacherId
                            if (tid != null) service.openTeacher(tid) else service.activate(forceRefresh = true)
                        }
                    }) {
                        Icon(CampusIcons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
        snackbarHost = { GlassSnackbarHost(hostState = snackbar) },
    ) { innerPadding ->
        val contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 24.dp,
        )

        if (activeTeacher != null) {
            val groupedOfferings = remember(activeTeacher.offerings) {
                groupOfferingsByCourse(activeTeacher.offerings)
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.loadingTeacherDetail) {
                    item("detail_loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }

                if (authState.localClearFailed) {
                    item("local_clear_failed_detail") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "本机社区登录文件未能确认删除",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { scope.launch { service.communityAuth.retryLocalClear() } }) {
                                    Text("重试清理")
                                }
                            }
                        }
                    }
                }

                item("teacher_header") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    SmallBadge(identityKindLabel(activeTeacher.identityKind))
                                    activeTeacher.campus?.takeIf(String::isNotBlank)?.let { SmallBadge(it) }
                                    if (activeTeacher.hasCurrentTerm) SmallBadge("本学期授课")
                                }
                                Text(
                                    text = if (activeTeacher.ratingPublic && activeTeacher.overallScore != null) {
                                        "${formatEvalScore(activeTeacher.overallScore)} · ${activeTeacher.reviewCount}人"
                                    } else {
                                        "样本不足 ${activeTeacher.independentReviewerCount}/${state.meta.minIndependentReviews}"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (activeTeacher.ratingPublic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            if (activeTeacher.identityKind == "timetable_unit_name") {
                                Text(
                                    text = "该条目来自公开课表归档名称，尚未匹配到官方教师主页。如发现重名或学院有误，欢迎提交资料纠错。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    enabled = activeTeacher.offerings.isNotEmpty() && state.meta.serviceMode != "READ_ONLY",
                                    onClick = {
                                        if (sessionUser == null) {
                                            showAuthDialog = true
                                        } else {
                                            editingReview = null
                                            composingOffering = activeTeacher.offerings.firstOrNull { it.id == state.selectedOfferingFilterId }
                                                ?: activeTeacher.offerings.firstOrNull()
                                            showComposer = true
                                        }
                                    },
                                ) {
                                    Text("写评价")
                                }
                                OutlinedButton(
                                    enabled = state.meta.serviceMode != "READ_ONLY",
                                    onClick = {
                                        if (sessionUser == null) showAuthDialog = true else showGovernanceDialog = true
                                    },
                                ) {
                                    Text("资料纠错")
                                }
                            }
                        }
                    }
                }

                item("teacher_radar") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            CourseEvalRadarChart(
                                dimensions = activeTeacher.dimensions,
                                ratingPublic = activeTeacher.ratingPublic,
                                independentReviewerCount = activeTeacher.independentReviewerCount,
                                minIndependentReviews = state.meta.minIndependentReviews,
                            )
                        }
                    }
                }

                item("offerings_title") {
                    Text(
                        text = "授课记录（点选筛选评价）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                items(groupedOfferings, key = { it.groupKey }) { group ->
                    val groupSelected = state.selectedCourseGroupKey == group.groupKey
                    val latest = group.latestOffering
                    val assessmentSummary = formatAssessmentSummary(group.aggregatedAssessmentCounts)
                    val codeLabel = when {
                        group.distinctCodes.size > 1 -> "${group.distinctCodes.first()} 等${group.distinctCodes.size}个编号"
                        group.distinctCodes.size == 1 -> group.distinctCodes.first()
                        else -> null
                    }
                    val termLabel = if (group.offerings.size > 1) {
                        "${latest.yearTerm} · 共${group.offerings.size}学期"
                    } else {
                        latest.yearTerm
                    }
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { service.selectCourseGroup(group) } },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = group.courseName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (groupSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            termLabel,
                                            codeLabel,
                                            if (latest.ratingPublic && latest.overallScore != null) {
                                                "${formatEvalScore(latest.overallScore)} · ${group.totalReviews}人"
                                            } else {
                                                "样本不足 ${group.maxIndependentReviewers}/${state.meta.minIndependentReviews}"
                                            },
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    enabled = state.meta.serviceMode != "READ_ONLY",
                                    onClick = {
                                        if (sessionUser == null) {
                                            showAuthDialog = true
                                        } else {
                                            editingReview = null
                                            composingOffering = group.offerings.firstOrNull { it.id == state.selectedOfferingFilterId }
                                                ?: latest
                                            showComposer = true
                                        }
                                    },
                                ) {
                                    Text("评此课")
                                }
                            }
                            if (assessmentSummary.isNotBlank()) {
                                SmallBadge("考核：$assessmentSummary")
                            }
                            if (group.offerings.size > 1) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    CampusFilterChip(
                                        selected = groupSelected && state.selectedOfferingFilterId == null,
                                        onClick = { scope.launch { service.selectCourseGroup(group) } },
                                        label = { Text("全部学期") },
                                    )
                                    group.offerings.forEach { off ->
                                        val chipLabel = if (group.distinctCodes.size > 1 && !off.courseCode.isNullOrBlank()) {
                                            "${off.yearTerm} (${off.courseCode})"
                                        } else {
                                            off.yearTerm
                                        }
                                        CampusFilterChip(
                                            selected = state.selectedOfferingFilterId == off.id,
                                            onClick = { scope.launch { service.selectOfferingFilter(off.id) } },
                                            label = { Text(chipLabel) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item("reviews_title") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "匿名反馈（${state.totalReviews}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (state.selectedOfferingFilterId != null || state.selectedCourseGroupKey != null) {
                            TextButton(onClick = { scope.launch { service.selectCourseGroup(null) } }) {
                                Text("查看全部")
                            }
                        }
                    }
                }

                if (state.loadingReviews && state.reviews.isEmpty()) {
                    item("reviews_loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                } else if (state.reviews.isEmpty()) {
                    item("reviews_empty") {
                        Text(
                            text = "暂无已公开的评价记录，欢迎成为首位评价同学。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    items(state.reviews, key = { it.id }) { rev ->
                        PublicEvalReviewCard(
                            review = rev,
                            onLike = {
                                if (sessionUser == null) {
                                    showAuthDialog = true
                                } else {
                                    scope.launch {
                                        when (val res = service.toggleLike(rev.id, rev.likedByMe, session)) {
                                            is CourseEvalResult.Success -> Unit
                                            is CourseEvalResult.Failure -> snackbar.showSnackbar(res.error.message)
                                        }
                                    }
                                }
                            },
                            onReport = {
                                if (sessionUser == null) showAuthDialog = true else reportingReviewId = rev.id
                            },
                        )
                    }
                    if (state.hasMoreReviews) {
                        item("reviews_more") {
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.loadingReviews,
                                onClick = { scope.launch { service.loadMoreReviews() } },
                            ) {
                                Text(if (state.loadingReviews) "加载中…" else "加载更多评价")
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.loadingMeta || state.loadingTeachers) {
                    item("list_loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }

                if (authState.localClearFailed) {
                    item("local_clear_failed_list") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "本机社区登录文件未能确认删除",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { scope.launch { service.communityAuth.retryLocalClear() } }) {
                                    Text("重试清理")
                                }
                            }
                        }
                    }
                }

                if (state.meta.serviceMode == "READ_ONLY" || state.errorMessage != null || state.usingCachedMeta) {
                    item("status_banner") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = when {
                                        state.meta.serviceMode == "READ_ONLY" -> "课程评价当前处于只读维护状态，暂不支持提交或修改。"
                                        state.errorMessage != null && state.usingCachedMeta -> "网络不可用，当前显示离线缓存：${state.errorMessage}"
                                        state.errorMessage != null -> state.errorMessage.orEmpty()
                                        else -> "正在使用离线目录缓存"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { scope.launch { service.activate(forceRefresh = true) } }) {
                                    Text("重试")
                                }
                            }
                        }
                    }
                }

                item("search_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassOutlinedTextField(
                            value = state.query,
                            onValueChange = service::updateQuery,
                            placeholder = { Text(if (state.courseOnly) "按课程名搜索教师…" else "搜索教师姓名或课程名") },
                            leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.query.isNotEmpty()) {
                                    CampusIconButton(onClick = {
                                        service.updateQuery("")
                                        scope.launch { service.searchTeachers(reset = true) }
                                    }) {
                                        Icon(CampusIcons.Filled.Clear, contentDescription = "清空搜索")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                focus.clearFocus()
                                scope.launch { service.searchTeachers(reset = true) }
                            }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CampusFilterChip(
                                selected = !state.courseOnly,
                                onClick = { scope.launch { service.setCourseOnly(false) } },
                                label = { Text("全部") },
                            )
                            CampusFilterChip(
                                selected = state.courseOnly,
                                onClick = { scope.launch { service.setCourseOnly(true) } },
                                label = { Text("仅搜课程") },
                            )
                            CampusFilterChip(
                                selected = state.onlyThisTerm,
                                onClick = { scope.launch { service.toggleOnlyThisTerm() } },
                                label = { Text("仅本学期") },
                            )
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                focus.clearFocus()
                                scope.launch { service.searchTeachers(reset = true) }
                            }) {
                                Text("搜索")
                            }
                        }
                        if (state.meta.colleges.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CampusFilterChip(
                                    selected = state.selectedCollegeId.isEmpty(),
                                    onClick = { scope.launch { service.selectCollege("") } },
                                    label = { Text("全部学院") },
                                )
                                state.meta.colleges.forEach { col ->
                                    CampusFilterChip(
                                        selected = state.selectedCollegeId == col.id,
                                        onClick = { scope.launch { service.selectCollege(col.id) } },
                                        label = { Text(col.name) },
                                    )
                                }
                            }
                        }
                    }
                }

                item("list_summary") {
                    Text(
                        text = "共 ${state.totalTeachers} 位教师 · 按姓名稳定排序（不做总榜排名）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (state.teachers.isEmpty() && !state.loadingTeachers) {
                    item("teachers_empty") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "未找到匹配的教师或课程记录",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(state.teachers, key = { it.id }) { teacher ->
                        TeacherListCard(
                            teacher = teacher,
                            minIndependentReviews = state.meta.minIndependentReviews,
                            onClick = { scope.launch { service.openTeacher(teacher.id) } },
                        )
                    }
                    if (state.hasMoreTeachers) {
                        item("teachers_more") {
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.loadingMoreTeachers,
                                onClick = { scope.launch { service.loadMoreTeachers() } },
                            ) {
                                Text(if (state.loadingMoreTeachers) "加载中…" else "加载更多（${state.teachers.size}/${state.totalTeachers}）")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAuthDialog) {
        CommunityAuthDialog(
            repository = service.communityAuth,
            extraNotice = COURSE_EVAL_AUTH_NOTICE,
            onDismiss = { showAuthDialog = false },
            onSuccess = {
                showAuthDialog = false
                scope.launch {
                    service.onAuthChanged()
                    snackbar.showSnackbar("登录成功")
                }
            },
        )
    }

    if (showAccountDialog && sessionUser != null) {
        CourseEvalAccountAndHistoryDialog(
            user = sessionUser,
            myReviews = state.myReviews,
            loadingReviews = state.loadingMyReviews,
            myGovernance = state.myGovernance,
            loadingGovernance = state.loadingMyGovernance,
            service = service,
            session = session,
            onEditReview = { rev ->
                showAccountDialog = false
                editingReview = rev
                composingOffering = null
                showComposer = true
            },
            onOpenTeacher = { tid -> scope.launch { service.openTeacher(tid) } },
            onSignedOutOrDeleted = { showAccountDialog = false },
            onDismiss = { showAccountDialog = false },
        )
    }

    if (showComposer && sessionUser != null) {
        val targetTeacherId = editingReview?.teacherId ?: activeTeacher?.id
        val targetTeacherName = editingReview?.teacherName?.ifBlank { activeTeacher?.name.orEmpty() }
            ?: activeTeacher?.name.orEmpty()
        if (targetTeacherId != null) {
            CourseEvalReviewComposerDialog(
                teacherName = targetTeacherName,
                teacherId = targetTeacherId,
                offerings = activeTeacher?.offerings.orEmpty(),
                preselectedOffering = composingOffering,
                editingReview = editingReview,
                meta = state.meta,
                currentUser = sessionUser,
                service = service,
                session = session,
                onRequestReLogin = { showAuthDialog = true },
                onDismiss = { showComposer = false; editingReview = null; composingOffering = null },
                onSubmitted = { showComposer = false; editingReview = null; composingOffering = null },
            )
        }
    }

    reportingReviewId?.let { rid ->
        CourseEvalReportDialog(
            onDismiss = { reportingReviewId = null },
            onSubmit = { reason, note ->
                reportingReviewId = null
                scope.launch {
                    when (val res = service.reportReview(rid, reason, note, session)) {
                        is CourseEvalResult.Success -> Unit
                        is CourseEvalResult.Failure -> snackbar.showSnackbar(res.error.message)
                    }
                }
            },
        )
    }

    if (showGovernanceDialog && activeTeacher != null && sessionUser != null) {
        CourseEvalGovernanceDialog(
            teacher = activeTeacher,
            service = service,
            session = session,
            onDismiss = { showGovernanceDialog = false },
            onSubmitted = { showGovernanceDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeacherListCard(
    teacher: EvalTeacher,
    minIndependentReviews: Int,
    onClick: () -> Unit,
) {
    val offeringSummary = remember(teacher.offerings) {
        teacher.offerings.map { it.courseName }.distinct().take(3).joinToString("、")
    }
    GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = teacher.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SmallBadge(identityKindLabel(teacher.identityKind))
                }
                Text(
                    text = when {
                        teacher.ratingPublic && teacher.overallScore != null ->
                            "${formatEvalScore(teacher.overallScore)} · ${teacher.reviewCount}人"
                        teacher.independentReviewerCount > 0 ->
                            "样本不足 ${teacher.independentReviewerCount}/$minIndependentReviews"
                        else -> "暂无评分"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (teacher.ratingPublic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (teacher.ratingPublic) FontWeight.Bold else FontWeight.Normal,
                )
            }
            Text(
                text = listOfNotNull(
                    teacher.collegeName.takeIf(String::isNotBlank),
                    teacher.title?.takeIf(String::isNotBlank),
                    teacher.campus?.takeIf(String::isNotBlank),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (offeringSummary.isNotBlank()) {
                Text(
                    text = "课程：$offeringSummary",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (teacher.hasCurrentTerm) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallBadge("本学期开课")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PublicEvalReviewCard(
    review: PublicEvalReview,
    onLike: () -> Unit,
    onReport: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = review.authorNickname,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = listOfNotNull(
                        review.createdWeek.takeIf(String::isNotBlank)?.let { "$it 当周" },
                        review.yearTerm.takeIf(String::isNotBlank),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (review.courseName.isNotBlank()) {
                Text(
                    text = review.courseName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                review.assessmentMode?.let { mode ->
                    SmallBadge(mode.label)
                }
                val vals = review.dimensions.asList()
                COURSE_EVAL_DIMENSION_SPECS.forEachIndexed { idx, spec ->
                    val score = vals[idx]
                    if (score != null) {
                        SmallBadge("${spec.shortLabel} ${formatEvalScore(score)}")
                    }
                }
            }
            review.comment?.takeIf(String::isNotBlank)?.let { text ->
                Text(text = text, style = MaterialTheme.typography.bodyMedium)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onLike) {
                    Icon(
                        imageVector = if (review.likedByMe) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                        contentDescription = "点赞",
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text("${review.likeCount}")
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onReport) {
                    Text("举报", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SmallBadge(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
