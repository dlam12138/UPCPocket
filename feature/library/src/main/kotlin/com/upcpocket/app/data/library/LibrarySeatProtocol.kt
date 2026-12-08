package com.upcpocket.app.data.library

import java.util.UUID
import kotlinx.serialization.json.JsonObject


/** 校内在线实现已闭源；调用明确失败，不解析响应或发起网络请求。 */
@Suppress("UNUSED_PARAMETER")
internal object LibrarySeatProtocol {
    const val BASE_URL = "about:blank"
    const val LOGIN_URL = "about:blank"
    fun signedHeaders(
        token: String?,
        method: String,
        uuid: String = UUID.randomUUID().toString(),
        timestamp: Long = System.currentTimeMillis(),
        hmacKey: ByteArray = byteArrayOf(),
    ): Map<String, String> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun sign(method: String, uuid: String, timestamp: Long, hmacKey: ByteArray = byteArrayOf()): String { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun configKey(): ByteArray { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun formEncode(fields: Map<String, String>): String { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun queryEncode(fields: Map<String, String>): String { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseToken(body: String): String { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseUser(body: String): LibraryUser { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseFilters(body: String): LibraryFilters { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseFloors(body: String): List<LibraryFloor> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseRooms(body: String, building: LibraryBuilding): List<LibraryRoom> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseLayout(body: String): LibrarySeatLayout { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseTimeSearchPage(body: String, requestedPage: Int): LibraryTimeSearchPage { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseStartTimes(body: String): List<LibraryTimeOption> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseEndTimes(body: String): List<LibraryTimeOption> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseCurrentReservations(body: String): List<LibraryReservation> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun parseHistoryReservations(body: String): List<LibraryReservation> { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    fun ensureBooked(body: String): Unit { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    internal fun objectOf(body: String): JsonObject { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }

    internal fun ensureBusinessSuccess(root: JsonObject): Unit { throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。") }
}
