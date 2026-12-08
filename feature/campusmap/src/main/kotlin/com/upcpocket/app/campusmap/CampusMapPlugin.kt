package com.upcpocket.app.campusmap

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.upcpocket.app.plugin.api.*
import com.upcpocket.app.plugin.ui.*

enum class CampusId(val code: String, val title: String) {
    TDW("tdw", "唐岛湾"), GZK("gzk", "古镇口"),
}

/** Stable host bridge. Public builds do not retain or resolve map destinations. */
@Suppress("UNUSED_PARAMETER")
class CampusMapPlaceRequests {
    fun offer(name: String) = Unit
    fun offer(campus: CampusId, placeId: String) = Unit
}
object CampusMapCapabilities {
    val PLACE_REQUESTS = capabilityKey<CampusMapPlaceRequests>("campusmap.place-requests")
}
@Suppress("UNUSED_PARAMETER")
class CampusMapPlugin(initialCampus: suspend () -> CampusId) : Plugin, PluginUiContributor {
    private val placeRequests = CampusMapPlaceRequests()
    override val descriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id
    override fun capabilities() = listOf(PluginCapability(CampusMapCapabilities.PLACE_REQUESTS, placeRequests))
    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            Column(Modifier.padding(24.dp)) {
                TextButton(onClick = host::back) { Text("返回") }
                Text("校园地图接口及数据已闭源，公开版本不提供地图与导航。")
            }
        })
        registry.addEntry(PluginEntry(UiEntryId.parse(ROUTE.value), pluginId, UiSurface.SERVICE_DIRECTORY,
            order = 4, title = "校园地图", subtitle = "接口及数据已闭源", icon = UiIcon.MAP,
            route = ROUTE, category = UiCategory.CAMPUS, keywords = "地图 导航 校园 唐岛湾 古镇口"))
    }
    companion object {
        val DESCRIPTOR = PluginDescriptor(PluginId.parse("campusmap"), "1.0.0",
            capabilities = setOf(CampusMapCapabilities.PLACE_REQUESTS.id))
        val ROUTE = PluginRouteId.parse("campusmap.home")
    }
}
