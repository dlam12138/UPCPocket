package com.upcpocket.app.jwxt

import android.content.Context
import androidx.compose.ui.platform.LocalContext
import com.upcpocket.app.account.api.SchoolAccountIdentityVerifier
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.jwxt.ui.JwxtScreen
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
import com.upcpocket.app.upcauth.JwxtAuthenticator

object JwxtCapabilities {
    val read = capabilityKey<JwxtService>("jwxt.read")
}

/**
 * 强智本科教务系统（https://jwxt.upc.edu.cn）独立只读插件。
 *
 * 与既有移动课表、移动成绩、空闲教室彻底解耦，首版纯内存运行、按需查询、不写任何写操作请求。
 */
class JwxtPlugin(
    account: SchoolAccountReferenceReader,
    authenticator: JwxtAuthenticator,
    identityVerifier: SchoolAccountIdentityVerifier,
    private val openOfficialPage: (Context) -> Unit,
) : Plugin, PluginUiContributor {

    val service = JwxtService(
        account = account,
        authenticator = authenticator,
        identityVerifier = identityVerifier,
    )

    override val descriptor: PluginDescriptor = DESCRIPTOR

    override val pluginId: PluginId get() = descriptor.id

    override fun capabilities(): List<PluginCapability> =
        listOf(PluginCapability(JwxtCapabilities.read, service))

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(ROUTE, pluginId) { host ->
                val context = LocalContext.current
                JwxtScreen(
                    service = service,
                    onBack = host::back,
                    onOpenAccountSettings = host::openSchoolAccountSettings,
                    onOpenOfficialPage = { openOfficialPage(context) },
                )
            },
        )
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 36,
                title = "教务系统",
                subtitle = "成绩明细、考试、学业与教务查询",
                icon = UiIcon.TIMETABLE,
                route = ROUTE,
                category = UiCategory.STUDY,
                keywords = "教务系统 jwxt 强智 成绩 平时分 绩点 考试 四六级 等级考 缓考 补考 培养方案 学业进度 通识学分 执行计划 教务课表 教学周历 选课结果 教学进度 教室排课 学籍 毕业 预警 异动 教务通知",
            ),
        )
    }

    companion object {
        val DESCRIPTOR: PluginDescriptor = PluginDescriptor(
            id = PluginId.parse("jwxt"),
            version = "1.0.0",
            capabilities = setOf(JwxtCapabilities.read.id),
        )
        val ROUTE = PluginRouteId.parse("jwxt.home")
    }
}
