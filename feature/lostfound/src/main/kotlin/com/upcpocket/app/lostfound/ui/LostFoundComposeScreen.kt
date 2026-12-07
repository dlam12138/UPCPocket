package com.upcpocket.app.lostfound.ui

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.lostfound.LostFoundCampus
import com.upcpocket.app.lostfound.LostFoundContact
import com.upcpocket.app.lostfound.LostFoundContactType
import com.upcpocket.app.lostfound.LostFoundService
import com.upcpocket.app.lostfound.LostFoundStore
import com.upcpocket.app.lostfound.LostFoundType
import com.upcpocket.app.lostfound.NewLostFoundPostInput
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.lody.LocalLodyBackdrop
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.lody.rememberLodyBackdrop
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 失物招领图文发布页：支持多图选择、物品信息与独立的联系方式录入区域。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LostFoundComposeScreen(
    store: LostFoundStore,
    defaultCampus: suspend () -> LostFoundCampus,
    onBack: () -> Unit,
) {
    val lastNickname by store.lastAuthorNickname.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var type by rememberSaveable { mutableStateOf(LostFoundType.LOST) }
    var campus by rememberSaveable { mutableStateOf(LostFoundCampus.TANGDAOWAN) }
    var campusInitialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!campusInitialized) {
            campus = runCatching { defaultCampus() }.getOrDefault(LostFoundCampus.TANGDAOWAN)
            campusInitialized = true
        }
    }

    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable(lastNickname) { mutableStateOf(lastNickname) }
    var contactType by rememberSaveable { mutableStateOf(LostFoundContactType.WECHAT) }
    var contactValue by rememberSaveable { mutableStateOf("") }
    var contactNote by rememberSaveable { mutableStateOf("") }

    val selectedUris = remember { mutableStateListOf<Uri>() }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val appendUris: (List<Uri>) -> Unit = { uris ->
        uris.forEach { uri ->
            if (selectedUris.size < LostFoundService.MAX_IMAGES && uri !in selectedUris) {
                selectedUris += uri
            }
        }
    }

    val fallbackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents(),
    ) { uris ->
        appendUris(uris)
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(LostFoundService.MAX_IMAGES),
    ) { uris ->
        appendUris(uris)
    }

    val launchImagePicker: () -> Unit = {
        try {
            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            runCatching { fallbackPicker.launch("image/*") }
                .onFailure { errorMessage = "当前设备暂无可用的图片选择器" }
        }
    }

    fun submit() {
        if (isSubmitting) return
        if (title.isBlank()) {
            errorMessage = "请填写标题"
            return
        }
        if (contactValue.isBlank()) {
            errorMessage = "请填写联系方式，方便同学联系你"
            return
        }
        errorMessage = null
        isSubmitting = true
        scope.launch {
            val result = store.createPost(
                input = NewLostFoundPostInput(
                    type = type,
                    title = title,
                    description = description,
                    campus = campus,
                    location = location,
                    authorNickname = nickname,
                    contact = LostFoundContact(
                        type = contactType,
                        value = contactValue,
                        note = contactNote,
                    ),
                ),
                imageUris = selectedUris.toList(),
            )
            isSubmitting = false
            result.onSuccess {
                onBack()
            }.onFailure { err ->
                errorMessage = err.message ?: "发布失败，请重试"
            }
        }
    }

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
            topBar = {
                CampusTopAppBar(
                    navigationIcon = {
                        CampusIconButton(onClick = onBack, enabled = !isSubmitting) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                    title = { Text("发布失物招领") },
                    actions = {
                        CampusButton(
                            onClick = ::submit,
                            enabled = !isSubmitting,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("lostfound_submit_button"),
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text("发布")
                            }
                        }
                    },
                )
            },
        ) { padding ->
            val adaptive = LocalAdaptiveLayoutInfo.current
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(padding)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = adaptive.horizontalPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth().testTag("lostfound_compose_error"),
                        ) {
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }

                    CampusSegmentedTabs(
                        tabs = LostFoundType.entries.map { it.fullLabel },
                        selectedIndex = LostFoundType.entries.indexOf(type),
                        onSelect = { index -> type = LostFoundType.entries[index] },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // 图片上传区
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "物品图片（选填，最多 ${LostFoundService.MAX_IMAGES} 张，首张为封面）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(selectedUris) { index, uri ->
                                SelectedImageThumb(
                                    uri = uri,
                                    isCover = index == 0,
                                    onRemove = { selectedUris.removeAt(index) },
                                )
                            }
                            if (selectedUris.size < LostFoundService.MAX_IMAGES) {
                                item(key = "add_image_tile") {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                shape = RoundedCornerShape(12.dp),
                                            )
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                            .clickable(onClick = launchImagePicker)
                                            .testTag("lostfound_pick_images"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = "添加图片",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    GlassOutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 40) title = it },
                        label = { Text("标题（必填，如：南堂捡到黑色校园卡）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("lostfound_title_input"),
                    )

                    GlassOutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 500) description = it },
                        label = { Text("物品描述（时间、特征、拾取或丢失经过）") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("lostfound_desc_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "校区",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LostFoundCampus.entries.forEach { item ->
                            CampusFilterChip(
                                selected = campus == item,
                                onClick = { campus = item },
                                label = { Text(item.label) },
                            )
                        }
                    }

                    GlassOutlinedTextField(
                        value = location,
                        onValueChange = { if (it.length <= 40) location = it },
                        label = { Text("具体地点（选填，如：南教 203 / 荟萃广场）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    GlassOutlinedTextField(
                        value = nickname,
                        onValueChange = { if (it.length <= 20) nickname = it },
                        label = { Text("发布人昵称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // 独立联系方式录入卡片
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                shape = MaterialTheme.shapes.large,
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContactPhone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "联系方式（推文内独立展示）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                LostFoundContactType.entries.forEach { ct ->
                                    CampusFilterChip(
                                        selected = contactType == ct,
                                        onClick = { contactType = ct },
                                        label = { Text(ct.label) },
                                    )
                                }
                            }
                            GlassOutlinedTextField(
                                value = contactValue,
                                onValueChange = { if (it.length <= 60) contactValue = it },
                                label = { Text("${contactType.label}（必填：${contactType.placeholder}）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("lostfound_contact_input"),
                            )
                            GlassOutlinedTextField(
                                value = contactNote,
                                onValueChange = { if (it.length <= 60) contactNote = it },
                                label = { Text("联系备注（选填，如：请备注校园卡失主）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun SelectedImageThumb(
    uri: Uri,
    isCover: Boolean,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState<ImageBitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .size(92.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isCover) {
            Surface(
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
                modifier = Modifier.align(Alignment.TopStart),
            ) {
                Text(
                    text = "封面",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "移除图片",
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
