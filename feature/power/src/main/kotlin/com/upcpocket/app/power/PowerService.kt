package com.upcpocket.app.power

import com.upcpocket.app.data.power.ElectricityException
import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.data.power.GuzhenkouElectricityClient
import com.upcpocket.app.data.power.GuzhenkouElectricityProtocol
import com.upcpocket.app.data.power.InMemoryTangdaowanMeterStore
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerReadingRepository
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.data.power.TangdaowanElectricityService
import com.upcpocket.app.data.power.TangdaowanMeterKind
import com.upcpocket.app.data.power.TangdaowanMeterState
import com.upcpocket.app.data.power.TangdaowanMeterStore
import com.upcpocket.app.data.power.meterKindOf
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 首页等宿主展示面只读宿舍电量缓存与快照流，不接触查费、清除或输入保存。 */
interface PowerHomeReader {
    val snapshot: Flow<PowerSnapshot?>
    suspend fun cachedRead(): PowerSnapshotCacheRead
    /** Refresh only an already observed target; caller enforces foreground and edition policy. */
    suspend fun refreshHomeIfCurrent(snapshot: PowerSnapshot) = Unit
    val homeTargetChanges: Flow<Unit> get() = flowOf(Unit)
    suspend fun isHomeTargetCurrent(snapshot: PowerSnapshot): Boolean = true
    suspend fun hasHomeTarget(): Boolean = false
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
    private val guzhenkouTargetLock = Mutex()
    private val guzhenkouTargetGeneration = AtomicLong(0)
    private val metersGeneration = TangdaowanMeterKind.entries.associateWith { AtomicLong() }
    private val pendingReads = mutableSetOf<PendingTangdaowanRead>()
    private val mutableTangdaowanMeters = MutableStateFlow(TangdaowanMeterState())

    override val snapshot: Flow<PowerSnapshot?> get() = repository.snapshot
    override val homeTargetChanges: Flow<Unit> = combine(mutableTangdaowanMeters, guzhenkouInput.input) { _, _ -> Unit }
    val guzhenkouSavedInput: Flow<GuzhenkouPowerInput> = guzhenkouInput.input
    val tangdaowanMeters: StateFlow<TangdaowanMeterState> = mutableTangdaowanMeters.asStateFlow()

    override suspend fun cachedRead(): PowerSnapshotCacheRead = repository.cachedRead()

    override suspend fun cached(): PowerSnapshot? = repository.cached()

    override fun cachedBlocking(): PowerSnapshot? = repository.cachedBlocking()

    suspend fun loadTangdaowanMeters(): TangdaowanMeterState = metersLock.withLock {
        withContext(Dispatchers.IO) { loadMetersLocked() }
    }

    suspend fun buildings(): List<String> = electricity.buildings()

    suspend fun query(building: String, room: String): ElectricityResult =
        queryTangdaowan(meterKindOf(building), building, room)

    suspend fun queryTangdaowan(
        kind: TangdaowanMeterKind,
        building: String,
        room: String,
    ): ElectricityResult {
        if (building.isBlank()) throw ElectricityException("请先选择楼号")
        val read = metersLock.withLock {
            withContext(Dispatchers.IO) { saveInputLocked(kind, building, room) }
            beginReadLocked(building, room)
        }
        try {
            return repository.queryWithSnapshot(read.building, read.room, isCurrent = { isCurrent(read) }) { committed ->
                try {
                    recordTangdaowanSnapshot(committed, read)
                } finally {
                    onSnapshotChanged()
                }
            }
        } finally {
            finishRead(read)
        }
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
        val target = repository.cached() ?: return null
        return refreshTarget(target)
    }

    override suspend fun refreshHomeIfCurrent(snapshot: PowerSnapshot) {
        if (repository.cached() != snapshot || !isHomeTargetCurrent(snapshot)) return
        val result = refreshTarget(snapshot, requireCurrentInput = true)
        if (result != null) onSnapshotChanged()
    }

