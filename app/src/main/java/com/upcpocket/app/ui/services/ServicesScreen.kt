package com.upcpocket.app.ui.services

import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.CampusTextButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassNestedSurface
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.NavigationRow
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.CampusSearchDock
import com.upcpocket.app.ui.components.rememberCampusSearchMotion
import com.upcpocket.app.ui.components.campusSearchSlot
import com.upcpocket.app.ui.components.campusSearchTitle
import com.upcpocket.app.ui.components.campusReducedReflowFade
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.campusSharedContent
import com.upcpocket.app.ui.components.campusSharedOrigin
import com.upcpocket.app.ui.components.campusSharedSurface
import com.upcpocket.app.ui.components.campusSharedTitle
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.learning.LearningPlatformCatalog
import com.upcpocket.app.ui.nav.filledIcon
import com.upcpocket.app.ui.official.WeChatReservationHandoffDialog
import com.upcpocket.app.ui.official.OfficialLink
import com.upcpocket.app.ui.official.OfficialWebCatalog

private enum class ServiceFilterTab(val label: String, val category: UiCategory? = null) {
    ALL("全部"),
    STUDY("学习与空间", UiCategory.STUDY),
    LIFE("校园生活", UiCategory.LIFE),
    CAMPUS("校务与成长", UiCategory.CAMPUS),
    OFFICIAL("官方网页"),
}

