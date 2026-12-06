package com.upcpocket.app.data.power

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 古镇口西区本科生宿舍电费的只读客户端。
 *
 * 仅调用学校 `shny.upc.edu.cn/ydd/basicinformation/` 下四个公开只读 JSON 接口，
 * 不提交学号（`openId`）、不绑定房间、不发起下单或任何写操作。
 */
class GuzhenkouElectricityClient(
    private val host: String = GuzhenkouElectricityProtocol.HOST,
) {

    suspend fun buildings(): List<GuzhenkouElectricityProtocol.Building> = withContext(Dispatchers.IO) {
        val raw = postJson(
            path = GuzhenkouElectricityProtocol.BUILDINGS_PATH,
            body = GuzhenkouElectricityProtocol.buildingsRequestBody(),
        )
        wrapProtocol { GuzhenkouElectricityProtocol.parseBuildings(raw) }
    }

    suspend fun floors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor> = withContext(Dispatchers.IO) {
        require(buildingId.isNotBlank()) { "请先选择楼号" }
        val raw = postJson(
            path = GuzhenkouElectricityProtocol.FLOORS_PATH,
            body = GuzhenkouElectricityProtocol.floorsRequestBody(buildingId),
        )
        wrapProtocol { GuzhenkouElectricityProtocol.parseFloors(raw) }
    }

    suspend fun rooms(buildingId: String, floor: String): List<GuzhenkouElectricityProtocol.Room> =
        withContext(Dispatchers.IO) {
            require(buildingId.isNotBlank()) { "请先选择楼号" }
            require(floor.isNotBlank()) { "请先选择楼层" }
            val raw = postJson(
                path = GuzhenkouElectricityProtocol.ROOMS_PATH,
                body = GuzhenkouElectricityProtocol.roomsRequestBody(buildingId, floor),
            )
            wrapProtocol { GuzhenkouElectricityProtocol.parseRooms(raw) }
        }

    suspend fun queryRoom(roomId: String): List<GuzhenkouElectricityProtocol.ElectricReading> =
        withContext(Dispatchers.IO) {
            require(roomId.isNotBlank()) { "请先选择房间" }
            val raw = postJson(
                path = GuzhenkouElectricityProtocol.ELECTRIC_INFO_PATH,
                body = GuzhenkouElectricityProtocol.electricInfoRequestBody(roomId),
            )
            wrapProtocol { GuzhenkouElectricityProtocol.parseElectricInfo(raw) }
        }

    private inline fun <T> wrapProtocol(block: () -> T): T = try {
        block()
    } catch (e: GuzhenkouElectricityProtocol.ProtocolException) {
        throw ElectricityException(e.message ?: "古镇口电费解析失败", e)
    }

    private fun postJson(path: String, body: String): String {
        val connection = open("$host$path")
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("Accept", "application/json, text/plain, */*")
            connection.setRequestProperty("Cache-Control", "no-cache")
            connection.setRequestProperty("Pragma", "no-cache")
            val bytes = body.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            when (connection.responseCode) {
                in 200..299 -> Unit
                in 300..399 -> throw ElectricityException("学校电费接口返回了跳转，请稍后重试")
                else -> throw ElectricityException("古镇口电费查询暂时不可用，请稍后重试")
            }
            return connection.inputStream.use { read(it) }
        } catch (e: ElectricityException) {
            throw e
        } catch (e: IOException) {
            throw ElectricityException("无法连接古镇口电费系统，请检查网络后重试", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
        return connection
    }

    private fun read(stream: java.io.InputStream): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            if (bytes.size() + count > MAX_RESPONSE_BYTES) {
                throw ElectricityException("电费接口响应过大，请稍后重试")
            }
            bytes.write(buffer, 0, count)
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}