    override suspend fun isHomeTargetCurrent(snapshot: PowerSnapshot): Boolean {
        if (snapshot.campus == PowerCampus.GUZHENKOU) {
            val target = guzhenkouInput.input.first()
            return target.roomId.isNotBlank() && snapshot.matchesGuzhenkou(target.roomId)
        }
        val target = loadTangdaowanMeters().inputFor(meterKindOf(snapshot.building))
        return target.building.isNotBlank() && target.room.isNotBlank() && snapshot.matches(target.building, target.room)
    }

    override suspend fun hasHomeTarget(): Boolean {
        val meters = loadTangdaowanMeters()
        val gzk = guzhenkouInput.input.first()
        return listOf(meters.roomInput, meters.acInput).any { it.building.isNotBlank() && it.room.isNotBlank() } ||
            gzk.roomId.isNotBlank()
    }

    private suspend fun refreshTarget(
        target: PowerSnapshot,
        fetchTangdaowan: (suspend (String, String) -> ElectricityResult)? = null,
        fetchGuzhenkou: (suspend (String) -> List<GuzhenkouElectricityProtocol.ElectricReading>)? = null,
        requireCurrentInput: Boolean = false,
    ): PowerSnapshot? {
        if (target.campus == PowerCampus.GUZHENKOU) {
            val expectedGeneration = if (requireCurrentInput) guzhenkouTargetLock.withLock {
                if (!target.matchesGuzhenkou(guzhenkouInput.input.first().roomId)) return null
                guzhenkouTargetGeneration.get()
            } else null
            return repository.refreshCurrent(target,
                acceptGuzhenkou = { expectedGeneration == null || guzhenkouTargetGeneration.get() == expectedGeneration },
                fetchGuzhenkouOverride = fetchGuzhenkou)
        }
        // 首次刷新先迁移旧快照，保留升级前的第一条历史。
        try {
            loadTangdaowanMeters()
        } catch (_: IOException) {
            // 双表文件不可写时仍可刷新首页和组件共用快照。
        }
        val read = metersLock.withLock {
            val configured = mutableTangdaowanMeters.value.inputFor(meterKindOf(target.building))
            if (requireCurrentInput && !target.matches(configured.building, configured.room)) null
            else beginReadLocked(target.building, target.room)
        } ?: return null
        try {
            return repository.refreshCurrent(target, acceptTangdaowan = { isCurrent(read) }, fetchTangdaowanOverride = fetchTangdaowan) { committed ->
                try {
                    recordTangdaowanSnapshot(committed, read)
                } catch (_: IOException) {
                    // 组件继续使用已经保存的共享快照。
                }
            }
        } finally {
            finishRead(read)
        }
    }

    /** Refresh exactly the observed target; repository generation checks reject a concurrent selection change. */
    internal suspend fun refreshExpected(
        expected: PowerSnapshot,
        fetchTangdaowan: suspend (String, String) -> ElectricityResult,
        fetchGuzhenkou: suspend (String) -> List<GuzhenkouElectricityProtocol.ElectricReading>,
    ): PowerSnapshot? {
        val current = repository.cached() ?: return null
        if (current != expected) throw com.upcpocket.app.platform.RefreshInvalidatedException()
        val result = refreshTarget(expected, fetchTangdaowan, fetchGuzhenkou)
        if (result != null) onSnapshotChanged()
        return result
    }

    suspend fun clearTangdaowanHistory(building: String, room: String) = metersLock.withLock {
        withContext(Dispatchers.IO) {
            val current = loadMetersLocked()
            val updated = current.withoutHistory(building, room)
            publishMetersLocked(updated)
            val targetBuilding = building.trim()
            val targetRoom = room.trim()
            for (read in pendingReads) {
                if (read.building == targetBuilding && read.room == targetRoom) {
                    read.recordHistory = false
                }
            }
        }
    }

    suspend fun clearTangdaowanSlot(kind: TangdaowanMeterKind) {
        try {
            metersLock.withLock {
                withContext(Dispatchers.IO) {
                    val current = loadMetersLocked()
                    val legacy = input.input.first()
                    if (!legacy.isEmpty && meterKindOf(legacy.building) == kind) {
                        input.clear()
                    }
                    metersGeneration.getValue(kind).incrementAndGet()
                    repository.clearTangdaowanSnapshot(kind)
                    publishMetersLocked(current.withoutSlot(kind))
                }
            }
        } finally {
            onSnapshotChanged()
        }
    }

