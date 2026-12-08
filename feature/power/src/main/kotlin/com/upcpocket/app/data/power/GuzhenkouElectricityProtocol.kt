package com.upcpocket.app.data.power

import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode

/** 古镇口西区宿舍电量校内协议已于 2026-12-08 按安全要求闭源；公开版仅保留模型与 fail-closed 契约。 */
object GuzhenkouElectricityProtocol {

    const val HOST = "https://closed-source.invalid"
    const val BUILDINGS_PATH = ""
    const val FLOORS_PATH = ""
    const val ROOMS_PATH = ""
    const val ELECTRIC_INFO_PATH = ""

    data class Building(
        val id: String,
        val name: String,
    )

    data class Floor(
        val value: String,
        val name: String,
    )

    data class Room(
        val id: String,
        val name: String,
    )

    data class ElectricReading(
        val equipmentId: String,
        val surplusBuyKwh: BigDecimal,
        val surplusGiveKwh: BigDecimal,
        val totalSurplusKwh: BigDecimal,
        val totalUsedKwh: BigDecimal?,
        val arrearsYuan: BigDecimal?,
        val collectTime: String,
    ) {
        val totalSurplusText: String
            get() = formatDecimal(totalSurplusKwh)
    }

    class ProtocolException(message: String, cause: Throwable? = null) : IOException(message, cause)

    private fun closed(): Nothing =
        throw ProtocolException("接学校相关部门通知，因安全因素，古镇口宿舍电量校内接口已闭源并停止在本开源项目中提供。")

    fun buildingsRequestBody(): String = closed()
    fun floorsRequestBody(@Suppress("UNUSED_PARAMETER") buildingId: String, @Suppress("UNUSED_PARAMETER") area: String = ""): String = closed()
    fun roomsRequestBody(@Suppress("UNUSED_PARAMETER") buildingId: String, @Suppress("UNUSED_PARAMETER") floor: String, @Suppress("UNUSED_PARAMETER") area: String = ""): String = closed()
    fun electricInfoRequestBody(@Suppress("UNUSED_PARAMETER") roomId: String): String = closed()

    fun parseBuildings(@Suppress("UNUSED_PARAMETER") raw: String): List<Building> = closed()
    fun parseFloors(@Suppress("UNUSED_PARAMETER") raw: String): List<Floor> = closed()
    fun parseRooms(@Suppress("UNUSED_PARAMETER") raw: String): List<Room> = closed()
    fun parseElectricInfo(@Suppress("UNUSED_PARAMETER") raw: String): List<ElectricReading> = closed()

    internal fun formatDecimal(value: BigDecimal): String {
        val normalized = value.stripTrailingZeros()
        val scaled = if (normalized.scale() < 2) {
            value.setScale(2, RoundingMode.HALF_UP)
        } else {
            normalized
        }
        return scaled.toPlainString()
    }
}
