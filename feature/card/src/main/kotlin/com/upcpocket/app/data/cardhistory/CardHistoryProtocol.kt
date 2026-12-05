package com.upcpocket.app.data.cardhistory

import java.net.URI
import com.upcpocket.app.account.api.StudentIdFormat
import kotlinx.serialization.json.*

data class CardHistoryRow(val id: String, val title: String, val time: String, val amountFen: Long)
data class CardHistoryPage(val rows: List<CardHistoryRow>, val total: Int, val pages: Int)

internal object CardHistoryProtocol {
    const val HOST = "mb-xyk.upc.edu.cn"
    const val BASE = "https://$HOST"
    const val ENTRY = "$BASE/berserker-auth/cas/redirect/wislearn?targetUrl=https%3A%2F%2Fmb-xyk.upc.edu.cn%2Fplat%2F%3Fname%3DloginTransit"

    fun allowed(url: String): Boolean = runCatching {
        val uri = URI(url)
        if (uri.rawUserInfo != null) return@runCatching false
        when {
            uri.scheme == "https" && uri.port in setOf(-1, 443) -> uri.host in setOf(HOST, "cas.upc.edu.cn", "i.upc.edu.cn")
            else -> false
        }
    }.getOrDefault(false)

    fun tokenPage(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme == "https" && uri.host == HOST && uri.port in setOf(-1, 443) && uri.rawUserInfo == null &&
            (uri.path == "/plat" || uri.path.startsWith("/plat/") || uri.path.startsWith("/campus-card/"))
    }.getOrDefault(false)

    fun data(body: String): JsonObject {
        val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        if ((root["code"] as? JsonPrimitive)?.intOrNull != 200) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        return root["data"] as? JsonObject ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
    }

    fun verifyIdentity(body: String, expected: String) {
        require(StudentIdFormat.isValid(expected))
        val info = data(body)
        val ids = mutableListOf<String>()
        var invalidIdentity = false
        fun visit(value: JsonObject, depth: Int) {
            if (depth > 3) return
            for ((key, item) in value) {
                if (key in setOf("sno", "username", "userName", "studentId", "studentNo")) {
                    val candidate = (item as? JsonPrimitive)?.contentOrNull
                    if (candidate == null || !StudentIdFormat.isValid(candidate)) {
                        invalidIdentity = true
                    } else {
                        ids += candidate
                    }
                }
                if (item is JsonObject) visit(item, depth + 1)
            }
        }
        visit(info, 0)
        if (ids.isEmpty() || invalidIdentity) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        if (ids.any { it != expected }) throw CardHistoryException(CardHistoryFailure.IDENTITY_MISMATCH)
    }

    /**
     * Fen amounts are integers; some deployments serialize them as `820.0`.
     * Accept only exactly integral values so an unexpected unit is never silently rounded.
     */
    fun fen(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val text = primitive.content.trim()
        val whole = text.substringBefore('.')
        val fraction = text.substringAfter('.', "")
        if (whole.isEmpty() || fraction.any { it != '0' }) return null
        return whole.toLongOrNull()
    }

    fun parseRows(body: String): CardHistoryPage {
        val info = data(body)
        val records = info["records"] as? JsonArray ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        val total = (info["total"] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
            ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        val pages = (info["pages"] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
            ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        val rows = records.map { value ->
            val row = value as? JsonObject ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            fun field(key: String) = (row[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val amount = fen(row["tranamt"])?.takeIf { it >= 0 }
                ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            val signed = when (field("typeFrom")) {
                "1" -> amount
                "2" -> -amount
                else -> throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            }
            val id = field("orderId").takeIf { it.isNotBlank() } ?: throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            val time = field("jndatetimeStr").ifBlank { field("effectdateStr") }
            if (time.isBlank()) throw CardHistoryException(CardHistoryFailure.PROTOCOL)
            CardHistoryRow(id, field("resume").ifBlank { "校园卡交易" }, time, signed)
        }
        if (rows.size > total || rows.map { it.id }.distinct().size != rows.size || (rows.isNotEmpty() && pages == 0))
            throw CardHistoryException(CardHistoryFailure.PROTOCOL)
        return CardHistoryPage(rows, total, pages)
    }
}
