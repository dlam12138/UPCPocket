package com.upcpocket.app.data.power

/** 古镇口西区宿舍电量在线客户端已于 2026-12-08 闭源；公开版仅保留接口骨架并 fail-closed。 */
class GuzhenkouElectricityClient(
    @Suppress("UNUSED_PARAMETER") private val host: String = GuzhenkouElectricityProtocol.HOST,
) {
    private fun closed(): Nothing =
        throw ElectricityException("接学校相关部门通知，因安全因素，古镇口宿舍电量校内接口已闭源并停止在本开源项目中提供。")

    suspend fun buildings(): List<GuzhenkouElectricityProtocol.Building> = closed()

    suspend fun floors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor> {
        require(buildingId.isNotBlank()) { "请先选择楼号" }
        closed()
    }

    suspend fun rooms(buildingId: String, floor: String): List<GuzhenkouElectricityProtocol.Room> {
        require(buildingId.isNotBlank()) { "请先选择楼号" }
        require(floor.isNotBlank()) { "请先选择楼层" }
        closed()
    }

    suspend fun queryRoom(roomId: String): List<GuzhenkouElectricityProtocol.ElectricReading> {
        require(roomId.isNotBlank()) { "请先选择房间" }
        closed()
    }
}
