package com.upcpocket.app.learning

import android.content.Context
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import java.io.File

class LearningAssignmentsPlugin(context: Context) : Plugin {
    private val appContext = context.applicationContext
    private val store by lazy {
        LearningAssignmentStore(File(appContext.noBackupFilesDir, "learning-assignments-v1.json"))
    }

    override val descriptor: PluginDescriptor = DESCRIPTOR

    override fun capabilities(): List<PluginCapability> = listOf(
        PluginCapability(LearningAssignmentCapabilities.store, store),
    )

    companion object {
        val DESCRIPTOR = PluginDescriptor(
            id = PluginId.parse("learning"),
            version = "1.0.0",
            capabilities = setOf(LearningAssignmentCapabilities.store.id),
        )
    }
}
