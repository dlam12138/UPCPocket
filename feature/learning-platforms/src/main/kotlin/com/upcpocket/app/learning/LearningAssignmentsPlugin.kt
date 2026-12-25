package com.upcpocket.app.learning

import android.content.Context
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import java.io.File

class LearningAssignmentsPlugin(context: Context) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val store by lazy {
        LearningAssignmentStore(File(appContext.noBackupFilesDir, "learning-assignments-v1.json"))
    }

    override val descriptor: PluginDescriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(ROUTE, pluginId) { host ->
            LearningAssignmentsScreen(store = store, onBack = host::back)
        })
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 52,
                title = "作业清单",
                subtitle = "课堂派、学习通、标准雨课堂",
                icon = UiIcon.ASSIGNMENTS,
                route = ROUTE,
                category = UiCategory.STUDY,
                keywords = "学习平台 作业 课堂派 学习通 超星 标准雨课堂",
            ),
        )
    }

    companion object {
        val DESCRIPTOR = PluginDescriptor(
            id = PluginId.parse("learning"),
            version = "1.0.0",
        )
        val ROUTE = PluginRouteId.parse("learning.assignments")
    }
}
