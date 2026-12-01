package com.upcpocket.app.jwxt.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.jwxt.data.JwxtFailure
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtOption
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.StatusPill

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
    JwxtFailure.ACCESS_DENIED -> "教务系统拒绝当前访问"
    JwxtFailure.BUSY -> "正在建立教务会话，请稍候"
}

@Composable
internal fun JwxtOptionRow(
    label: String,
    options: List<JwxtOption>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                CampusFilterChip(
                    selected = option.value == selectedValue,
                    onClick = { onSelect(option.value) },
                    label = {
                        Text(
                            text = option.label.ifBlank { "全部" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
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
                        CampusButton(onClick = onOpenAccountSettings) {
                            Text("学校账号")
                        }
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
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
