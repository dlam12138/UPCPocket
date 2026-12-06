package com.upcpocket.app.data.repo

import com.upcpocket.app.data.prefs.UiPrefsStore
import com.upcpocket.app.power.GuzhenkouPowerInput
import com.upcpocket.app.power.GuzhenkouPowerInputStore
import com.upcpocket.app.power.PowerInput
import com.upcpocket.app.power.PowerInputStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 电费输入的持久层。
 *
 * 只负责本机配置，不发起任何网络请求：输入保存成功与否与学校页面是否可达无关，
 * 查询失败也不会清掉这里。宿主通过该实现向 power 插件提供输入能力。
 */
class PowerInputRepository(
    private val prefs: UiPrefsStore,
) : PowerInputStore {
    override val input: Flow<PowerInput> = prefs.flow
        .map { PowerInput(building = it.powerBuilding, room = it.powerRoom) }
        .distinctUntilChanged()

    override suspend fun save(building: String, room: String) {
        prefs.savePowerInput(building.trim(), room.trim())
    }

    override suspend fun clear() {
        prefs.clearPowerInput()
    }
}

/** 古镇口西区本科生电费选择的本机持久层（不含学号或凭据）。 */
class GuzhenkouPowerInputRepository(
    private val prefs: UiPrefsStore,
) : GuzhenkouPowerInputStore {
    override val input: Flow<GuzhenkouPowerInput> = prefs.flow
        .map {
            GuzhenkouPowerInput(
                buildingId = it.gzkPowerBuildingId,
                buildingName = it.gzkPowerBuildingName,
                floor = it.gzkPowerFloor,
                floorName = it.gzkPowerFloorName,
                roomId = it.gzkPowerRoomId,
                roomName = it.gzkPowerRoomName,
            )
        }
        .distinctUntilChanged()

    override suspend fun save(value: GuzhenkouPowerInput) {
        prefs.saveGuzhenkouPowerInput(
            buildingId = value.buildingId.trim(),
            buildingName = value.buildingName.trim(),
            floor = value.floor.trim(),
            floorName = value.floorName.trim(),
            roomId = value.roomId.trim(),
            roomName = value.roomName.trim(),
        )
    }

    override suspend fun clear() {
        prefs.clearGuzhenkouPowerInput()
    }
}
