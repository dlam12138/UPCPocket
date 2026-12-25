package com.upcpocket.app.ui.guide

import androidx.compose.ui.graphics.vector.ImageVector

/** 引导卡片或使用说明书条目可触发的受控站内跳转。 */
sealed interface GuideAction {
    val label: String

    data class HostRoute(
        override val label: String,
        val route: String,
    ) : GuideAction

    data class MainTab(
        override val label: String,
        val tabRoute: String,
    ) : GuideAction

    data class PluginRoute(
        override val label: String,
        val routeId: String,
    ) : GuideAction
}

/** 首次引导欢迎页的要点条目。 */
data class OnboardingPoint(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

/** 版本更新引导单条亮点。 */
data class ReleaseHighlight(
    val id: String,
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val action: GuideAction? = null,
)

/** 单个语义版本的更新引导定义（预览版共用同一 releaseId，避免重复弹窗）。 */
data class ReleaseGuide(
    val releaseId: String,
    val versionLabel: String,
    val headline: String,
    val subtitle: String,
    val highlights: List<ReleaseHighlight>,
)

/** 使用说明书单条操作说明。 */
data class GuideEntry(
    val id: String,
    val title: String,
    val summary: String,
    val steps: List<String>,
    val note: String? = null,
    val keywords: String = "",
    val action: GuideAction? = null,
)

/** 使用说明书场景分组。 */
data class GuideCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val entries: List<GuideEntry>,
)

/** 按分类与关键词过滤使用说明书条目，保持原有顺序。 */
fun filterGuideCategories(
    categories: List<GuideCategory>,
    selectedCategoryId: String?,
    query: String,
): List<GuideCategory> {
    val term = query.trim()
    val scoped = if (selectedCategoryId.isNullOrBlank()) {
        categories
    } else {
        categories.filter { it.id == selectedCategoryId }
    }
    if (term.isEmpty()) return scoped
    return scoped.mapNotNull { category ->
        val categoryMatches = category.title.contains(term, ignoreCase = true) ||
            category.subtitle.contains(term, ignoreCase = true)
        val matchedEntries = if (categoryMatches) {
            category.entries
        } else {
            category.entries.filter { entry ->
                entry.title.contains(term, ignoreCase = true) ||
                    entry.summary.contains(term, ignoreCase = true) ||
                    entry.keywords.contains(term, ignoreCase = true) ||
                    entry.note.orEmpty().contains(term, ignoreCase = true) ||
                    entry.steps.any { it.contains(term, ignoreCase = true) }
            }
        }
        if (matchedEntries.isEmpty()) null else category.copy(entries = matchedEntries)
    }
}
