package com.upcpocket.app.jwxt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.components.glassHighlight
import com.upcpocket.app.jwxt.data.JwxtFailure
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtOption
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassDropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem
import com.upcpocket.app.ui.components.GlassTab
import com.upcpocket.app.ui.components.GlassTabRow
import com.upcpocket.app.ui.components.GlassScrollableTabRow
import com.upcpocket.app.ui.components.StatusPill

internal data class JwxtAccountFocus(
    val section: String,
    val pending: String?,
    val canRestore: Boolean,
    val onOpen: (String) -> Unit,
    val onRestored: () -> Unit,
)

internal val LocalJwxtAccountFocus = staticCompositionLocalOf<JwxtAccountFocus?> { null }

@Composable
internal fun JwxtAccountButton(onClick: () -> Unit, label: String, source: String, textButton: Boolean = false) {
    val focus = LocalJwxtAccountFocus.current
    val key = "${focus?.section}:$source"
    val requester = remember { FocusRequester() }
    var laidOut by remember { mutableStateOf(false) }
    LaunchedEffect(key, focus?.pending, focus?.canRestore, laidOut) {
        if (laidOut && focus != null && focus.pending == key && focus.canRestore && requester.requestFocus()) {
            focus.onRestored()
        }
    }
    val modifier = Modifier.focusRequester(requester).onGloballyPositioned { laidOut = true }
    val open = {
        focus?.onOpen?.invoke(key)
        onClick()
    }
    if (textButton) {
        CampusTextButton(onClick = open, modifier = modifier) { Text(label) }
    } else {
        CampusButton(onClick = open, modifier = modifier) { Text(label) }
    }
}

internal fun JwxtFailure.displayMessage(): String = when (this) {
    JwxtFailure.ACCOUNT_REQUIRED -> "请先在「学校账号」保存本人账号和密码"
    JwxtFailure.ACCOUNT_UNAVAILABLE -> "当前学校账号不可用，请检查账号设置"
    JwxtFailure.ACCOUNT_BLOCKED -> "账号正在切换或清理中，请稍后再试"
    JwxtFailure.ACCOUNT_CHANGED -> "学校账号已变更，请重新加载"
    JwxtFailure.INVALID_CREDENTIALS -> "学校账号或密码不正确，请前往账号设置核对"
    JwxtFailure.INTERACTION_REQUIRED -> "学校需要验证码或二次验证，请点击「学校教务网页」完成登录"
    JwxtFailure.IDENTITY_MISMATCH -> "教务学籍卡返回的学号与当前保存账号不一致，已阻断展示"
    JwxtFailure.IDENTITY_MISSING -> "教务学籍卡未返回有效学号，无法确认本人身份"
    JwxtFailure.NETWORK_UNAVAILABLE -> "网络连接失败，请检查网络或校园网连接"
    JwxtFailure.TLS_ERROR -> "安全连接校验失败，未信任当前链路"
    JwxtFailure.UPSTREAM_ERROR -> "教务系统暂时响应异常，请稍后重试"
    JwxtFailure.PROTOCOL_ERROR -> "教务页面结构异常，无法解析本次响应"
    JwxtFailure.SESSION_EXPIRED -> "教务会话已失效，请点击重试"
    JwxtFailure.ACCESS_DENIED -> JwxtEdition.accessDenied
    JwxtFailure.BUSY -> "正在建立教务会话，请稍候"
}

private val PLACEHOLDER_OPTION_REGEX = Regex("^-*\\s*请选择\\s*-*$")

/** 仅清洗展示占位符文案，不改变回传后端的原始 option.value。 */
internal fun sanitizeJwxtOptionLabel(
    rawLabel: String,
    dimensionLabel: String = "",
): String {
    val trimmed = rawLabel.trim()
    if (trimmed.isNotEmpty() && !PLACEHOLDER_OPTION_REGEX.matches(trimmed)) {
        return trimmed
    }
    return when {
        "学期" in dimensionLabel -> "全部学期"
        "类别" in dimensionLabel -> "全部类别"
        "模式" in dimensionLabel -> "默认模式"
        else -> "全部"
    }
}

internal fun resolveJwxtSelectedOptionLabel(
    options: List<JwxtOption>,
    selectedValue: String,
    dimensionLabel: String,
): String {
    val match = options.firstOrNull { it.value == selectedValue } ?: options.firstOrNull()
    return if (match != null) {
        sanitizeJwxtOptionLabel(match.label, dimensionLabel)
    } else {
        sanitizeJwxtOptionLabel("", dimensionLabel)
    }
}

/**
 * 教务子页二级标签栏：
 * - 2 项使用等分 Tab（允许最多两行完整展示）；
 * - >= 3 项使用自然宽度可滚动 Tab，避免被截断成 `考试...` 等省略号。
 */
