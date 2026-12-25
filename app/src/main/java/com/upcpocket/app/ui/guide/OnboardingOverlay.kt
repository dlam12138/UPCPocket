package com.upcpocket.app.ui.guide

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassSurface
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.NavigationRow
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.launch

private const val ONBOARDING_PAGE_COUNT = 3

/**
 * 全屏三步轻引导：欢迎与边界 → 常用校区与界面风格（实时生效）→ 准备就绪。
 */
@Composable
fun OnboardingOverlay(
    preferredCampus: PreferredCampus,
    uiStyle: UiStyle,
    onPreferredCampusChange: (PreferredCampus) -> Unit,
    onUiStyleChange: (UiStyle) -> Unit,
    onComplete: (openAccount: Boolean) -> Unit,
    onOpenUserGuide: () -> Unit,
    isReplay: Boolean = false,
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ONBOARDING_PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberCampusReducedMotion()
    val adaptive = LocalAdaptiveLayoutInfo.current

    fun goToPage(page: Int) {
        scope.launch {
            if (reducedMotion) {
                pagerState.scrollToPage(page)
            } else {
                pagerState.animateScrollToPage(
                    page = page,
                    animationSpec = tween(
                        durationMillis = CampusMotion.TRANSITION_MS,
                        easing = CampusMotion.EaseOutStrong,
                    ),
                )
            }
        }
    }

    BackHandler {
        if (pagerState.currentPage > 0) {
            goToPage(pagerState.currentPage - 1)
        } else {
            onComplete(false)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("onboarding_overlay"),
        color = appScaffoldContainerColor(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .adaptiveMaxWidth(adaptive.readableMaxWidth)
                    .fillMaxSize()
                    .padding(horizontal = adaptive.horizontalPadding),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / $ONBOARDING_PAGE_COUNT",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CampusTextButton(
                        onClick = { onComplete(false) },
                        modifier = Modifier.testTag("onboarding_skip_button"),
                    ) {
                        Text(if (isReplay) "关闭" else "跳过")
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    beyondViewportPageCount = 1,
                ) { page ->
                    when (page) {
                        0 -> WelcomeStepPage()
                        1 -> PreferencesStepPage(
                            preferredCampus = preferredCampus,
                            uiStyle = uiStyle,
                            onPreferredCampusChange = onPreferredCampusChange,
                            onUiStyleChange = onUiStyleChange,
                        )
                        else -> ReadyStepPage(
                            onOpenAccount = { onComplete(true) },
                            onOpenUserGuide = onOpenUserGuide,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(modifier = Modifier.width(88.dp), contentAlignment = Alignment.CenterStart) {
                        if (pagerState.currentPage > 0) {
                            CampusTextButton(onClick = { goToPage(pagerState.currentPage - 1) }) {
                                Text("上一步")
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(ONBOARDING_PAGE_COUNT) { index ->
                            val selected = pagerState.currentPage == index
                            val width by animateDpAsState(
                                targetValue = if (selected) 20.dp else 6.dp,
                                animationSpec = if (reducedMotion) tween(0) else CampusMotion.snappySpring(),
                                label = "Onboarding indicator width",
                            )
                            val color by animateColorAsState(
                                targetValue = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                animationSpec = if (reducedMotion) tween(0) else tween(CampusMotion.MICRO_MS),
                                label = "Onboarding indicator color",
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = width, height = 6.dp)
                                    .clip(CircleShape)
                                    .background(color),
                            )
                        }
                    }

                    val isLast = pagerState.currentPage == ONBOARDING_PAGE_COUNT - 1
                    CampusButton(
                        onClick = {
                            if (isLast) onComplete(false) else goToPage(pagerState.currentPage + 1)
                        },
                        modifier = Modifier.testTag("onboarding_primary_button"),
                    ) {
                        Text(
                            text = when {
                                !isLast -> "下一步"
                                isReplay -> "完成"
                                else -> "开始使用"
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

@Composable
private fun WelcomeStepPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        IconBadge(
            icon = CampusIcons.Outlined.School,
            contentDescription = null,
            size = 56.dp,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "欢迎使用 UPC Pocket",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "面向中国石油大学（华东）的校园日常工具 · 非学校官方应用",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GuideEdition.onboardingWelcomeHighlights.forEach { point ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconBadge(icon = point.icon, contentDescription = null, size = 38.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = point.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = point.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferencesStepPage(
    preferredCampus: PreferredCampus,
    uiStyle: UiStyle,
    onPreferredCampusChange: (PreferredCampus) -> Unit,
    onUiStyleChange: (UiStyle) -> Unit,
) {
    val styleOptions = listOf(
        OnboardingStyleOption(UiStyle.UPC, "石油大学", "稳重细线卡片与校色层次"),
        OnboardingStyleOption(UiStyle.COMMA_GLASS, "液态玻璃", "柔和亮边与中性半透控件"),
        OnboardingStyleOption(
            UiStyle.LODY_GLASS,
            "晶透玻璃",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "外围实时光学折射与平实内容"
            } else {
                "Android 12 以半透明浮层展示"
            },
        ),
        OnboardingStyleOption(UiStyle.MATERIAL3, "Material 3", "原生动态材质与简洁分组"),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "按你的习惯快速设置",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "选项即时生效，之后可在设置页随时更改。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "常用校区",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "默认聚焦所选校区的服务与官方入口，页内仍可临时切换。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PreferredCampus.entries.forEach { campus ->
                        CampusFilterChip(
                            selected = preferredCampus == campus,
                            onClick = { onPreferredCampusChange(campus) },
                            label = { Text(campus.label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("onboarding_campus_${campus.name}"),
                        )
                    }
                }
            }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "界面风格",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "轻点即可实时预览整体材质。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                styleOptions.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { option ->
                            val selected = uiStyle == option.style
                            GlassSurface(
                                onClick = { onUiStyleChange(option.style) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("onboarding_style_${option.style.name}"),
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 0.75.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    },
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = CampusIcons.Filled.CheckCircle,
                                                contentDescription = "已选中",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = option.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        minLines = 2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadyStepPage(
    onOpenAccount: () -> Unit,
    onOpenUserGuide: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        IconBadge(
            icon = CampusIcons.Filled.CheckCircle,
            contentDescription = null,
            size = 56.dp,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "设置好了，随时开始",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = GuideEdition.onboardingReadySummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (GuideEdition.showAccountShortcut) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "保存学校账号（可选）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = GuideEdition.onboardingAccountHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CampusOutlinedButton(
                        onClick = onOpenAccount,
                        modifier = Modifier.testTag("onboarding_account_button"),
                    ) {
                        Text("去保存学校账号")
                    }
                }
            }
        } else {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    text = GuideEdition.onboardingAccountHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            NavigationRow(
                title = "浏览使用说明书",
                subtitle = "随时在「设置 → 关于 → 使用指南」再次打开",
                icon = CampusIcons.Filled.NotebookText,
                onClick = onOpenUserGuide,
            )
        }
    }
}

private data class OnboardingStyleOption(
    val style: UiStyle,
    val label: String,
    val description: String,
)
