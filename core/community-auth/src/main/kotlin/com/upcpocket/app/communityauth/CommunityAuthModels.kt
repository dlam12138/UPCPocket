package com.upcpocket.app.communityauth

import kotlinx.serialization.Serializable

const val COMMUNITY_AUTH_DEFAULT_BASE_URL = "https://dining.upcpocket.cn"
val DEFAULT_ALLOWED_EMAIL_DOMAINS = listOf("s.upc.edu.cn", "upc.edu.cn")

@Serializable
enum class CommunityAccountKind {
    STUDENT,
    STAFF,
    UNKNOWN,
    ;

    fun label(): String = when (this) {
        STUDENT -> "学生邮箱"
        STAFF -> "教职工邮箱"
        UNKNOWN -> "待核验身份"
    }
}

@Serializable
enum class CommunityOTPPurpose {
    REGISTER,
    RESET_PASSWORD,
}

@Serializable
data class CommunityUser(
    val id: String,
    val nickname: String,
    val status: String = "ACTIVE",
    val accountKind: CommunityAccountKind = CommunityAccountKind.UNKNOWN,
    val muteUntil: Long? = null,
    val createdAt: Long = 0L,
)

@Serializable
data class CommunityAuthResponse(
    val token: String,
    val expiresAt: Long,
    val user: CommunityUser,
)

@Serializable
data class CommunitySavedSession(
    val token: String,
    val expiresAt: Long,
    val user: CommunityUser,
)

@Serializable
data class CommunityAuthMeta(
    val serviceMode: String = "NORMAL",
    val powDifficulty: Int = 16,
    val allowedEmailDomains: List<String> = DEFAULT_ALLOWED_EMAIL_DOMAINS,
    val smtpAvailable: Boolean = true,
)

@Serializable
data class CommunityChallenge(
    val challengeId: String = "",
    val nonce: String = "",
    val difficulty: Int = 16,
    val issuedAt: Long = 0L,
    val expiresAt: Long = 0L,
    val signature: String = "",
    val token: String,
)

data class CommunityAuthError(
    val code: String,
    val message: String,
    val retryAfterSeconds: Int = 0,
    val httpStatus: Int = 0,
)

sealed interface CommunityAuthResult<out T> {
    data class Success<T>(val value: T) : CommunityAuthResult<T>
    data class Failure(val error: CommunityAuthError) : CommunityAuthResult<Nothing>
}

/** Public UI state exposed by [CommunityAuthRepository]. Never includes the raw bearer token. */
data class CommunityAuthState(
    val user: CommunityUser? = null,
    val meta: CommunityAuthMeta = CommunityAuthMeta(),
    val hydrated: Boolean = false,
    val localClearFailed: Boolean = false,
    val statusNotice: String? = null,
)

sealed interface CommunityLogoutResult {
    data class Revoked(val allDevices: Boolean) : CommunityLogoutResult
    data class CurrentSessionExpiredOnly(val localCleared: Boolean) : CommunityLogoutResult
    data class LocalOnly(val localCleared: Boolean) : CommunityLogoutResult
    data class LocalClearFailed(val allDevices: Boolean) : CommunityLogoutResult
    data class ServerRevokeFailed(val error: CommunityAuthError, val allDevices: Boolean) : CommunityLogoutResult
    data object SessionChanged : CommunityLogoutResult
}

fun validateCommunityEmail(
    raw: String,
    allowedDomains: List<String> = DEFAULT_ALLOWED_EMAIL_DOMAINS,
): String? {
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

fun validateCommunityOtpCode(raw: String): String? {
    val s = raw.trim()
    return if (s.length == 6 && s.all { it in '0'..'9' }) null else "请输入 6 位数字验证码"
}

fun validateCommunityNickname(raw: String): String? {
    val s = raw.trim()
    val len = s.codePointCount(0, s.length)
    return if (len in 2..16 && s.none { it.isISOControl() }) null else "昵称长度需为 2–16 个字符"
}

fun validateCommunityPassword(raw: String): String? {
    val bytes = raw.toByteArray(Charsets.UTF_8).size
    return if (raw.isNotBlank() && bytes in 8..72) null else "密码长度需为 8–72 位"
}

fun communityAuthErrorMessage(code: String, fallback: String = ""): String = when (code) {
    "INVALID_REQUEST" -> "请求格式不正确"
    "VALIDATION_FAILED" -> fallback.ifBlank { "输入内容不符合要求" }
    "EMAIL_DOMAIN_NOT_ALLOWED" -> "仅支持中国石油大学校园邮箱（@s.upc.edu.cn / @upc.edu.cn）"
    "EMAIL_ALREADY_REGISTERED" -> "该邮箱已注册，请直接登录或找回密码"
    "OTP_INVALID", "INVALID_OTP" -> "验证码不正确"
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
    "SERVICE_READ_ONLY" -> "服务当前处于只读维护状态"
    "DOWNSTREAM_UNAVAILABLE" -> "关联评价服务暂时不可用，请稍后重试注销"
    "NETWORK_ERROR" -> "网络连接失败，请稍后重试"
    else -> fallback.ifBlank { "网络或服务暂时不可用，请稍后重试" }
}