    suspend fun clearGuzhenkou() {
        val current = repository.cached()
        if (current == null || current.campus == PowerCampus.GUZHENKOU) {
            repository.clear()
        }
        guzhenkouInput.clear()
        onSnapshotChanged()
    }

    suspend fun saveTangdaowanInput(
        kind: TangdaowanMeterKind,
        building: String,
        room: String,
    ) = metersLock.withLock {
        withContext(Dispatchers.IO) { saveInputLocked(kind, building, room) }
    }

    suspend fun saveGuzhenkouInput(value: GuzhenkouPowerInput) = guzhenkouTargetLock.withLock {
        guzhenkouTargetGeneration.incrementAndGet()
        guzhenkouInput.save(value)
    }

    private suspend fun loadMetersLocked(): TangdaowanMeterState {
        val current = mutableTangdaowanMeters.value
        if (current.legacyImported) return current
        var loaded = metersStore.read()
        if (loaded.legacyImported) {
            mutableTangdaowanMeters.value = loaded
            return loaded
        }

        val legacy = input.input.first()
        if (!legacy.isEmpty) {
            val kind = meterKindOf(legacy.building)
            loaded = loaded.withInput(kind, legacy.building, legacy.room)
        }
        val legacySnapshot = repository.cached()?.takeIf { it.campus == PowerCampus.TANGDAOWAN }
        if (legacySnapshot != null) {
            val kind = meterKindOf(legacySnapshot.building)
            if (loaded.snapshotFor(kind) == null) {
                val sample = loaded.historyFor(legacySnapshot.building, legacySnapshot.room).isEmpty()
                loaded = loaded.withReading(legacySnapshot, recordHistory = sample)
            }
            if (loaded.inputFor(kind).isEmpty) {
                loaded = loaded.withInput(kind, legacySnapshot.building, legacySnapshot.room)
            }
        }
        publishMetersLocked(loaded.copy(legacyImported = true))
        return mutableTangdaowanMeters.value
    }

    private suspend fun saveInputLocked(kind: TangdaowanMeterKind, building: String, room: String) {
        if (building.isNotBlank() && meterKindOf(building) != kind) {
            throw ElectricityException("请选择${kind.label}对应的楼号")
        }
        val current = loadMetersLocked()
        val previous = current.inputFor(kind)
        publishMetersLocked(current.withInput(kind, building, room))
        if (previous.building != building.trim() || previous.room != room.trim()) {
            metersGeneration.getValue(kind).incrementAndGet()
        }
    }

    private fun publishMetersLocked(updated: TangdaowanMeterState) {
        val clean = updated.sanitized()
        if (clean == mutableTangdaowanMeters.value) return
        try {
            metersStore.save(clean)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw ElectricityException("唐岛湾电量记录未能保存，请重试", failure)
        }
        mutableTangdaowanMeters.value = clean
    }

    private class PendingTangdaowanRead(
        val building: String,
        val room: String,
        val generation: Long,
    ) {
        var recordHistory: Boolean = true
    }

    private fun beginReadLocked(building: String, room: String): PendingTangdaowanRead {
        val generation = metersGeneration.getValue(meterKindOf(building)).get()
        return PendingTangdaowanRead(building.trim(), room.trim(), generation).also { pendingReads.add(it) }
    }

    private fun isCurrent(read: PendingTangdaowanRead): Boolean =
        metersGeneration.getValue(meterKindOf(read.building)).get() == read.generation

    private suspend fun finishRead(read: PendingTangdaowanRead) {
        withContext(NonCancellable) { metersLock.withLock { pendingReads.remove(read) } }
    }

    private suspend fun recordTangdaowanSnapshot(snapshot: PowerSnapshot, read: PendingTangdaowanRead) {
        metersLock.withLock {
            if (!isCurrent(read)) return@withLock
            val current = mutableTangdaowanMeters.value
            if (current.legacyImported) {
                publishMetersLocked(current.withReading(snapshot, recordHistory = read.recordHistory))
            }
        }
    }
}
