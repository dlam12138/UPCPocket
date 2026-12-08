package com.upcpocket.app.upcauth

import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference

/** e站通内存 Cookie 容器；公开版不连接真实校内主机。 */
data class UpcServicePortalCookie(
    val name: String,
    val value: String,
    val domain: String = HOST,
    val path: String = "/",
    val secure: Boolean = true,
    val httpOnly: Boolean = true,
    val expiresAtEpochSeconds: Long? = null,
    val hostOnly: Boolean = true,
) {
    init {
        require(name.matches(Regex("[!#$%&'*+\\-.^_`|~0-9A-Za-z]{1,256}"))) { "非法 Cookie 名" }
        require(value.length <= 4096 && value.all { it in '\u0021'..'\u007e' }) { "非法 Cookie 值" }
        require(domain == HOST) { "Cookie 仅允许绑定闭源占位主机" }
        require(path.startsWith("/") && path.none { it == '\r' || it == '\n' || it == '\u0000' }) {
            "非法 Cookie 路径"
        }
        require(expiresAtEpochSeconds == null || expiresAtEpochSeconds > 0) { "非法 Cookie 到期时间" }
    }

    override fun toString(): String =
        "UpcServicePortalCookie(name=$name, value=[REDACTED], domain=$domain, path=$path, " +
            "secure=$secure, httpOnly=$httpOnly, expiresAtEpochSeconds=$expiresAtEpochSeconds, " +
            "hostOnly=$hostOnly)"

    companion object {
        const val HOST = "closed-source.invalid"
    }
}

enum class UpcServicePortalAuthFailure {
    INVALID_CREDENTIALS,
    INTERACTION_REQUIRED,
    NETWORK_UNAVAILABLE,
    TLS_ERROR,
    UPSTREAM_ERROR,
    PROTOCOL_ERROR,
    ACCOUNT_UNAVAILABLE,
    ACCOUNT_CHANGED,
    ACCESS_DENIED,
    IDENTITY_MISMATCH,
    BUSY,
}

enum class UpcServicePortalAuthSource {
    PASSWORD,
    BOUND_SSO,
    VERIFIED_WEB,
}

sealed interface UpcServicePortalAuthResult {
    data class Success(
        val binding: SchoolAccountReference,
        val cookies: List<UpcServicePortalCookie>,
        val source: UpcServicePortalAuthSource,
    ) : UpcServicePortalAuthResult {
        override fun toString(): String =
            "UpcServicePortalAuthResult.Success(binding=[REDACTED], cookies=[REDACTED], source=$source)"
    }

    data class Failure(val reason: UpcServicePortalAuthFailure) : UpcServicePortalAuthResult
}

interface ServicePortalAuthenticator {
    suspend fun authenticate(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: Long,
    ): UpcServicePortalAuthResult

    fun clearSession()
}
