package com.upcpocket.app.lostfound

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
private val SHORT_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT).withZone(SHANGHAI_ZONE)

const val LOST_FOUND_DEFAULT_BASE_URL: String = "https://lostfound.upcpocket.cn"
const val LOST_FOUND_MAX_IMAGES: Int = 3
const val LOST_FOUND_RETENTION_DAYS: Int = 7

@Serializable
enum class LostFoundPostType(val label: String) {
    LOST("寻物"),
    FOUND("招领"),
}

@Serializable
enum class LostFoundCampus(val label: String) {
    TANGDAOWAN("唐岛湾"),
    GUZHENKOU("古镇口"),
}

@Serializable
enum class LostFoundCategory(val label: String) {
    CAMPUS_CARD("校园卡与证件"),
    ELECTRONICS("电子数码"),
    KEYS("钥匙与门禁"),
    BOOKS("书本与文具"),
    BOTTLE_UMBRELLA("水杯与雨伞"),
    CLOTHING_BAG("服饰与包袋"),
    OTHER("其他"),
}

@Serializable
enum class LostFoundPostStatus(val label: String) {
    PUBLISHED("已发布"),
    PENDING_REVIEW("审核中"),
    FOLDED_BY_REPORTS("已被举报折叠"),
    REJECTED("未通过审核"),
    RESOLVED("已找回/已归还"),
    REMOVED("已下架"),
    EXPIRED("已过期"),
}

@Serializable
enum class LostFoundServiceMode(val label: String) {
    NORMAL("正常"),
    PRE_REVIEW_ALL("全量先审"),
    TEXT_ONLY("仅支持纯文字"),
    READ_ONLY("只读维护"),
}

@Serializable
enum class LostFoundReportReason(val label: String) {
    SPAM("垃圾广告"),
    INAPPROPRIATE("违规或不当内容"),
    SCAM("诈骗或引流"),
    PRIVACY("泄露他人隐私"),
    OTHER("其他"),
}

enum class LostFoundErrorCode {
    INVALID_REQUEST,
    VALIDATION_FAILED,
    POW_INVALID,
    POW_EXPIRED,
    RATE_LIMITED,
    SOURCE_BANNED,
    CONTENT_BLOCKED,
    IMAGE_TOO_LARGE,
    IMAGE_INVALID,
    IMAGE_LIMIT_EXCEEDED,
    STORAGE_QUOTA_EXCEEDED,
    IMAGES_DISABLED,
    SERVICE_READ_ONLY,
    POST_NOT_FOUND,
    POST_EXPIRED,
    INVALID_MANAGE_TOKEN,
    ALREADY_REPORTED,
    PUBLISH_RESULT_UNKNOWN,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    INTERNAL_ERROR,
    UNKNOWN;

    companion object {
        fun fromRaw(raw: String?): LostFoundErrorCode =
            if (raw.isNullOrBlank()) UNKNOWN
            else entries.firstOrNull { it.name == raw } ?: UNKNOWN
    }
}

sealed interface LostFoundResult<out T> {
    data class Success<T>(val value: T) : LostFoundResult<T>
    data class Failure(
        val code: LostFoundErrorCode,
        val message: String,
        val retryAfterSeconds: Int = 0,
    ) : LostFoundResult<Nothing>
}

sealed interface LostFoundSubmitOutcome {
    data class PublishedAndSaved(val response: LostFoundCreateResponse) : LostFoundSubmitOutcome
    data class PublishedCredentialSaveFailed(
        val response: LostFoundCreateResponse,
        val storageMessage: String,
    ) : LostFoundSubmitOutcome
    data class ResultUnknown(val message: String) : LostFoundSubmitOutcome
    data class Rejected(
        val code: LostFoundErrorCode,
        val message: String,
        val retryAfterSeconds: Int = 0,
    ) : LostFoundSubmitOutcome
}

@Serializable
data class LostFoundMeta(
    val serviceMode: LostFoundServiceMode = LostFoundServiceMode.NORMAL,
    val imagesAllowed: Boolean = true,
    val maxImages: Int = LOST_FOUND_MAX_IMAGES,
    val categories: List<LostFoundCategory> = LostFoundCategory.entries,
    val campuses: List<LostFoundCampus> = LostFoundCampus.entries,
    val powDifficulty: Int = 16,
    val retentionDays: Int = LOST_FOUND_RETENTION_DAYS,
)

@Serializable
data class LostFoundChallenge(
    val challengeId: String,
    val nonce: String,
    val difficulty: Int,
    val issuedAt: Long,
    val expiresAt: Long,
    val signature: String,
    val token: String,
)

@Serializable
data class LostFoundPostSummary(
    val id: String,
    val type: LostFoundPostType,
    val campus: LostFoundCampus,
    val category: LostFoundCategory,
    val title: String,
    val description: String = "",
    val location: String,
    val occurredAt: String = "",
    val hasContact: Boolean = false,
    val hasPickupLocation: Boolean = false,
    val thumbnailUrl: String = "",
    val imageCount: Int = 0,
    val createdAt: Long,
    val expiresAt: Long,
)

@Serializable
data class LostFoundImageView(
    val id: String,
    val width: Int = 0,
    val height: Int = 0,
    val thumbUrl: String,
    val fullUrl: String,
)

@Serializable
data class LostFoundPostDetail(
    val id: String,
    val type: LostFoundPostType,
    val campus: LostFoundCampus,
    val category: LostFoundCategory,
    val title: String,
    val description: String = "",
    val location: String,
    val contact: String = "",
    val pickupLocation: String = "",
    val occurredAt: String = "",
    val images: List<LostFoundImageView> = emptyList(),
    val createdAt: Long,
    val expiresAt: Long,
)

