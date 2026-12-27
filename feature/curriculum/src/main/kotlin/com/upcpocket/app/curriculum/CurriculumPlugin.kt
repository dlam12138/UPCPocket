package com.upcpocket.app.curriculum

import com.upcpocket.app.ui.icons.CampusIcons
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.collectAsState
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
import com.upcpocket.app.ui.components.CampusSkeletonCardList
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import androidx.compose.ui.unit.dp
import java.io.IOException

public fun interface CurriculumCourseEval {
    public fun open(courseName: String): PluginRouteId
}

public class CurriculumPlugin(
    context: Context,
    private val progressLinks: CurriculumProgressLinks? = null,
    private val resolveCourseEval: () -> CurriculumCourseEval? = { null },
) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val repository = CurriculumRepository(appContext)
    private val progressPresenter = CurriculumProgressPresenter(repository, progressLinks)
    private val publicReader = AssetCurriculumPublicReader(repository)
    @Volatile private var previewIndex: CurriculumIndex? = null

    override val descriptor: PluginDescriptor = DESCRIPTOR

    override val pluginId get() = descriptor.id
    override fun capabilities() = listOf(
        PluginCapability(CurriculumCapabilities.progress, progressPresenter),
        PluginCapability(CurriculumCapabilities.query, publicReader),
    )

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(PluginPage(TARGET_ROUTE, pluginId) { host ->
            val active = LocalPluginPageActive.current
            val target by (progressLinks?.target ?: kotlinx.coroutines.flow.flowOf(null)).collectAsState(initial = null)
            val scope = rememberCoroutineScope()
            var clearFailed by remember(target) { androidx.compose.runtime.mutableStateOf(false) }
            key(target, active) {
            val resolved by produceState<TargetResolution>(TargetResolution.Loading) {
                value = if (!active || target == null) TargetResolution.Unavailable else try {
                    val entry = target?.let { repository.resolveMajor(it.cohort, it.collegeId, it.majorId) }
                    if (entry == null) TargetResolution.Unavailable else TargetResolution.Ready(entry)
                } catch (_: IOException) { TargetResolution.Unavailable }
            }
            Scaffold(containerColor = appScaffoldContainerColor(), topBar = {
                CampusTopAppBar(title = { Text("目标培养方案") }, navigationIcon = {
                    GlassIconButton(onClick = host::back) { Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                })
            }) { padding ->
                val entry = (resolved as? TargetResolution.Ready)?.entry
                if (entry != null) {
                    MajorDetailWorkspace(entry = entry, source = null, disclaimer = "请以官方原文为准", repository = repository,
                        onOpenUrl = { url -> if (isAllowedUpcHttpsUrl(url)) {
                            runCatching { appContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        } }, modifier = Modifier.fillMaxSize().padding(padding), progressLinks = progressLinks,
                        progress = progressPresenter, onOpenGrades = { progressLinks?.gradesRoute?.invoke()?.let(host::open) },
                        initialDirection = target?.directionCode,
                        onOpenCourseEval = resolveCourseEval()?.let { ce -> { name -> host.open(ce.open(name)) } })
                } else {
                    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(when {
                                target == null -> "尚未设置培养方案目标"
                                resolved is TargetResolution.Loading -> "正在读取目标方案"
                                else -> "目标方案无法解析，请重新选择或清除目标"
                            })
                            if (resolved !is TargetResolution.Loading) {
                                CampusTextButton(onClick = { host.open(ROUTE) }) { Text("重新选择目标") }
                                if (target != null && progressLinks != null) CampusTextButton(onClick = {
                                    scope.launch {
                                        clearFailed = try { progressLinks.clearTarget(); false }
                                        catch (ce: CancellationException) { throw ce } catch (_: Exception) { true }
                                    }
                                }) { Text("清除目标") }
                                if (clearFailed) Text("目标清除失败，请重试")
                            }
                        }
                    }
                }
            }
            }
        })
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
                            onOpenCourseEval = resolveCourseEval()?.let { ce -> { name -> host.open(ce.open(name)) } },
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
                icon = UiIcon.CURRICULUM,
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
        public val DESCRIPTOR: PluginDescriptor = PluginDescriptor(
            id = PluginId.parse("curriculum"),
            version = "1.0.0",
            capabilities = setOf(CurriculumCapabilities.progress.id, CurriculumCapabilities.query.id),
        )
        public val ROUTE: PluginRouteId = PluginRouteId.parse("curriculum.home")
        public val TARGET_ROUTE: PluginRouteId = PluginRouteId.parse("curriculum.target")
    }
}

@Composable
private fun CurriculumLoadingScreen(onBack: () -> Unit, onRetry: (() -> Unit)? = null) {
    val active = LocalPluginPageActive.current
    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = {
                    Text(
                        "公开培养方案",
                        modifier = Modifier.campusTitleFocus(active),
                    )
                },
                navigationIcon = {
                    GlassIconButton(onClick = onBack) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            if (onRetry == null) {
                CampusSkeletonCardList(
                    itemCount = 5,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    contentDescription = "正在加载培养方案索引",
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("培养方案索引加载失败")
                    CampusTextButton(onClick = onRetry) { Text("重试") }
                }
            }
        }
    }
}

private sealed interface TargetResolution {
    data object Loading : TargetResolution
    data object Unavailable : TargetResolution
    data class Ready(val entry: CurriculumMajorEntry) : TargetResolution
}
