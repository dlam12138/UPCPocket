package com.upcpocket.app.power

import com.upcpocket.app.data.power.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Dedicated read-only transport; cancellation cancels the active call, including body reads. */
internal object CancellableDormMeterTransport {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS).build()
    private val formType = "application/x-www-form-urlencoded; charset=UTF-8".toMediaType()
    private val jsonType = "application/json; charset=UTF-8".toMediaType()

    suspend fun tangdaowanBuildings(): List<String> {
        val request = Request.Builder().url("${ElectricityProtocol.HOST}${ElectricityProtocol.PAGE_PATH}?code=${ElectricityProtocol.NEUTRAL_CODE}").build()
        return ElectricityProtocol.parseForm(get(request)).buildings
    }

    suspend fun tangdaowan(building: String, room: String, client: OkHttpClient = http): ElectricityResult {
        val page = get(Request.Builder().url("${ElectricityProtocol.HOST}${ElectricityProtocol.PAGE_PATH}?code=${ElectricityProtocol.NEUTRAL_CODE}").build(), client)
        val form = ElectricityProtocol.parseForm(page)
        if (building !in form.buildings) throw ElectricityException("学校页面没有该楼号，请重新选择")
        val request = Request.Builder().url("${ElectricityProtocol.HOST}${ElectricityProtocol.PAGE_PATH}")
            .post(ElectricityProtocol.formBody(form, building, room).toRequestBody(formType)).build()
        return when (val outcome = ElectricityProtocol.parseResult(get(request, client), room)) {
            is ElectricityProtocol.Outcome.Ambiguous -> ElectricityResult.Ambiguous(outcome.candidates)
            is ElectricityProtocol.Outcome.Success -> ElectricityResult.Success(ElectricityReading(
                building, outcome.reading.room.ifBlank { room }, outcome.reading.systemNo, outcome.reading.kwh))
        }
    }

    suspend fun guzhenkou(roomId: String): List<GuzhenkouElectricityProtocol.ElectricReading> {
        val request = Request.Builder().url(GuzhenkouElectricityProtocol.HOST + GuzhenkouElectricityProtocol.ELECTRIC_INFO_PATH)
            .post(GuzhenkouElectricityProtocol.electricInfoRequestBody(roomId).toRequestBody(jsonType)).build()
        return GuzhenkouElectricityProtocol.parseElectricInfo(get(request))
    }

    suspend fun guzhenkouBuildings(): List<GuzhenkouElectricityProtocol.Building> =
        GuzhenkouElectricityProtocol.parseBuildings(postJson(
            GuzhenkouElectricityProtocol.BUILDINGS_PATH, GuzhenkouElectricityProtocol.buildingsRequestBody()))

    suspend fun guzhenkouFloors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor> =
        GuzhenkouElectricityProtocol.parseFloors(postJson(
            GuzhenkouElectricityProtocol.FLOORS_PATH, GuzhenkouElectricityProtocol.floorsRequestBody(buildingId)))

    suspend fun guzhenkouRooms(buildingId: String, floor: String): List<GuzhenkouElectricityProtocol.Room> =
        GuzhenkouElectricityProtocol.parseRooms(postJson(
            GuzhenkouElectricityProtocol.ROOMS_PATH, GuzhenkouElectricityProtocol.roomsRequestBody(buildingId, floor)))

    suspend fun validateGuzhenkou(meter: DormMeter.Guzhenkou) {
        val buildings = guzhenkouBuildings()
        val building = buildings.filter { it.id == meter.buildingId.trim() && it.name.trim() == meter.building.trim() }.singleOrNull()
            ?: throw ElectricityException("楼栋与学校目录不一致，请重新选择")
        val floors = guzhenkouFloors(building.id)
        val floor = floors.filter { it.value == meter.floor.trim() }.singleOrNull()
            ?: throw ElectricityException("楼层与学校目录不一致，请重新选择")
        val rooms = guzhenkouRooms(building.id, floor.value)
        val matches = rooms.count { it.id == meter.roomId.trim() && it.name.trim() == meter.room.trim() }
        if (matches != 1) throw ElectricityException("房间与学校目录不一致，请重新选择")
    }

    private suspend fun postJson(path: String, body: String): String = get(
        Request.Builder().url(GuzhenkouElectricityProtocol.HOST + path).post(body.toRequestBody(jsonType)).build(),
    )

    private suspend fun get(request: Request, client: OkHttpClient = http): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        if (!continuation.isActive) return@suspendCancellableCoroutine
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWith(Result.failure(e))
            }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw ElectricityException("电费查询暂时不可用，请稍后重试")
                        val output = ByteArrayOutputStream()
                        val stream = it.body?.byteStream() ?: throw ElectricityException("电费响应为空")
                        stream.use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (output.size() + count > 1024 * 1024) throw ElectricityException("电费响应过大")
                                output.write(buffer, 0, count)
                            }
                        }
                        output.toString(Charsets.UTF_8.name())
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }
}
