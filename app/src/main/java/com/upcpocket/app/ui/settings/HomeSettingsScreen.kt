package com.upcpocket.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.data.prefs.HomeMottoMode
import com.upcpocket.app.data.prefs.MAX_HOME_CUSTOM_MOTTO_LENGTH
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.data.prefs.normalizeHomeCustomMotto
import com.upcpocket.app.data.prefs.sanitizeHomeCustomMottoDraft
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusSwitch
import com.upcpocket.app.ui.components.CampusTonalButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.GlassRadioButton
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.SectionHeader

/** 首页相关外观、纪念日与模块布局的统一设置页。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSettingsScreen(
    prefs: UiPrefs?,
    onBack: () -> Unit,
    onHomeHeroBannerChange: (Boolean) -> Unit,
    onHomeMottoEnabledChange: (Boolean) -> Unit,
    onHomeMottoModeChange: (HomeMottoMode) -> Unit,
    onHomeCustomMottoChange: (String) -> Unit,
    onHomeAnniversary: () -> Unit,
    onModuleReorderEnabledChange: (Boolean) -> Unit,
    onModuleVisibilityChange: (HomeModuleId, Boolean) -> Unit,
) {
    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = { Text("首页设置") },
                navigationIcon = {
                    CampusIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader("首页头图")
            HomePreferenceSwitch(
                title = "时段横幅",
                supportingText = "显示随校区和时段变化的校园头图",
                checked = prefs?.homeHeroBannerEnabled,
                testTag = "home_hero_banner_toggle",
                onCheckedChange = onHomeHeroBannerChange,
            )
            HomeMottoPreferenceCard(
                prefs = prefs,
                onEnabledChange = onHomeMottoEnabledChange,
                onModeChange = onHomeMottoModeChange,
                onCustomMottoChange = onHomeCustomMottoChange,
            )

            SectionHeader("首页内容", modifier = Modifier.padding(top = 14.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onHomeAnniversary,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(
                        icon = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        size = 36.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("首页纪念日", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "设置要显示的纪念日和计数方式",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            SectionHeader("首页模块", modifier = Modifier.padding(top = 14.dp))
            Text(
                text = "隐藏只影响首页显示，不会删除服务固定项、课程或待办数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column {
                    HomeModuleId.entries.forEachIndexed { index, module ->
                        HomeModuleVisibilityRow(
                            title = module.label,
                            supportingText = when (module) {
                                HomeModuleId.TIMETABLE -> "课程不可用时也可显示本机今日日程"
                                HomeModuleId.TODO -> "显示首页待办摘要"
                                HomeModuleId.SERVICES -> "显示已固定的常用服务"
                                HomeModuleId.CARD -> "显示校园卡、电量和个人摘要"
                                HomeModuleId.TEACHING_WEEK -> "显示校历周次和学期进度"
                            },
                            checked = prefs?.let { module !in it.hiddenHomeModules },
                            testTag = "home_module_visibility_${module.name.lowercase()}",
                            onCheckedChange = { visible ->
                                onModuleVisibilityChange(module, visible)
                            },
                        )
                        if (index != HomeModuleId.entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 14.dp, end = 14.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                        }
                    }
                }
            }

            SectionHeader("拖动排序", modifier = Modifier.padding(top = 14.dp))
            HomePreferenceSwitch(
                title = "允许拖动首页与课表卡片",
                supportingText = "长按首页模块或课表卡片调整顺序",
                checked = prefs?.moduleReorderEnabled,
                testTag = "home_module_reorder_toggle",
                onCheckedChange = onModuleReorderEnabledChange,
            )
        }
    }
}

@Composable
private fun HomeMottoPreferenceCard(
    prefs: UiPrefs?,
    onEnabledChange: (Boolean) -> Unit,
    onModeChange: (HomeMottoMode) -> Unit,
    onCustomMottoChange: (String) -> Unit,
) {
    val loaded = prefs != null
    val savedCustomMotto = prefs?.homeCustomMotto.orEmpty()
    var customDraft by rememberSaveable { mutableStateOf("") }
    var lastSyncedMotto by rememberSaveable { mutableStateOf<String?>(null) }
    var lastSubmittedMotto by rememberSaveable { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(prefs?.homeCustomMotto) {
        val incoming = prefs?.homeCustomMotto ?: return@LaunchedEffect
        // Once this editor has submitted a draft, echoes can arrive while newer edits are open.
        if (lastSyncedMotto == null || (lastSubmittedMotto == null && customDraft == lastSyncedMotto)) {
            customDraft = incoming
        }
        lastSyncedMotto = incoming
    }

    val normalizedDraft = normalizeHomeCustomMotto(customDraft)
    val latestLoaded by rememberUpdatedState(loaded)
    val latestSaved by rememberUpdatedState(savedCustomMotto)
    val latestOnCustomMottoChange by rememberUpdatedState(onCustomMottoChange)

    DisposableEffect(Unit) {
        onDispose {
            val draft = normalizeHomeCustomMotto(customDraft)
            if (latestLoaded && draft != (lastSubmittedMotto ?: latestSaved)) {
                latestOnCustomMottoChange(draft)
            }
        }
    }

    fun saveCustomMotto() {
        if (!loaded) return
        val normalized = normalizeHomeCustomMotto(customDraft)
        customDraft = normalized
        focusManager.clearFocus(force = false)
        if (normalized != (lastSubmittedMotto ?: savedCustomMotto)) {
            lastSubmittedMotto = normalized
            onCustomMottoChange(normalized)
        }
    }

    val canSaveCustom = loaded && normalizedDraft != (lastSubmittedMotto ?: savedCustomMotto)
    val customStatusHint = when {
        canSaveCustom -> "有未保存修改"
        lastSubmittedMotto != null && lastSubmittedMotto != savedCustomMotto -> "保存中"
        savedCustomMotto.isEmpty() -> "留空时首页不显示"
        else -> "已保存"
    }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            HomePreferenceSwitchRow(
                title = "座右铭",
                supportingText = "在问候语下方显示座右铭",
                checked = prefs?.homeMottoEnabled,
                testTag = "home_motto_toggle",
                onCheckedChange = onEnabledChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
            AnimatedVisibility(visible = prefs?.homeMottoEnabled == true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                    ) {
                        HomeMottoModeRow(
                            title = HomeMottoMode.RANDOM_POEM.label,
                            subtitle = HomeMottoMode.RANDOM_POEM.subtitle,
                            selected = prefs?.homeMottoMode == HomeMottoMode.RANDOM_POEM,
                            enabled = loaded,
                            testTag = "home_motto_mode_random_poem",
                            onSelect = {
                                if (prefs?.homeMottoMode != HomeMottoMode.RANDOM_POEM) {
                                    onModeChange(HomeMottoMode.RANDOM_POEM)
                                }
                            },
                        )
                        HomeMottoModeRow(
                            title = HomeMottoMode.CUSTOM.label,
                            subtitle = HomeMottoMode.CUSTOM.subtitle,
                            selected = prefs?.homeMottoMode == HomeMottoMode.CUSTOM,
                            enabled = loaded,
                            testTag = "home_motto_mode_custom",
                            onSelect = {
                                if (prefs?.homeMottoMode != HomeMottoMode.CUSTOM) {
                                    onModeChange(HomeMottoMode.CUSTOM)
                                }
                            },
                        )
                    }
                    AnimatedVisibility(visible = prefs?.homeMottoMode == HomeMottoMode.CUSTOM) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GlassOutlinedTextField(
                                    value = customDraft,
                                    onValueChange = { raw ->
                                        customDraft = sanitizeHomeCustomMottoDraft(raw)
                                    },
                                    placeholder = { Text("输入自定义座右铭") },
                                    maxLines = 2,
                                    enabled = loaded,
                                    trailingIcon = if (customDraft.isNotEmpty()) {
                                        {
                                            CampusIconButton(
                                                onClick = { customDraft = "" },
                                                enabled = loaded,
                                                modifier = Modifier.testTag("home_motto_custom_clear"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "清空",
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { saveCustomMotto() }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_motto_custom_input"),
                                )
                                CampusTonalButton(
                                    onClick = ::saveCustomMotto,
                                    enabled = canSaveCustom,
                                    modifier = Modifier.testTag("home_motto_custom_save"),
                                ) {
                                    Text("保存")
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = customStatusHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${customDraft.length}/$MAX_HOME_CUSTOM_MOTTO_LENGTH",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun HomeMottoModeRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassRadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HomePreferenceSwitch(
    title: String,
    supportingText: String,
    checked: Boolean?,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        HomePreferenceSwitchRow(
            title = title,
            supportingText = supportingText,
            checked = checked,
            testTag = testTag,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun HomeModuleVisibilityRow(
    title: String,
    supportingText: String,
    checked: Boolean?,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    HomePreferenceSwitchRow(
        title = title,
        supportingText = supportingText,
        checked = checked,
        testTag = testTag,
        onCheckedChange = onCheckedChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun HomePreferenceSwitchRow(
    title: String,
    supportingText: String,
    checked: Boolean?,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier = modifier
            .toggleable(
                value = checked == true,
                enabled = checked != null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        CampusSwitch(
            checked = checked == true,
            onCheckedChange = null,
            enabled = checked != null,
        )
    }
}
