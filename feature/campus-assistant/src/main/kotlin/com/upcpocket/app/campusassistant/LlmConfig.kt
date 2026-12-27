package com.upcpocket.app.campusassistant

import android.content.Context
import android.util.AtomicFile
import androidx.annotation.VisibleForTesting
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.platform.crypto.KeystoreAesGcmCrypto
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Serializable
data class LlmConfig(
    val version: Int = 1,
    val providerId: String = "deepseek_official",
    val endpoint: String = "https://api.deepseek.com/chat/completions",
    val model: String = "deepseek-chat",
    val apiKey: String,
    val boundOrigin: String,
) {
    override fun toString(): String = "LlmConfig([redacted])"
}

internal fun isDisallowedLlmAddress(addr: InetAddress): Boolean {
    if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
        addr.isSiteLocalAddress || addr.isMulticastAddress
    ) return true
    val b = addr.address
    if (b.size == 4) {
        val a0 = b[0].toInt() and 0xFF
        val a1 = b[1].toInt() and 0xFF
        val a2 = b[2].toInt() and 0xFF
        if (a0 == 0) return true // 0.0.0.0/8
        if (a0 == 100 && a1 in 64..127) return true // CGNAT 100.64.0.0/10
        if (a0 == 169 && a1 == 254) return true // link-local / cloud metadata
        if (a0 == 192 && a1 == 0 && a2 == 0) return true // IETF protocol assignments
        if (a0 == 198 && a1 in 18..19) return true // benchmarking 198.18.0.0/15
    } else if (b.size == 16) {
        val a0 = b[0].toInt() and 0xFF
        val a1 = b[1].toInt() and 0xFF
        if ((a0 and 0xFE) == 0xFC) return true // ULA fc00::/7
        if (a0 == 0xFE && (a1 and 0xC0) == 0x80) return true // fe80::/10
        val isV4Mapped = (0 until 10).all { b[it] == 0.toByte() } &&
            b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
        if (isV4Mapped) {
            return isDisallowedLlmAddress(InetAddress.getByAddress(b.copyOfRange(12, 16)))
        }
    }
    return false
}

internal fun isDisallowedLlmHost(host: String): Boolean {
    val clean = host.trim().trim('[', ']').trimEnd('.').lowercase()
    if (clean.isEmpty() || clean == "localhost" ||
        clean.endsWith(".localhost") || clean.endsWith(".local") ||
        clean.endsWith(".internal") || clean.endsWith(".home.arpa")
    ) return true
    val isNumericLiteral = clean.contains(':') || clean.all { it in '0'..'9' || it == '.' }
    if (isNumericLiteral) {
        val addr = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return true
        return isDisallowedLlmAddress(addr)
    }
    return false
}

internal object PublicOnlyDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (isDisallowedLlmHost(hostname)) {
            throw UnknownHostException("已拦截非公网目标地址")
        }
        val addrs = Dns.SYSTEM.lookup(hostname)
        if (addrs.isEmpty() || addrs.any(::isDisallowedLlmAddress)) {
            throw UnknownHostException("已拦截非公网目标地址")
        }
        return addrs
    }
}

internal fun httpsUrl(value: String, allowPrivateForTests: Boolean = false): HttpUrl {
    val url = requireNotNull(value.toHttpUrlOrNull()) { "无效的模型地址" }
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null) { "模型地址必须为 HTTPS" }
    require(allowPrivateForTests || !isDisallowedLlmHost(url.host)) { "模型地址不允许指向本机或内网" }
    return url
}

internal fun HttpUrl.origin(): String = "https://${if (host.contains(':')) "[$host]" else host}${if (port == 443) "" else ":$port"}"

internal fun normalizeLlmApiKey(value: String): String? =
    value.trim(' ').takeIf { it.isNotEmpty() && value.all { char -> char.code in 0x20..0x7e } }

data class LlmPreset(val id: String, val endpoint: String, val defaultModel: String)

/** Context size is nullable: an unknown model must never be assigned a made-up limit. */
data class LlmModel(val id: String, val displayName: String, val contextWindow: Int? = null)

object LlmPresets {
    val DEEPSEEK = LlmPreset("deepseek_official", "https://api.deepseek.com/chat/completions", "deepseek-flash")
    val ALIYUN = LlmPreset("aliyun_bailian", "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", "qwen-plus")
    val CUSTOM = LlmPreset("custom_openai_compatible", "", "")
    // Reserved for a future, explicitly approved university configuration; not selectable today.
    const val UNIVERSITY_RESERVED = "university_reserved"
    internal val official = listOf(DEEPSEEK, ALIYUN)

