package com.upcpocket.app.power

import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.data.power.GuzhenkouElectricityClient
import com.upcpocket.app.data.power.GuzhenkouElectricityProtocol
import com.upcpocket.app.data.power.InMemoryTangdaowanMeterStore
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.data.power.PowerReadingRepository
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.TangdaowanElectricityService
import com.upcpocket.app.data.power.TangdaowanMeterKind
import com.upcpocket.app.data.power.TangdaowanMeterState
import com.upcpocket.app.data.power.TangdaowanMeterStore
import com.upcpocket.app.data.power.meterKindOf
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    tangdaowanMetersProvider: () -> TangdaowanMeterStore = { InMemoryTangdaowanMeterStore() },
) : PowerHostAccess {
    private val repository: PowerReadingRepository by lazy(repositoryProvider)
    private val metersStore: TangdaowanMeterStore by lazy(tangdaowanMetersProvider)
    private val metersLock = Mutex()
    private val metersInitialized = AtomicBoolean(false)
    private val metersGeneration = AtomicLong(0)
    private val mutableTangdaowanMeters = MutableStateFlow(TangdaowanMeterState())

    override val snapshot: Flow<PowerSnapshot?> get() = repository.snapshot
    val savedInput: Flow<PowerInput> = input.input
    val guzhenkouSavedInput: Flow<GuzhenkouPowerInput> = guzhenkouInput.input
    val tangdaowanMeters: StateFlow<TangdaowanMeterState> = mutableTangdaowanMeters.asStateFlow()

    override suspend fun cachedRead(): PowerSnapshotCacheRead = repository.cachedRead()

    override suspend fun cached(): PowerSnapshot? = repository.cached()

    override fun cachedBlocking(): PowerSnapshot? = repository.cachedBlocking()

    suspend fun loadTangdaowanMeters(): TangdaowanMeterState {
        val legacySnapshot = repository.cached()
            ?.takeIf { it.campus == PowerCampus.TANGDAOWAN }
        return withContext(Dispatchers.IO) {
            metersLock.withLock {
                val loaded = ensureMetersLoadedLocked()
                if (legacySnapshot != null) {
                    val kind = meterKindOf(legacySnapshot.building)
                    val hasSlot = loaded.snapshotFor(kind) != null
                    val hasHistory = loaded.historyFor(legacySnapshot.building, legacySnapshot.room).isNotEmpty()
                    if (!hasSlot && !hasHistory) {
                        val seeded = loaded.withReading(kind, legacySnapshot)
                        runCatching { metersStore.save(seeded) }
                        mutableTangdaowanMeters.value = seeded
                        return@withLock seeded
                    }
                }
                loaded
            }
        }
    }

    suspend fun buildings(): List<String> = electricity.buildings()

    suspend fun query(building: String, room: String): ElectricityResult =
        queryTangdaowan(meterKindOf(building), building, room)

    suspend fun queryTangdaowan(
        kind: TangdaowanMeterKind,
        building: String,
        room: String,
    ): ElectricityResult {
        val startGeneration = metersGeneration.get()
        val result = repository.query(building, room)
        if (result is ElectricityResult.Success) {
            val reading = result.reading
            val committed = repository.snapshot.value
                ?.takeIf { it.matches(reading.building, reading.room) }
                ?: PowerSnapshot(
                    building = reading.building,
                    room = reading.room,
                    kwh = reading.kwh.toPlainString(),
                    fetchedAt = System.currentTimeMillis(),
                )
            recordTangdaowanSnapshot(kind, committed, startGeneration)
            input.save(committed.building, committed.room)
            onSnapshotChanged()
        }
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
    override suspend fun refreshCurrent(): PowerSnapshot? {
        val startGeneration = metersGeneration.get()
        val refreshed = repository.refreshCurrent()
        if (refreshed != null && refreshed.campus == PowerCampus.TANGDAOWAN) {
            recordTangdaowanSnapshot(meterKindOf(refreshed.building), refreshed, startGeneration)
        }
        return refreshed
    }

    suspend fun clear() {
        metersGeneration.incrementAndGet()
        val current = repository.cached()
        if (current == null || current.campus == PowerCampus.TANGDAOWAN) {
            repository.clear()
        }
        input.clear()
        withContext(Dispatchers.IO) {
            metersLock.withLock {
                runCatching { metersStore.clear() }
                metersInitialized.set(true)
                mutableTangdaowanMeters.value = TangdaowanMeterState()
            }
        }
        onSnapshotChanged()
    }

    suspend fun clearTangdaowanHistory(building: String, room: String) {
        withContext(Dispatchers.IO) {
            metersLock.withLock {
                val current = ensureMetersLoadedLocked()
                val updated = current.withoutHistory(building, room)
                if (updated != current) {
                    runCatching { metersStore.save(updated) }
                    mutableTangdaowanMeters.value = updated
                }
            }
        }
    }

    suspend fun clearTangdaowanSlot(kind: TangdaowanMeterKind) {
        metersGeneration.incrementAndGet()
        val removedSnapshot = withContext(Dispatchers.IO) {
            metersLock.withLock {
                val current = ensureMetersLoadedLocked()
                val old = current.snapshotFor(kind)
                val updated = current.withoutSlot(kind)
                runCatching { metersStore.save(updated) }
                mutableTangdaowanMeters.value = updated
                old to updated
            }
        }
        val (oldSnapshot, updatedState) = removedSnapshot
        if (oldSnapshot != null && repository.cached()?.matches(oldSnapshot.building, oldSnapshot.room) == true) {
            repository.clear()
        }
        val other = updatedState.inputFor(
            if (kind == TangdaowanMeterKind.ROOM) TangdaowanMeterKind.AC else TangdaowanMeterKind.ROOM,
        )
        if (!other.isEmpty) {
            input.save(other.building, other.room)
        } else {
            input.clear()
        }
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

    suspend fun saveTangdaowanInput(
        kind: TangdaowanMeterKind,
        building: String,
        room: String,
    ) {
        withContext(Dispatchers.IO) {
            metersLock.withLock {
                val current = ensureMetersLoadedLocked()
                val updated = current.withInput(kind, building, room)
                runCatching { metersStore.save(updated) }
                mutableTangdaowanMeters.value = updated
            }
        }
        input.save(building.trim(), room.trim())
    }

    suspend fun saveGuzhenkouInput(value: GuzhenkouPowerInput) = guzhenkouInput.save(value)

    private fun ensureMetersLoadedLocked(): TangdaowanMeterState {
        if (metersInitialized.get()) return mutableTangdaowanMeters.value
        val loaded = runCatching { metersStore.read() }.getOrDefault(TangdaowanMeterState())
        mutableTangdaowanMeters.value = loaded
        metersInitialized.set(true)
        return loaded
    }

    private suspend fun recordTangdaowanSnapshot(
        kind: TangdaowanMeterKind,
        snapshot: PowerSnapshot,
        startGeneration: Long,
    ) = withContext(Dispatchers.IO) {
        metersLock.withLock {
            if (metersGeneration.get() != startGeneration) return@withLock
            val current = ensureMetersLoadedLocked()
            val updated = current.withReading(kind, snapshot)
            runCatching { metersStore.save(updated) }
            mutableTangdaowanMeters.value = updated
        }
    }
}
