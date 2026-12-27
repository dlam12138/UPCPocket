package com.upcpocket.app.dining

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.communityauth.CommunityUser
import com.upcpocket.app.ui.icons.CampusIcons
import java.util.Locale

@Composable
fun DiningRemoteImage(
    relativePath: String,
    imageLoader: DiningImageLoader,
    maxEdgePx: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, relativePath, maxEdgePx) {
        value = if (relativePath.isBlank()) null else imageLoader.load(relativePath, maxEdgePx)
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = CampusIcons.Outlined.Utensils,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiningStallDetailDialog(
    stall: DiningStall,
    detail: DiningStallDetail?,
    detailLoading: Boolean,
    reviews: List<DiningReview>,
    reviewsLoading: Boolean,
    hasMoreReviews: Boolean,
    reviewSort: DiningReviewSort,
    isFavorite: Boolean,
    currentUser: CommunityUser?,
    imageLoader: DiningImageLoader,
    onDismiss: () -> Unit,
    onPrevStall: (() -> Unit)?,
    onNextStall: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    onSortChange: (DiningReviewSort) -> Unit,
    onLoadMoreReviews: () -> Unit,
    onWriteReview: () -> Unit,
    onEditReview: (DiningReview) -> Unit,
    onDeleteReview: (DiningReview) -> Unit,
    onToggleLike: (DiningReview) -> Unit,
    onReportReview: (DiningReview, DiningReportReason, String) -> Unit,
) {
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }
    var reportingReview by remember { mutableStateOf<DiningReview?>(null) }
    var deletingReview by remember { mutableStateOf<DiningReview?>(null) }

    val coverUrl = detail?.coverPhotoUrl?.ifBlank { stall.coverPhotoUrl } ?: stall.coverPhotoUrl
    val fullName = detail?.fullName?.ifBlank { stall.fullName.ifBlank { stall.shortName } }
        ?: stall.fullName.ifBlank { stall.shortName }
    val dishes = detail?.dishes?.ifEmpty { stall.dishes } ?: stall.dishes
    val avgScore = detail?.avgScore ?: stall.avgScore
    val avgTaste = detail?.avgTaste ?: stall.avgTaste
    val avgValue = detail?.avgValue ?: stall.avgValue
    val avgSpeed = detail?.avgSpeed ?: stall.avgSpeed
    val reviewCount = detail?.reviewCount ?: stall.reviewCount
    val summary = detail?.summary?.ifBlank { stall.summary } ?: stall.summary
    val myActiveReview = reviews.firstOrNull { it.isMine }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                // Header bar with prev/next stall switchers.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "关闭")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${stall.code} · ${stall.shortName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stall.zone.ifBlank { diningCategoryLabel(stall.category) },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onPrevStall?.invoke() }, enabled = onPrevStall != null) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一档口")
                    }
                    IconButton(onClick = { onNextStall?.invoke() }, enabled = onNextStall != null) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "下一档口")
                    }
                    FavoriteStarButton(isFavorite = isFavorite, onClick = onToggleFavorite)
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "cover", contentType = "cover") {
                        DiningRemoteImage(
                            relativePath = coverUrl,
                            imageLoader = imageLoader,
                            maxEdgePx = 1080,
                            contentDescription = fullName,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(enabled = coverUrl.isNotBlank()) { previewPhotoUrl = coverUrl },
                        )
                    }

                    item(key = "info", contentType = "info") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = fullName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (summary.isNotBlank()) {
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (detailLoading) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }

                    item(key = "scores", contentType = "scores") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = if (avgScore != null && reviewCount > 0) {
                                                String.format(Locale.US, "%.1f", avgScore)
                                            } else {
                                                "暂无评分"
                                            },
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (reviewCount > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = if (reviewCount > 0) "共 $reviewCount 条真实同学评价" else "欢迎写下第一条真实评价",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Button(onClick = {
                                        if (myActiveReview != null) onEditReview(myActiveReview) else onWriteReview()
                                    }) {
                                        Text(
                                            when {
                                                currentUser == null -> "登录后评价"
                                                myActiveReview != null -> "编辑我的评价"
                                                else -> "写评价"
                                            },
                                        )
                                    }
                                }
                                if (reviewCount > 0) {
                                    HorizontalDivider()
                                    DimensionBar("口味口碑", avgTaste)
                                    DimensionBar("性价比", avgValue)
                                    DimensionBar("出餐速度", avgSpeed)
                                }
                            }
                        }
                    }

                    if (dishes.isNotEmpty()) {
                        item(key = "dishes", contentType = "dishes") {
                            GlassCard(Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("参考菜单", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    dishes.forEach { d ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(d.name, style = MaterialTheme.typography.bodyMedium)
                                                if (d.note.isNotBlank()) {
                                                    Text(
                                                        d.note,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            if (d.priceText.isNotBlank()) {
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    d.priceText,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "review_header", contentType = "review_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("同学食评", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DiningReviewSort.entries.forEach { s ->
                                    CampusFilterChip(
                                        selected = reviewSort == s,
                                        onClick = { onSortChange(s) },
                                        label = { Text(s.label) },
                                    )
                                }
                            }
                        }
                    }

                    if (reviews.isEmpty() && !reviewsLoading) {
                        item(key = "reviews_empty", contentType = "empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "还没有已发布的评价，来分享第一份真实体验吧。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(
                            items = reviews,
                            key = { it.id },
                            contentType = { "review" },
                        ) { review ->
                            ReviewCard(
                                review = review,
                                imageLoader = imageLoader,
                                onImageClick = { previewPhotoUrl = it },
                                onToggleLike = { onToggleLike(review) },
                                onEdit = { onEditReview(review) },
                                onDelete = { deletingReview = review },
                                onReport = { reportingReview = review },
                            )
                        }
                    }

                    if (reviewsLoading) {
                        item(key = "reviews_loading", contentType = "loading") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    } else if (hasMoreReviews) {
                        item(key = "reviews_more", contentType = "more") {
                            OutlinedButton(
                                onClick = onLoadMoreReviews,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("加载更多评价")
                            }
                        }
                    }

                    item(key = "spacer", contentType = "spacer") {
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    previewPhotoUrl?.let { url ->
        FullscreenImageDialog(
            relativePath = url,
            imageLoader = imageLoader,
            onDismiss = { previewPhotoUrl = null },
        )
    }

    reportingReview?.let { target ->
        ReportReviewDialog(
            onDismiss = { reportingReview = null },
            onSubmit = { reason, note ->
                reportingReview = null
                onReportReview(target, reason, note)
            },
        )
    }

    deletingReview?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingReview = null },
            title = { Text("删除这条评价？") },
            text = { Text("删除后评价与图片会立即撤下，之后仍可重新评价该档口。") },
            confirmButton = {
                TextButton(onClick = {
                    deletingReview = null
                    onDeleteReview(target)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingReview = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DimensionBar(label: String, value: Double?) {
    val ratio = ((value ?: 0.0) / 5.0).toFloat().coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(CircleShape),
        )
        Text(
            text = value?.let { String.format(Locale.US, "%.1f", it) } ?: "-",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(28.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewCard(
    review: DiningReview,
    imageLoader: DiningImageLoader,
    onImageClick: (String) -> Unit,
    onToggleLike: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = review.authorNickname.ifBlank { "校园食客" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = String.format(Locale.US, "★ %.1f", review.overallScore),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFFD97706),
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = buildString {
                    append("口味 ${review.tasteScore} · 性价比 ${review.valueScore} · 速度 ${review.speedScore}")
                    if (review.spentYuan != null) append(" · 人均 ¥${review.spentYuan}")
                    if (review.recommendedDish.isNotBlank()) append(" · 推荐 ${review.recommendedDish}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = review.content, style = MaterialTheme.typography.bodyMedium)
            if (review.images.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    review.images.forEach { img ->
                        DiningRemoteImage(
                            relativePath = img.thumbUrl,
                            imageLoader = imageLoader,
                            maxEdgePx = 420,
                            contentDescription = "评价实拍图",
                            modifier = Modifier
                                .size(86.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onImageClick(img.fullUrl) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onToggleLike)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (review.likedByMe) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "点赞",
                        tint = if (review.likedByMe) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (review.likeCount > 0) "${review.likeCount}" else "有用",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (review.likedByMe) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (review.isMine) {
                        TextButton(onClick = onEdit) { Text("编辑") }
                        TextButton(onClick = onDelete) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    } else {
                        TextButton(onClick = onReport) { Text("举报") }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenImageDialog(
    relativePath: String,
    imageLoader: DiningImageLoader,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss)
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            DiningRemoteImage(
                relativePath = relativePath,
                imageLoader = imageLoader,
                maxEdgePx = 1440,
                contentDescription = "放大图片",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Icon(CampusIcons.Filled.Close, contentDescription = "关闭预览", tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportReviewDialog(
    onDismiss: () -> Unit,
    onSubmit: (DiningReportReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(DiningReportReason.SPAM) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("举报评价") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DiningReportReason.entries.forEach { r ->
                        CampusFilterChip(
                            selected = reason == r,
                            onClick = { reason = r },
                            label = { Text(r.label) },
                        )
                    }
                }
                GlassOutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 200) note = it },
                    label = { Text("补充说明（选填）") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(reason, note) }) { Text("提交举报") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
