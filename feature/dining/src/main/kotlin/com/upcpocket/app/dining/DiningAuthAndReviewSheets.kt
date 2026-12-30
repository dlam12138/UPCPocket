package com.upcpocket.app.dining

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.communityauth.CommunityAccountProfileSection
import com.upcpocket.app.communityauth.CommunityUser
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.icons.CampusIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiningReviewComposerDialog(
    session: com.upcpocket.app.communityauth.CommunitySession,
    stall: DiningStall,
    editingReview: DiningReview?,
    maxImages: Int,
    imagesAllowed: Boolean,
    service: DiningService,
    imageProcessor: DiningImageProcessor,
    imageLoader: DiningImageLoader,
    onDismiss: () -> Unit,
    onSubmitted: () -> Unit,
    initialDraftContent: String = "",
) {
    var taste by remember { mutableIntStateOf(editingReview?.tasteScore ?: 5) }
    var valueScore by remember { mutableIntStateOf(editingReview?.valueScore ?: 5) }
    var speed by remember { mutableIntStateOf(editingReview?.speedScore ?: 5) }
    var content by remember(stall.id, editingReview?.id, initialDraftContent) {
        mutableStateOf(editingReview?.content ?: initialDraftContent)
    }
    var spentText by remember { mutableStateOf(editingReview?.spentYuan?.toString().orEmpty()) }
    var recommendedDish by remember { mutableStateOf(editingReview?.recommendedDish.orEmpty()) }
    var keepImages by remember { mutableStateOf(editingReview?.images.orEmpty()) }
    var newImages by remember { mutableStateOf<List<DiningUploadImage>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val remainingSlots = (maxImages - keepImages.size - newImages.size).coerceAtLeast(0)
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxImages.coerceAtLeast(2)),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val picked = mutableListOf<DiningUploadImage>()
            for ((idx, uri) in uris.take(remainingSlots).withIndex()) {
                when (val res = imageProcessor.compressFromUri(uri, newImages.size + idx)) {
                    is DiningImageCompressResult.Success -> picked += res.image
                    is DiningImageCompressResult.Failure -> errorMsg = res.message
                }
            }
            newImages = newImages + picked
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (editingReview == null) "评价 · ${stall.shortName}" else "编辑评价 · ${stall.shortName}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = onDismiss, enabled = !busy) {
                        Icon(CampusIcons.Filled.Close, contentDescription = "关闭")
                    }
                }

                StarRatingRow("口味口碑", taste) { taste = it }
                StarRatingRow("性价比", valueScore) { valueScore = it }
                StarRatingRow("出餐速度", speed) { speed = it }

                GlassOutlinedTextField(
                    value = content,
                    onValueChange = { if (it.length <= 500) content = it; errorMsg = null },
                    label = { Text("分享真实体验（5–500 字）") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassOutlinedTextField(
                        value = spentText,
                        onValueChange = { spentText = it; errorMsg = null },
                        label = { Text("人均 ¥（选填）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    GlassOutlinedTextField(
                        value = recommendedDish,
                        onValueChange = { if (it.length <= 40) recommendedDish = it; errorMsg = null },
                        label = { Text("推荐菜（选填）") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                    )
                }

                if (imagesAllowed && maxImages > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "实拍图片（选填，最多 $maxImages 张，自动去 EXIF）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            keepImages.forEach { img ->
                                Box(Modifier.size(76.dp)) {
                                    DiningRemoteImage(
                                        relativePath = img.thumbUrl,
                                        imageLoader = imageLoader,
                                        maxEdgePx = 256,
                                        contentDescription = "已传图片",
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                    )
                                    Icon(
                                        imageVector = CampusIcons.Filled.Close,
                                        contentDescription = "移除图片",
                                        tint = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(20.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                            .clickable { keepImages = keepImages.filterNot { it.id == img.id } },
                                    )
                                }
                            }
                            newImages.forEach { img ->
                                val bmp = remember(img.id) {
                                    BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.size)
                                }
                                Box(Modifier.size(76.dp)) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "待上传图片",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                    Icon(
                                        imageVector = CampusIcons.Filled.Close,
                                        contentDescription = "移除图片",
                                        tint = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(20.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                            .clickable { newImages = newImages.filterNot { it.id == img.id } },
                                    )
                                }
                            }
                            if (remainingSlots > 0) {
                                OutlinedButton(
                                    onClick = {
                                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(76.dp),
                                ) {
                                    Icon(CampusIcons.Outlined.AddPhotoAlternate, contentDescription = "添加图片")
                                }
                            }
                        }
                    }
                }

                errorMsg?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Text(
                    text = "评价将公开展示，请勿包含个人隐私或敏感信息。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val draft = DiningReviewDraft(
                            tasteScore = taste,
                            valueScore = valueScore,
                            speedScore = speed,
                            content = content,
                            spentYuanText = spentText,
                            recommendedDish = recommendedDish,
                            keepImageIds = keepImages.map { it.id },
                        )
                        val (vErr, _) = validateReviewDraft(draft, maxImages, newImages.size)
                        if (vErr != null) {
                            errorMsg = vErr
                            return@Button
                        }
                        busy = true
                        errorMsg = null
                        scope.launch {
                            when (val res = service.submitReview(stall.id, editingReview?.id, draft, newImages, session)) {
                                is DiningResult.Success -> onSubmitted()
                                is DiningResult.Failure -> errorMsg = res.error.message
                            }
                            busy = false
                        }
                    },
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(if (editingReview == null) "发布评价" else "保存修改")
                    }
                }
            }
        }
    }
}

@Composable
private fun StarRatingRow(label: String, score: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 1..5) {
                Icon(
                    imageVector = if (i <= score) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "$label $i 星",
                    tint = if (i <= score) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(32.dp)
                        .clickable { onChange(i) }
                        .padding(2.dp),
                )
            }
        }
    }
}

@Composable
fun DiningAccountSheetDialog(
    user: CommunityUser,
    myReviews: List<DiningReview>,
    loading: Boolean,
    service: DiningService,
    onDismiss: () -> Unit,
    onOpenStall: (String) -> Unit,
    onSignedOutOrDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        service.loadMyReviews()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("我的食堂评价", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(CampusIcons.Filled.Close, contentDescription = "关闭")
                    }
                }
                CommunityAccountProfileSection(
                    user = user,
                    repository = service.communityAuth,
                    onSignedOut = {
                        scope.launch {
                            onSignedOutOrDeleted()
                            onDismiss()
                        }
                    },
                    onAccountDeleted = {
                        scope.launch {
                            onSignedOutOrDeleted()
                            onDismiss()
                        }
                    },
                )

                Spacer(Modifier.height(4.dp))
                Text("历史评价", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                } else if (myReviews.isEmpty()) {
                    Text("还没有发表过食堂评价。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    myReviews.forEach { r ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                onDismiss()
                                onOpenStall(r.stallId)
                            },
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(r.stallName.ifBlank { r.stallId }, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = diningReviewStatusLabel(r.status),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(r.content, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                        }
                    }
                }
            }
        }
    }
}
