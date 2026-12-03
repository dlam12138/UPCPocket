package com.upcpocket.app.curriculum

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.campusSharedContent
import com.upcpocket.app.ui.components.campusSharedSurface
import com.upcpocket.app.ui.components.campusSharedTitle
import com.upcpocket.app.ui.components.campusSharedTitleFocus
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import java.io.IOException

public class CurriculumPlugin(
    context: Context,
    private val progressLinks: CurriculumProgressLinks? = null,
) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val repository = CurriculumRepository(appContext)
    private val progressPresenter = CurriculumProgressPresenter(repository, progressLinks)
    @Volatile private var previewIndex: CurriculumIndex? = null

    override val descriptor = PluginDescriptor(
        id = PluginId.parse("curriculum"),
        version = "1.0.0",
        capabilities = setOf(CurriculumCapabilities.progress.id),
    )

    override val pluginId get() = descriptor.id
    override fun capabilities() = listOf(PluginCapability(CurriculumCapabilities.progress, progressPresenter))

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(ROUTE, pluginId) { host ->
                val active = LocalPluginPageActive.current
                var loadAttempt by remember { mutableIntStateOf(0) }
                val initial = if (!active) previewIndex?.let { CurriculumIndexEntry.Ready(it) } else null
                val indexState by produceState<CurriculumIndexEntry>(initial ?: CurriculumIndexEntry.Loading, active, loadAttempt) {
                    if (!active) return@produceState
                    if (value !is CurriculumIndexEntry.Ready) value = CurriculumIndexEntry.Loading
                    value = try {
                        val index = repository.loadIndex()
                        previewIndex = index
                        CurriculumIndexEntry.Ready(index)
                    } catch (_: IOException) {
                        CurriculumIndexEntry.Failed
                    }
                }
                when (val current = indexState) {
                    CurriculumIndexEntry.Loading -> CurriculumLoadingScreen(host::back)
                    CurriculumIndexEntry.Failed -> CurriculumLoadingScreen(host::back) { loadAttempt++ }
                    is CurriculumIndexEntry.Ready -> {
                        CurriculumScreen(
                            index = current.index,
                            repository = repository,
                            onBack = host::back,
                            progressLinks = progressLinks,
                            progress = progressPresenter,
                            onOpenGrades = { progressLinks?.gradesRoute?.invoke()?.let(host::open) },
                        )
                    }
                }
            },
        )
        registry.addEntry(
            PluginEntry(
                entryId = UiEntryId.parse(ROUTE.value),
                pluginId = pluginId,
                surface = UiSurface.SERVICE_DIRECTORY,
                order = 6,
                title = "公开培养方案",
                subtitle = "免登录查阅各专业全部课程目录、通识选修参考与毕业学分方案",
                icon = UiIcon.LIBRARY,
                route = ROUTE,
                category = UiCategory.STUDY,
                keywords = "培养方案 学分 课程 课程目录 通识选修 毕业要求 专业 教学计划 本研 一体 公开 2025 2026",
            ),
        )
    }

    private sealed interface CurriculumIndexEntry {
        data object Loading : CurriculumIndexEntry
        data object Failed : CurriculumIndexEntry
        data class Ready(val index: CurriculumIndex) : CurriculumIndexEntry
    }

    public companion object {
        public val ROUTE: PluginRouteId = PluginRouteId.parse("curriculum.home")
    }
}

@Composable
private fun CurriculumLoadingScreen(onBack: () -> Unit, onRetry: (() -> Unit)? = null) {
    val active = LocalPluginPageActive.current
    Scaffold(
        modifier = Modifier.campusSharedSurface(),
        containerColor = appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = {
                    Text(
                        "公开培养方案",
                        modifier = Modifier.campusSharedTitle("公开培养方案").campusSharedTitleFocus(active),
                    )
                },
                navigationIcon = {
                    GlassIconButton(onClick = onBack, modifier = Modifier.campusSharedContent()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).campusSharedContent(), contentAlignment = Alignment.Center) {
            if (onRetry == null) {
                CircularProgressIndicator()
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("培养方案索引加载失败")
                    CampusTextButton(onClick = onRetry) { Text("重试") }
                }
            }
        }
    }
}
