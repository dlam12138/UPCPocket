package com.upcpocket.app.upcauth

import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference

/**
 * 强智教务系统（jwxt.upc.edu.cn）业务 Cookie。
 *
 * 仅允许 `jwxt.upc.edu.cn` 主机及 `/`、`/jsxsd` 路径；仅驻留运行期内存，
 * `toString()` 固定脱敏。
 */
data class UpcJwxtCookie(
    val name: String,
    val value: String,
    val domain: String = UpcJwxtAuthEndpoints.HOST,
    val path: String = "/",
    val secure: Boolean = false,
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
            "教务 Cookie 只能属于 ${UpcJwxtAuthEndpoints.HOST}"
        }
        require(path in ALLOWED_PATHS) {
            "教务 Cookie 路径仅允许 / 或 /jsxsd"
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

/** 教务系统固定认证端点常量；所有实际请求均走 HTTPS。 */
object UpcJwxtAuthEndpoints {
    const val CAS_HOST = "cas.upc.edu.cn"
    const val HOST = "jwxt.upc.edu.cn"
    const val BASE = "https://jwxt.upc.edu.cn"
    const val SSO_PATH = "/sso.jsp"
    const val SSO_URL = "$BASE$SSO_PATH"
    const val LOGIN_TO_XK_PATH = "/jsxsd/xk/LoginToXk"
    const val MAIN_PATH = "/jsxsd/framework/xsMainV.htmlx"
    const val MAIN_URL = "$BASE$MAIN_PATH"
    const val PROFILE_PATH = "/jsxsd/grxx/xsxx"
    const val INTERACTION_URL = SSO_URL
    internal const val MAX_HANDOFF_HOPS = 6
}

/** 固定教务认证失败语义；不携带上游正文、账号、密码、学号或票据。 */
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
        /** 仅 INTERACTION_REQUIRED 时提供固定教务登录入口，不含账号或票据。 */
        val interactionUrl: String? = null,
    ) : UpcJwxtAuthResult
}

/**
 * 强智本科教务系统认证适配契约。
 *
 * 每次认证只返回绑定账号引用的 `jwxt.upc.edu.cn` 内存 Cookie，不泄漏 CAS Cookie 或明文凭据；
 * 业务层在采纳会话前仍须通过 `/jsxsd/grxx/xsxx` 完成本人学号核验。
 */
interface JwxtAuthenticator {
    suspend fun authenticate(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: Long,
    ): UpcJwxtAuthResult

    /** 立即递增内部认证代次并清理内存会话；不执行网络请求。 */
    fun clearSession()
}
