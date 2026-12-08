package com.upcpocket.app.data.cardhistory

import com.upcpocket.app.account.api.StudentIdFormat
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class CardHistoryRow(val id: String, val title: String, val time: String, val amountFen: Long)
data class CardHistoryPage(val rows: List<CardHistoryRow>, val total: Int, val pages: Int)

/** 校园卡流水校内接口已于 2026-12-08 按安全要求闭源；公开版仅保留模型与 fail-closed 契约。 */
internal object CardHistoryProtocol {
    const val HOST = "closed-source.invalid"
    const val BASE = "https://$HOST"
    const val ENTRY = BASE

    fun allowed(@Suppress("UNUSED_PARAMETER") url: String): Boolean = false

    fun tokenPage(@Suppress("UNUSED_PARAMETER") url: String): Boolean = false

    fun data(@Suppress("UNUSED_PARAMETER") body: String): JsonObject {
        throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED)
    }

    fun verifyIdentity(
        @Suppress("UNUSED_PARAMETER") body: String,
        expected: String,
    ) {
        require(StudentIdFormat.isValid(expected))
        throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED)
    }

    fun fen(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val text = primitive.content.trim()
        val whole = text.substringBefore('.')
        val fraction = text.substringAfter('.', "")
        if (whole.isEmpty() || fraction.any { it != '0' }) return null
        return whole.toLongOrNull()
    }

    fun parseRows(@Suppress("UNUSED_PARAMETER") body: String): CardHistoryPage {
        throw CardHistoryException(CardHistoryFailure.ACCESS_DENIED)
    }
}
