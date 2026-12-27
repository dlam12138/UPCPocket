package com.upcpocket.app.courseeval

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.roundToInt

const val COURSE_EVAL_DEFAULT_BASE_URL = "https://eval.upcpocket.cn"
const val COURSE_EVAL_RATING_VERSION = 2

@Serializable
data class EvalCollege(
    val id: String,
    val code: String = "",
    val name: String,
    val aliases: List<String> = emptyList(),
    val campus: String? = null,
)

@Serializable
data class EvalTerm(
    val id: String,
    val code: String = "",
    val yearTerm: String,
    val isCurrent: Boolean = false,
)

@Serializable
data class SixDimensions(
    val attendanceStrictness: Double? = null,
    val gradingLeniency: Double? = null,
    val effortMatters: Double? = null,
    val workloadDifficulty: Double? = null,
    val approachability: Double? = null,
    val teachingQuality: Double? = null,
) {
    fun asList(): List<Double?> = listOf(
        attendanceStrictness,
        gradingLeniency,
        effortMatters,
        workloadDifficulty,
        approachability,
        teachingQuality,
    )

    fun allPresent(): Boolean = asList().all { it != null && it.isFinite() }

    fun toTicks(fallback: Int = 45): SixDimensionsTicks = SixDimensionsTicks(
        attendance = toTick(attendanceStrictness, fallback),
        grading = toTick(gradingLeniency, fallback),
        effort = toTick(effortMatters, fallback),
        workload = toTick(workloadDifficulty, fallback),
        approachability = toTick(approachability, fallback),
        teaching = toTick(teachingQuality, fallback),
    )

    private fun toTick(value: Double?, fallback: Int): Int =
        if (value == null || !value.isFinite()) fallback
        else (value * 10.0).roundToInt().coerceIn(40, 50)
}

/**
 * Exact integer representation of the 6 dimensions in tenths (40..50 => 4.0..5.0)
 * so slider/stepper changes can never emit invalid decimals like 4.15.
 */
data class SixDimensionsTicks(
    val attendance: Int = 45,
    val grading: Int = 45,
    val effort: Int = 45,
    val workload: Int = 45,
    val approachability: Int = 45,
    val teaching: Int = 45,
) {
    fun toSixDimensions(): SixDimensions = SixDimensions(
        attendanceStrictness = attendance.coerceIn(40, 50) / 10.0,
        gradingLeniency = grading.coerceIn(40, 50) / 10.0,
        effortMatters = effort.coerceIn(40, 50) / 10.0,
        workloadDifficulty = workload.coerceIn(40, 50) / 10.0,
        approachability = approachability.coerceIn(40, 50) / 10.0,
        teachingQuality = teaching.coerceIn(40, 50) / 10.0,
    )

    fun isValid(): Boolean =
        attendance in 40..50 &&
            grading in 40..50 &&
            effort in 40..50 &&
            workload in 40..50 &&
            approachability in 40..50 &&
            teaching in 40..50
}

data class EvalDimensionSpec(
    val shortLabel: String,
    val title: String,
    val lowHint: String,
    val highHint: String,
)

val COURSE_EVAL_DIMENSION_SPECS: List<EvalDimensionSpec> = listOf(
    EvalDimensionSpec("考勤", "考勤宽严", "点名严格", "相对宽松"),
    EvalDimensionSpec("给分", "给分宽松度", "给分偏严", "给分友好"),
    EvalDimensionSpec("付出", "努力回报", "较看基础", "付出有回报"),
    EvalDimensionSpec("课业", "课业难度", "任务较重", "轻松易跟"),
    EvalDimensionSpec("亲和", "师生亲和", "较严肃", "平易近人"),
    EvalDimensionSpec("教学", "教学质量", "中规中矩", "干货满满"),
)

@Serializable
enum class EvalAssessmentMode(val label: String) {
    PROCESS_ONLY("过程化考核"),
    FINAL_CLOSED("期末闭卷"),
    FINAL_OPEN("期末开卷"),
    FINAL_SEMI_OPEN("期末半开卷"),
    ;

    companion object {
        fun fromWire(raw: String): EvalAssessmentMode? = entries.firstOrNull { it.name == raw }
    }
}

