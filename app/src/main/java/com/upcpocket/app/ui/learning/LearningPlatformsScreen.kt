package com.upcpocket.app.ui.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.NavigationRow
import com.upcpocket.app.ui.official.OfficialWebCatalog

/**
 * 学习平台聚合页。
 *
 * 公开网页交给系统。应用内功能由宿主按已注册的路由提供。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearningPlatformsScreen(
    onBack: () -> Unit,
    onOpenAssignments: (() -> Unit)? = null,
    onOpenWeizhen: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = { Text(LearningPlatformCatalog.TITLE) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onOpenAssignments != null) {
                GlassCard(Modifier.fillMaxWidth()) {
                    NavigationRow(
                        title = "作业清单",
                        subtitle = "课堂派、学习通、标准雨课堂",
                        icon = Icons.Outlined.Checklist,
                        onClick = onOpenAssignments,
                    )
                }
            }
            LearningPlatformCatalog.sections.forEach { section ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Column {
                        section.links.forEachIndexed { index, link ->
                            NavigationRow(
                                title = link.title,
                                subtitle = link.subtitle,
                                icon = link.icon,
                                onClick = { OfficialWebCatalog.open(context, link) },
                            )
                            if (index != section.links.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 66.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                        if (onOpenWeizhen != null && LearningPlatformCatalog.weizhen in section.links) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 66.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                            NavigationRow(
                                title = "惟真学堂待办",
                                subtitle = "课程进度与本地待办",
                                icon = Icons.AutoMirrored.Outlined.MenuBook,
                                onClick = onOpenWeizhen,
                            )
                        }
                        if (LearningPlatformCatalog.yuketang in section.links) {
                            Text(
                                "微信搜索「雨课堂」官方小程序，打开「我听的课」。",
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
