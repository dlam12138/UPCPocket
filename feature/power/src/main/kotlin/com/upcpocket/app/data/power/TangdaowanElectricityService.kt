package com.upcpocket.app.data.power

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 本机兼容数据与清理；校内在线协议已闭源。 */
class TangdaowanElectricityService(
    private val client: TangdaowanElectricityClient = TangdaowanElectricityClient(),
) {

    suspend fun buildings(): List<String> = withContext(Dispatchers.IO) { client.buildings() }

    suspend fun query(building: String, room: String): ElectricityResult = withContext(Dispatchers.IO) {
        client.query(ElectricityQuery(ElectricityCampus.TANGDAOWAN, building, room))
    }
}