    // Published limits can change with provider aliases; newly fetched metadata takes precedence.
    private val deepSeekModels = listOf(
        LlmModel("deepseek-flash", "DeepSeek Flash", 1_000_000),
        LlmModel("deepseek-v4-pro", "DeepSeek V4 Pro", 1_000_000),
        LlmModel("deepseek-chat", "deepseek-chat（旧版）"),
        LlmModel("deepseek-reasoner", "deepseek-reasoner（旧版）"),
    )
    private val aliyunModels = listOf(
        LlmModel("qwen-plus", "通义千问 Plus"),
        LlmModel("qwen-max", "通义千问 Max"),
        LlmModel("qwen-turbo", "通义千问 Turbo"),
        LlmModel("qwq-plus", "通义千问 QwQ Plus"),
    )
    fun models(providerId: String): List<LlmModel> = when (providerId) {
        DEEPSEEK.id -> deepSeekModels
        ALIYUN.id -> aliyunModels
        else -> emptyList()
    }
    fun findModel(providerId: String, id: String): LlmModel? = models(providerId).firstOrNull { it.id == id }
}

/** Configuration suitable for UI display; never contains the stored credential. */
data class LlmConfigMetadata(val providerId: String, val endpoint: String, val model: String, val hasApiKey: Boolean)

class CampusAssistantConfigStore @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE) constructor(
    file: File,
    private val crypto: ByteCrypto,
    private val atomicFile: AtomicFile = AtomicFile(file),
    private val allowPrivateForTests: Boolean = false,
) {
    private val json = Json { ignoreUnknownKeys = false }

    constructor(context: Context) : this(
        File(context.noBackupFilesDir, "campus-assistant/llm-config-v1.enc"),
        KeystoreAesGcmCrypto("upcpocket.campus-assistant-llm.v1"),
    )

    @Synchronized fun save(endpoint: String, model: String, apiKey: String, providerId: String = "deepseek_official") {
        val url = httpsUrl(endpoint, allowPrivateForTests)
        val key = requireNotNull(normalizeLlmApiKey(apiKey))
        require(model.isNotBlank() && !sensitiveText(model, key))
        require(providerId == LlmPresets.CUSTOM.id || LlmPresets.official.any { it.id == providerId && it.endpoint == url.toString() })
        val plain = json.encodeToString(LlmConfig(providerId = providerId, endpoint = url.toString(), model = model.trim(), apiKey = key, boundOrigin = url.origin())).toByteArray(Charsets.UTF_8)
        val encrypted = try { crypto.encrypt(plain) } finally { plain.fill(0) }
        val file = atomicFile.baseFile
        check(file.parentFile?.mkdirs() == true || file.parentFile?.isDirectory == true)
        val stream = atomicFile.startWrite()
        try { stream.write(encrypted); atomicFile.finishWrite(stream) } catch (e: Exception) { atomicFile.failWrite(stream); throw e } finally { encrypted.fill(0) }
    }

    @Synchronized fun load(): LlmConfig? {
        if (!atomicFile.baseFile.exists()) return null
        val plain = crypto.decrypt(atomicFile.readFully())
        try {
            val config = json.decodeFromString<LlmConfig>(plain.toString(Charsets.UTF_8))
            require(config.version == 1 && config.boundOrigin == httpsUrl(config.endpoint, allowPrivateForTests).origin())
            require(config.providerId == LlmPresets.CUSTOM.id || LlmPresets.official.any { it.id == config.providerId && it.endpoint == config.endpoint })
            val key = requireNotNull(normalizeLlmApiKey(config.apiKey))
            require(config.model.isNotBlank() && !sensitiveText(config.model, key))
            return config.copy(apiKey = key)
        } finally { plain.fill(0) }
    }

    @Synchronized fun metadata(): LlmConfigMetadata? = load()?.let {
        LlmConfigMetadata(it.providerId, it.endpoint, it.model, hasApiKey = true)
    }

    /** An existing key may be reused only for the exact same HTTPS origin. */
    @Synchronized fun saveSettings(endpoint: String, model: String, apiKey: String?, providerId: String) {
        val key = apiKey?.takeIf { it.isNotBlank() } ?: run {
            val previous = requireNotNull(load()) { "请先输入 API Key" }
            require(previous.boundOrigin == httpsUrl(endpoint, allowPrivateForTests).origin()) { "更换服务地址时请重新输入 API Key" }
            previous.apiKey
        }
        save(endpoint, model, key, providerId)
    }

    /** Return the saved key only when the requested endpoint has exactly the saved HTTPS origin. */
    @Synchronized internal fun keyForOrigin(endpoint: String): String? {
        val previous = load() ?: return null
        return previous.apiKey.takeIf { previous.boundOrigin == httpsUrl(endpoint, allowPrivateForTests).origin() }
    }

    @Synchronized fun remove() { atomicFile.delete() }
    fun isConfigured(): Boolean = atomicFile.baseFile.exists()
}
