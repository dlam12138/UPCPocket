package com.upcpocket.app.dining

import kotlinx.serialization.Serializable

const val DINING_DEFAULT_BASE_URL = "https://dining.upcpocket.cn"

enum class DiningViewMode(val label: String) {
    FLOOR_PLAN("真实地形"),
    LIST("列表图览"),
}

enum class DiningReviewSort(val wire: String, val label: String) {
    LATEST("latest", "最新"),
    HOT("hot", "最热"),
}

@Serializable
enum class DiningOTPPurpose {
    REGISTER,
    RESET_PASSWORD,
}

@Serializable
enum class DiningReportReason(val label: String) {
    SPAM("垃圾广告"),
    INAPPROPRIATE("不当内容"),
    FALSE_INFO("失实信息"),
    PRIVACY("泄露隐私"),
    OTHER("其他问题"),
}

@Serializable
data class DiningMeta(
    val serviceMode: String = "NORMAL",
    val imagesAllowed: Boolean = true,
    val maxImages: Int = 3,
    val powDifficulty: Int = 16,
    val allowedEmailDomains: List<String> = listOf("s.upc.edu.cn", "upc.edu.cn"),
    val smtpAvailable: Boolean = false,
)

@Serializable
data class DiningChallenge(
    val challengeId: String,
    val nonce: String,
    val difficulty: Int,
    val issuedAt: Long,
    val expiresAt: Long,
    val signature: String,
    val token: String,
)

@Serializable
data class DiningCampus(
    val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
)

@Serializable
data class DiningCanteen(
    val id: String,
    val campusId: String,
    val name: String,
    val subtitle: String = "",
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
)

@Serializable
data class DiningFloorGroup(
    val index: Int = 0,
    val divider: String? = null,
)

@Serializable
data class DiningFloorSection(
    val id: String,
    val label: String = "",
    val en: String = "",
    val halal: Boolean = false,
    val groups: List<DiningFloorGroup> = emptyList(),
)

@Serializable
data class DiningFloorLayout(
    val sections: List<DiningFloorSection> = emptyList(),
    val hallSectionId: String = "",
    val hasMidDoor: Boolean = false,
    val noElevator: Boolean = false,
)

@Serializable
data class DiningFloor(
    val id: String,
    val canteenId: String,
    val code: String,
    val title: String,
    val subtitle: String = "",
    val topType: String = "self",
    val layout: DiningFloorLayout = DiningFloorLayout(),
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
)

@Serializable
data class DiningDish(
    val id: Long = 0,
    val stallId: String = "",
    val name: String,
    val priceText: String = "",
    val note: String = "",
    val sortOrder: Int = 0,
)

@Serializable
data class DiningStall(
    val id: String,
    val floorId: String,
    val sectionId: String = "",
    val groupIndex: Int = 0,
    val isTop: Boolean = false,
    val code: String = "",
    val shortName: String,
    val fullName: String = "",
    val zone: String = "",
    val category: String = "OTHER",
    val status: String = "OPEN",
    val spanHint: String = "normal",
    val refPrice: Int = 0,
    val subtitle: String = "",
    val summary: String = "",
    val coverPhotoId: String = "",
    val coverPhotoUrl: String = "",
    val sortOrder: Int = 0,
    val avgScore: Double? = null,
    val avgTaste: Double? = null,
    val avgValue: Double? = null,
    val avgSpeed: Double? = null,
    val reviewCount: Int = 0,
    val updatedAt: Long = 0,
    val dishes: List<DiningDish> = emptyList(),
)

