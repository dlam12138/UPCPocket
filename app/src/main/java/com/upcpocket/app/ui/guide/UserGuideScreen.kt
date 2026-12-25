package com.upcpocket.app.ui.guide

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.CampusTonalButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.NavigationRow
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.appScaffoldContainerColor

/**
 * 离线内置使用说明书：支持关键词检索、场景分类筛选、手风琴展开与站内直达。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UserGuideScreen(
    categories: List<GuideCategory>,
    canNavigate: (GuideAction) -> Boolean,
    onAction: (GuideAction) -> Unit,
    onOpenWhatsNew: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val reducedMotion = rememberCampusReducedMotion()
    val lodyGlass = LocalUiStyle.current.usesLodyGlass
    val adaptive = LocalAdaptiveLayoutInfo.current

    val filteredCategories = remember(categories, selectedCategoryId, query) {
        filterGuideCategories(categories, selectedCategoryId, query)
    }
    val hasQuery = query.trim().isNotEmpty()

    LodyGlassScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CampusTopAppBar(
                title = { Text("使用说明书") },
                navigationIcon = {
                    CampusIconButton(onClick = onBack) {
                        Icon(
                            imageVector = CampusIcons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (lodyGlass) Modifier else Modifier.padding(padding)),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .adaptiveMaxWidth(adaptive.readableMaxWidth)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    start = adaptive.horizontalPadding,
                    end = adaptive.horizontalPadding,
                    top = (if (lodyGlass) padding.calculateTopPadding() else 0.dp) + 8.dp,
                    bottom = (if (lodyGlass) padding.calculateBottomPadding() else 0.dp) + 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "search") {
                    GuideSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .testTag("guide_search_input"),
                    )
                }

                item(key = "filters") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                    ) {
                        CampusFilterChip(
                            selected = selectedCategoryId == null,
                            onClick = { selectedCategoryId = null },
                            label = { Text("全部", maxLines = 1, softWrap = false) },
                        )
                        categories.forEach { category ->
                            CampusFilterChip(
                                selected = selectedCategoryId == category.id,
                                onClick = {
                                    selectedCategoryId = if (selectedCategoryId == category.id) null else category.id
                                },
                                label = { Text(category.title, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                }

                if (filteredCategories.isEmpty()) {
                    item(key = "empty") {
                        EmptyStateCard(
                            title = "没有找到相关说明",
                            subtitle = "换个关键词，或切回「全部」查看。",
                            icon = CampusIcons.Outlined.Search,
                            actionLabel = "清空搜索",
                            onAction = {
                                query = ""
                                selectedCategoryId = null
                            },
                        )
                    }
                } else {
                    filteredCategories.forEach { category ->
                        item(key = "header:${category.id}") {
                            SectionHeader(
                                title = category.title,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            )
                        }
                        items(
                            items = category.entries,
                            key = { "entry:${category.id}:${it.id}" },
                        ) { entry ->
                            val isExpanded = hasQuery || entry.id in expandedIds
                            GuideEntryCard(
                                entry = entry,
                                expanded = isExpanded,
                                reducedMotion = reducedMotion,
                                canNavigate = canNavigate,
                                onToggle = {
                                    if (!hasQuery) {
                                        expandedIds = if (entry.id in expandedIds) {
                                            expandedIds - entry.id
                                        } else {
                                            expandedIds + entry.id
                                        }
                                    }
                                },
                                onAction = onAction,
                            )
                        }
                    }
                }

                if (!hasQuery) {
                    item(key = "guide_footer_header") {
                        SectionHeader(
                            title = "引导与更新",
                            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                        )
                    }
                    item(key = "guide_footer") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column {
                                NavigationRow(
                                    title = "查看本版更新亮点",
                                    subtitle = "重看当前版本的重点变化",
                                    icon = CampusIcons.Filled.Sparkles,
                                    onClick = onOpenWhatsNew,
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 66.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                                NavigationRow(
                                    title = "重新查看新手引导",
                                    subtitle = "重温常用校区与界面风格设置",
                                    icon = CampusIcons.Outlined.School,
                                    onClick = onOpenOnboarding,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideEntryCard(
    entry: GuideEntry,
    expanded: Boolean,
    reducedMotion: Boolean,
    canNavigate: (GuideAction) -> Boolean,
    onToggle: () -> Unit,
    onAction: (GuideAction) -> Unit,
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guide_entry_${entry.id}"),
        onClick = onToggle,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = entry.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) CampusIcons.Filled.ExpandLess else CampusIcons.Filled.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(CampusMotion.MICRO_MS)) +
                        expandVertically(tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong))
                },
                exit = if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(CampusMotion.EXIT_MS)) +
                        shrinkVertically(tween(CampusMotion.EXIT_MS, easing = CampusMotion.EaseOutStrong))
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Spacer(Modifier.height(2.dp))
                    entry.steps.forEachIndexed { index, step ->
                        Text(
                            text = "${index + 1}. $step",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            text = "说明：$note",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val action = entry.action
                    if (action != null && canNavigate(action)) {
                        Spacer(Modifier.height(2.dp))
                        CampusTonalButton(onClick = { onAction(action) }) {
                            Text(action.label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier,
        decorationBox = { innerTextField ->
            val rowContent: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = CampusIcons.Outlined.Search,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索功能、问题或关键词",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onQueryChange("") }
                                .semantics { contentDescription = "清空搜索" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CampusIcons.Outlined.Close,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
            if (LocalUiStyle.current.usesLodyGlass) {
                Box(Modifier.fillMaxSize().lodyFloatingCapsule()) {
                    rowContent()
                }
            } else {
                CampusPanel(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    containerColor = scheme.surfaceContainerHigh,
                ) {
                    rowContent()
                }
            }
        },
    )
}
