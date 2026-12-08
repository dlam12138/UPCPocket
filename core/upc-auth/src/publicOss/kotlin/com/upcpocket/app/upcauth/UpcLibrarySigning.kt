package com.upcpocket.app.upcauth

import java.util.UUID

/** 图书馆请求签名占位；校内签名算法与参数已于 2026-12-08 按安全要求闭源。 */
object UpcLibrarySigning {
    fun signedHeaders(
        @Suppress("UNUSED_PARAMETER") token: String?,
        @Suppress("UNUSED_PARAMETER") method: String,
        @Suppress("UNUSED_PARAMETER") uuid: String = UUID.randomUUID().toString(),
        @Suppress("UNUSED_PARAMETER") timestamp: Long = System.currentTimeMillis(),
        @Suppress("UNUSED_PARAMETER") hmacKey: ByteArray = ByteArray(0),
    ): Map<String, String> = throw IllegalStateException(UPC_AUTH_CLOSED_SOURCE_MESSAGE)

    fun sign(
        @Suppress("UNUSED_PARAMETER") method: String,
        @Suppress("UNUSED_PARAMETER") uuid: String,
        @Suppress("UNUSED_PARAMETER") timestamp: Long,
        @Suppress("UNUSED_PARAMETER") hmacKey: ByteArray = ByteArray(0),
    ): String = throw IllegalStateException(UPC_AUTH_CLOSED_SOURCE_MESSAGE)

    fun configKey(): ByteArray = throw IllegalStateException(UPC_AUTH_CLOSED_SOURCE_MESSAGE)
}
