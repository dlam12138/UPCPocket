package com.upcpocket.app.data.chaoxing


sealed interface ChaoxingReservationResult {
    data class Success(val seatNum: String, val day: String) : ChaoxingReservationResult
    data class Rejected(val message: String) : ChaoxingReservationResult
    data class InteractionRequired(val message: String) : ChaoxingReservationResult
    /** 请求可能已经到达学校，但客户端没有拿到可确认的成功/失败；禁止自动重试。 */
    data class Unknown(val message: String) : ChaoxingReservationResult
}


/** 校内在线实现已闭源；调用明确失败，不解析响应或发起网络请求。 */
@Suppress("UNUSED_PARAMETER")
internal object ChaoxingReservationProtocol {

    fun parseSubmitResponse(body: String, seatNum: String, day: String): ChaoxingReservationResult { throw ChaoxingException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", "interface_closed_source") }
}

internal fun unknownChaoxingSubmission() = ChaoxingReservationResult.Unknown("提交结果未知，请先核对学校记录。")
