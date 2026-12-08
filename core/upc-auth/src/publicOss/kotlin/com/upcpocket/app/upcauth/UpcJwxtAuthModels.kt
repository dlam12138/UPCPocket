package com.upcpocket.app.upcauth

import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference

/** 教务内存 Cookie 容器；公开版不连接真实校内主机。 */
data class UpcJwxtCookie(
    val name: String,
    val value: String,
    val domain: String = UpcJwxtAuthEndpoints.HOST,
    val path: String = "/",
    val secure: Boolean = true,
    val httpOnly: Boolean = true,
    val expiresAtEpochSeconds: Long? = null,
    val hostOnly: Boolean = true,
) {
    init {
        require(name.matches(COOKIE_NAME_REGEX)) { "非法 Cookie 名" }
        require(value.isNotEmpty() && value.length <= 4096 && value.all { it in '\u0021'..'\u007e' }) {
            "非法 Cookie 值"
        }
        require(domain == UpcJwxtAuthEndpoints.HOST) {
            "教务 Cookie 仅允许绑定 ${UpcJwxtAuthEndpoints.HOST}"
        }
        require(path in ALLOWED_PATHS) {
            "教务 Cookie 路径非法"
        }
        require(expiresAtEpochSeconds == null || expiresAtEpochSeconds > 0) {
            "非法 Cookie 到期时间"
        }
    }

    override fun toString(): String =
        "UpcJwxtCookie(name=$name, domain=$domain, path=$path, value=[REDACTED])"

    companion object {
        val ALLOWED_PATHS = setOf("/", "/jsxsd")
        private val COOKIE_NAME_REGEX = Regex("[!#$%&'*+\\-.^_`|~0-9A-Za-z]{1,256}")
    }
}

/** 教务系统校内认证与接口已于 2026-12-08 闭源，公开版仅保留占位端点。 */
object UpcJwxtAuthEndpoints {
    const val CAS_HOST = "closed-source.invalid"
    const val HOST = "closed-source.invalid"
    const val BASE = "https://closed-source.invalid"
    const val SSO_PATH = ""
    const val SSO_URL = "https://closed-source.invalid"
    const val LOGIN_TO_XK_PATH = ""
    const val MAIN_PATH = ""
    const val MAIN_URL = "https://closed-source.invalid"
    const val PROFILE_PATH = ""
    const val INTERACTION_URL = "https://closed-source.invalid"
}

enum class UpcJwxtAuthFailure {
    INVALID_CREDENTIALS,
    INTERACTION_REQUIRED,
    NETWORK_UNAVAILABLE,
    TLS_ERROR,
    UPSTREAM_ERROR,
    PROTOCOL_ERROR,
    ACCOUNT_UNAVAILABLE,
    ACCOUNT_CHANGED,
    ACCESS_DENIED,
    BUSY,
}

sealed interface UpcJwxtAuthResult {
    data class Success(
        val binding: SchoolAccountReference,
        val cookies: List<UpcJwxtCookie>,
    ) : UpcJwxtAuthResult {
        override fun toString(): String =
            "UpcJwxtAuthResult.Success(binding=[REDACTED], cookieCount=${cookies.size})"
    }

    data class Failure(
        val reason: UpcJwxtAuthFailure,
        val interactionUrl: String? = null,
    ) : UpcJwxtAuthResult
}

interface JwxtAuthenticator {
    suspend fun authenticate(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: Long,
    ): UpcJwxtAuthResult

    fun clearSession()
}
