package com.upcpocket.app.data.cardrecharge

import java.io.IOException
import java.math.BigDecimal
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal class RechargeFailure(val stage: String) : IOException(stage)

internal class RechargeSigner(val appId: String, @Suppress("UNUSED_PARAMETER") private val material: String) {
    override fun toString() = "RechargeSigner([REDACTED])"
    fun sign(
        @Suppress("UNUSED_PARAMETER") fields: Map<String, String>,
        @Suppress("UNUSED_PARAMETER") timestamp: String,
        @Suppress("UNUSED_PARAMETER") nonce: String,
    ): Map<String, String> = throw RechargeFailure("CLOSED_SOURCE")
}

internal data class RechargePrepared(val feeItem: String, val account: String, val signer: RechargeSigner, val rules: RechargeRules) {
    override fun toString() = "RechargePrepared([REDACTED])"
}

data class RechargeRules(
    val minimum: BigDecimal,
    val maximum: BigDecimal,
    val presets: List<BigDecimal>,
    val presetOnly: Boolean,
    val integerOnly: Boolean,
) {
    fun amount(value: String): String {
        val amount = CardRechargeProtocol.amount(value)
        val decimal = BigDecimal(amount)
        if (decimal < minimum || decimal > maximum ||
            (integerOnly && decimal.stripTrailingZeros().scale() > 0) ||
            (presetOnly && presets.none { it.compareTo(decimal) == 0 })
        ) throw RechargeFailure("P-AMOUNT")
        return amount
    }
}

/** 校园卡在线充值校内协议与签名已于 2026-12-08 按安全要求闭源；公开版固定 fail-closed。 */
internal object CardRechargeProtocol {
    const val BASE = "https://closed-source.invalid"
    const val SIGNER_SOURCE = BASE

    fun hash(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    fun amount(value: String): String {
        if (!value.matches(Regex("(?:0|[1-9][0-9]{0,10})(?:\\.[0-9]{1,2})?"))) throw RechargeFailure("P-AMOUNT")
        val decimal = BigDecimal(value)
        if (decimal <= BigDecimal.ZERO) throw RechargeFailure("P-AMOUNT")
        return decimal.stripTrailingZeros().toPlainString()
    }

    fun rules(
        @Suppress("UNUSED_PARAMETER") item: JsonObject,
        @Suppress("UNUSED_PARAMETER") front: JsonObject = JsonObject(emptyMap()),
    ): RechargeRules = throw RechargeFailure("CLOSED_SOURCE")

    fun signer(@Suppress("UNUSED_PARAMETER") source: String): RechargeSigner =
        throw RechargeFailure("CLOSED_SOURCE")

    fun json(body: String): JsonObject =
        runCatching { Json.parseToJsonElement(body).jsonObject }.getOrElse { throw RechargeFailure("P-JSON") }

    fun data(@Suppress("UNUSED_PARAMETER") body: String): JsonObject =
        throw RechargeFailure("CLOSED_SOURCE")

    fun field(data: JsonObject, name: String) = (data[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun query(url: String): Map<String, String> {
        val fields = URI(url).rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.map {
            val pair = it.split('=', limit = 2)
            URLDecoder.decode(pair[0], "UTF-8") to URLDecoder.decode(pair.getOrElse(1) { "" }, "UTF-8")
        }
        if (fields.map { it.first }.distinct().size != fields.size) throw RechargeFailure("P-URL")
        return fields.toMap()
    }

    fun schoolUrl(@Suppress("UNUSED_PARAMETER") value: String): String = throw RechargeFailure("CLOSED_SOURCE")

    fun redirect(
        @Suppress("UNUSED_PARAMETER") from: String,
        @Suppress("UNUSED_PARAMETER") value: String,
    ): String = throw RechargeFailure("CLOSED_SOURCE")

    fun orderFromUrl(@Suppress("UNUSED_PARAMETER") url: String): String? =
        throw RechargeFailure("CLOSED_SOURCE")

    fun literalRedirect(@Suppress("UNUSED_PARAMETER") html: String): String? =
        throw RechargeFailure("CLOSED_SOURCE")

    fun cashierForm(@Suppress("UNUSED_PARAMETER") html: String): Pair<String, Map<String, String>> =
        throw RechargeFailure("CLOSED_SOURCE")

    fun wechatUri(value: String): String {
        val uri = URI(value)
        if (value.length > 16384 || value.any { it <= ' ' || it == '\u007f' } ||
            uri.scheme != "weixin" || uri.host != "wap" || uri.path != "/pay" ||
            uri.port != -1 || uri.rawUserInfo != null || uri.rawFragment != null || uri.rawQuery.isNullOrBlank()
        ) throw RechargeFailure("P-WX-URI")
        return value
    }

    fun literalWechat(@Suppress("UNUSED_PARAMETER") html: String): String =
        throw RechargeFailure("CLOSED_SOURCE")
}
