package com.upcpocket.app.data.power

import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * 古镇口西区本科生宿舍电费查询（`shny.upc.edu.cn/ydd/basicinformation/`）的公开只读协议。
 *
 * 2026-12-06 公开前端（`/ydd/sydx/js/payApi.js`）与接口实测确认，以下四个 JSON POST 接口
 * 无需 `openId`（学号）、Cookie 或任何个人凭据，只做楼栋 → 楼层 → 房间 → 剩余电量只读查询：
 *
 *  1. `POST /ydd/basicinformation/getBuildingInfo.do` `{}` → 建筑物列表（`buildingId`、`buildingName`）
 *  2. `POST /ydd/basicinformation/getBuildingFloorInfo.do` `{buildingId, area}` → 楼层列表（`floor`、`floorName`）
 *  3. `POST /ydd/basicinformation/getRoomInfo.do` `{buildingId, floor, area}` → 房间列表（`roomId`、`roomNumber`）
 *  4. `POST /ydd/basicinformation/getRoomElectricInfo.do` `{roomId}` → 电量列表
 *     （`surplusElectric`、`surplusGiveElectric`、`totalElectric`、`amountOfArrears`、`collectTime`）
 *
 * 不碰 `bindRoom`、`unbindRoom`、`unifiedOrder`、`getPayRecords` 等涉及学号或写操作的接口。
 */
object GuzhenkouElectricityProtocol {

    const val HOST = "http://shny.upc.edu.cn"
    const val BUILDINGS_PATH = "/ydd/basicinformation/getBuildingInfo.do"
    const val FLOORS_PATH = "/ydd/basicinformation/getBuildingFloorInfo.do"
    const val ROOMS_PATH = "/ydd/basicinformation/getRoomInfo.do"
    const val ELECTRIC_INFO_PATH = "/ydd/basicinformation/getRoomElectricInfo.do"

    private val json = Json { ignoreUnknownKeys = true }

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

    fun buildingsRequestBody(): String = "{}"

    fun floorsRequestBody(buildingId: String, area: String = ""): String =
        buildJsonObject {
            put("buildingId", buildingId)
            put("area", area)
        }.toString()

    fun roomsRequestBody(buildingId: String, floor: String, area: String = ""): String =
        buildJsonObject {
            put("buildingId", buildingId)
            val floorInt = floor.toIntOrNull()
            if (floorInt != null) {
                put("floor", floorInt)
            } else {
                put("floor", floor)
            }
            put("area", area)
        }.toString()

    fun electricInfoRequestBody(roomId: String): String =
        buildJsonObject {
            put("roomId", roomId)
        }.toString()

    fun parseBuildings(raw: String): List<Building> {
        val array = extractSuccessArray(raw, "无法加载古镇口楼号列表")
        val result = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.stringField("buildingId", "id")
            val name = obj.stringField("buildingName", "name")
            if (id.isBlank() || name.isBlank()) null else Building(id = id, name = name)
        }
        if (result.isEmpty()) {
            throw ProtocolException("学校电费系统没有返回楼号列表，请稍后重试")
        }
        return result
    }

    fun parseFloors(raw: String): List<Floor> {
        val array = extractSuccessArray(raw, "无法加载楼层列表")
        val result = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val value = obj.stringField("floor", "id")
            if (value.isBlank()) return@mapNotNull null
            val name = obj.stringField("floorName", "name").ifBlank { "${value}层" }
            Floor(value = value, name = name)
        }
        if (result.isEmpty()) {
            throw ProtocolException("该楼号下没有返回楼层列表，请稍后重试")
        }
        return result
    }

    fun parseRooms(raw: String): List<Room> {
        val array = extractSuccessArray(raw, "无法加载房间列表")
        val result = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.stringField("roomId", "id")
            val name = obj.stringField("roomNumber", "roomName", "name")
            if (id.isBlank() || name.isBlank()) null else Room(id = id, name = name)
        }
        if (result.isEmpty()) {
            throw ProtocolException("该楼层下没有返回房间列表，请稍后重试")
        }
        return result
    }

    fun parseElectricInfo(raw: String): List<ElectricReading> {
        val array = extractSuccessArray(raw, "查询古镇口电费失败")
        val result = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val surplusBuy = obj.decimalField("surplusElectric") ?: return@mapNotNull null
            val surplusGive = obj.decimalField("surplusGiveElectric") ?: BigDecimal.ZERO
            val totalSurplus = surplusBuy.add(surplusGive)
            ElectricReading(
                equipmentId = obj.stringField("equipmentInfoId", "eqptId"),
                surplusBuyKwh = surplusBuy,
                surplusGiveKwh = surplusGive,
                totalSurplusKwh = totalSurplus,
                totalUsedKwh = obj.decimalField("totalElectric"),
                arrearsYuan = obj.decimalField("amountOfArrears"),
                collectTime = obj.stringField("collectTime"),
            )
        }
        if (result.isEmpty()) {
            throw ProtocolException("没有查到该房间的电量信息，请核对楼号与房间")
        }
        return result
    }

    internal fun formatDecimal(value: BigDecimal): String {
        val normalized = value.stripTrailingZeros()
        val scaled = if (normalized.scale() < 2) {
            value.setScale(2, RoundingMode.HALF_UP)
        } else {
            normalized
        }
        return scaled.toPlainString()
    }

    private fun extractSuccessArray(raw: String, fallbackError: String): JsonArray {
        val root = try {
            json.parseToJsonElement(raw).jsonObject
        } catch (e: Exception) {
            throw ProtocolException("学校电费接口返回格式不可识别，请稍后重试", e)
        }
        val codeText = root.stringField("errcode", "code")
        val code = codeText.toIntOrNull()
        if (code != 0 && code != 1) {
            val serverMessage = root.stringField("errmsg", "msg")
                .takeIf { it.isNotBlank() && it != "无错误" }
            throw ProtocolException(serverMessage ?: fallbackError)
        }
        val listElement = root["value"] ?: root["data"]
        if (listElement == null || listElement is JsonNull) {
            return JsonArray(emptyList())
        }
        return listElement as? JsonArray
            ?: throw ProtocolException("学校电费接口返回结构已变化，暂时无法查询")
    }

    private fun JsonObject.stringField(vararg keys: String): String {
        for (key in keys) {
            val element = this[key] ?: continue
            if (element is JsonNull) continue
            val primitive = element as? JsonPrimitive ?: continue
            val content = primitive.content.trim()
            if (content.isNotEmpty() && content != "null") return content
        }
        return ""
    }

    private fun JsonObject.decimalField(key: String): BigDecimal? {
        val element: JsonElement = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        val text = primitive.content.trim()
        if (text.isEmpty() || text.equals("null", ignoreCase = true)) return null
        return runCatching { BigDecimal(text) }.getOrNull()
    }
}
