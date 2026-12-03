package com.upcpocket.app.power

import com.upcpocket.app.data.power.ElectricityResult
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.data.power.PowerReadingRepository
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.TangdaowanElectricityService
import kotlinx.coroutines.flow.Flow

/** 首页等宿主展示面只读唐岛湾电量缓存与快照流，不接触查费、清除或输入保存。 */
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
 * 唐岛湾电量插件对页面与组件暴露的业务入口。
 *
 * 页面不再直接持有 Repository 或组件刷新器；成功查询与清除由插件统一回调宿主。
 */
class PowerService(
    repositoryProvider: () -> PowerReadingRepository,
    private val electricity: TangdaowanElectricityService,
    private val input: PowerInputStore,
    private val onSnapshotChanged: () -> Unit,
) : PowerHostAccess {
    private val repository: PowerReadingRepository by lazy(repositoryProvider)

    override val snapshot: Flow<PowerSnapshot?> get() = repository.snapshot
    val savedInput: Flow<PowerInput> = input.input

    override suspend fun cachedRead(): PowerSnapshotCacheRead = repository.cachedRead()

    override suspend fun cached(): PowerSnapshot? = repository.cached()

    override fun cachedBlocking(): PowerSnapshot? = repository.cachedBlocking()

    suspend fun buildings(): List<String> = electricity.buildings()

    suspend fun query(building: String, room: String): ElectricityResult {
        val result = repository.query(building, room)
        if (result is ElectricityResult.Success) onSnapshotChanged()
        return result
    }

    /** 组件刷新只针对最后一次成功快照的楼号/房间。 */
    override suspend fun refreshCurrent(): PowerSnapshot? = repository.refreshCurrent()

    suspend fun clear() {
        repository.clear()
        input.clear()
        onSnapshotChanged()
    }

    suspend fun saveInput(building: String, room: String) = input.save(building, room)
}
