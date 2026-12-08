package com.upcpocket.app.data.chaoxing

import java.time.LocalDate


/** 校内在线实现已闭源；调用明确失败，不解析响应或发起网络请求。 */
@Suppress("UNUSED_PARAMETER")
object ChaoxingProtocol {

    fun parseIdentity(html: String): ChaoxingUser { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    fun parseSeatRooms(body: String, kind: ChaoxingSeatKind, date: String): ChaoxingSeatRoomPage { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    fun parseSeatRoomDetail(
        body: String,
        date: String,
        expectedRoomId: Int,
    ): ChaoxingSeatRoomDetail { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    fun parseSeatPlaces(body: String): List<ChaoxingSeatPlace> { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    fun parseUsedSeatNums(body: String): Set<String> { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    fun parseUsedTimes(body: String): List<ChaoxingTimeInterval> { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }

    fun dayLabel(date: String): String { return java.time.LocalDate.parse(date).toString() }
}
