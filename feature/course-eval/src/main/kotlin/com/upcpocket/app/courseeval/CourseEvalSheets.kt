package com.upcpocket.app.courseeval

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.upcpocket.app.communityauth.CommunityAccountKind
import com.upcpocket.app.communityauth.CommunityAccountProfileSection
import com.upcpocket.app.communityauth.CommunityLogoutResult
import com.upcpocket.app.communityauth.CommunitySession
import com.upcpocket.app.communityauth.CommunityUser
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.icons.CampusIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 6-dimension 4.0-5.0 (exact 0.1 step) review composer dialog.
 * Text comment input is rendered ONLY when meta.commentsEnabled == true.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourseEvalReviewComposerDialog(
    teacherName: String,
    teacherId: String,
    offerings: List<EvalOffering>,
    preselectedOffering: EvalOffering?,
    editingReview: OwnerEvalReview?,
    meta: CourseEvalMeta,
    currentUser: CommunityUser,
    service: CourseEvalService,
    session: CommunitySession,
    onRequestReLogin: () -> Unit,
    onDismiss: () -> Unit,
    onSubmitted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val initialOffering = preselectedOffering
        ?: offerings.firstOrNull { it.courseId == editingReview?.courseId && it.termId == editingReview?.termId }
        ?: offerings.firstOrNull()
    var selectedOffering by remember { mutableStateOf(initialOffering) }
    val initialTicks = editingReview?.dimensions?.toTicks() ?: SixDimensionsTicks()
    var attendance by remember { mutableIntStateOf(initialTicks.attendance) }
    var grading by remember { mutableIntStateOf(initialTicks.grading) }
    var effort by remember { mutableIntStateOf(initialTicks.effort) }
    var workload by remember { mutableIntStateOf(initialTicks.workload) }
    var approachability by remember { mutableIntStateOf(initialTicks.approachability) }
    var teaching by remember { mutableIntStateOf(initialTicks.teaching) }
    var assessmentMode by remember { mutableStateOf(editingReview?.assessmentMode) }
    var hasFinalExamSelected by remember {
        mutableStateOf(
            editingReview?.assessmentMode == EvalAssessmentMode.FINAL_CLOSED ||
                editingReview?.assessmentMode == EvalAssessmentMode.FINAL_OPEN ||
                editingReview?.assessmentMode == EvalAssessmentMode.FINAL_SEMI_OPEN,
        )
    }
    var comment by remember { mutableStateOf(editingReview?.comment.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val accountBlocked = currentUser.accountKind != CommunityAccountKind.STUDENT

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (editingReview == null) "评价 · $teacherName" else "修改重提 · $teacherName",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = onDismiss, enabled = !busy) {
                        Icon(CampusIcons.Filled.Close, contentDescription = "关闭")
                    }
                }

                if (accountBlocked) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = when (currentUser.accountKind) {
                                    CommunityAccountKind.STAFF ->
                                        "当前为教职工邮箱账号（@upc.edu.cn）。课程评分仅向学生邮箱（@s.upc.edu.cn）开放，你仍可浏览公开评价或提交资料纠错。"
                                    else ->
                                        "当前账号身份待核验。请先退出并重新登录一次校园邮箱账号以完成身份确认。"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            if (currentUser.accountKind == CommunityAccountKind.UNKNOWN) {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        busy = true
                                        errorMsg = null
                                        scope.launch {
                                            val res = service.communityAuth.logout(session)
                                            busy = false
                                            when (res) {
                                                is CommunityLogoutResult.Revoked,
                                                is CommunityLogoutResult.CurrentSessionExpiredOnly,
                                                is CommunityLogoutResult.LocalOnly,
                                                is CommunityLogoutResult.LocalClearFailed,
                                                -> {
                                                    service.onAuthChanged()
                                                    onDismiss()
                                                    onRequestReLogin()
                                                }
                                                is CommunityLogoutResult.ServerRevokeFailed -> {
                                                    errorMsg = "无法确认服务端退出：${res.error.message}，请重试或前往账号页处理"
                                                }
                                                CommunityLogoutResult.SessionChanged -> {
                                                    errorMsg = "账号状态已变化，请关闭后重试"
                                                }
                                            }
                                        }
                                    },
                                ) {
                                    Text(if (busy) "退出中…" else "退出并重新登录")
                                }
                            }
                        }
                    }
                }

                if (editingReview == null) {
                    Text("选择课程与学期", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        offerings.forEach { off ->
                            CampusFilterChip(
                                selected = selectedOffering?.id == off.id,
                                onClick = { selectedOffering = off; errorMsg = null },
                                label = { Text("${off.courseName} · ${off.yearTerm}") },
                            )
                        }
                    }
                } else {
                    Text(
                        text = "课程：${editingReview.courseName} · ${editingReview.yearTerm}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = "六维评分（4.0–5.0，步长 0.1；审核通过后匿名按周展示）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                EvalDimensionSliderRow(COURSE_EVAL_DIMENSION_SPECS[0], attendance) { attendance = it }
                EvalDimensionSliderRow(COURSE_EVAL_DIMENSION_SPECS[1], grading) { grading = it }
                EvalDimensionSliderRow(COURSE_EVAL_DIMENSION_SPECS[2], effort) { effort = it }
                EvalDimensionSliderRow(COURSE_EVAL_DIMENSION_SPECS[3], workload) { workload = it }
                EvalDimensionSliderRow(COURSE_EVAL_DIMENSION_SPECS[4], approachability) { approachability = it }
                EvalDimensionSliderRow(COURSE_EVAL_DIMENSION_SPECS[5], teaching) { teaching = it }

                Text("考核方式（可选）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CampusFilterChip(
                        selected = assessmentMode == EvalAssessmentMode.PROCESS_ONLY,
                        onClick = {
                            if (assessmentMode == EvalAssessmentMode.PROCESS_ONLY) {
                                assessmentMode = null
                            } else {
                                assessmentMode = EvalAssessmentMode.PROCESS_ONLY
                                hasFinalExamSelected = false
                            }
                        },
                        label = { Text("过程化考核") },
                    )
                    CampusFilterChip(
                        selected = hasFinalExamSelected,
                        onClick = {
                            if (hasFinalExamSelected) {
                                hasFinalExamSelected = false
                                assessmentMode = null
                            } else {
                                hasFinalExamSelected = true
                                assessmentMode = EvalAssessmentMode.FINAL_CLOSED
                            }
                        },
                        label = { Text("有期末考试") },
                    )
                }
                if (hasFinalExamSelected) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            EvalAssessmentMode.FINAL_CLOSED to "闭卷",
                            EvalAssessmentMode.FINAL_OPEN to "开卷",
                            EvalAssessmentMode.FINAL_SEMI_OPEN to "半开卷",
                        ).forEach { (mode, label) ->
                            CampusFilterChip(
                                selected = assessmentMode == mode,
                                onClick = { assessmentMode = mode },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                if (meta.commentsEnabled) {
                    val maxLen = meta.commentMaxLength.coerceIn(50, 2000)
                    GlassOutlinedTextField(
                        value = comment,
                        onValueChange = {
                            if (it.codePointCount(0, it.length) <= maxLen) comment = it
                            errorMsg = null
                        },
                        label = { Text("文字评论（可选，${comment.codePointCount(0, comment.length)}/$maxLen）") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = "文字评论当前未开放，本次提交仅保存六维评分。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Button(
                    enabled = !busy && !accountBlocked && (editingReview != null || selectedOffering != null),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val courseId = editingReview?.courseId ?: selectedOffering?.courseId
                        val termId = editingReview?.termId ?: selectedOffering?.termId
                        if (courseId.isNullOrBlank() || termId.isNullOrBlank()) {
                            errorMsg = "请先选择对应课程与学期"
                            return@Button
                        }
                        busy = true
                        errorMsg = null
                        val ticks = SixDimensionsTicks(
                            attendance = attendance,
                            grading = grading,
                            effort = effort,
                            workload = workload,
                            approachability = approachability,
                            teaching = teaching,
                        )
                        scope.launch {
                            when (
                                val res = service.submitReview(
                                    expected = session,
                                    teacherId = teacherId,
                                    courseId = courseId,
                                    termId = termId,
                                    editingReviewId = editingReview?.id,
                                    ticks = ticks,
                                    assessmentMode = assessmentMode,
                                    comment = if (meta.commentsEnabled) comment else null,
                                )
                            ) {
                                is CourseEvalResult.Success -> onSubmitted()
                                is CourseEvalResult.Failure -> errorMsg = res.error.message
                            }
                            busy = false
                        }
                    },
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        val willAutoApprove = meta.autoApproveScoreOnly && (!meta.commentsEnabled || comment.isBlank())
                        Text(
                            when {
                                editingReview == null && willAutoApprove -> "提交评分"
                                editingReview == null -> "提交审核"
                                willAutoApprove -> "保存修改"
                                else -> "重新提交审核"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EvalDimensionSliderRow(
    spec: EvalDimensionSpec,
    tick: Int,
    onTickChange: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(spec.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${spec.lowHint} ↔ ${spec.highHint}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    enabled = tick > 40,
                    onClick = { onTickChange((tick - 1).coerceIn(40, 50)) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(CampusIcons.Filled.Remove, contentDescription = "减少 ${spec.title}")
                }
                Text(
                    text = formatTickScore(tick),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                IconButton(
                    enabled = tick < 50,
                    onClick = { onTickChange((tick + 1).coerceIn(40, 50)) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(CampusIcons.Filled.Add, contentDescription = "增加 ${spec.title}")
                }
            }
        }
        Slider(
            value = tick.toFloat(),
            onValueChange = { raw -> onTickChange(raw.roundToInt().coerceIn(40, 50)) },
            valueRange = 40f..50f,
            steps = 9,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun CourseEvalReportDialog(
    onDismiss: () -> Unit,
    onSubmit: (EvalReportReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(EvalReportReason.FALSE_INFO) }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("举报评价") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EvalReportReason.entries.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == r, onClick = { reason = r })
                        Text(r.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                GlassOutlinedTextField(
                    value = note,
                    onValueChange = { if (it.codePointCount(0, it.length) <= 300) note = it },
                    label = { Text("补充说明（可选，最多 300 字）") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(reason, note) }) {
                Text("提交举报")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun CourseEvalGovernanceDialog(
    teacher: EvalTeacher,
    service: CourseEvalService,
    session: CommunitySession,
    onDismiss: () -> Unit,
    onSubmitted: () -> Unit,
) {
    var type by remember { mutableStateOf(GovernanceRequestType.TEACHER_PROFILE_CORRECTION) }
    var statement by remember { mutableStateOf("") }
    var evidence by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("资料纠错 · ${teacher.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        GovernanceRequestType.TEACHER_PROFILE_CORRECTION,
                        GovernanceRequestType.COURSE_OFFERING_CORRECTION,
                    ).forEach { t ->
                        CampusFilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.label) },
                        )
                    }
                }
                GlassOutlinedTextField(
                    value = statement,
                    onValueChange = { if (it.codePointCount(0, it.length) <= 1000) statement = it; errorMsg = null },
                    label = { Text("需更正内容说明（5–1000 字）") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassOutlinedTextField(
                    value = evidence,
                    onValueChange = { if (it.codePointCount(0, it.length) <= 1000) evidence = it },
                    label = { Text("官方依据或来源链接（可选）") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    errorMsg = null
                    scope.launch {
                        when (
                            val res = service.submitGovernanceRequest(
                                expected = session,
                                requestType = type,
                                targetTeacherId = teacher.id,
                                statement = statement,
                                evidenceSummary = evidence,
                            )
                        ) {
                            is CourseEvalResult.Success -> onSubmitted()
                            is CourseEvalResult.Failure -> errorMsg = res.error.message
                        }
                        busy = false
                    }
                },
            ) {
                Text(if (busy) "提交中…" else "提交工单")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun CourseEvalAccountAndHistoryDialog(
    user: CommunityUser,
    myReviews: List<OwnerEvalReview>,
    loadingReviews: Boolean,
    myGovernance: List<GovernanceRequestRecord>,
    loadingGovernance: Boolean,
    service: CourseEvalService,
    session: CommunitySession,
    onEditReview: (OwnerEvalReview) -> Unit,
    onOpenTeacher: (String) -> Unit,
    onSignedOutOrDeleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        service.loadMyReviews()
        service.loadMyGovernanceRequests()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("我的课程评价", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(CampusIcons.Filled.Close, contentDescription = "关闭")
                    }
                }

                CommunityAccountProfileSection(
                    user = user,
                    repository = service.communityAuth,
                    onSignedOut = {
                        scope.launch {
                            service.onAuthChanged()
                            onSignedOutOrDeleted()
                            onDismiss()
                        }
                    },
                    onAccountDeleted = {
                        scope.launch {
                            service.onAuthChanged()
                            onSignedOutOrDeleted()
                            onDismiss()
                        }
                    },
                )

                HorizontalDivider()

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampusFilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("我的评价 (${myReviews.size})") })
                    CampusFilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("纠错工单 (${myGovernance.size})") })
                }

                if (tab == 0) {
                    if (loadingReviews) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    } else if (myReviews.isEmpty()) {
                        Text("还没有提交过课程评价。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        myReviews.forEach { r ->
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    onDismiss()
                                    onOpenTeacher(r.teacherId)
                                },
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${r.teacherName} · ${r.courseName}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        Text(
                                            text = evalReviewStatusLabel(r.status),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                    Text(r.yearTerm, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    r.assessmentMode?.let { mode ->
                                        Text(
                                            text = "考核方式：${mode.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                    if (r.rejectReason.isNotBlank()) {
                                        Text("驳回原因：${r.rejectReason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                    r.comment?.takeIf(String::isNotBlank)?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                                    }
                                    if (r.status == "PENDING_REVIEW" || r.status == "REJECTED" || r.status == "APPROVED") {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = { onEditReview(r) }) {
                                                Text(if (r.status == "APPROVED") "修改" else "修改重提")
                                            }
                                            TextButton(onClick = { scope.launch { service.withdrawReview(r.id, session) } }) {
                                                Text("撤回", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (loadingGovernance) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    } else if (myGovernance.isEmpty()) {
                        Text("还没有提交过资料纠错工单。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        myGovernance.forEach { g ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(g.requestType.label, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = governanceStatusLabel(g.status),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(g.statement, style = MaterialTheme.typography.bodySmall)
                                    if (g.resolution.isNotBlank()) {
                                        Text("处理说明：${g.resolution}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (g.status == "submitted" || g.status == "triaged") {
                                        TextButton(onClick = { scope.launch { service.withdrawGovernanceRequest(g.id, session) } }) {
                                            Text("撤回工单", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
