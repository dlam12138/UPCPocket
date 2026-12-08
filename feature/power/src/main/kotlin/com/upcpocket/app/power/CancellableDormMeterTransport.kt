package com.upcpocket.app.power

import com.upcpocket.app.data.power.*
import okhttp3.OkHttpClient

/** 公开构建不创建电量请求；所有在线入口均在传输前明确拒绝。 */
@Suppress("UNUSED_PARAMETER")
internal object CancellableDormMeterTransport {
    private val http = OkHttpClient()
    private fun closed(): Nothing = throw ElectricityException("该接口已按安全要求闭源。")
    suspend fun tangdaowanBuildings(): List<String> = closed()
    suspend fun tangdaowan(building: String, room: String, client: OkHttpClient = http): ElectricityResult = closed()
    suspend fun guzhenkou(roomId: String): List<GuzhenkouElectricityProtocol.ElectricReading> = closed()
    suspend fun guzhenkouBuildings(): List<GuzhenkouElectricityProtocol.Building> = closed()
    suspend fun guzhenkouFloors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor> = closed()
    suspend fun guzhenkouRooms(buildingId: String, floor: String): List<GuzhenkouElectricityProtocol.Room> = closed()
    suspend fun validateGuzhenkou(meter: DormMeter.Guzhenkou): Unit = closed()
}
