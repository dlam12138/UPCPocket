package com.upcpocket.app.lostfound.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.lostfound.LostFoundContact
import com.upcpocket.app.lostfound.LostFoundContactType
import com.upcpocket.app.lostfound.LostFoundImage
import com.upcpocket.app.lostfound.LostFoundPost
import com.upcpocket.app.lostfound.LostFoundStatus
import com.upcpocket.app.lostfound.LostFoundStore
import com.upcpocket.app.lostfound.data.rememberLostFoundImage
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTonalButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.RelativeTime
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.lody.LocalLodyBackdrop
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.lody.rememberLodyBackdrop
import com.upcpocket.app.ui.components.rememberGlassSnackbarBackdrop
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * 失物招领推文详情页。
 *
 * 包含多图轮播、物品图文信息与视觉独立的联系方式展示区；严格不包含评论功能。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LostFoundDetailScreen(
    store: LostFoundStore,
    onBack: () -> Unit,
    postIdOverride: String? = null,
) {
    val selectedId by store.selectedPostId.collectAsStateWithLifecycle()
    val targetId = postIdOverride ?: selectedId
    val post by remember(targetId, store) {
        if (targetId == null) flowOf(null) else store.observePost(targetId)
    }.collectAsStateWithLifecycle(initialValue = null)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarBackdrop = rememberGlassSnackbarBackdrop()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var previewImage by remember { mutableStateOf<LostFoundImage?>(null) }

    val lodyGlass = LocalUiStyle.current.usesLodyGlass
    val backdrop = rememberLodyBackdrop(
        pageColor = MaterialTheme.colorScheme.surface,
        active = lodyGlass,
    )

    CompositionLocalProvider(LocalLodyBackdrop provides backdrop) {
        LodyGlassScaffold(
            containerColor = appScaffoldContainerColor(),
            contentWindowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
            ),
            externalBackdrop = backdrop,
            snackbarHost = {
                GlassSnackbarHost(
                    hostState = snackbarHostState,
                    backdrop = snackbarBackdrop,
                    modifier = Modifier.navigationBarsPadding(),
                )
            },
            topBar = {
                CampusTopAppBar(
                    navigationIcon = {
                        CampusIconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                    title = {
                        val current = post
                        if (current != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AuthorInitialAvatar(nickname = current.authorNickname, size = 28.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = current.authorNickname,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = RelativeTime.ago(current.createdAtMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else {
                            Text("推文详情")
                        }
                    },
                    actions = {
                        val current = post
                        if (current != null) {
                            val nextStatus = if (current.status == LostFoundStatus.OPEN) {
                                LostFoundStatus.RESOLVED
                            } else {
                                LostFoundStatus.OPEN
                            }
                            CampusIconButton(
                                onClick = {
                                    scope.launch {
                                        store.setStatus(current.id, nextStatus)
                                        snackbarHostState.showSnackbar(
                                            if (nextStatus == LostFoundStatus.RESOLVED) "已标记为找到" else "已恢复为进行中",
                                        )
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (current.status == LostFoundStatus.OPEN) {
                                        Icons.Outlined.CheckCircle
                                    } else {
                                        Icons.Outlined.Refresh
                                    },
                                    contentDescription = if (current.status == LostFoundStatus.OPEN) "标记已找到" else "重新开启",
                                )
                            }
                            CampusIconButton(onClick = { showDeleteConfirm = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "删除推文",
                                )
                            }
                        }
                    },
                )
            },
            bottomBar = {
                val current = post
                if (current != null) {
                    LostFoundDetailBottomBar(
                        post = current,
                        onToggleLike = { scope.launch { store.toggleLike(current.id) } },
                        onShare = {
                            val summary = buildShareText(current)
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "分享失物招领"))
                            }
                        },
                    )
                }
            },
        ) { padding ->
            val adaptive = LocalAdaptiveLayoutInfo.current
            val current = post
            val contentModifier = Modifier
                .fillMaxSize()
                .then(
                    if (snackbarBackdrop != null) {
                        snackbarBackdrop.recordContent(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier
                    },
                )
            Box(
                modifier = contentModifier,
                contentAlignment = Alignment.TopCenter,
            ) {
                if (current == null) {
                    Box(
                        modifier = Modifier
                            .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                            .padding(padding)
                            .padding(horizontal = adaptive.horizontalPadding, vertical = 20.dp),
                    ) {
                        EmptyStateCard(
                            title = "推文不存在或已删除",
                            subtitle = "返回小石子列表查看其他失物招领信息",
                            actionLabel = "返回",
                            onAction = onBack,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(padding)
                            .padding(horizontal = adaptive.horizontalPadding, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (current.images.isNotEmpty()) {
                            DetailImageCarousel(
                                images = current.images,
                                store = store,
                                onPreview = { previewImage = it },
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusPill(
                                text = current.type.fullLabel,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            StatusPill(
                                text = current.campus.label,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            if (current.status == LostFoundStatus.RESOLVED) {
                                StatusPill(
                                    text = current.status.label,
                                    containerColor = Color(0xFF2E7D32).copy(alpha = 0.16f),
                                    contentColor = Color(0xFF2E7D32),
                                )
                            }
                        }

                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = current.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (current.description.isNotBlank()) {
                                    Text(
                                        text = current.description,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        if (current.location.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "地点：${current.campus.label} · ${current.location}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // 推文内独立的联系方式展示区域
                        LostFoundContactCard(
                            contact = current.contact,
                            onCopy = {
                                clipboard.setText(AnnotatedString(current.contact.value))
                                scope.launch {
                                    snackbarHostState.showSnackbar("已复制${current.contact.type.label}联系方式")
                                }
                            },
                            onDial = if (current.contact.type == LostFoundContactType.PHONE) {
                                {
                                    val dialIntent = Intent(
                                        Intent.ACTION_DIAL,
                                        Uri.parse("tel:${Uri.encode(current.contact.value)}"),
                                    )
                                    runCatching { context.startActivity(dialIntent) }
                                }
                            } else {
                                null
                            },
                        )

                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && post != null) {
        val current = post!!
        CampusAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除推文") },
            text = { Text("确定要删除「${current.title}」吗？本机保存的图片也会一并清除。") },
            confirmButton = {
                CampusTextButton(
                    onClick = {
                        showDeleteConfirm = false
                        scope.launch {
                            store.deletePost(current.id)
                            onBack()
                        }
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                CampusTextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }

    previewImage?.let { target ->
        FullScreenImageDialog(
            image = target,
            store = store,
            onDismiss = { previewImage = null },
        )
    }
}

@Composable
private fun DetailImageCarousel(
    images: List<LostFoundImage>,
    store: LostFoundStore,
    onPreview: (LostFoundImage) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { images.size })
    val firstAspect = images.firstOrNull()?.aspectRatio?.coerceIn(0.8f, 1.35f) ?: 1f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(firstAspect)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val img = images[page]
            val file = remember(img.fileName) { store.resolveImageFile(img.fileName) }
            val bitmap = rememberLostFoundImage(file, maxEdgePx = 1440)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onPreview(img) },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "物品图片 ${page + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        if (images.size > 1) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp),
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${images.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun LostFoundContactCard(
    contact: LostFoundContact,
    onCopy: () -> Unit,
    onDial: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = scheme.primary.copy(alpha = 0.28f),
                shape = MaterialTheme.shapes.large,
            )
            .testTag("lostfound_contact_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.primaryContainer.copy(alpha = 0.24f))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContactPhone,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "联系方式",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                }
                StatusPill(
                    text = contact.type.label,
                    containerColor = scheme.primary.copy(alpha = 0.14f),
                    contentColor = scheme.primary,
                )
            }

            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))

            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = contact.value,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        modifier = Modifier.testTag("lostfound_contact_value"),
                    )
                    if (contact.note.isNotBlank()) {
                        Text(
                            text = "备注：${contact.note}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CampusTonalButton(
                    onClick = onCopy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("lostfound_copy_contact"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("复制联系方式")
                }
                if (onDial != null) {
                    CampusOutlinedButton(
                        onClick = onDial,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Phone,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("拨打电话")
                    }
                }
            }
        }
    }
}

@Composable
private fun LostFoundDetailBottomBar(
    post: LostFoundPost,
    onToggleLike: () -> Unit,
    onShare: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 2.dp,
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CampusOutlinedButton(
                    onClick = onToggleLike,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (post.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (post.isLiked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (post.isLiked) "已赞 (${post.likeCount})" else "点赞 (${post.likeCount})")
                }
                CampusButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("分享信息")
                }
            }
        }
    }
}

@Composable
private fun FullScreenImageDialog(
    image: LostFoundImage,
    store: LostFoundStore,
    onDismiss: () -> Unit,
) {
    val file = remember(image.fileName) { store.resolveImageFile(image.fileName) }
    val bitmap = rememberLostFoundImage(file, maxEdgePx = 1440)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "大图预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            CampusIconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "关闭预览",
                    tint = Color.White,
                )
            }
        }
    }
}

private fun buildShareText(post: LostFoundPost): String = buildString {
    append("【小石子·${post.type.fullLabel}】${post.title}\n")
    append("校区：${post.campus.label}")
    if (post.location.isNotBlank()) append(" · ${post.location}")
    append("\n")
    if (post.description.isNotBlank()) {
        append("${post.description}\n")
    }
    append("联系方式（${post.contact.type.label}）：${post.contact.value}")
    if (post.contact.note.isNotBlank()) {
        append("（${post.contact.note}）")
    }
}
