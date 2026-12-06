package com.upcpocket.app.power

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 唐岛湾电费的上次输入。楼号与房间号作为一份配置一起保存。 */
data class PowerInput(
    val building: String = "",
    val room: String = "",
) {
    val isEmpty: Boolean get() = building.isBlank() && room.isBlank()
}

/** 古镇口西区本科生电费的上次选择。楼号、楼层与房间作为一份本机配置一起保存，不含学号。 */
data class GuzhenkouPowerInput(
    val buildingId: String = "",
    val buildingName: String = "",
    val floor: String = "",
    val floorName: String = "",
    val roomId: String = "",
    val roomName: String = "",
) {
    val isEmpty: Boolean
        get() = buildingId.isBlank() && buildingName.isBlank() &&
            floor.isBlank() && floorName.isBlank() &&
            roomId.isBlank() && roomName.isBlank()
}

/**
 * 电费输入的持久化边界。
 *
 * 宿主用现有 `UiPrefsStore` 实现；插件不直接读写宿主偏好文件。
 */
interface PowerInputStore {
    val input: Flow<PowerInput>

    suspend fun save(building: String, room: String)

    suspend fun clear()
}

/**
 * 古镇口西区本科生电费选择的持久化边界。
 *
 * 只保存公开的楼号、楼层与房间标识，不涉及学号或任何个人凭据。
 */
interface GuzhenkouPowerInputStore {
    val input: Flow<GuzhenkouPowerInput>

    suspend fun save(value: GuzhenkouPowerInput)

    suspend fun clear()
}

/** 默认内存实现：用于未注入宿主持久化或单元测试场景。 */
class InMemoryGuzhenkouPowerInputStore : GuzhenkouPowerInputStore {
    private val state = MutableStateFlow(GuzhenkouPowerInput())
    override val input: Flow<GuzhenkouPowerInput> = state.asStateFlow()

    override suspend fun save(value: GuzhenkouPowerInput) {
        state.value = value
    }

    override suspend fun clear() {
        state.value = GuzhenkouPowerInput()
    }
}
