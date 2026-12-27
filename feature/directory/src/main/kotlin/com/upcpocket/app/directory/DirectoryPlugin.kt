package com.upcpocket.app.directory

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.capabilityKey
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
import java.io.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

public fun interface DirectoryCampusMap {
    public fun select(location: DirectoryMapTarget): PluginRouteId
}

public fun interface DirectoryCourseEval {
    public fun open(teacherName: String): PluginRouteId
}

public data class PublicDirectoryEntry(
    val unit: String, val office: String?, val campus: String?, val address: String,
    val phones: List<String>, val sources: List<String>, val checkedOn: String,
)

public data class PublicFacultyEntry(
    val name: String, val college: String, val department: String?, val title: String?,
    val officialProfileUrl: String?, val source: String?, val checkedOn: String,
)

public interface PublicDirectoryReader {
    public suspend fun search(query: String, campus: DirectoryCampus?): List<PublicDirectoryEntry>
    public suspend fun searchFaculty(query: String): List<PublicFacultyEntry>
}

public object DirectoryCapabilities {
    public val publicReader = capabilityKey<PublicDirectoryReader>("directory.public-reader")
}

public class DirectoryPlugin(
    context: Context,
    private val initialCampus: suspend () -> DirectoryCampus?,
    private val resolveCampusMap: () -> DirectoryCampusMap? = { null },
    private val resolveCourseEval: () -> DirectoryCourseEval? = { null },
) : Plugin, PluginUiContributor {
    private val appContext = context.applicationContext
    private val loadMutex = Mutex()
    private var loadedData: DirectoryData? = null
    @Volatile private var previewEntry: DirectoryEntry.Ready? = null
    private val facultyRepository = FacultyRepository(appContext)

    override val descriptor: PluginDescriptor = DESCRIPTOR

    private val publicReader = object : PublicDirectoryReader {
        override suspend fun search(query: String, campus: DirectoryCampus?): List<PublicDirectoryEntry> {
            require(query.length <= 100)
            return loadData().search(query, campus).map { result ->
                val office = result.office
                PublicDirectoryEntry(result.unit.name, office?.name, office?.campus?.label,
                    office?.address.orEmpty(), office?.phones.orEmpty().map { it.number },
                    office?.sources.orEmpty(), office?.checkedOn.orEmpty())
            }
        }
        override suspend fun searchFaculty(query: String): List<PublicFacultyEntry> {
            require(query.length <= 100)
            if (query.isBlank()) return emptyList()
            val index = facultyRepository.loadIndex()
            return facultyRepository.search(query).map { match ->
                PublicFacultyEntry(match.member.name, match.college.collegeName, match.member.department,
                    match.member.title, match.member.officialProfileUrl?.takeIf(::isAllowedUpcHttpsUrl),
                    match.college.officialRosterUrl.takeIf(::isAllowedUpcHttpsUrl), index.checkedOn)
            }
        }
    }

    override fun capabilities(): List<PluginCapability> =
        listOf(PluginCapability(DirectoryCapabilities.publicReader, publicReader))

    override val pluginId get() = descriptor.id

    override fun contribute(registry: PluginUiRegistry) {
        registry.addPage(
            PluginPage(ROUTE, pluginId) { host ->
                val active = LocalPluginPageActive.current
                var loadAttempt by remember { mutableIntStateOf(0) }
                var previouslyLoaded by rememberSaveable { mutableStateOf(false) }
                val initial = previewEntry.takeIf { previouslyLoaded }
                val entry by produceState<DirectoryEntry>(initial ?: DirectoryEntry.Loading, active, loadAttempt) {
                    if (!active || value is DirectoryEntry.Ready) return@produceState
                    value = DirectoryEntry.Loading
                    val campus = try {
                        initialCampus()
                    } catch (_: IOException) {
                        null
                    }
                    value = try {
                        DirectoryEntry.Ready(loadData(), campus).also {
                            previewEntry = it
                            previouslyLoaded = true
                        }
                    } catch (_: IOException) {
                        DirectoryEntry.Failed
                    } catch (_: IllegalArgumentException) {
                        DirectoryEntry.Failed
                    }
                }
                when (val current = entry) {
                    DirectoryEntry.Loading -> DirectoryLoadingScreen(host::back)
                    DirectoryEntry.Failed -> DirectoryLoadingScreen(host::back) { loadAttempt++ }
                    is DirectoryEntry.Ready -> {
                        val campusMap = resolveCampusMap()
                        val courseEval = resolveCourseEval()
                        DirectoryScreen(
                            data = current.data,
                            initialCampus = current.campus,
                            onBack = host::back,
                            onOpenMap = campusMap?.let { map -> { target -> host.open(map.select(target)) } },
                            facultyRepository = facultyRepository,
                            onOpenCourseEval = courseEval?.let { ce -> { name -> host.open(ce.open(name)) } },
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
                order = 5,
                title = "校园通讯录",
                subtitle = "查询学院部门、办公方式与教师官方名录",
                icon = UiIcon.DIRECTORY,
                route = ROUTE,
                category = UiCategory.CAMPUS,
                keywords = "通讯录 联系电话 单位 位置 学院 办事 部门 教务 唐岛湾 古镇口 教师 师资 老师 导师 主页 教研室",
            ),
        )
    }

    private suspend fun loadData(): DirectoryData = loadMutex.withLock {
        loadedData ?: DirectoryData.load(appContext).also { loadedData = it }
    }

    private sealed interface DirectoryEntry {
        data object Loading : DirectoryEntry
        data object Failed : DirectoryEntry
        data class Ready(val data: DirectoryData, val campus: DirectoryCampus?) : DirectoryEntry
    }

    public companion object {
        public val DESCRIPTOR: PluginDescriptor = PluginDescriptor(
            id = PluginId.parse("directory"),
            version = "1.0.0",
            capabilities = setOf(DirectoryCapabilities.publicReader.id),
        )
        public val ROUTE = PluginRouteId.parse("directory.home")
    }
}
