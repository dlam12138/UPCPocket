package com.upcpocket.app.ui.learning

import com.upcpocket.core.campus.CampusPublicLinks
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.graphics.vector.ImageVector
import com.upcpocket.app.ui.official.OfficialLink
import com.upcpocket.app.ui.official.EditionWebPolicy

/**
 * 「学习平台」聚合页的一组入口。
 *
 * 同一平台需要附带第二个网页时放在同一组，例如知到与惟真学堂、石大云课堂与
 * 校外访问帮助；页面按组呈现，不拆分登录或课程能力。
 */
data class LearningPlatformSection(val links: List<OfficialLink>)

/**
 * 已核对的 UPC 学习平台公开网页（来源：docs/upc/官方入口.md）。
 *
 * 这些固定 HTTPS 地址继续由系统打开。应用内功能按可用路由挂载在聚合页。
 * 聚合入口使用稳定 ID 参与首页图钉机制。
 */
object LearningPlatformCatalog {
    /** 聚合入口的稳定首页固定 ID；只新增，不随标题或平台调整重命名。 */
    const val SERVICE_ID = "official.learning_platforms"
    const val TITLE = "学习平台"
    const val SUBTITLE = "课程平台与学习工具"

    val icon: ImageVector = Icons.Outlined.School

    val zhidao = OfficialLink(
        title = "知到（智慧树）",
        subtitle = "智慧树 · 网页登录",
        url = CampusPublicLinks.zhidao,
        icon = Icons.Outlined.School,
        group = TITLE,
    )

    val weizhen = OfficialLink(
        title = "惟真学堂",
        subtitle = "石大专属 · 智慧树",
        url = CampusPublicLinks.weizhen,
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        group = TITLE,
    )

    val yuketang = OfficialLink(
        title = "雨课堂",
        subtitle = "网页版",
        url = CampusPublicLinks.yuketang,
        icon = Icons.Outlined.Public,
        group = TITLE,
    )

    val ketangpai = OfficialLink(
        title = "课堂派",
        subtitle = "通用入口",
        url = CampusPublicLinks.ketangpai,
        icon = Icons.Filled.Apps,
        group = TITLE,
    )

    val cloudClassroom = OfficialLink(
        title = "石大云课堂",
        subtitle = "学校登录",
        url = EditionWebPolicy.cloudClassroom,
        icon = Icons.Outlined.School,
        group = TITLE,
    )

    val webVpnHelp = OfficialLink(
        title = "校外访问帮助",
        subtitle = "WebVPN 说明",
        url = EditionWebPolicy.webVpnHelp,
        icon = Icons.Outlined.Info,
        group = TITLE,
    )

    /** 移除已闭源的空入口；可用平台与公开帮助仍按原组顺序展示。 */
    val sections: List<LearningPlatformSection> = listOf(
        LearningPlatformSection(listOf(zhidao, weizhen)),
        LearningPlatformSection(listOf(yuketang)),
        LearningPlatformSection(listOf(ketangpai)),
        LearningPlatformSection(listOf(cloudClassroom, webVpnHelp)),
    ).mapNotNull { section ->
        val links = section.links.filter { it.url.startsWith("https://") }
        links.takeIf { it.isNotEmpty() }?.let(::LearningPlatformSection)
    }

    val all: List<OfficialLink> = sections.flatMap { it.links }

    /**
     * 服务页搜索：命中「学习平台」、任一平台名或常用别名。
     *
     * 别名只用于本机检索，不改变条目标题；空查询视为匹配。
     */
    fun matches(query: String): Boolean {
        val term = query.trim()
        if (term.isEmpty()) return true
        return SEARCH_TERMS.any { it.contains(term, ignoreCase = true) } ||
            all.any {
                it.title.contains(term, ignoreCase = true) ||
                    it.subtitle.contains(term, ignoreCase = true)
            }
    }

    private val SEARCH_TERMS: List<String> = listOf(
        TITLE,
        "知到",
        "智慧树",
        "惟真",
        "惟真学堂",
        "雨课堂",
        "课堂派",
        "学习通",
        "超星",
        "作业",
    ) + EditionWebPolicy.learningAliases
}
