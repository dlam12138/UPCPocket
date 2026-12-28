package com.upcpocket.app.lostfound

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

/**
 * Standalone lost-and-found plugin placed under Services -> General Tools.
 * Zero dependency on school accounts or closed-source campus APIs.
 */
class LostFoundPlugin(
    context: Context,
    private val initialCampus: suspend () -> LostFoundCampus? = { null },
    baseUrl: String = LOST_FOUND_DEFAULT_BASE_URL,
) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val apiClient by lazy { LostFoundApiClient(baseUrl = baseUrl) }
    private val localStore by lazy { LostFoundLocalStore(appContext) }
    private val service by lazy {
        LostFoundService(
            api = apiClient,
            localStore = localStore,
            initialCampus = initialCampus,
            onEvictImages = imageLoader::evict,
            onClearImageCache = imageLoader::clearMemory,
        )
    }
    private val imageLoader by lazy { LostFoundImageLoader(appContext, apiClient) }
    private val imageProcessor by lazy { LostFoundImageProcessor(appContext) }

    override val descriptor: PluginDescriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(ROUTE, pluginId) { host ->
                LostFoundScreen(
                    service = service,
                    imageLoader = imageLoader,
                    imageProcessor = imageProcessor,
                    onBack = host::back,
                )
            },
        )
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 25,
                title = "失物招领",
                subtitle = "寻物与拾物信息（保留 7 天）",
                icon = UiIcon.LOST_FOUND,
                route = ROUTE,
                category = UiCategory.GENERAL,
                keywords = "失物招领 寻物 拾物 丢东西 捡到 校园卡",
            ),
        )
    }

    companion object {
        val DESCRIPTOR = PluginDescriptor(
            id = PluginId.parse("lostfound"),
            version = "1.0.0",
        )
        val ROUTE = PluginRouteId.parse("lostfound.home")
    }
}
