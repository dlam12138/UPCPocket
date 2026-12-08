package com.upcpocket.app.data.power

import java.io.IOException

data class ElectricityQuery(val campus: ElectricityCampus, val building: String, val room: String)

enum class ElectricityCampus(val label: String, val host: String?) {
    TANGDAOWAN("唐岛湾", null),
    GUZHENKOU("古镇口", null),
}

data class ElectricityReading(
    val building: String,
    val room: String,
    val systemNo: String,
    val kwh: java.math.BigDecimal,
) {
    fun matches(building: String, room: String): Boolean =
        this.building == building.trim() && this.room == room.trim()
}

sealed interface ElectricityResult {
    data class Success(val reading: ElectricityReading) : ElectricityResult
    data class Ambiguous(val candidates: List<ElectricityProtocol.Candidate>) : ElectricityResult
}

class ElectricityException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** 唐岛湾宿舍电量在线客户端已于 2026-12-08 闭源；公开版仅保留接口骨架并 fail-closed。 */
class TangdaowanElectricityClient(
    @Suppress("UNUSED_PARAMETER") private val host: String = ElectricityProtocol.HOST,
) {
    suspend fun query(query: ElectricityQuery): ElectricityResult {
        require(query.campus == ElectricityCampus.TANGDAOWAN) { "不支持的校区" }
        require(query.building.isNotBlank()) { "请选择楼号" }
        require(query.room.isNotBlank()) { "请填写房间号" }
        throw ElectricityException("接学校相关部门通知，因安全因素，唐岛湾宿舍电量校内接口已闭源并停止在本开源项目中提供。")
    }

    suspend fun buildings(): List<String> {
        throw ElectricityException("接学校相关部门通知，因安全因素，唐岛湾宿舍电量校内接口已闭源并停止在本开源项目中提供。")
    }
}