@Serializable
data class EvalOffering(
    val id: String,
    val teacherId: String,
    val courseId: String,
    val courseCode: String? = null,
    val courseName: String,
    val termId: String,
    val yearTerm: String,
    val isCurrentTerm: Boolean = false,
    val reviewCount: Int = 0,
    val independentReviewerCount: Int = 0,
    val ratingPublic: Boolean = false,
    val overallScore: Double? = null,
    val dimensions: SixDimensions = SixDimensions(),
    val assessmentCounts: Map<String, Int> = emptyMap(),
)

data class GroupedCourseOfferings(
    val groupKey: String,
    val courseName: String,
    val latestOffering: EvalOffering,
    val offerings: List<EvalOffering>,
    val distinctCodes: List<String>,
    val aggregatedAssessmentCounts: Map<EvalAssessmentMode, Int>,
    val totalReviews: Int,
    val maxIndependentReviewers: Int,
)

fun normalizeCourseName(raw: String): String = raw
    .trim()
    .replace('（', '(')
    .replace('）', ')')
    .replace(Regex("\\s+"), " ")
    .lowercase(Locale.ROOT)

/**
 * Folds offerings sharing the same normalized course name across multiple semesters
 * or changed course codes into one card sorted by newest yearTerm descending.
 */
fun groupOfferingsByCourse(offerings: List<EvalOffering>): List<GroupedCourseOfferings> {
    if (offerings.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<EvalOffering>>()
    for (off in offerings) {
        val key = normalizeCourseName(off.courseName).ifBlank { off.courseId }
        grouped.getOrPut(key) { mutableListOf() }.add(off)
    }
    return grouped.map { (key, list) ->
        val sorted = list.sortedWith(
            compareByDescending<EvalOffering> { it.isCurrentTerm }
                .thenByDescending { it.yearTerm }
                .thenBy { it.courseCode.orEmpty() },
        )
        val counts = linkedMapOf<EvalAssessmentMode, Int>()
        for (off in sorted) {
            for ((wire, cnt) in off.assessmentCounts) {
                val mode = EvalAssessmentMode.fromWire(wire) ?: continue
                if (cnt > 0) {
                    counts[mode] = (counts[mode] ?: 0) + cnt
                }
            }
        }
        val sortedCounts = counts.entries
            .sortedByDescending { it.value }
            .associate { it.key to it.value }
        GroupedCourseOfferings(
            groupKey = key,
            courseName = sorted.first().courseName,
            latestOffering = sorted.first(),
            offerings = sorted,
            distinctCodes = sorted.mapNotNull { it.courseCode?.trim()?.takeIf(String::isNotEmpty) }.distinct(),
            aggregatedAssessmentCounts = sortedCounts,
            totalReviews = sorted.sumOf { it.reviewCount },
            maxIndependentReviewers = sorted.maxOf { it.independentReviewerCount },
        )
    }.sortedWith(
        compareByDescending<GroupedCourseOfferings> { it.latestOffering.isCurrentTerm }
            .thenByDescending { it.latestOffering.yearTerm }
            .thenBy { it.courseName },
    )
}

fun formatAssessmentSummary(counts: Map<EvalAssessmentMode, Int>): String =
    counts.entries
        .filter { it.value > 0 }
        .sortedByDescending { it.value }
        .joinToString(" · ") { "${it.key.label} ${it.value}" }

@Serializable
data class EvalTeacher(
    val id: String,
    val sourceId: String? = null,
    val name: String,
    val title: String? = null,
    val collegeId: String,
    val collegeName: String = "",
    val campus: String? = null,
    val identityKind: String = "official_profile",
    val tags: List<String> = emptyList(),
    val reviewCount: Int = 0,
    val independentReviewerCount: Int = 0,
    val ratingPublic: Boolean = false,
    val overallScore: Double? = null,
    val dimensions: SixDimensions = SixDimensions(),
    val ratingVersion: Int = COURSE_EVAL_RATING_VERSION,
    val offerings: List<EvalOffering> = emptyList(),
    val hasCurrentTerm: Boolean = false,
)

@Serializable
data class EvalChallenge(
    val challengeId: String = "",
    val nonce: String = "",
    val difficulty: Int = 16,
    val issuedAt: Long = 0L,
    val expiresAt: Long = 0L,
    val signature: String = "",
    val token: String = "",
)

@Serializable
data class CourseEvalMeta(
    val serviceMode: String = "NORMAL",
    val ratingVersion: Int = COURSE_EVAL_RATING_VERSION,
    val minIndependentReviews: Int = 5,
    val commentsEnabled: Boolean = false,
    val publicCommentsVisible: Boolean = false,
    val autoApproveScoreOnly: Boolean = true,
    val powRequired: Boolean = false,
    val powDifficulty: Int = 16,
    val commentMaxLength: Int = 300,
    val colleges: List<EvalCollege> = emptyList(),
    val terms: List<EvalTerm> = emptyList(),
    val catalogVersion: Long = 0L,
)

@Serializable
data class TeacherPageResponse(
    val items: List<EvalTeacher> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class PublicEvalReview(
    val id: String,
    val teacherId: String,
    val courseId: String,
    val courseName: String = "",
    val termId: String,
    val yearTerm: String = "",
    val dimensions: SixDimensions = SixDimensions(),
    val assessmentMode: EvalAssessmentMode? = null,
    val comment: String? = null,
    val authorNickname: String = "匿名石大学子",
    val createdWeek: String = "",
    val likeCount: Int = 0,
    val likedByMe: Boolean = false,
    val ratingVersion: Int = COURSE_EVAL_RATING_VERSION,
    val isHistoricalMigrated: Boolean = false,
)

@Serializable
data class PublicReviewPageResponse(
    val items: List<PublicEvalReview> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class OwnerEvalReview(
    val id: String,
    val teacherId: String,
    val teacherName: String = "",
    val courseId: String,
    val courseName: String = "",
    val termId: String,
    val yearTerm: String = "",
    val dimensions: SixDimensions = SixDimensions(),
    val assessmentMode: EvalAssessmentMode? = null,
    val comment: String? = null,
    val status: String = "PENDING_REVIEW",
    val rejectReason: String = "",
    val riskFlags: List<String> = emptyList(),
    val riskReason: String = "",
    val likeCount: Int = 0,
    val reportCount: Int = 0,
    val ratingVersion: Int = COURSE_EVAL_RATING_VERSION,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val reviewedAt: Long? = null,
    val reviewedBy: String = "",
)

@Serializable
data class OwnerReviewPageResponse(
    val items: List<OwnerEvalReview> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class ReviewWriteResponse(
    val review: OwnerEvalReview,
    val message: String = "",
)

@Serializable
data class ReviewLikeResponse(
    val liked: Boolean,
    val likeCount: Int,
)

@Serializable
data class ReviewReportResponse(
    val accepted: Boolean = true,
    val folded: Boolean = false,
    val reportCount: Int = 0,
)

@Serializable
enum class EvalReportReason(val label: String) {
    SPAM("垃圾广告"),
    INAPPROPRIATE("不当言论"),
    FALSE_INFO("失实信息"),
    PRIVACY("泄露隐私"),
    OTHER("其他问题"),
}

@Serializable
enum class GovernanceRequestType(val label: String) {
    @SerialName("teacher_profile_correction")
    TEACHER_PROFILE_CORRECTION("教师资料纠错"),

    @SerialName("course_offering_correction")
    COURSE_OFFERING_CORRECTION("课程与开课纠错"),

    @SerialName("review_report")
    REVIEW_REPORT("评价申诉/举报"),

    @SerialName("review_withdrawal")
    REVIEW_WITHDRAWAL("评价撤回协助"),
}

@Serializable
data class GovernanceRequestRecord(
    val id: String,
    val requestType: GovernanceRequestType,
    val requesterKind: String = "",
    val targetTeacherId: String? = null,
    val targetCourseId: String? = null,
    val targetOfferingId: String? = null,
    val targetReviewId: String? = null,
    val statement: String,
    val evidenceSummary: String = "",
    val status: String = "submitted",
    val resolution: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val resolvedAt: Long? = null,
)

@Serializable
data class GovernanceListResponse(
    val items: List<GovernanceRequestRecord> = emptyList(),
)

data class CourseEvalError(
    val code: String,
    val message: String,
    val retryAfterSeconds: Int = 0,
    val httpStatus: Int = 0,
)

sealed interface CourseEvalResult<out T> {
    data class Success<T>(val value: T) : CourseEvalResult<T>
    data class Failure(val error: CourseEvalError) : CourseEvalResult<Nothing>
}

sealed interface CourseEvalMetaResult {
    data class Updated(val meta: CourseEvalMeta, val etag: String) : CourseEvalMetaResult
    data object NotModified : CourseEvalMetaResult
    data class Failure(val error: CourseEvalError) : CourseEvalMetaResult
}

fun formatEvalScore(score: Double): String = String.format(Locale.US, "%.1f", score)

fun formatTickScore(tick: Int): String = String.format(Locale.US, "%.1f", tick / 10.0)

fun identityKindLabel(identityKind: String): String = when (identityKind) {
    "timetable_unit_name" -> "课表归档"
    else -> "官方师资"
}

fun evalReviewStatusLabel(status: String): String = when (status) {
    "PENDING_REVIEW" -> "待审核"
    "APPROVED" -> "已公开"
    "REJECTED" -> "已驳回"
    "WITHDRAWN" -> "已撤回"
    "FOLDED_BY_REPORTS" -> "已折叠"
    "REMOVED" -> "已移除"
    else -> status
}

fun governanceStatusLabel(status: String): String = when (status) {
    "submitted" -> "已提交"
    "triaged" -> "已分派"
    "in_review" -> "核实中"
    "accepted" -> "已采纳"
    "rejected" -> "未采纳"
    "withdrawn" -> "已撤回"
    "completed" -> "已完成"
    else -> status
}

fun courseEvalErrorMessage(code: String, fallback: String = ""): String = when (code) {
    "INVALID_REQUEST" -> fallback.ifBlank { "请求格式不正确" }
    "VALIDATION_FAILED" -> fallback.ifBlank { "评分须在 4.0 到 5.0 之间且最多一位小数" }
    "AUTH_REQUIRED" -> "请先登录校园评价账号"
    "USER_MUTED" -> "账号禁言中，暂不可提交或点赞"
    "USER_BANNED" -> "账号已被封禁"
    "STUDENT_ACCOUNT_REQUIRED" -> "提交课程评价须使用学生邮箱（@s.upc.edu.cn）；教职工邮箱仅支持浏览与提交资料纠错。"
    "ACCOUNT_KIND_REVERIFY_REQUIRED" -> "账号身份待核验，请先退出并重新登录一次校园邮箱账号。"
    "RATING_VERSION_MISMATCH" -> "评分规则已更新，请升级或刷新页面后重试。"
    "COMMENTS_DISABLED" -> "文字评论当前未开放，请仅提交六维评分。"
    "CONTENT_BLOCKED" -> "内容包含不支持的词汇，请修改后再提交。"
    "DUPLICATE_OFFERING_REVIEW" -> "你已提交过该课程与学期的有效评价，请在「我的评价」中查看。"
    "RATE_LIMITED" -> "操作过于频繁，请稍后再试。"
    "SOURCE_BANNED" -> "当前网络已被临时限制访问。"
    "SERVICE_READ_ONLY" -> "服务当前处于只读维护状态。"
    "TEACHER_NOT_FOUND" -> "未找到对应教师。"
    "OFFERING_NOT_FOUND" -> "未找到对应的教师开课关系。"
    "REVIEW_NOT_FOUND" -> "未找到对应评价。"
    "GOVERNANCE_NOT_FOUND" -> "未找到对应纠错工单。"
    "FORBIDDEN" -> "无权执行此操作。"
    "ALREADY_REPORTED" -> "你已举报过该条评价。"
    "POW_INVALID" -> "安全验证未通过，请重试。"
    "POW_EXPIRED" -> "安全验证已过期，请重试。"
    "AUTH_SERVICE_UNAVAILABLE" -> "统一认证服务暂时不可达，请稍后再试。"
    "NETWORK_ERROR" -> "网络连接失败，请稍后重试。"
    else -> fallback.ifBlank { "服务暂时不可用，请稍后重试。" }
}
