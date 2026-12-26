package com.upcpocket.app.data.chaoxing

import com.upcpocket.app.data.upc.LibraryLinks

/**
 * 两个座位应用的本地分类；在线实现已闭源。
 */
enum class ChaoxingSeatKind(
    val api: String,
    val campusLabel: String,
    val officialUrl: String,
) {
    SEAT(
        api = "seat",
        campusLabel = "古镇口东区",
        officialUrl = LibraryLinks.guzhenkouEastLibrarySeats,
    ),
    SEATENGINE(
        api = "seatengine",
        campusLabel = "求是",
        officialUrl = LibraryLinks.qiushiLibrarySeats,
    ),
}

data class ChaoxingUser(
    /** 学校返回的学号/登录名；只用于与当前统一账号比较，不在 UI 展示。 */
    val sno: String,
)

data class ChaoxingSession(
    /** WebView 登录后的 Chaoxing Cookie；只保存在内存，不写偏好/账号库。 */
    val cookieHeader: String,
    val user: ChaoxingUser,
) {
    override fun toString(): String = "ChaoxingSession(cookieHeader=<redacted>, user=<redacted>)"
}

data class ChaoxingSeatRoom(
    val id: Int,
    val name: String,
    val floor: String,
    val capacity: Int,
    val usedCount: Int?,
    val startMinute: Int,
    val endMinute: Int,
)

data class ChaoxingSeatRoomPage(
    val rooms: List<ChaoxingSeatRoom>,
    val totalRow: Int,
    val totalPage: Int,
)

/**
 * 学校座位图画布上的一块座位。
 *
 * 坐标与尺寸使用独立于屏幕密度的画布单位；缩放只发生在 UI 层。
 */
data class ChaoxingSeatPlace(
    val seatNum: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    /** 已归一化到 [0, 360)。 */
    val rotate: Float,
)

data class ChaoxingSeatRoomDetail(
    val roomId: Int,
    val name: String,
    val capacity: Int,
    val timeUnit: Int,
    val startMinute: Int,
    val endMinute: Int,
    val places: List<ChaoxingSeatPlace>,
    val disabledSeatNums: Set<String> = emptySet(),
    val seatRulesKnown: Boolean = false,
    val minDurationMinutes: Int? = null,
    val maxDurationMinutes: Int? = null,
    val closed: Boolean = false,
    /** 是否成功从官方配置预判了“提交时是否需要安全验证”；配置接口不可用/缺字段时为 false（不阻断选座）。 */
    val guardKnown: Boolean = false,
    /** 进选座页即预判：该馆当前是否需要安全验证（与官方选座页提交前同源：seatConfig.securityVerify + 验证码/风控配置 + 时间窗）。 */
    val needVerify: Boolean = false,
    /** 需要验证时的原因文案（如“图形验证码”“安全验证（易盾）”）；不需要时为空。 */
    val verifyReason: String = "",
)

data class ChaoxingTimeInterval(
    val startMinute: Int,
    val endMinute: Int,
)

class ChaoxingException(
    message: String,
    val code: String = "chaoxing_protocol",
) : Exception(message)

class ChaoxingSessionExpiredException : Exception("chaoxing session expired")
