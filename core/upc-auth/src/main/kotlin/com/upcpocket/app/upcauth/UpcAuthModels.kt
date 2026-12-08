package com.upcpocket.app.upcauth

import com.upcpocket.app.account.api.SchoolAccountId

internal const val UPC_AUTH_CLOSED_SOURCE_MESSAGE =
    "接学校相关部门通知，因安全因素，该校内接口已闭源并停止在本开源项目中提供。"

/** 仅允许在内存使用的脱敏业务 Cookie 容器；公开版不连接真实校内主机。 */
data class UpcAuthCookie(
    val name: String,
    val value: String,
    val domain: String = HOST,
    val path: String = "/",
    val secure: Boolean = true,
    val httpOnly: Boolean = true,
    val expiresAtEpochSeconds: Long? = null,
) {
    init {
        require(name.matches(COOKIE_NAME_REGEX)) { "非法 Cookie 名" }
        require(value.isNotEmpty() && value.length <= 4096 && value.all { it in '\u0021'..'\u007e' }) {
            "非法 Cookie 值"
        }
        require(domain == HOST) { "Cookie 仅允许绑定闭源占位主机 $HOST" }
        require(path.startsWith("/") && path.none { it == '\r' || it == '\n' || it == '\u0000' }) {
            "非法 Cookie 路径"
        }
        require(expiresAtEpochSeconds == null || expiresAtEpochSeconds > 0) { "非法 Cookie 到期时间" }
    }

    override fun toString(): String =
        "UpcAuthCookie(name=$name, domain=$domain, path=$path, value=[REDACTED])"

    companion object {
        const val HOST = "closed-source.invalid"
        private val COOKIE_NAME_REGEX = Regex("[!#$%&'*+\\-.^_`|~0-9A-Za-z]{1,256}")
    }
}

enum class UpcAuthFailure {
    INVALID_CREDENTIALS,
    INTERACTION_REQUIRED,
    NETWORK_UNAVAILABLE,
    TLS_ERROR,
    UPSTREAM_ERROR,
    PROTOCOL_ERROR,
    ACCOUNT_UNAVAILABLE,
    ACCOUNT_CHANGED,
    ACCESS_DENIED,
}

sealed interface UpcAuthResult {
    data class Success(val cookies: List<UpcAuthCookie>) : UpcAuthResult {
        override fun toString(): String = "UpcAuthResult.Success(cookieCount=${cookies.size})"
    }

    data class Failure(
        val reason: UpcAuthFailure,
        val interactionUrl: String? = null,
    ) : UpcAuthResult
}

/** 课表认证契约；公开版仅保留接口骨架并 fail-closed。 */
interface TimetableAuthenticator {
    suspend fun authenticate(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: Long,
    ): UpcAuthResult
}
