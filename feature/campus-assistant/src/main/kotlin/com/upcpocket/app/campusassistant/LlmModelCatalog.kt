package com.upcpocket.app.campusassistant

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

sealed interface ModelListOutcome {
    data class Success(val models: List<LlmModel>) : ModelListOutcome
    data object MissingKey : ModelListOutcome
    data object InvalidEndpoint : ModelListOutcome
    data object AuthenticationFailed : ModelListOutcome
    data object RateLimited : ModelListOutcome
    data object Unavailable : ModelListOutcome
    data object InvalidResponse : ModelListOutcome
}

/** Explicit user-initiated model discovery. No prompt or model output is sent. */
class LlmModelCatalog internal constructor(
    private val store: CampusAssistantConfigStore,
    builder: OkHttpClient.Builder,
    private val minIntervalMillis: Long = 1_000,
    private val clockMillis: () -> Long = { System.nanoTime() / 1_000_000 },
    private val allowPrivateForTests: Boolean = false,
) {
    constructor(store: CampusAssistantConfigStore) : this(store, OkHttpClient.Builder())

    private val client = builder
        .apply { if (!allowPrivateForTests) dns(PublicOnlyDns) }
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()
    private var lastStarted: Long? = null
    private var inFlight = false

    suspend fun fetch(endpoint: String, apiKey: String?): ModelListOutcome {
        val endpointUrl = try { httpsUrl(endpoint, allowPrivateForTests) } catch (_: IllegalArgumentException) { return ModelListOutcome.InvalidEndpoint }
        val suffix = "/chat/completions"
        val path = endpointUrl.encodedPath.trimEnd('/')
        if (!path.endsWith(suffix) || endpointUrl.query != null) return ModelListOutcome.InvalidEndpoint
        val url = endpointUrl.newBuilder().encodedPath(path.removeSuffix(suffix) + "/models").build()
        if (url.origin() != endpointUrl.origin()) return ModelListOutcome.InvalidEndpoint
        val rawKey = apiKey?.takeIf { it.isNotBlank() } ?: try { store.keyForOrigin(endpoint) } catch (_: Exception) { null }
            ?: return ModelListOutcome.MissingKey
        val key = normalizeLlmApiKey(rawKey) ?: return ModelListOutcome.MissingKey
        synchronized(this) {
            val now = clockMillis()
            if (inFlight || lastStarted?.let { now - it < minIntervalMillis } == true) return ModelListOutcome.RateLimited
            inFlight = true
            lastStarted = now
        }
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key").get().build()
        return try { suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resume(ModelListOutcome.Unavailable)
                }
                override fun onResponse(call: Call, response: Response) {
                    val outcome = response.use {
                        when {
                            it.code == 401 || it.code == 403 -> ModelListOutcome.AuthenticationFailed
                            it.code == 429 -> ModelListOutcome.RateLimited
                            !it.isSuccessful -> ModelListOutcome.Unavailable
                            it.body == null || (it.body?.contentLength() ?: -1) > MAX_MODEL_RESPONSE -> ModelListOutcome.InvalidResponse
                            else -> try {
                                val source = it.body!!.source()
                                source.request(MAX_MODEL_RESPONSE + 1)
                                if (source.buffer.size > MAX_MODEL_RESPONSE) ModelListOutcome.InvalidResponse
                                else when (val parsed = parseModelList(source.readUtf8())) {
                                    is ModelListOutcome.Success -> ModelListOutcome.Success(parsed.models.filterNot {
                                        sensitiveText(it.id, key) || sensitiveText(it.displayName, key)
                                    })
                                    else -> parsed
                                }
                            } catch (_: IOException) { ModelListOutcome.Unavailable }
                              catch (_: Exception) { ModelListOutcome.InvalidResponse }
                        }
                    }
                    if (continuation.isActive) continuation.resume(outcome)
                }
            })
        } } finally { synchronized(this) { inFlight = false } }
    }
}

private const val MAX_MODEL_RESPONSE = 262_144L

internal fun parseModelList(body: String): ModelListOutcome = try {
    val items = Json.parseToJsonElement(body).jsonObject.getValue("data").jsonArray
    require(items.size <= 500)
    val models = items.mapNotNull { item ->
        val model = item.jsonObject
        val id = model["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
        if (id.isBlank() || id.length > 128 || id.any { it.isISOControl() }) return@mapNotNull null
        val displayName = model["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() && it.length <= 128 && it.none(Char::isISOControl) } ?: id
        val window = model["context_window"]?.jsonPrimitive?.intOrNull?.takeIf { it in 1..10_000_000 }
        LlmModel(id, displayName, window)
    }.distinctBy { it.id }
    ModelListOutcome.Success(models)
} catch (_: Exception) { ModelListOutcome.InvalidResponse }