@Suppress("DEPRECATION")
@Composable
internal fun JwxtSubTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    input: CampusTabInput = rememberCampusTabInput(),
) {
    if (tabs.isEmpty()) return
    val selected = selectedIndex.coerceIn(0, tabs.lastIndex)
    if (tabs.size <= 2) {
        GlassTabRow(selectedTabIndex = selected, modifier = modifier.fillMaxWidth(), input = input) {
            tabs.forEachIndexed { index, label ->
                GlassTab(
                    selected = index == selected,
                    onClick = { onSelect(index) },
                    text = {
                        Text(
                            text = label,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                    },
                )
            }
        }
    } else {
        GlassScrollableTabRow(
            selectedTabIndex = selected,
            modifier = modifier.fillMaxWidth(),
            edgePadding = 4.dp,
            input = input,
        ) {
            tabs.forEachIndexed { index, label ->
                GlassTab(
                    selected = index == selected,
                    onClick = { onSelect(index) },
                    text = {
                        Text(
                            text = label,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                )
            }
        }
    }
}

/**
 * 自适应筛选器：
 * - 选项数量 <= 4 且清洗后单条 <= 8 字：使用 `FlowRow` 折行芯片组，完整展示不裁切；
 * - 更多/更长选项：使用紧凑下拉选择器，点击弹出列表完整展示。
 */
@Composable
internal fun JwxtAdaptiveOptionFilter(
    label: String,
    options: List<JwxtOption>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val useChips = options.size <= 4 &&
        options.all { sanitizeJwxtOptionLabel(it.label, label).length <= 8 }
    if (useChips) {
        JwxtChipGroup(
            label = label,
            options = options,
            selectedValue = selectedValue,
            onSelect = onSelect,
            modifier = modifier,
        )
    } else {
        JwxtDropdownSelector(
            label = label,
            options = options,
            selectedValue = selectedValue,
            onSelect = onSelect,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JwxtChipGroup(
    label: String,
    options: List<JwxtOption>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val cleanLabel = sanitizeJwxtOptionLabel(option.label, label)
                CampusFilterChip(
                    selected = option.value == selectedValue,
                    onClick = { onSelect(option.value) },
                    label = {
                        Text(
                            text = cleanLabel,
                            maxLines = 2,
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun JwxtDropdownSelector(
    label: String,
    options: List<JwxtOption>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val selectedText = resolveJwxtSelectedOptionLabel(options, selectedValue, label)
    val shape = RoundedCornerShape(12.dp)
    val comma = LocalUiStyle.current == UiStyle.COMMA_GLASS

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .clickable(role = Role.DropdownList) { expanded = true },
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (comma) Modifier.glassHighlight(shape) else Modifier)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = "展开${label}选项",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            GlassDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 360.dp),
            ) {
                options.forEach { option ->
                    val isSelected = option.value == selectedValue
                    val optionLabel = sanitizeJwxtOptionLabel(option.label, label)
                    GlassDropdownMenuItem(
                        text = {
                            Text(
                                text = optionLabel,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "已选中",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelect(option.value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun JwxtWeekdaySelector(
    headers: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (headers.isEmpty()) return
    val clamped = selectedIndex.coerceIn(0, headers.lastIndex)
    val shape = RoundedCornerShape(10.dp)
    val comma = LocalUiStyle.current == UiStyle.COMMA_GLASS
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        headers.forEachIndexed { idx, rawHeader ->
            val selected = idx == clamped
            val shortDay = rawHeader
                .replace("星期", "")
                .replace("周", "")
                .trim()
                .ifBlank { rawHeader }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                        },
                    )
                    .then(if (comma) Modifier.glassHighlight(shape) else Modifier)
                    .clickable(role = Role.Tab) { onSelect(idx) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = shortDay,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun <T> JwxtLoadStateHost(
    state: JwxtLoadState<T>,
    emptyTitle: String = "未查询到数据",
    emptySubtitle: String = "教务系统当前条件下无记录",
    onRetry: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
    isEmpty: (T) -> Boolean,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        JwxtLoadState.Idle -> {
            EmptyStateCard(
                title = "按需加载",
                subtitle = "点击下方按钮向教务系统请求该项数据",
                actionLabel = "立即查询",
                onAction = onRetry,
            )
        }
        JwxtLoadState.Loading -> {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "正在从教务系统读取…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        is JwxtLoadState.Failed -> {
            JwxtFailureCard(
                failure = state.failure,
                onRetry = onRetry,
                onOpenAccountSettings = onOpenAccountSettings,
                onOpenOfficialPage = onOpenOfficialPage,
            )
            val retained = state.retained
            if (retained != null && !isEmpty(retained)) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "以下为本次会话内上一次已成功读取的数据：",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                content(retained)
            }
        }
        is JwxtLoadState.Loaded -> {
            if (isEmpty(state.data)) {
                EmptyStateCard(
                    title = emptyTitle,
                    subtitle = emptySubtitle,
                    icon = Icons.Outlined.Inbox,
                    actionLabel = "重新查询",
                    onAction = onRetry,
                )
            } else {
                content(state.data)
            }
        }
    }
}

@Composable
internal fun JwxtFailureCard(
    failure: JwxtFailure,
    accountSource: String = "failure",
    onRetry: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(
                    text = "请求未完成",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = failure.displayMessage(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (failure) {
                    JwxtFailure.ACCOUNT_REQUIRED,
                    JwxtFailure.ACCOUNT_UNAVAILABLE,
                    JwxtFailure.INVALID_CREDENTIALS,
                    JwxtFailure.IDENTITY_MISMATCH,
                    -> {
                        JwxtAccountButton(onClick = onOpenAccountSettings, label = "学校账号", source = accountSource)
                        CampusOutlinedButton(onClick = onRetry) {
                            Text("重试")
                        }
                    }
                    JwxtFailure.INTERACTION_REQUIRED -> {
                        CampusButton(onClick = onOpenOfficialPage) {
                            Text("学校教务网页")
                        }
                        CampusOutlinedButton(onClick = onRetry) {
                            Text("重试")
                        }
                    }
                    else -> {
                        CampusButton(onClick = onRetry) {
                            Text("重试")
                        }
                        CampusTextButton(onClick = onOpenOfficialPage) {
                            Text("学校教务网页")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JwxtTagRow(
    tags: List<String>,
    modifier: Modifier = Modifier,
) {
    val clean = tags.filter { it.isNotBlank() }
    if (clean.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        clean.forEach { tag ->
            StatusPill(text = tag)
        }
    }
}

@Composable
internal fun JwxtKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    if (value.isBlank()) return
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .widthIn(min = 60.dp, max = 140.dp)
                .padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}
