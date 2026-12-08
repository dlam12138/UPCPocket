@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.grades

import com.upcpocket.app.upcauth.UpcAuthCookie
import okhttp3.OkHttpClient

internal enum class GradesRemoteFailure {
    ACCESS_DENIED,
    AUTH_REQUIRED,
    NETWORK,
    TIMEOUT,
    TLS,
    TOO_LARGE,
    HTTP,
    UPSTREAM,
    SCHEMA,
    PROTOCOL,
}

internal class GradesRemoteException(
    val failure: GradesRemoteFailure,
) : Exception(failure.name, null, false, false)

internal data class GradesHttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
) {
    override fun toString(): String = "GradesHttpRequest([REDACTED])"
}

internal class GradesHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase()]?.lastOrNull()

    fun text(): String = body.toString(Charsets.UTF_8)
}

internal interface GradesHttpTransport {
    suspend fun execute(request: GradesHttpRequest): GradesHttpResponse
}

/** 校内成绩传输已闭源，公开版不连接网络。 */
internal class OkHttpGradesTransport(
    private val client: OkHttpClient = OkHttpClient(),
    private val maxBytes: Long = 4L * 1024L * 1024L,
) : GradesHttpTransport {
    override suspend fun execute(request: GradesHttpRequest): GradesHttpResponse =
        throw GradesRemoteException(GradesRemoteFailure.ACCESS_DENIED)
}

internal object GradesHost {
    const val APP_HOST = "closed-source.invalid"
    const val PAGE_URL = "https://closed-source.invalid"
    const val INDEX_URL = "https://closed-source.invalid"
    const val DATA_URL = "https://closed-source.invalid"
}
internal interface GradesRemote {
    suspend fun getIndex(cookies: List<UpcAuthCookie>): GradesIndex
    suspend fun getTerm(cookies: List<UpcAuthCookie>, term: GradesTerm): List<GradesCourse>
}
/** 保留离线模型和签名，在线调用固定拒绝。 */
internal class GradesApi internal constructor(
    private val transport: GradesHttpTransport = OkHttpGradesTransport(),
    private val clock: () -> Long = System::currentTimeMillis,
) : GradesRemote {
    override suspend fun getIndex(cookies: List<UpcAuthCookie>): GradesIndex =
        throw GradesRemoteException(GradesRemoteFailure.ACCESS_DENIED)
    override suspend fun getTerm(cookies: List<UpcAuthCookie>, term: GradesTerm): List<GradesCourse> =
        throw GradesRemoteException(GradesRemoteFailure.ACCESS_DENIED)
}