/**
 * 校园服务广场：按主流校园场景分类组织所有已激活插件入口与官方外链，
 * 支持关键词检索与一键置顶到首页。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun ServicesScreen(
    entries: List<PluginEntry>,
    pinnedServiceIds: Set<String>,
    preferredCampus: PreferredCampus? = null,
    homeServicesVisible: Boolean = true,
    onShowHomeServices: () -> Unit = {},
    onTogglePin: (String) -> Unit,
    onOpenRoute: (PluginRouteId) -> Unit,
    onOpenOfficialWeb: () -> Unit,
    onOpenLearningPlatforms: () -> Unit = {},
    returnFocus: CampusBackFocus? = null,
    onNavigateFrom: (String, () -> Unit) -> Unit = { _, go -> go() },
) {
    val context = LocalContext.current
    val pageActive = LocalPluginPageActive.current
    val dockClearance = LocalDockClearance.current
    var query by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf(ServiceFilterTab.ALL.name) }
    var weChatHandoffLink by remember { mutableStateOf<OfficialLink?>(null) }
    val selectedFilter = ServiceFilterTab.entries.firstOrNull { it.name == selectedFilterName }
        ?: ServiceFilterTab.ALL
    val normalizedQuery = query.trim()

    val filteredEntries = remember(entries, selectedFilter, normalizedQuery) {
        if (selectedFilter == ServiceFilterTab.OFFICIAL) {
            emptyList()
        } else {
            entries.filter { entry ->
                val matchesCategory = selectedFilter.category == null || entry.category == selectedFilter.category
                val matchesQuery = normalizedQuery.isBlank() ||
                    entry.title.contains(normalizedQuery, ignoreCase = true) ||
                    entry.subtitle.contains(normalizedQuery, ignoreCase = true) ||
                    entry.keywords.contains(normalizedQuery, ignoreCase = true) ||
                    entry.category.label.contains(normalizedQuery, ignoreCase = true)
                matchesCategory && matchesQuery
            }
        }
    }

    val groupedEntries = remember(filteredEntries) {
        filteredEntries
            .groupBy { it.category }
            .entries
            .sortedBy { it.key.sortOrder }
    }

    val officialCandidates = remember(selectedFilter, preferredCampus, pinnedServiceIds) {
        val candidates = when (selectedFilter) {
            ServiceFilterTab.ALL -> OfficialWebCatalog.serviceLinks
            ServiceFilterTab.OFFICIAL -> OfficialWebCatalog.all
            else -> selectedFilter.category?.let { OfficialWebCatalog.serviceLinksFor(it) }.orEmpty()
        }
        // 已固定的另一校区入口保留在列表中，用户可在该校区偏好下取消固定。
        OfficialWebCatalog.visibleFor(candidates, preferredCampus, pinnedServiceIds)
    }
    val filteredOfficial = remember(officialCandidates, normalizedQuery) {
        officialCandidates.filter { link ->
            normalizedQuery.isBlank() ||
                link.title.contains(normalizedQuery, ignoreCase = true) ||
                link.subtitle.contains(normalizedQuery, ignoreCase = true) ||
                link.group.contains(normalizedQuery, ignoreCase = true)
        }
    }
    // 学习平台归入「学习与空间」，并参与关键词检索；官方网页分类不重复展示。
    val showLearningPlatform =
        (selectedFilter == ServiceFilterTab.ALL || selectedFilter == ServiceFilterTab.STUDY) &&
            LearningPlatformCatalog.matches(normalizedQuery)

    val searchMotion = rememberCampusSearchMotion()
    val reducedMotion = rememberCampusReducedMotion()
    val reflowKey = listOf(
        filteredEntries.map { it.entryId.value }, filteredOfficial.map { it.serviceId ?: "${it.group}:${it.title}:${it.url}" },
        showLearningPlatform, selectedFilter.name,
    )
    CampusSearchDock(
        motion = searchMotion,
        onCancel = { query = "" },
        enabled = pageActive,
        field = { inputModifier ->
            TopBarSearchField(query, { query = it }, inputModifier)
        },
    ) {
        Scaffold(
            containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
            contentWindowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
            ),
            topBar = {
                CampusTopAppBar(
                    title = {
                        Box(Modifier.fillMaxWidth().padding(end = 4.dp).height(38.dp)) {
                            Box(Modifier.fillMaxSize().campusSearchSlot(searchMotion, expanded = true))
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "校园服务",
                                    modifier = Modifier.campusSearchTitle(searchMotion, active = pageActive),
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Box(Modifier.weight(1f).height(38.dp).campusSearchSlot(searchMotion))
                            }
                        }
                    },
                )
            },
        ) { padding ->
            val studyEntries = groupedEntries.firstOrNull { it.key == UiCategory.STUDY }?.value.orEmpty()
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding)
                    .campusReducedReflowFade(reflowKey),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp + dockClearance),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!homeServicesVisible) item(key = "notice") {
                    Box(Modifier.padding(bottom = 4.dp)) { HomeServicesHiddenNotice(onShowHomeServices) }
                }
                item(key = "filters") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(bottom = 4.dp),
                    ) {
                        ServiceFilterTab.entries.forEach { tab ->
                            CampusFilterChip(
                                selected = selectedFilter == tab,
                                onClick = { selectedFilterName = tab.name },
                                label = { Text(tab.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                }
                if (groupedEntries.isEmpty() && filteredOfficial.isEmpty() && !showLearningPlatform) {
                    item(key = "empty") {
                        EmptyStateCard(
                            title = "没有匹配的服务",
                            subtitle = if (normalizedQuery.isNotBlank()) "换个关键词，或切回“全部”" else "当前分类暂无可用工具",
                            icon = Icons.Outlined.Search,
                            actionLabel = if (normalizedQuery.isNotBlank()) "清空搜索" else null,
                            onAction = if (normalizedQuery.isNotBlank()) ({ query = "" }) else null,
                        )
                    }
                    if (officialCandidates.isNotEmpty()) item(key = "empty_official") {
                        CampusTextButton(
                            onClick = { onNavigateFrom("services:official:empty", onOpenOfficialWeb) },
                            modifier = if (returnFocus != null) Modifier.campusBackFocus(returnFocus, "services:official:empty", pageActive) else Modifier,
                        ) { Text("查看完整目录") }
                    }
                } else {
                    if (showLearningPlatform || studyEntries.isNotEmpty()) {
                        item(key = "heading_study") {
                            SectionHeader(title = UiCategory.STUDY.label, modifier = serviceItemMotion(reducedMotion).padding(top = 4.dp, bottom = 4.dp))
                        }
                        if (showLearningPlatform) item(key = "learning:${LearningPlatformCatalog.SERVICE_ID}") {
                            LearningPlatformDirectoryCard(
                                pageActive = pageActive,
                                pinned = LearningPlatformCatalog.SERVICE_ID in pinnedServiceIds,
                                onTogglePin = { onTogglePin(LearningPlatformCatalog.SERVICE_ID) },
                                onClick = { onNavigateFrom("services:${LearningPlatformCatalog.SERVICE_ID}", onOpenLearningPlatforms) },
                                modifier = serviceItemMotion(reducedMotion).then(
                                    if (returnFocus != null) Modifier.campusBackFocus(returnFocus, "services:${LearningPlatformCatalog.SERVICE_ID}", pageActive) else Modifier,
                                ),
                            )
                        }
                        items(studyEntries.size, key = { "entry:${studyEntries[it].entryId.value}" }) { index ->
                            val entry = studyEntries[index]
                            ServiceDirectoryEntryCard(
                                entry = entry, pageActive = pageActive, preferredCampus = preferredCampus,
                                pinned = entry.entryId.value in pinnedServiceIds,
                                onTogglePin = { onTogglePin(entry.entryId.value) },
                                onClick = { entry.route?.let { route -> onNavigateFrom("services:${entry.entryId.value}") { onOpenRoute(route) } } },
                                modifier = serviceItemMotion(reducedMotion).then(
                                    if (returnFocus != null) Modifier.campusBackFocus(returnFocus, "services:${entry.entryId.value}", pageActive) else Modifier,
                                ),
                            )
                        }
                    }
                    groupedEntries.filterNot { it.key == UiCategory.STUDY }.forEach { (category, groupItems) ->
                        item(key = "heading:${category.name}") {
                            SectionHeader(title = category.label, modifier = serviceItemMotion(reducedMotion).padding(top = 8.dp, bottom = 4.dp))
                        }
                        items(groupItems.size, key = { "entry:${groupItems[it].entryId.value}" }) { index ->
                            val entry = groupItems[index]
                            ServiceDirectoryEntryCard(
                                entry = entry, pageActive = pageActive, preferredCampus = preferredCampus,
                                pinned = entry.entryId.value in pinnedServiceIds,
                                onTogglePin = { onTogglePin(entry.entryId.value) },
                                onClick = { entry.route?.let { route -> onNavigateFrom("services:${entry.entryId.value}") { onOpenRoute(route) } } },
                                modifier = serviceItemMotion(reducedMotion).then(
                                    if (returnFocus != null) Modifier.campusBackFocus(returnFocus, "services:${entry.entryId.value}", pageActive) else Modifier,
                                ),
                            )
                        }
                    }
                    if (filteredOfficial.isNotEmpty()) {
                        item(key = "heading_official") {
                            SectionHeader(
                                title = if (selectedFilter == ServiceFilterTab.ALL || selectedFilter == ServiceFilterTab.OFFICIAL) "校园官方网页" else "官方入口",
                                actionLabel = "完整目录",
                                onAction = { onNavigateFrom("services:official:directory", onOpenOfficialWeb) },
                                modifier = serviceItemMotion(reducedMotion).then(
                                    if (returnFocus != null) Modifier.campusBackFocus(returnFocus, "services:official:directory", pageActive) else Modifier,
                                ).padding(top = 10.dp, bottom = 4.dp),
                            )
                        }
                        item(key = "official_group") {
                            ServiceDirectorySurface(serviceItemMotion(reducedMotion).fillMaxWidth()) {
                                LookaheadScope {
                                    Column {
                                        officialCandidates.forEach { link ->
                                            key(link.serviceId ?: "${link.group}:${link.title}:${link.url}") {
                                                val visible = link in filteredOfficial
                                                AnimatedVisibility(
                                                    visible = visible,
                                                    enter = EnterTransition.None,
                                                    exit = ExitTransition.None,
                                                ) {
                                                    val rowAlpha = transition.animateFloat(
                                                        transitionSpec = {
                                                            if (reducedMotion) snap()
                                                            else if (targetState == EnterExitState.Visible) tween(150, delayMillis = 150)
                                                            else tween(90)
                                                        },
                                                        label = "Official service visibility",
                                                    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
                                                    val interactive by remember(visible, rowAlpha) {
                                                        derivedStateOf { visible && rowAlpha.value > 0.01f }
                                                    }
                                                    val guard = if (interactive) Modifier else Modifier
                                                        .focusProperties { canFocus = false }
                                                        .onPreviewKeyEvent { true }
                                                        .pointerInput(Unit) {
                                                            awaitPointerEventScope {
                                                                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                                            }
                                                        }.clearAndSetSemantics { hideFromAccessibility() }
                                                    val motion = if (reducedMotion) Modifier else Modifier.animateBounds(
                                                        lookaheadScope = this@LookaheadScope,
                                                        boundsTransform = BoundsTransform { initial, target ->
                                                            if (initial.size != target.size) snap() else tween(300, easing = FastOutSlowInEasing)
                                                        },
                                                    )
                                                    Column(motion.graphicsLayer { alpha = rowAlpha.value }.then(guard)) {
                                                        val serviceId = link.serviceId
                                                        NavigationRow(
                                                            title = link.title,
                                                            subtitle = "${link.group} · ${link.subtitle}",
                                                            icon = link.icon,
                                                            onClick = { OfficialWebCatalog.activate(context, link) { weChatHandoffLink = it } },
                                                            trailing = if (serviceId == null) null else {{
                                                                CampusIconButton(onClick = { onTogglePin(serviceId) }) {
                                                                    val pinned = serviceId in pinnedServiceIds
                                                                    Icon(
                                                                        imageVector = if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                                                        contentDescription = if (pinned) "取消首页固定" else "固定到首页",
                                                                        tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                                        modifier = Modifier.size(20.dp),
                                                                    )
                                                                }
                                                            }},
                                                        )
                                                        if (link != filteredOfficial.lastOrNull()) HorizontalDivider(
                                                            modifier = Modifier.padding(start = 66.dp),
                                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    CampusRetainedWindow(weChatHandoffLink) { link, visible ->
        WeChatReservationHandoffDialog(
            link = link,
            visible = visible,
            onDismiss = { weChatHandoffLink = null },
        )
    }
}

@Composable
private fun HomeServicesHiddenNotice(onShowHomeServices: () -> Unit) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_services_hidden_notice"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "首页已隐藏「常用服务」，固定项已保留。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CampusTextButton(
                onClick = onShowHomeServices,
                modifier = Modifier.testTag("home_services_enable_button"),
            ) {
                Text("重新开启首页常用服务")
            }
        }
    }
}

/** 常用校区为单一校区时，给三张受其影响的服务卡加一句默认范围提示。 */
private fun PluginEntry.subtitleWithDefaultCampus(preferredCampus: PreferredCampus?): String {
    if (preferredCampus == null || preferredCampus == PreferredCampus.ALL) return subtitle
    return when (entryId.value) {
        "classroom.free", "library.home", "power.electricity" ->
            "$subtitle · 默认${preferredCampus.label}"
        else -> subtitle
    }
}

