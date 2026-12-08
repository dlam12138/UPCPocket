@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.timetable

import com.upcpocket.app.platform.diagnostics.*
import okhttp3.OkHttpClient

internal data class TimetableHttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

internal class TimetableHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase()]?.lastOrNull()
}

internal enum class TimetableTransportFailure {
    NETWORK,
    TIMEOUT,
    TLS,
    TOO_LARGE,
}

internal class TimetableTransportException(val failure: TimetableTransportFailure) :
    Exception(null, null, false, false)

internal interface TimetableHttpTransport {
    suspend fun execute(request: TimetableHttpRequest): TimetableHttpResponse
}

/** 公开版不创建任何网络请求。 */
internal class OkHttpTimetableTransport(
    private val client: OkHttpClient = OkHttpClient(),
    private val maxBytes: Long = 2L * 1024L * 1024L,
) : TimetableHttpTransport {
    override suspend fun execute(request: TimetableHttpRequest): TimetableHttpResponse =
        throw TimetableApiException(TimetableErrorCode.ACCESS_DENIED)
}

@kotlinx.serialization.Serializable
data class TimetableCookie(
    val name: String,
    val value: String,
    val domain: String = "closed-source.invalid",
    val path: String = "/",
    val secure: Boolean = true,
    val httpOnly: Boolean = true,
    val expiresAtEpochSeconds: Long? = null,
) {
    init {
        require(name.matches(Regex("[!#$%&'*+\\-.^_`|~0-9A-Za-z]{1,256}"))) { "非法 Cookie 名" }
        require(value.length <= 4096 && value.all { it in '\u0021'..'\u007e' }) { "非法 Cookie 值" }
        require(domain == UpcTimetableHost.APP_HOST) { "课表 Cookie 只能属于 closed-source.invalid" }
        require(path.startsWith("/") && path.none { it == '\r' || it == '\n' || it == '\u0000' }) {
            "非法 Cookie 路径"
        }
        require(expiresAtEpochSeconds == null || expiresAtEpochSeconds > 0) { "非法 Cookie 到期时间" }
    }

    fun matches(host: String, path: String, secure: Boolean, nowEpochSeconds: Long): Boolean {
        if (host != domain) return false
        if (this.secure && !secure) return false
        if (expiresAtEpochSeconds != null && expiresAtEpochSeconds <= nowEpochSeconds) return false
        if (this.path == "/") return true
        if (path == this.path) return true
        if (!path.startsWith(this.path)) return false
        return this.path.endsWith("/") || path[this.path.length] == '/'
    }

    override fun toString(): String =
        "TimetableCookie(name=$name, domain=$domain, path=$path, value=[REDACTED])"
}

internal object UpcTimetableHost {
    const val APP_HOST = "closed-source.invalid"
    const val INDEX_URL = "https://closed-source.invalid"
    const val WEEK_URL = "https://closed-source.invalid"
    const val PAGE_URL = "https://closed-source.invalid"
}

class TimetableApiException(
    val code: TimetableErrorCode,
    val network: Boolean = false,
    val detail: DiagnosticDetail? = null,
    val httpStatus: Int? = null,
    val responseBytes: Int? = null,
    val exceptionType: DiagnosticExceptionType? = null,
    val mediaType: DiagnosticMediaType? = null,
    val bodyType: DiagnosticBodyType? = null,
) : Exception(null, null, false, false)

/** 保留公开签名；校内同步接口固定拒绝，不能通过注入传输恢复在线协议。 */
class TimetableApi internal constructor(
    private val transport: TimetableHttpTransport,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor() : this(OkHttpTimetableTransport())
    suspend fun getIndex(
        cookies: List<TimetableCookie>,
        operationId: String? = null,
        diagnosticOperation: DiagnosticOperation? = null,
    ): TimetableIndex = throw TimetableApiException(TimetableErrorCode.ACCESS_DENIED)
    suspend fun getWeek(
        cookies: List<TimetableCookie>,
        term: TimetableTerm,
        week: Int,
        operationId: String? = null,
        diagnosticOperation: DiagnosticOperation? = null,
    ): TimetableWeek = throw TimetableApiException(TimetableErrorCode.ACCESS_DENIED)
}
