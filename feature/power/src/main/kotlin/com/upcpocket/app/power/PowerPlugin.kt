package com.upcpocket.app.power

import android.content.Context
import com.upcpocket.app.data.power.AllPowerCampusPreferenceProvider
import com.upcpocket.app.data.power.FileTangdaowanMeterStore
import com.upcpocket.app.data.power.GuzhenkouElectricityClient
import com.upcpocket.app.data.power.PowerCampusPreferenceProvider
import com.upcpocket.app.data.power.PowerReadingRepository
import com.upcpocket.app.data.power.PowerSnapshotStore
import com.upcpocket.app.data.power.TangdaowanElectricityService
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.api.capabilityKey
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import java.io.File

/** 电量插件公开能力的稳定键。 */
object PowerCapabilities {
    val tangdaowan = capabilityKey<PowerHostAccess>("power.tangdaowan")
    val dormMeter = capabilityKey<DormMeterReader>("power.dorm-meter")
}

val POWER_PLUGIN_ID: PluginId = PluginId.parse("power")

/**
 * 宿舍剩余电量插件（支持唐岛湾与古镇口西区本科生）。
 *
 * 两校区均按公开只读接口查询，不涉及登录态或学号；插件构造不联网、不读快照文件。
 * 快照文件沿用 `power-reading-v1.json`。
 */
class PowerPlugin(
    context: Context,
    inputStore: PowerInputStore,
    onSnapshotChanged: () -> Unit,
    private val preferredCampus: PowerCampusPreferenceProvider =
        AllPowerCampusPreferenceProvider,
    guzhenkouInputStore: GuzhenkouPowerInputStore = InMemoryGuzhenkouPowerInputStore(),
) : Plugin, PluginUiContributor {

    override val descriptor: PluginDescriptor = DESCRIPTOR

    private val electricity: TangdaowanElectricityService by lazy { TangdaowanElectricityService() }
    private val guzhenkouElectricity: GuzhenkouElectricityClient by lazy { GuzhenkouElectricityClient() }

    val service: PowerService = PowerService(
        repositoryProvider = {
            PowerReadingRepository(
                store = PowerSnapshotStore(File(context.applicationContext.noBackupFilesDir, SNAPSHOT_FILE)),
                fetch = { building, room -> electricity.query(building, room) },
                fetchGuzhenkou = { roomId -> guzhenkouElectricity.queryRoom(roomId) },
            )
        },
        electricity = electricity,
        input = inputStore,
        onSnapshotChanged = onSnapshotChanged,
        guzhenkou = guzhenkouElectricity,
        guzhenkouInput = guzhenkouInputStore,
        tangdaowanMetersProvider = {
            FileTangdaowanMeterStore(
                File(context.applicationContext.noBackupFilesDir, TANGDAOWAN_METERS_FILE),
            )
        },
    )

    override fun capabilities(): List<PluginCapability> =
        listOf(PluginCapability(PowerCapabilities.tangdaowan, service),
            PluginCapability(PowerCapabilities.dormMeter, DefaultDormMeterReader(electricity, guzhenkouElectricity, service,
                preferredCampus = preferredCampus)))

    override val pluginId get() = descriptor.id

    override fun contribute(registry: PluginUiRegistry) =
        PowerUi(service, preferredCampus).contribute(registry)

    companion object {
        val DESCRIPTOR: PluginDescriptor = PluginDescriptor(
            id = POWER_PLUGIN_ID,
            version = "1.0.0",
            capabilities = setOf(PowerCapabilities.tangdaowan.id, PowerCapabilities.dormMeter.id),
        )
        private const val SNAPSHOT_FILE = "power-reading-v1.json"
        private const val TANGDAOWAN_METERS_FILE = "tangdaowan-power-history-v1.json"
    }
}