@Serializable
data class DiningStallSummary(
    val id: String,
    val avgScore: Double? = null,
    val avgTaste: Double? = null,
    val avgValue: Double? = null,
    val avgSpeed: Double? = null,
    val reviewCount: Int = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class DiningStallDetail(
    val id: String,
    val floorId: String = "",
    val code: String = "",
    val shortName: String = "",
    val fullName: String = "",
    val zone: String = "",
    val category: String = "OTHER",
    val status: String = "OPEN",
    val refPrice: Int = 0,
    val subtitle: String = "",
    val summary: String = "",
    val coverPhotoUrl: String = "",
    val avgScore: Double? = null,
    val avgTaste: Double? = null,
    val avgValue: Double? = null,
    val avgSpeed: Double? = null,
    val reviewCount: Int = 0,
    val dishes: List<DiningDish> = emptyList(),
    val scoreDistribution: Map<Int, Int> = emptyMap(),
)

@Serializable
data class DiningCatalogSnapshot(
    val version: String = "",
    val campuses: List<DiningCampus> = emptyList(),
    val canteens: List<DiningCanteen> = emptyList(),
    val floors: List<DiningFloor> = emptyList(),
    val stalls: List<DiningStall> = emptyList(),
)

@Serializable
data class DiningUser(
    val id: String,
    val nickname: String,
    val status: String = "ACTIVE",
    val muteUntil: Long = 0,
    val createdAt: Long = 0,
)

@Serializable
data class DiningAuthResponse(
    val token: String,
    val expiresAt: Long,
    val user: DiningUser,
)

@Serializable
data class DiningReviewImage(
    val id: String,
    val sortOrder: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val fullUrl: String,
    val thumbUrl: String,
)

@Serializable
data class DiningReview(
    val id: String,
    val stallId: String,
    val stallName: String = "",
    val userId: String = "",
    val authorNickname: String = "",
    val tasteScore: Int,
    val valueScore: Int,
    val speedScore: Int,
    val overallScore: Double,
    val content: String,
    val spentYuan: Double? = null,
    val recommendedDish: String = "",
    val status: String = "PUBLISHED",
    val moderationReason: String = "",
    val likeCount: Int = 0,
    val reportCount: Int = 0,
    val likedByMe: Boolean = false,
    val isMine: Boolean = false,
    val images: List<DiningReviewImage> = emptyList(),
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class DiningReviewPage(
    val items: List<DiningReview> = emptyList(),
    val nextCursor: String = "",
)

@Serializable
data class DiningReviewWriteResponse(
    val review: DiningReview,
    val stallSummary: DiningStallSummary,
    val message: String = "",
)

@Serializable
data class DiningDeleteResponse(
    val deleted: Boolean = true,
    val stallSummary: DiningStallSummary,
)

@Serializable
data class DiningLikeResponse(
    val liked: Boolean,
    val likeCount: Int,
)

@Serializable
data class DiningFavoritesResponse(
    val stallIds: List<String> = emptyList(),
)

@Serializable
data class DiningReportResponse(
    val accepted: Boolean,
    val folded: Boolean = false,
)

data class DiningReviewDraft(
    val tasteScore: Int,
    val valueScore: Int,
    val speedScore: Int,
    val content: String,
    val spentYuanText: String = "",
    val recommendedDish: String = "",
    val keepImageIds: List<String> = emptyList(),
)

data class DiningError(
    val code: String,
    val message: String,
    val retryAfterSeconds: Int = 0,
    val httpStatus: Int = 0,
)

sealed interface DiningResult<out T> {
    data class Success<T>(val value: T) : DiningResult<T>
    data class Failure(val error: DiningError) : DiningResult<Nothing>
}

sealed interface DiningCatalogResult {
    data class Updated(val snapshot: DiningCatalogSnapshot, val etag: String) : DiningCatalogResult
    data object NotModified : DiningCatalogResult
    data class Failure(val error: DiningError) : DiningCatalogResult
}

internal fun diningCategoryLabel(category: String): String = when (category.uppercase()) {
    "SELF" -> "自选"
    "RICE" -> "米饭"
    "NOODLE" -> "面粉"
    "DRINK" -> "饮品"
    "SNACK" -> "小吃轻食"
    "MALATANG" -> "麻辣香锅"
    "HALAL" -> "清真"
    "CLOSED" -> "暂闭"
    "EMPTY" -> "空窗"
    else -> "其他"
}

internal fun diningReviewStatusLabel(status: String): String = when (status) {
    "PUBLISHED" -> "已发布"
    "PENDING_REVIEW" -> "审核中"
    "FOLDED_BY_REPORTS" -> "已折叠"
    "REJECTED" -> "未通过"
    "REMOVED" -> "已删除"
    else -> status
}

fun validateSchoolEmail(raw: String, allowedDomains: List<String> = listOf("s.upc.edu.cn", "upc.edu.cn")): String? {
    val s = raw.trim().lowercase()
    if (s.isEmpty() || s.length > 120) return "请输入校园邮箱地址"
    val at = s.indexOf('@')
    if (at <= 0 || at != s.lastIndexOf('@') || at == s.lastIndex) return "邮箱格式不正确"
    val local = s.substring(0, at)
    val domain = s.substring(at + 1)
    if (local.length > 64 || local.startsWith('.') || local.endsWith('.') || ".." in local) {
        return "邮箱格式不正确"
    }
    if ('+' in local) return "不支持带 + 号的邮箱别名"
    if (local.any { it !in 'a'..'z' && it !in '0'..'9' && it != '.' && it != '_' && it != '-' }) {
        return "邮箱格式不正确"
    }
    if (allowedDomains.none { domain == it.trim().lowercase() }) {
        return "仅支持 @s.upc.edu.cn 或 @upc.edu.cn 校园邮箱"
    }
    return null
}

fun validateOtpCode(raw: String): String? {
    val s = raw.trim()
    return if (s.length == 6 && s.all { it in '0'..'9' }) null else "请输入 6 位数字验证码"
}

fun validateNickname(raw: String): String? {
    val s = raw.trim()
    val len = s.codePointCount(0, s.length)
    return if (len in 2..16 && s.none { it.isISOControl() }) null else "昵称长度需为 2–16 个字符"
}

fun validatePassword(raw: String): String? {
    val bytes = raw.toByteArray(Charsets.UTF_8).size
    return if (raw.isNotBlank() && bytes in 8..72) null else "密码长度需为 8–72 位"
}

fun validateReviewDraft(draft: DiningReviewDraft, maxImages: Int = 3, newImageCount: Int = 0): Pair<String?, Double?> {
    if (draft.tasteScore !in 1..5 || draft.valueScore !in 1..5 || draft.speedScore !in 1..5) {
        return "请为口味、性价比与出餐速度各打 1–5 星" to null
    }
    val content = draft.content.trim()
    val len = content.codePointCount(0, content.length)
    if (len < 5 || len > 500) {
        return "评价正文需为 5–500 个字符" to null
    }
    val dishLen = draft.recommendedDish.trim().let { it.codePointCount(0, it.length) }
    if (dishLen > 40) return "推荐菜名称不能超过 40 个字符" to null
    if (draft.keepImageIds.size + newImageCount > maxImages) {
        return "最多附带 $maxImages 张图片" to null
    }
    val priceText = draft.spentYuanText.trim()
    val parsedPrice = if (priceText.isEmpty()) {
        null
    } else {
        val v = priceText.toDoubleOrNull()
        if (v == null || !v.isFinite() || v <= 0.0 || v > 500.0) {
            return "人均消费需为 0–500 之间的数字" to null
        }
        v
    }
    return null to parsedPrice
}

fun diningErrorMessage(code: String, fallback: String = ""): String = when (code) {
    "INVALID_REQUEST" -> "请求格式不正确"
    "VALIDATION_FAILED" -> fallback.ifBlank { "输入内容不符合要求" }
    "EMAIL_DOMAIN_NOT_ALLOWED" -> "仅支持中国石油大学校园邮箱（@s.upc.edu.cn / @upc.edu.cn）"
    "OTP_INVALID" -> "验证码不正确"
    "OTP_EXPIRED" -> "验证码已过期，请重新获取"
    "OTP_ATTEMPTS_EXCEEDED" -> "验证码错误次数过多，已失效，请重新获取"
    "SMTP_QUOTA_EXCEEDED" -> "今日验证码发送已达上限，请明日再试"
    "SMTP_UNAVAILABLE" -> "验证码邮件服务暂时不可用，请稍后再试"
    "AUTH_REQUIRED" -> "请先登录校园评价账号"
    "INVALID_CREDENTIALS" -> "邮箱或密码错误"
    "USER_MUTED" -> "账号禁言中，暂不可发布或修改评价"
    "USER_BANNED" -> "账号已被封禁"
    "NICKNAME_BLOCKED" -> "昵称包含不支持的词汇"
    "POW_INVALID", "POW_EXPIRED" -> "安全验证未通过或已过期，请重试"
    "RATE_LIMITED" -> "操作过于频繁，请稍后再试"
    "SOURCE_BANNED" -> "当前网络已被临时限制访问"
    "CONTENT_BLOCKED" -> "内容包含不支持的词汇，请修改后重试"
    "DUPLICATE_REVIEW" -> "你已评价过该档口，请直接编辑原评价"
    "IMAGE_TOO_LARGE" -> "单张图片超出大小限制"
    "IMAGE_INVALID" -> "图片格式不受支持或尺寸异常"
    "IMAGE_LIMIT_EXCEEDED" -> "超出最大图片数量"
    "STORAGE_QUOTA_EXCEEDED" -> "服务端图片存储已满，请先提交纯文字评价"
    "IMAGES_DISABLED" -> "当前仅开放纯文字评价"
    "SERVICE_READ_ONLY" -> "服务当前处于只读维护状态"
    "STALL_NOT_FOUND" -> "未找到该档口"
    "REVIEW_NOT_FOUND" -> "未找到该评价或已下架"
    "FORBIDDEN" -> "无权执行此操作"
    "ALREADY_REPORTED" -> "你或当前网络已举报过该评价"
    else -> fallback.ifBlank { "网络或服务暂时不可用，请稍后重试" }
}
