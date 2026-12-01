package com.upcpocket.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.ui.components.CampusSwitch
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.SectionHeader

/** 首页相关外观、纪念日与模块布局的统一设置页。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSettingsScreen(
    prefs: UiPrefs?,
    onBack: () -> Unit,
    onHomeHeroBannerChange: (Boolean) -> Unit,
    onHomePoemChange: (Boolean) -> Unit,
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
            HomePreferenceSwitch(
                title = "诗句",
                supportingText = "在问候语下方显示每日诗句",
                checked = prefs?.homePoemEnabled,
                testTag = "home_poem_toggle",
                onCheckedChange = onHomePoemChange,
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
                            },
                            checked = prefs?.let { module !in it.hiddenHomeModules },
                            testTag = "home_module_visibility_${module.name.lowercase()}",
                            onCheckedChange = { visible ->
                                onModuleVisibilityChange(module, visible)
                            },
                        )
                        if (index != HomeModuleId.entries.lastIndex) {
                            androidx.compose.material3.HorizontalDivider(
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
