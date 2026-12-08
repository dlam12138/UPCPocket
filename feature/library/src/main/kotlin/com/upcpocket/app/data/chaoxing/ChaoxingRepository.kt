package com.upcpocket.app.data.chaoxing


internal data class ChaoxingHttpRequest(
    val method: String,
    val url: String,
    val cookieHeader: String,
    val formBody: String? = null,
)

internal data class ChaoxingHttpResponse(
    val status: Int,
    val body: String,
    val location: String = "",
)

internal fun interface ChaoxingTransport {
    fun execute(request: ChaoxingHttpRequest): ChaoxingHttpResponse
}

@Suppress("UNUSED_PARAMETER")
class ChaoxingRepository internal constructor(
    private val transport: ChaoxingTransport = ChaoxingTransport { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") },
) {
    constructor() : this(ChaoxingTransport { throw ChaoxingException("该接口已闭源。", "interface_closed_source") })

    suspend fun identity(cookieHeader: String): ChaoxingUser { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    suspend fun seatRooms(
        kind: ChaoxingSeatKind,
        cookieHeader: String,
        date: String,
    ): ChaoxingSeatRoomPage { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    suspend fun seatRoomDetail(
        kind: ChaoxingSeatKind,
        cookieHeader: String,
        roomId: Int,
        date: String,
    ): ChaoxingSeatRoomDetail { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    suspend fun usedSeatNums(
        kind: ChaoxingSeatKind,
        cookieHeader: String,
        roomId: Int,
        startMinute: Int,
        endMinute: Int,
        date: String,
    ): Set<String> { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    suspend fun submitReservation(
        kind: ChaoxingSeatKind,
        cookieHeader: String,
        roomId: Int,
        date: String,
        startMinute: Int,
        endMinute: Int,
        seatNum: String,
        beforePost: () -> Boolean = { true },
    ): ChaoxingReservationResult { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    suspend fun usedTimes(
        kind: ChaoxingSeatKind,
        cookieHeader: String,
        roomId: Int,
        seatNum: String,
        date: String,
    ): List<ChaoxingTimeInterval> { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    internal suspend fun assistantRooms(kind: ChaoxingSeatKind, cookieHeader: String, date: String): ChaoxingSeatRoomPage { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    internal suspend fun assistantUsedTimes(kind: ChaoxingSeatKind, cookieHeader: String, roomId: Int,
        seatNum: String, date: String): List<ChaoxingTimeInterval> { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

}
