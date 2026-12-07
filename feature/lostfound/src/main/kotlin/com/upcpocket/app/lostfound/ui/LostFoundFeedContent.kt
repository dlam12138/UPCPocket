package com.upcpocket.app.lostfound.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.lostfound.LostFoundCampus
import com.upcpocket.app.lostfound.LostFoundPost
import com.upcpocket.app.lostfound.LostFoundStatus
import com.upcpocket.app.lostfound.LostFoundStore
import com.upcpocket.app.lostfound.LostFoundType
import com.upcpocket.app.lostfound.data.rememberLostFoundImage
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassNestedSurface
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import kotlin.math.abs
import kotlinx.coroutines.launch

private enum class LostFoundFilter(val label: String) {
    ALL("全部"),
    LOST("寻物"),
    FOUND("招领"),
    TANGDAOWAN("唐岛湾"),
    GUZHENKOU("古镇口"),
    RESOLVED("已找到"),
}

/**
 * 小石子「失物招领」双列瀑布流内容区，供宿主校园服务页「小石子」栏目直接承载。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LostFoundFeedContent(
    store: LostFoundStore,
    searchQuery: String,
    dockClearance: Dp,
    topPadding: Dp,
    onOpenDetail: (String) -> Unit,
    onOpenCompose: () -> Unit,
    modifier: Modifier = Modifier,
    onClearSearch: (() -> Unit)? = null,
) {
    val allPosts by store.posts.collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedFilterName by rememberSaveable { mutableStateOf(LostFoundFilter.ALL.name) }
    val selectedFilter = LostFoundFilter.entries.firstOrNull { it.name == selectedFilterName }
        ?: LostFoundFilter.ALL
    val normalizedQuery = searchQuery.trim()
    val scope = rememberCoroutineScope()

    val filteredPosts = remember(allPosts, selectedFilter, normalizedQuery) {
        allPosts.filter { post ->
            val matchesFilter = when (selectedFilter) {
                LostFoundFilter.ALL -> true
                LostFoundFilter.LOST -> post.type == LostFoundType.LOST
                LostFoundFilter.FOUND -> post.type == LostFoundType.FOUND
                LostFoundFilter.TANGDAOWAN -> post.campus == LostFoundCampus.TANGDAOWAN
                LostFoundFilter.GUZHENKOU -> post.campus == LostFoundCampus.GUZHENKOU
                LostFoundFilter.RESOLVED -> post.status == LostFoundStatus.RESOLVED
            }
            val matchesQuery = normalizedQuery.isBlank() ||
                post.title.contains(normalizedQuery, ignoreCase = true) ||
                post.description.contains(normalizedQuery, ignoreCase = true) ||
                post.location.contains(normalizedQuery, ignoreCase = true) ||
                post.authorNickname.contains(normalizedQuery, ignoreCase = true) ||
                post.campus.label.contains(normalizedQuery, ignoreCase = true) ||
                post.type.fullLabel.contains(normalizedQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val adaptive = LocalAdaptiveLayoutInfo.current
    val columns = when (adaptive.widthClass) {
        WindowWidthClass.COMPACT -> 2
        WindowWidthClass.MEDIUM -> 3
        WindowWidthClass.EXPANDED -> 4
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(columns),
            modifier = Modifier
                .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                .fillMaxSize()
                .testTag("lostfound_feed_grid"),
            contentPadding = PaddingValues(
                start = adaptive.horizontalPadding,
                end = adaptive.horizontalPadding,
                top = topPadding,
                bottom = 28.dp + dockClearance,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalItemSpacing = 8.dp,
        ) {
            item(key = "lostfound_header", span = StaggeredGridItemSpan.FullLine) {
                LostFoundSectionHeader(
                    postCount = allPosts.size,
                    onOpenCompose = onOpenCompose,
                )
            }
            item(key = "lostfound_filters", span = StaggeredGridItemSpan.FullLine) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    LostFoundFilter.entries.forEach { filter ->
                        CampusFilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilterName = filter.name },
                            label = { Text(filter.label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("lostfound_filter_${filter.name}"),
                        )
                    }
                }
            }
            if (filteredPosts.isEmpty()) {
                item(key = "lostfound_empty", span = StaggeredGridItemSpan.FullLine) {
                    val isSearching = normalizedQuery.isNotBlank() || selectedFilter != LostFoundFilter.ALL
                    EmptyStateCard(
                        title = if (isSearching) "没有匹配的失物招领" else "还没有失物招领推文",
                        subtitle = if (isSearching) {
                            "换个关键词或筛选条件试试"
                        } else {
                            "上传物品照片、描述与独立联系方式，方便校园同学及时联系你"
                        },
                        icon = if (isSearching) Icons.Outlined.Search else Icons.Outlined.Collections,
                        actionLabel = when {
                            normalizedQuery.isNotBlank() && onClearSearch != null -> "清空搜索"
                            !isSearching -> "发布第一条图文"
                            else -> null
                        },
                        onAction = when {
                            normalizedQuery.isNotBlank() && onClearSearch != null -> onClearSearch
                            !isSearching -> onOpenCompose
                            else -> null
                        },
                    )
                }
            } else {
                items(
                    items = filteredPosts,
                    key = { it.id },
                ) { post ->
                    LostFoundWaterfallCard(
                        post = post,
                        store = store,
                        onClick = { onOpenDetail(post.id) },
                        onToggleLike = {
                            scope.launch { store.toggleLike(post.id) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LostFoundSectionHeader(
    postCount: Int,
    onOpenCompose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "失物招领",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (postCount > 0) "共 $postCount 条图文 · 点击卡片查看联系方式" else "支持上传图文与独立联系方式",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        CampusButton(
            onClick = onOpenCompose,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.testTag("lostfound_compose_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "发布图文",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun LostFoundWaterfallCard(
    post: LostFoundPost,
    store: LostFoundStore,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
) {
    val cover = post.images.firstOrNull()
    val coverFile = remember(cover?.fileName) {
        cover?.let { store.resolveImageFile(it.fileName) }
    }
    val coverBitmap = rememberLostFoundImage(coverFile, maxEdgePx = 720)

    GlassNestedSurface {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lostfound_card_${post.id}"),
            onClick = onClick,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (cover != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(cover.aspectRatio)
                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        if (coverBitmap != null) {
                            Image(
                                bitmap = coverBitmap,
                                contentDescription = post.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Collections,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        LostFoundTypeBadge(
                            type = post.type,
                            status = post.status,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                        )
                        if (post.images.size > 1) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                            ) {
                                Text(
                                    text = "${post.images.size}图",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                } else {
                    TextOnlyCover(post = post)
                }

                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = post.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp,
                        ),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (post.location.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "${post.campus.label} · ${post.location}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AuthorInitialAvatar(nickname = post.authorNickname, size = 18.dp)
                            Text(
                                text = post.authorNickname,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onToggleLike)
                                .semantics {
                                    contentDescription = if (post.isLiked) "取消点赞" else "点赞"
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = if (post.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = if (post.isLiked) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = post.likeCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                color = if (post.isLiked) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextOnlyCover(post: LostFoundPost) {
    val tint = when (post.type) {
        LostFoundType.LOST -> MaterialTheme.colorScheme.tertiaryContainer
        LostFoundType.FOUND -> MaterialTheme.colorScheme.secondaryContainer
    }
    val onTint = when (post.type) {
        LostFoundType.LOST -> MaterialTheme.colorScheme.onTertiaryContainer
        LostFoundType.FOUND -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tint.copy(alpha = 0.55f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LostFoundTypeBadge(type = post.type, status = post.status)
            Text(
                text = post.campus.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = onTint.copy(alpha = 0.8f),
            )
        }
        if (post.description.isNotBlank()) {
            Text(
                text = post.description,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                color = onTint,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LostFoundTypeBadge(
    type: LostFoundType,
    status: LostFoundStatus,
    modifier: Modifier = Modifier,
) {
    val isResolved = status == LostFoundStatus.RESOLVED
    val bgColor = when {
        isResolved -> Color(0xFF2E7D32).copy(alpha = 0.86f)
        type == LostFoundType.LOST -> Color(0xFFD84315).copy(alpha = 0.86f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
    }
    val text = if (isResolved) status.label else type.shortLabel
    Surface(
        shape = CircleShape,
        color = bgColor,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
internal fun AuthorInitialAvatar(
    nickname: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val initial = nickname.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "石"
    val palette = listOf(
        Color(0xFF1E6B7B),
        Color(0xFF3E6B48),
        Color(0xFF7B4B94),
        Color(0xFF9C5221),
        Color(0xFF2F5D8C),
    )
    val bgColor = palette[abs(nickname.hashCode()) % palette.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = (size.value * 0.52f).sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White,
        )
    }
}