/** Repeated cards and the tall link group use cached transparent material, without a lens. */
@Composable
private fun ServiceDirectorySurface(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    GlassNestedSurface {
        GlassCard(modifier = modifier, onClick = onClick, content = content)
    }
}

@Composable
private fun ServiceDirectoryEntryCard(
    entry: PluginEntry,
    pageActive: Boolean,
    preferredCampus: PreferredCampus?,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ServiceDirectoryCard(
        sourceId = entry.route?.let { "services:${entry.entryId.value}" },
        pageActive = pageActive,
        title = entry.title,
        subtitle = entry.subtitleWithDefaultCampus(preferredCampus),
        icon = entry.icon.filledIcon(),
        pinned = pinned,
        onTogglePin = onTogglePin,
        onClick = onClick,
        modifier = modifier,
    )
}

/** 宿主聚合入口与插件服务共用同一卡片排版和稳定图钉交互。 */
@Composable
private fun LearningPlatformDirectoryCard(
    pageActive: Boolean,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ServiceDirectoryCard(
        sourceId = "services:${LearningPlatformCatalog.SERVICE_ID}",
        pageActive = pageActive,
        title = LearningPlatformCatalog.TITLE,
        subtitle = LearningPlatformCatalog.SUBTITLE,
        icon = LearningPlatformCatalog.icon,
        pinned = pinned,
        onTogglePin = onTogglePin,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun ServiceDirectoryCard(
    sourceId: String?,
    pageActive: Boolean,
    title: String,
    subtitle: String,
    icon: ImageVector,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ServiceDirectorySurface(
        modifier = modifier.fillMaxWidth().then(
            if (sourceId != null) Modifier.campusSharedOrigin(sourceId, pageActive).campusSharedSurface(sourceId) else Modifier,
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = icon,
                contentDescription = null,
                size = 40.dp,
                modifier = if (sourceId != null) Modifier.campusSharedContent(sourceId) else Modifier,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    modifier = if (sourceId != null) Modifier.campusSharedTitle(title, sourceId) else Modifier,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    modifier = if (sourceId != null) Modifier.campusSharedContent(sourceId) else Modifier,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CampusIconButton(
                onClick = onTogglePin,
                tonal = pinned,
                modifier = Modifier.size(40.dp).then(
                    if (sourceId != null) Modifier.campusSharedContent(sourceId) else Modifier,
                ),
            ) {
                Icon(
                    imageVector = if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (pinned) "取消首页固定" else "固定到首页",
                    tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TopBarSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier,
        decorationBox = { innerTextField ->
            com.upcpocket.app.ui.components.CampusPanel(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                containerColor = scheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(
                            text = "搜索服务",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        innerTextField()
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier.size(26.dp).clip(CircleShape)
                                .clickable(role = Role.Button) { onQueryChange("") }
                                .semantics { contentDescription = "清空搜索" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun LazyItemScope.serviceItemMotion(reduced: Boolean): Modifier = if (reduced) Modifier else Modifier.animateItem(
    fadeInSpec = tween(150, delayMillis = 150, easing = FastOutSlowInEasing),
    placementSpec = tween(300, easing = FastOutSlowInEasing),
    fadeOutSpec = tween(90, easing = FastOutSlowInEasing),
)
