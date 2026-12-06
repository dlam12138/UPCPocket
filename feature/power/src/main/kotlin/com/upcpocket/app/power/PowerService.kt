package com.upcpocket.app.power

import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.data.power.GuzhenkouElectricityClient
import com.upcpocket.app.data.power.GuzhenkouElectricityProtocol
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.data.power.PowerReadingRepository
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.TangdaowanElectricityService
import kotlinx.coroutines.flow.Flow

/** 首页等宿主展示面只读宿舍电量缓存与快照流，不接触查费、清除或输入保存。 */
interface PowerHomeReader {
    val snapshot: Flow<PowerSnapshot?>
    suspend fun cachedRead(): PowerSnapshotCacheRead
}

/** 宿主组件刷新与读取使用的窄能力接口。 */
interface PowerHostAccess : PowerHomeReader {
    suspend fun cached(): PowerSnapshot?
    fun cachedBlocking(): PowerSnapshot?
    suspend fun refreshCurrent(): PowerSnapshot?
}

/**
 * 宿舍电量插件对页面与组件暴露的业务入口（支持唐岛湾与古镇口西区本科生）。
 *
 * 页面不再直接持有 Repository 或组件刷新器；成功查询与清除由插件统一回调宿主。
 */
class PowerService(
    repositoryProvider: () -> PowerReadingRepository,
    private val electricity: TangdaowanElectricityService,
    private val input: PowerInputStore,
    private val onSnapshotChanged: () -> Unit,
    private val guzhenkou: GuzhenkouElectricityClient = GuzhenkouElectricityClient(),
    private val guzhenkouInput: GuzhenkouPowerInputStore = InMemoryGuzhenkouPowerInputStore(),
) : PowerHostAccess {
    private val repository: PowerReadingRepository by lazy(repositoryProvider)

    override val snapshot: Flow<PowerSnapshot?> get() = repository.snapshot
    val savedInput: Flow<PowerInput> = input.input
    val guzhenkouSavedInput: Flow<GuzhenkouPowerInput> = guzhenkouInput.input

    override suspend fun cachedRead(): PowerSnapshotCacheRead = repository.cachedRead()

    override suspend fun cached(): PowerSnapshot? = repository.cached()

    override fun cachedBlocking(): PowerSnapshot? = repository.cachedBlocking()

    suspend fun buildings(): List<String> = electricity.buildings()

    suspend fun query(building: String, room: String): ElectricityResult {
        val result = repository.query(building, room)
        if (result is ElectricityResult.Success) onSnapshotChanged()
        return result
    }

    suspend fun guzhenkouBuildings(): List<GuzhenkouElectricityProtocol.Building> =
        guzhenkou.buildings()

    suspend fun guzhenkouFloors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor> =
        guzhenkou.floors(buildingId)

    suspend fun guzhenkouRooms(
        buildingId: String,
        floor: String,
    ): List<GuzhenkouElectricityProtocol.Room> = guzhenkou.rooms(buildingId, floor)

    suspend fun queryGuzhenkou(
        buildingName: String,
        roomName: String,
        roomId: String,
    ): List<GuzhenkouElectricityProtocol.ElectricReading> {
        val result = repository.queryGuzhenkou(
            buildingName = buildingName,
            roomName = roomName,
            roomId = roomId,
        )
        onSnapshotChanged()
        return result
    }

    /** 组件刷新只针对最后一次成功快照的楼号/房间（自动按校区调用对应接口）。 */
    override suspend fun refreshCurrent(): PowerSnapshot? = repository.refreshCurrent()

    suspend fun clear() {
        val current = repository.cached()
        if (current == null || current.campus == PowerCampus.TANGDAOWAN) {
            repository.clear()
        }
        input.clear()
        onSnapshotChanged()
    }

    suspend fun clearGuzhenkou() {
        val current = repository.cached()
        if (current == null || current.campus == PowerCampus.GUZHENKOU) {
            repository.clear()
        }
        guzhenkouInput.clear()
        onSnapshotChanged()
    }

    suspend fun saveInput(building: String, room: String) = input.save(building, room)

    suspend fun saveGuzhenkouInput(value: GuzhenkouPowerInput) = guzhenkouInput.save(value)
}
