package com.upcpocket.app.jwxt.data

import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.upcauth.UpcJwxtAuthEndpoints
import com.upcpocket.app.upcauth.UpcJwxtCookie
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 仅限 `jwxt.upc.edu.cn` 的运行期内存 Cookie 容器。 */
internal class JwxtSession(
    cookies: List<UpcJwxtCookie>,
    val owner: SchoolAccountReference,
) : CookieJar {
    private val values = mutableListOf<Cookie>()

    init {
        val nowSeconds = System.currentTimeMillis() / 1000
        try {
            cookies.asSequence()
                .filter { it.domain == UpcJwxtAuthEndpoints.HOST }
                .filter { it.path in UpcJwxtCookie.ALLOWED_PATHS }
                .filter { cookie -> cookie.expiresAtEpochSeconds?.let { it > nowSeconds } != false }
                .forEach { cookie ->
                    val builder = Cookie.Builder()
                        .name(cookie.name)
                        .value(cookie.value)
                        .path(cookie.path)
                    if (cookie.hostOnly) builder.hostOnlyDomain(UpcJwxtAuthEndpoints.HOST)
                    else builder.domain(UpcJwxtAuthEndpoints.HOST)
                    if (cookie.secure) builder.secure()
                    if (cookie.httpOnly) builder.httpOnly()
                    cookie.expiresAtEpochSeconds?.let { seconds ->
                        builder.expiresAt(seconds.coerceAtMost(Long.MAX_VALUE / 1000) * 1000)
                    }
                    values += builder.build()
                }
        } catch (_: IllegalArgumentException) {
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        if (values.isEmpty()) throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (url.scheme != "https" || url.host != UpcJwxtAuthEndpoints.HOST) return
        cookies.asSequence()
            .filter { it.domain == UpcJwxtAuthEndpoints.HOST && it.path in UpcJwxtCookie.ALLOWED_PATHS }
            .forEach { cookie ->
                values.removeAll { it.name == cookie.name && it.path == cookie.path }
                if (cookie.expiresAt > System.currentTimeMillis() && values.size < 64) {
                    values += cookie
                }
            }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (url.scheme != "https" || url.host != UpcJwxtAuthEndpoints.HOST) return emptyList()
        val now = System.currentTimeMillis()
        values.removeAll { it.expiresAt <= now }
        return values.filter { it.matches(url) }.toList()
    }

    @Synchronized
    fun clear() = values.clear()

    override fun toString(): String = "JwxtSession([REDACTED])"
}

/** 教务只读端点路径白名单（禁止任何写操作端点）。 */
internal enum class JwxtEndpoint(val path: String) {
    PROFILE("/jsxsd/grxx/xsxx"),
    GRADES_QUERY("/jsxsd/kscj/cjcx_query"),
    GRADES_LIST("/jsxsd/kscj/cjcx_list"),
    GRADES_DETAIL("/jsxsd/kscj/pscj_list.do"),
    EXAMS_ARRANGEMENT_QUERY("/jsxsd/xsks/xsksap_query"),
    EXAMS_ARRANGEMENT_LIST("/jsxsd/xsks/xsksap_list"),
    EXAMS_IN_CLASS_QUERY("/jsxsd/xsks/xsstk_query"),
    EXAMS_IN_CLASS_LIST("/jsxsd/xsks/xsstk_list"),
    EXAMS_LEVEL_LIST("/jsxsd/kscj/djkscj_list"),
    EXAMS_DEFERRED_QUERY("/jsxsd/kscj/hksq_query"),
    EXAMS_DEFERRED_LIST("/jsxsd/kscj/hksq_list"),
    EXAMS_MAKEUP_QUERY("/jsxsd/kscj/bkbm_query"),
    PLAN_EXECUTION("/jsxsd/pyfa/pyfa_query"),
    PLAN_COMPLETION_INDEX("/jsxsd/xxwcqk/xxwcqk_idxOnkcz_10425.do"),
    PLAN_COMPLETION_LIST("/jsxsd/xxwcqk/xxwcqkOnkcz_10425.do"),
    SCHEDULE_TIMETABLE("/jsxsd/xskb/xskb_list.do"),
    SCHEDULE_CALENDAR("/jsxsd/jxzl/jxzl_query"),
    SELECTION_RESULT_QUERY("/jsxsd/xkgl/xsxkjgcx"),
    SELECTION_RESULT_LIST("/jsxsd/xkgl/loadXsxkjgList"),
    SELECTION_PRE_QUERY("/jsxsd/xkgl/xsyxcx"),
    SELECTION_PRE_LIST("/jsxsd/xkgl/loadYxxkList"),
    SELECTION_PROGRESS_QUERY("/jsxsd/xkgl/skjhQuery.do"),
    SELECTION_PROGRESS_LIST("/jsxsd/xkgl/skjhxx"),
    CLASSROOM_QUERY("/jsxsd/kbcx/kbxx_classroom"),
    CLASSROOM_BUILDINGS_AJAX("/jsxsd/kbcx/getJxlByAjax"),
    CLASSROOM_INIT_JC("/jsxsd/kbxx/initJc"),
    CLASSROOM_GRID("/jsxsd/kbcx/kbxx_classroom_ifr"),
    GRADUATION_LIST("/jsxsd/bygl/bygl_ckxsList"),
    WARNING_LIST("/jsxsd/xsxj/xsyjxx.do"),
    STATUS_CHANGE_LIST("/jsxsd/xsxj/xsydxx.do"),
    NOTICES_ANNOUNCEMENT("/jsxsd/ggly/ysgg_query"),
    NOTICES_MESSAGE("/jsxsd/ggly/xxtz_query"),
    NOTICES_LEAVE("/jsxsd/ggly/ysly_query"),
}

internal interface JwxtRemoteDataSource {
    suspend fun get(
        session: JwxtSession,
        endpoint: JwxtEndpoint,
        query: Map<String, String> = emptyMap(),
    ): String

    suspend fun postForm(
        session: JwxtSession,
        endpoint: JwxtEndpoint,
        form: Map<String, String> = emptyMap(),
    ): String
}

/**
 * 强智教务系统只读 HTTP 客户端。
 *
 * - 严格限定 `https://jwxt.upc.edu.cn` 与只读白名单路径；
 * - 禁止自动跟随重定向；
 * - 响应体严格限制 4 MiB 上限；
 * - 完整支持协程取消（取消时立即中止底层 OkHttp Call）。
 */
internal class JwxtHttpClient(
    private val baseClient: OkHttpClient = DEFAULT_CLIENT,
) : JwxtRemoteDataSource {

    override suspend fun get(
        session: JwxtSession,
        endpoint: JwxtEndpoint,
        query: Map<String, String>,
    ): String {
        val url = buildUrl(endpoint, query)
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Referer", UpcJwxtAuthEndpoints.MAIN_URL)
            .build()
        return execute(session, request)
    }

    override suspend fun postForm(
        session: JwxtSession,
        endpoint: JwxtEndpoint,
        form: Map<String, String>,
    ): String {
        val url = buildUrl(endpoint, emptyMap())
        val body = FormBody.Builder().apply {
            form.forEach { (key, value) -> add(key, value) }
        }.build()
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Origin", UpcJwxtAuthEndpoints.BASE)
            .header("Referer", UpcJwxtAuthEndpoints.MAIN_URL)
            .build()
        return execute(session, request)
    }

    private fun buildUrl(endpoint: JwxtEndpoint, query: Map<String, String>): HttpUrl {
        val url = "${UpcJwxtAuthEndpoints.BASE}${endpoint.path}".toHttpUrl()
        if (url.scheme != "https" || url.host != UpcJwxtAuthEndpoints.HOST) {
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        return if (query.isEmpty()) {
            url
        } else {
            url.newBuilder().apply {
                query.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()
        }
    }

    private suspend fun execute(session: JwxtSession, request: Request): String {
        currentCoroutineContext().ensureActive()
        val client = baseClient.newBuilder()
            .cookieJar(session)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        return withContext(Dispatchers.IO) {
            try {
                suspendCancellableCoroutine { continuation ->
                    val call = client.newCall(request)
                    continuation.invokeOnCancellation { call.cancel() }
                    call.enqueue(object : Callback {
                        override fun onFailure(call: Call, e: IOException) {
                            if (continuation.isCancelled) return
                            val failure = when (e) {
                                is SSLException -> JwxtFailure.TLS_ERROR
                                is InterruptedIOException -> JwxtFailure.NETWORK_UNAVAILABLE
                                else -> JwxtFailure.NETWORK_UNAVAILABLE
                            }
                            continuation.resumeWithException(JwxtException(failure))
                        }

                        override fun onResponse(call: Call, response: Response) {
                            try {
                                response.use { res ->
                                    val text = readValidatedResponse(res)
                                    if (!continuation.isCancelled) {
                                        continuation.resume(text)
                                    }
                                }
                            } catch (ex: JwxtException) {
                                if (!continuation.isCancelled) continuation.resumeWithException(ex)
                            } catch (_: SSLException) {
                                if (!continuation.isCancelled) {
                                    continuation.resumeWithException(JwxtException(JwxtFailure.TLS_ERROR))
                                }
                            } catch (_: IOException) {
                                if (!continuation.isCancelled) {
                                    continuation.resumeWithException(JwxtException(JwxtFailure.NETWORK_UNAVAILABLE))
                                }
                            }
                        }
                    })
                }
            } catch (cancel: CancellationException) {
                throw cancel
            }
        }
    }

    private fun readValidatedResponse(response: Response): String {
        when (val code = response.code) {
            in 300..399 -> {
                val location = response.header("Location").orEmpty().lowercase()
                val isLoginRedirect = "cas.upc.edu.cn" in location ||
                    "/sso.jsp" in location ||
                    "/logon.do" in location
                throw JwxtException(
                    if (isLoginRedirect) JwxtFailure.SESSION_EXPIRED else JwxtFailure.UPSTREAM_ERROR,
                )
            }
            401, 403 -> throw JwxtException(JwxtFailure.ACCESS_DENIED)
            429 -> throw JwxtException(JwxtFailure.ACCESS_DENIED)
            in 500..599 -> throw JwxtException(JwxtFailure.UPSTREAM_ERROR)
            200 -> Unit
            else -> throw JwxtException(JwxtFailure.UPSTREAM_ERROR)
        }

        val body = response.body ?: throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        val declaredLength = body.contentLength()
        if (declaredLength > MAX_RESPONSE_BYTES) {
            throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
        }
        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        body.byteStream().use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_RESPONSE_BYTES) {
                    throw JwxtException(JwxtFailure.PROTOCOL_ERROR)
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray().toString(charset)
    }

    companion object {
        const val MAX_RESPONSE_BYTES = 4L * 1024L * 1024L
        private val DEFAULT_CLIENT = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .build()
    }
}