@Serializable
data class LostFoundCreatePayload(
    val type: LostFoundPostType,
    val campus: LostFoundCampus,
    val category: LostFoundCategory,
    val title: String,
    val description: String = "",
    val location: String,
    val contact: String = "",
    val pickupLocation: String = "",
    val occurredAt: String = "",
)

data class LostFoundCreateDraft(
    val type: LostFoundPostType,
    val campus: LostFoundCampus,
    val category: LostFoundCategory,
    val title: String,
    val description: String = "",
    val location: String,
    val contact: String = "",
    val pickupLocation: String = "",
    val occurredAt: String = "",
    val images: List<CompressedUploadImage> = emptyList(),
)

@Serializable
data class LostFoundCreateResponse(
    val id: String,
    val status: LostFoundPostStatus,
    val createdAt: Long,
    val expiresAt: Long,
    val manageToken: String,
    val notice: String = "",
)

@Serializable
data class LostFoundMyPostRecord(
    val id: String,
    val manageToken: String,
    val type: LostFoundPostType,
    val campus: LostFoundCampus,
    val category: LostFoundCategory,
    val title: String,
    val status: LostFoundPostStatus,
    val createdAt: Long,
    val expiresAt: Long,
    val reportCount: Int = 0,
)

@Serializable
data class LostFoundMyPostStatusRequestItem(
    val id: String,
    val manageToken: String,
)

@Serializable
data class LostFoundMyPostStatusItem(
    val id: String,
    val status: LostFoundPostStatus,
    val expiresAt: Long = 0L,
    val reportCount: Int = 0,
)

@Serializable
data class LostFoundReportResult(
    val accepted: Boolean,
    val folded: Boolean,
)

@Serializable
data class LostFoundResolveResponse(
    val id: String,
    val status: LostFoundPostStatus,
    val resolvedAt: Long = 0L,
)

data class LostFoundFeedPage(
    val items: List<LostFoundPostSummary>,
    val nextCursor: String,
)

internal fun runeLength(text: String): Int = text.codePointCount(0, text.length)

private fun containsIllegalControl(text: String, allowNewline: Boolean): Boolean {
    for (ch in text) {
        if (ch == '\n' || ch == '\r' || ch == '\t') {
            if (!allowNewline) return true
            continue
        }
        val type = Character.getType(ch)
        if (type == Character.CONTROL.toInt() || ch == '\u0000') {
            return true
        }
    }
    return false
}

/**
 * Mirrors server-side validation rules so users get immediate feedback before computing PoW.
 */
fun validateCreateDraft(draft: LostFoundCreateDraft): String? {
    val title = draft.title.trim().replace("\r\n", "\n")
    if (title.isEmpty()) return "请填写标题"
    if (containsIllegalControl(title, allowNewline = false)) return "标题包含不支持的控制字符"
    val titleLen = runeLength(title)
    if (titleLen < 2 || titleLen > 60) return "标题长度须在 2–60 个字之间"

    val desc = draft.description.trim().replace("\r\n", "\n")
    if (desc.isNotEmpty()) {
        if (containsIllegalControl(desc, allowNewline = true)) return "详细说明包含不支持的控制字符"
        if (runeLength(desc) > 400) return "详细说明不能超过 400 个字"
    }

    val locLabel = if (draft.type == LostFoundPostType.FOUND) "拾获地点" else "遗失地点"
    val location = draft.location.trim().replace("\r\n", "\n")
    if (location.isEmpty()) return "请填写$locLabel"
    if (containsIllegalControl(location, allowNewline = false)) return "${locLabel}包含不支持的控制字符"
    val locLen = runeLength(location)
    if (locLen < 2 || locLen > 80) return "${locLabel}长度须在 2–80 个字之间"

    val contact = draft.contact.trim().replace("\r\n", "\n")
    if (contact.isNotEmpty()) {
        if (containsIllegalControl(contact, allowNewline = false)) return "联系方式包含不支持的控制字符"
        val len = runeLength(contact)
        if (len < 4 || len > 80) return "联系方式长度须在 4–80 个字之间"
    }

    val pickup = draft.pickupLocation.trim().replace("\r\n", "\n")
    if (draft.type == LostFoundPostType.FOUND) {
        if (pickup.isNotEmpty()) {
            if (containsIllegalControl(pickup, allowNewline = false)) return "暂存/领取地点包含不支持的控制字符"
            val len = runeLength(pickup)
            if (len < 2 || len > 80) return "暂存/领取地点长度须在 2–80 个字之间"
        }
        if (contact.isEmpty() && pickup.isEmpty()) {
            return "招领时联系方式与暂存/领取地点至少填写一项"
        }
    } else if (contact.isEmpty()) {
        return "寻物时联系方式为必填项"
    }

    val occurred = draft.occurredAt.trim()
    if (occurred.isNotEmpty()) {
        if (containsIllegalControl(occurred, allowNewline = false) || runeLength(occurred) > 40) {
            return "时间格式无效"
        }
    }

    if (draft.images.size > LOST_FOUND_MAX_IMAGES) {
        return "最多上传 $LOST_FOUND_MAX_IMAGES 张图片"
    }
    return null
}

fun formatRemainingDays(expiresAtSec: Long, nowSec: Long): String {
    val remaining = expiresAtSec - nowSec
    if (remaining <= 0L) return "已过期"
    val hours = (remaining + 3599L) / 3600L
    return if (hours >= 24L) {
        val days = (remaining + 86399L) / 86400L
        "剩 ${days} 天"
    } else {
        "剩 ${hours} 小时"
    }
}

fun formatShortTime(unixSec: Long): String =
    if (unixSec <= 0L) "" else SHORT_TIME_FORMAT.format(Instant.ofEpochSecond(unixSec))
