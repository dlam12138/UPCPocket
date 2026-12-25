package com.upcpocket.app.floorplan

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.upcpocket.app.plugin.api.*
import com.upcpocket.app.plugin.ui.*

/** Stable route for installations that previously offered the private floor plans. */
@Suppress("UNUSED_PARAMETER")
class FloorPlanPlugin(context: Context) : Plugin, PluginUiContributor {
    override val descriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id
    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            Column(Modifier.padding(24.dp)) {
                TextButton(onClick = host::back) { Text("返回") }
                Text("古镇口教学楼平面图数据已闭源，公开版本不提供楼层图与房号搜索。")
            }
        })
        registry.addEntry(PluginEntry(UiEntryId.parse(ROUTE.value), pluginId, UiSurface.SERVICE_DIRECTORY,
            order = 36, title = "古镇口教学楼平面图", subtitle = "平面图数据已闭源", icon = UiIcon.FLOOR_PLAN,
            route = ROUTE, category = UiCategory.STUDY, keywords = "古镇口教学楼 卓越教学楼 卓越楼 惟实楼 C2 古镇口 平面图 楼层 房号"))
    }
    companion object {
        val DESCRIPTOR = PluginDescriptor(PluginId.parse("floorplan"), "1.0.0")
        val ROUTE = PluginRouteId.parse("floorplan.home")
    }
}
