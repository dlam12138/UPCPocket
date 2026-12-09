package com.upcpocket.app.data.power

import com.upcpocket.app.platform.RefreshInvalidatedException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 宿舍剩余电量的领域仓库：把“页面查询”和“桌面组件刷新”收敛到同一份成功快照（支持唐岛湾与古镇口）。
 *
 * 只有查询成功且结果确实属于请求目标时才写入；
 * 歧义候选、网络错误、页面/接口结构变化都不会覆盖上一次成功值。
 *
 * 生产环境只保留一个实例（由 `power.tangdaowan` 插件能力持有），页面与组件共用，
 * 避免两个 AtomicFile 同时写 `power-reading-v1.json`。
 */
class PowerReadingRepository(
    private val store: PowerSnapshotStore,
    private val fetchGuzhenkou: suspend (roomId: String) -> List<GuzhenkouElectricityProtocol.ElectricReading> = {
        throw ElectricityException("古镇口电费服务不可用")
    },
    private val fetch: suspend (String, String) -> ElectricityResult,
) {
    private val mutableSnapshot = MutableStateFlow<PowerSnapshot?>(null)
    val snapshot: StateFlow<PowerSnapshot?> = mutableSnapshot.asStateFlow()

    private val fileLock = Mutex()
    private val refreshLock = Mutex()
    private val generation = AtomicLong(0)
    private val initialized = AtomicBoolean(false)

    suspend fun cachedRead(): PowerSnapshotCacheRead = withContext(Dispatchers.IO) {
        mutableSnapshot.value?.let { return@withContext PowerSnapshotCacheRead.Ready(it) }
        if (initialized.get()) {
            return@withContext mutableSnapshot.value?.let { PowerSnapshotCacheRead.Ready(it) }
                ?: PowerSnapshotCacheRead.NoFile
        }

        val startGeneration = generation.get()
        val read = fileLock.withLock {
            mutableSnapshot.value?.let { return@withLock PowerSnapshotCacheRead.Ready(it) }
            if (initialized.get()) {
                return@withLock mutableSnapshot.value?.let { PowerSnapshotCacheRead.Ready(it) }
                    ?: PowerSnapshotCacheRead.NoFile
            }

            when (val loaded = store.read()) {
                PowerSnapshotCacheRead.ReadError -> PowerSnapshotCacheRead.ReadError
                PowerSnapshotCacheRead.NoFile -> {
                    if (generation.get() != startGeneration) {
                        PowerSnapshotCacheRead.ReadError
                    } else {
                        initialized.set(true)
                        mutableSnapshot.value = null
                        PowerSnapshotCacheRead.NoFile
                    }
                }
                is PowerSnapshotCacheRead.Ready -> {
                    if (generation.get() != startGeneration) {
                        PowerSnapshotCacheRead.ReadError
                    } else {
                        initialized.set(true)
                        mutableSnapshot.value = loaded.snapshot
                        PowerSnapshotCacheRead.Ready(loaded.snapshot)
                    }
                }
            }
        }
        if (generation.get() == startGeneration) read else PowerSnapshotCacheRead.ReadError
    }

    suspend fun cached(): PowerSnapshot? = when (val read = cachedRead()) {
        PowerSnapshotCacheRead.NoFile,
        PowerSnapshotCacheRead.ReadError -> null
        is PowerSnapshotCacheRead.Ready -> read.snapshot
    }

    /** 同步读取，仅供 RemoteViews 渲染缓存；不做网络请求。 */
    fun cachedBlocking(): PowerSnapshot? {
        mutableSnapshot.value?.let { return it }
        if (initialized.get()) return mutableSnapshot.value
        val startGeneration = generation.get()
        val loaded = store.read()
        if (generation.get() != startGeneration || loaded == PowerSnapshotCacheRead.ReadError) return null
        mutableSnapshot.value?.let { return it }
        if (initialized.compareAndSet(false, true)) {
            mutableSnapshot.value = (loaded as? PowerSnapshotCacheRead.Ready)?.snapshot
        }
        return mutableSnapshot.value
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        generation.incrementAndGet()
        fileLock.withLock {
            store.clear()
            mutableSnapshot.value = null
        }
    }

    /** 保留另一类唐岛湾表计及古镇口的有效共享快照。 */
    internal suspend fun clearTangdaowanSnapshot(kind: TangdaowanMeterKind) = withContext(Dispatchers.IO) {
        cached()
        fileLock.withLock {
            val current = mutableSnapshot.value
            if (current?.campus == PowerCampus.TANGDAOWAN && meterKindOf(current.building) == kind) {
                store.clearVerified()
                initialized.set(true)
                mutableSnapshot.value = null
            }
        }
    }

    /** 页面查询（唐岛湾）：成功后把“最后一次成功目标”切换为本次楼号/房间。 */
    suspend fun query(building: String, room: String): ElectricityResult =
        queryInternal(building, room, requireSameTarget = false).first

    internal suspend fun queryWithSnapshot(
        building: String,
        room: String,
        isCurrent: () -> Boolean,
        onCommitted: suspend (PowerSnapshot) -> Unit,
    ): ElectricityResult =
        queryInternal(building, room, requireSameTarget = false, isCurrent = isCurrent, onCommitted = onCommitted).first

    /** 页面查询（古镇口西区本科生）：成功后把“最后一次成功目标”切换为本次房间。 */
    suspend fun queryGuzhenkou(
        buildingName: String,
        roomName: String,
        roomId: String,
    ): List<GuzhenkouElectricityProtocol.ElectricReading> =
        queryGuzhenkouInternal(
            buildingName = buildingName,
            roomName = roomName,
            roomId = roomId,
            requireSameTarget = false,
        ).first

    /**
     * 组件刷新：只查询当前成功快照里的房间（按快照校区自动分发唐岛湾或古镇口）。
     *
     * 没有快照、快照在等待网络时被清除、或目标已被页面切换到别的房间，都返回 null；
     * 歧义结果抛出可展示的错误，绝不把候选或错误当成成功电量保存。
     */
    suspend fun refreshCurrent(): PowerSnapshot? = cached()?.let { refreshCurrent(it) }

    internal suspend fun refreshCurrent(
        current: PowerSnapshot,
        acceptTangdaowan: () -> Boolean = { true },
        acceptGuzhenkou: () -> Boolean = { true },
        fetchTangdaowanOverride: (suspend (String, String) -> ElectricityResult)? = null,
        fetchGuzhenkouOverride: (suspend (String) -> List<GuzhenkouElectricityProtocol.ElectricReading>)? = null,
        onTangdaowanCommitted: suspend (PowerSnapshot) -> Unit = {},
    ): PowerSnapshot? {
        return when (current.campus) {
            PowerCampus.TANGDAOWAN -> {
                val (result, committed) = queryInternal(
                    current.building,
                    current.room,
                    requireSameTarget = true,
                    isCurrent = acceptTangdaowan,
                    fetchOverride = fetchTangdaowanOverride,
                    onCommitted = onTangdaowanCommitted,
                )
                if (result is ElectricityResult.Ambiguous) {
                    throw ElectricityException("学校返回多个匹配房间，请先在应用确认")
                }
                committed
            }
            PowerCampus.GUZHENKOU -> {
                if (current.roomId.isBlank()) return null
                queryGuzhenkouInternal(
                    buildingName = current.building,
                    roomName = current.room,
                    roomId = current.roomId,
                    requireSameTarget = true,
                    isCurrent = acceptGuzhenkou,
                    fetchOverride = fetchGuzhenkouOverride,
                ).second
            }
        }
    }

    private suspend fun queryGuzhenkouInternal(
        buildingName: String,
        roomName: String,
        roomId: String,
        requireSameTarget: Boolean,
        isCurrent: () -> Boolean = { true },
        fetchOverride: (suspend (String) -> List<GuzhenkouElectricityProtocol.ElectricReading>)? = null,
    ): Pair<List<GuzhenkouElectricityProtocol.ElectricReading>, PowerSnapshot> = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            val targetBuilding = buildingName.trim()
            val targetRoom = roomName.trim()
            val targetRoomId = roomId.trim()
            if (!isCurrent() || (requireSameTarget && mutableSnapshot.value?.matchesGuzhenkou(targetRoomId) != true)) {
                throw RefreshInvalidatedException()
            }

            val startGeneration = generation.get()
            val readings = (fetchOverride ?: fetchGuzhenkou)(targetRoomId)
            currentCoroutineContext().ensureActive()
            val primary = readings.firstOrNull()
                ?: throw ElectricityException("没有查到该房间的电量信息，请核对楼号与房间")

            val value = PowerSnapshot(
                building = targetBuilding,
                room = targetRoom,
                kwh = primary.totalSurplusText,
                fetchedAt = System.currentTimeMillis(),
                campus = PowerCampus.GUZHENKOU,
                roomId = targetRoomId,
                collectTime = primary.collectTime,
            )
            if (!PowerSnapshot.valid(
                    building = value.building,
                    room = value.room,
                    kwh = value.kwh,
                    fetchedAt = value.fetchedAt,
                    campus = value.campus,
                    roomId = value.roomId,
                )
            ) {
                throw ElectricityException("学校返回的剩余电量格式不可识别，未保存")
            }

            val committed = fileLock.withLock {
                when {
                    generation.get() != startGeneration || !isCurrent() -> false
                    requireSameTarget &&
                        mutableSnapshot.value?.matchesGuzhenkou(targetRoomId) != true -> false
                    else -> {
                        try {
                            store.save(value)
                        } catch (_: Exception) {
                            throw ElectricityException("已读取电量，但本机保存失败，请重试")
                        }
                        mutableSnapshot.value = value
                        true
                    }
                }
            }
            if (!committed) throw RefreshInvalidatedException()
            readings to value
        }
    }

    private suspend fun queryInternal(
        building: String,
        room: String,
        requireSameTarget: Boolean,
        isCurrent: () -> Boolean = { true },
        fetchOverride: (suspend (String, String) -> ElectricityResult)? = null,
        onCommitted: suspend (PowerSnapshot) -> Unit = {},
    ): Pair<ElectricityResult, PowerSnapshot?> = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            val targetBuilding = building.trim()
            val targetRoom = room.trim()
            if (!isCurrent() || (requireSameTarget && mutableSnapshot.value?.matches(targetBuilding, targetRoom) != true)) {
                throw RefreshInvalidatedException()
            }

            val startGeneration = generation.get()
            val result = (fetchOverride ?: fetch)(targetBuilding, targetRoom)
            currentCoroutineContext().ensureActive()
            if (result !is ElectricityResult.Success) return@withLock result to null

            val reading = result.reading
            if (!reading.matches(targetBuilding, targetRoom)) {
                throw ElectricityException("查询结果与请求的房间不一致，未保存")
            }
            val value = PowerSnapshot(
                building = reading.building,
                room = reading.room,
                kwh = reading.kwh.toPlainString(),
                fetchedAt = System.currentTimeMillis(),
            )
            if (!PowerSnapshot.valid(value.building, value.room, value.kwh, value.fetchedAt)) {
                throw ElectricityException("学校返回的剩余电量格式不可识别，未保存")
            }

            val committed = fileLock.withLock {
                when {
                    generation.get() != startGeneration || !isCurrent() -> false
                    requireSameTarget &&
                        mutableSnapshot.value?.matches(targetBuilding, targetRoom) != true -> false
                    else -> {
                        try {
                            store.save(value)
                        } catch (_: Exception) {
                            throw ElectricityException("已读取电量，但本机保存失败，请重试")
                        }
                        mutableSnapshot.value = value
                        true
                    }
                }
            }
            if (!committed) throw RefreshInvalidatedException()
            // 共享快照提交后顺序写入双表，页面因离开取消时也保留本机结果。
            withContext(NonCancellable) { onCommitted(value) }
            result to value
        }
    }
}
