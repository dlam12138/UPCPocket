package com.upcpocket.app.dining

import android.content.Context
import androidx.compose.runtime.compositionLocalOf
import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.PluginBottomNav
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

/**
 * Supplied by the host only when dining.home is opened as a secondary page
 * (e.g., after disabling the bottom-bar tab). Null when shown as a main Pager tab.
 */
val LocalDiningPageBack = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Standalone dining-review plugin backed by https://dining.upcpocket.cn.
 * Zero dependency on school accounts, CAS sessions, or closed-source campus APIs.
 */
class DiningPlugin(
    context: Context,
    private val communityAuth: CommunityAuthRepository = CommunityAuthRepository(context.applicationContext),
    baseUrl: String = DINING_DEFAULT_BASE_URL,
) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val apiClient by lazy { DiningApiClient(baseUrl = baseUrl) }
    private val favoritesStore by lazy {
        // The v1 file mixed guest and signed-in favorites. Its ownership cannot be inferred.
        DiningFavoritesStore(File(appContext.noBackupFilesDir, "dining/guest-favorites-v2.json"))
    }
    private val catalogCacheStore by lazy {
        DiningCatalogCacheStore(File(appContext.noBackupFilesDir, "dining/catalog-cache-v1.json"))
    }
    private val service by lazy {
        DiningService(
            api = apiClient,
            communityAuth = communityAuth,
            favoritesStore = favoritesStore,
            catalogCacheStore = catalogCacheStore,
            onEvictImages = imageLoader::evict,
            onClearReviewImages = imageLoader::clearReviewImages,
        )
    }
    private val imageLoader by lazy { DiningImageLoader(appContext, apiClient) }
    private val imageProcessor by lazy { DiningImageProcessor(appContext) }

    override val descriptor: PluginDescriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(ROUTE, pluginId) {
                DiningScreen(
                    service = service,
                    imageLoader = imageLoader,
                    imageProcessor = imageProcessor,
                )
            },
        )
        registry.addBottomNav(
            PluginBottomNav(
                entryId = TAB_ENTRY_ID,
                pluginId = pluginId,
                order = 8,
                label = "食堂",
                icon = UiIcon.DINING,
                route = ROUTE,
            ),
        )
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 18,
                title = "食堂评价",
                subtitle = "珠山餐厅导览、菜单与同学食评",
                icon = UiIcon.DINING,
                route = ROUTE,
                category = UiCategory.LIFE,
                keywords = "食堂 餐厅 珠山 评价 美食 档口 菜品 清真 民族餐厅 自选",
            ),
        )
    }

    companion object {
        val DESCRIPTOR = PluginDescriptor(
            id = PluginId.parse("dining"),
            version = "1.0.0",
        )
        val ROUTE = PluginRouteId.parse("dining.home")
        val TAB_ENTRY_ID = UiEntryId.parse("dining.tab")
    }
}
