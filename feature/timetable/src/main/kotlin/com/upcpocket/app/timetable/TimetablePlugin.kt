package com.upcpocket.app.timetable

import android.content.Context
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.api.capabilityKey
import com.upcpocket.app.plugin.ui.PluginBottomNav
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginSection
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.upcauth.TimetableAuthenticator

object TimetableCapabilities {
    val week = capabilityKey<TimetableHostAccess>("timetable.week")
    val day = capabilityKey<TimetableDayReader>("timetable.day")
}

val TIMETABLE_PLUGIN_ID: PluginId = PluginId.parse("timetable")
val TIMETABLE_ROUTE: PluginRouteId = PluginRouteId.parse("timetable.week")

/** 宿主提交本次地点选择并返回已激活的地图页面。 */
fun interface TimetableCampusMap {
    fun select(location: String): PluginRouteId
}

/** 宿主提交课程评价检索词并返回已激活的课程评价页面。 */
fun interface TimetableCourseEval {
    fun open(query: String, courseOnly: Boolean): PluginRouteId
}

/**
 * 只读课表插件。
 *
 * 构造只装配协议、加密会话/缓存与认证适配，不联网、不读取账号、不预取整学期。
 * 认证由 :core:upc-auth 适配完成；插件只拿到业务 Cookie，不接触密码。
 */
class TimetablePlugin(
    context: Context,
    account: SchoolAccountReferenceReader,
    authenticator: TimetableAuthenticator,
    private val resolveCampusMap: () -> TimetableCampusMap? = { null },
    private val resolveCourseEval: () -> TimetableCourseEval? = { null },
    builtInTermsProvider: () -> List<TimetableTerm> = { UpcBuiltInTimetableTerms.DEFAULT },
    onLocalCoursesChanged: () -> Unit = {},
) : Plugin, PluginUiContributor {

    override val descriptor: PluginDescriptor = DESCRIPTOR

    val service: TimetableService = TimetableService(
        account = account,
        authenticator = authenticator,
        api = TimetableApi(),
        sessionStore = TimetableSessionStore(context.applicationContext),
        cacheStore = TimetableCacheStore(context.applicationContext),
        colorStore = TimetableColorStore(context.applicationContext),
        customCourseStore = TimetableCustomCourseStore(context.applicationContext),
        builtInTermsProvider = builtInTermsProvider,
        onLocalCoursesChanged = onLocalCoursesChanged,
    )

    override val pluginId get() = descriptor.id

    override fun contribute(registry: PluginUiRegistry) =
        TimetableUi(service, resolveCampusMap, resolveCourseEval).contribute(registry)

    override fun capabilities(): List<PluginCapability> =
        listOf(PluginCapability(TimetableCapabilities.week, service),
            PluginCapability(TimetableCapabilities.day, object : TimetableDayReader {
                override suspend fun read(date: java.time.LocalDate) = service.readDayCache(date)
                override suspend fun queryDay(date: java.time.LocalDate) = service.queryDay(date)
            }))

    companion object {
        val DESCRIPTOR: PluginDescriptor = PluginDescriptor(
            id = TIMETABLE_PLUGIN_ID,
            version = "1.0.0",
            capabilities = setOf(TimetableCapabilities.week.id, TimetableCapabilities.day.id),
        )
    }
}

internal class TimetableUi(
    private val service: TimetableService,
    private val resolveCampusMap: () -> TimetableCampusMap? = { null },
    private val resolveCourseEval: () -> TimetableCourseEval? = { null },
) : PluginUiContributor {

    override val pluginId = TIMETABLE_PLUGIN_ID

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(TIMETABLE_ROUTE, TIMETABLE_PLUGIN_ID) { host ->
                val campusMap = resolveCampusMap()
                val courseEval = resolveCourseEval()
                TimetableScreen(
                    service = service,
                    onOpenAccountSettings = host::openSchoolAccountSettings,
                    onOpenCampusLocation = campusMap?.let { map -> { location -> host.open(map.select(location)) } },
                    onOpenCourseEval = courseEval?.let { ce -> { q, courseOnly -> host.open(ce.open(q, courseOnly)) } },
                )
            },
        )
        registry.addSection(
            PluginSection(
                entryId = UiEntryId.parse("timetable.today"),
                pluginId = TIMETABLE_PLUGIN_ID,
                surface = UiSurface.HOME_TIMETABLE,
                order = 0,
            ) { host ->
                val campusMap = resolveCampusMap()
                val courseEval = resolveCourseEval()
                TimetableHomeSection(
                    service = service,
                    onOpenTimetable = { host.open(TIMETABLE_ROUTE) },
                    onOpenAccountSettings = host::openSchoolAccountSettings,
                    onOpenCampusLocation = campusMap?.let { map -> { location -> host.open(map.select(location)) } },
                    onOpenCourseEval = courseEval?.let { ce -> { q, courseOnly -> host.open(ce.open(q, courseOnly)) } },
                )
            },
        )
        registry.addBottomNav(
            PluginBottomNav(
                entryId = UiEntryId.parse("timetable.tab"),
                pluginId = TIMETABLE_PLUGIN_ID,
                order = 5,
                label = "课表",
                icon = UiIcon.TIMETABLE,
                route = TIMETABLE_ROUTE,
            ),
        )
    }
}
