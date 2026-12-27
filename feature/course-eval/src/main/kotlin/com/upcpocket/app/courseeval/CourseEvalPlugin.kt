package com.upcpocket.app.courseeval

import android.content.Context
import com.upcpocket.app.communityauth.CommunityAuthRepository
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.api.capabilityKey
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

object CourseEvalCapabilities {
    val searchRequests = capabilityKey<CourseEvalSearchRequests>("courseeval.search-requests")
}

/**
 * Standalone course & teacher evaluation plugin backed by https://eval.upcpocket.cn.
 * Shares campus-email community auth with Dining via :core:community-auth and has zero
 * dependency on school CAS accounts or other feature modules.
 */
class CourseEvalPlugin(
    context: Context,
    private val communityAuth: CommunityAuthRepository = CommunityAuthRepository(context.applicationContext),
    baseUrl: String = COURSE_EVAL_DEFAULT_BASE_URL,
) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val apiClient by lazy { CourseEvalApiClient(baseUrl = baseUrl) }
    private val cacheStore by lazy {
        CourseEvalCacheStore(File(appContext.noBackupFilesDir, "course-eval/meta-cache-v1.json"))
    }
    private val searchRequests = CourseEvalSearchRequests()
    private val service by lazy {
        CourseEvalService(
            api = apiClient,
            communityAuth = communityAuth,
            cacheStore = cacheStore,
        )
    }

    override val descriptor: PluginDescriptor = DESCRIPTOR
    override val pluginId get() = descriptor.id

    override fun capabilities(): List<PluginCapability> = listOf(
        PluginCapability(CourseEvalCapabilities.searchRequests, searchRequests),
    )

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(ROUTE, pluginId) { host ->
                CourseEvalScreen(
                    service = service,
                    searchRequests = searchRequests,
                    onBack = host::back,
                )
            },
        )
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 7,
                title = "课程评价",
                subtitle = "教师与课堂六维反馈",
                icon = UiIcon.COURSE_EVAL,
                route = ROUTE,
                category = UiCategory.STUDY,
                keywords = "课程评价 评课 选课 老师 教师 六维 雷达 给分 考勤 教学 小石子",
            ),
        )
    }

    companion object {
        val DESCRIPTOR = PluginDescriptor(
            id = PluginId.parse("courseeval"),
            version = "1.0.0",
            capabilities = setOf(CourseEvalCapabilities.searchRequests.id),
        )
        val ROUTE = PluginRouteId.parse("courseeval.home")
    }
}
