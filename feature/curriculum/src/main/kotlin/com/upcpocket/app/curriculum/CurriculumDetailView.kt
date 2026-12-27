package com.upcpocket.app.curriculum

import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.components.glassHighlight

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusScrollTitle
import com.upcpocket.app.ui.components.CampusSkeletonCardList
import com.upcpocket.app.ui.components.bindScrollOffset
import com.upcpocket.app.ui.components.campusScrollTitleSource
import com.upcpocket.app.ui.components.campusScrollSubtitle
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.CampusTabPaneMotion
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTonalButton
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.campusReducedReflowFade
import com.upcpocket.app.ui.components.campusTabBodyTop
import com.upcpocket.app.ui.components.campusTabInput
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabPaneItems
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class DetailSubTab(val label: String) {
    COURSES("课程"),
    SEMESTERS("学期"),
    CREDITS("学分"),
    PROSE("说明"),
}

internal sealed interface DetailLoadState {
    data object Loading : DetailLoadState
    data class Ready(
        val detail: CurriculumMajorDetail?,
        val catalog: CourseCatalog?,
    ) : DetailLoadState
    data object Failed : DetailLoadState
}

internal sealed interface GeneralElectiveLoadState {
    data object Idle : GeneralElectiveLoadState
    data object Loading : GeneralElectiveLoadState
    data class Ready(val catalog: GeneralElectiveCatalog?) : GeneralElectiveLoadState
    data object Failed : GeneralElectiveLoadState
}

private val detailTabSaver = Saver<DetailSubTab, String>(
    save = { it.name }, restore = { name -> DetailSubTab.entries.firstOrNull { it.name == name } ?: DetailSubTab.COURSES },
)

private val courseFilterSaver = mapSaver(
    save = { mapOf("query" to it.query, "semester" to it.semester, "required" to it.requiredOnly,
        "practice" to it.practiceOnly, "core" to it.coreOnly, "direction" to it.directionCode) },
    restore = { CurriculumCourseFilter(query = it["query"] as String, semester = it["semester"] as String?,
        requiredOnly = it["required"] as Boolean?, practiceOnly = it["practice"] as Boolean,
        coreOnly = it["core"] as Boolean, directionCode = it["direction"] as String?) },
)

// Only the last loaded public elective snapshot is kept in memory, never in saved state.
private object VisibleElectives {
    @Volatile var value: Triple<CurriculumRepository, String, GeneralElectiveCatalog?>? = null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MajorDetailWorkspace(
    entry: CurriculumMajorEntry,
    source: CurriculumSource?,
    disclaimer: String,
    repository: CurriculumRepository,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    scrollTitle: CampusScrollTitle? = null,
    scrollTitleEnabled: Boolean = false,
    progressLinks: CurriculumProgressLinks? = null,
    progress: CurriculumProgressPresenter? = null,
    onOpenGrades: () -> Unit = {},
    initialDirection: String? = null,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    val major = entry.major
    val pageActive = LocalPluginPageActive.current
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberCampusReducedMotion()
    val configuration = LocalConfiguration.current
    var viewportSize by remember(entry.cohort, entry.collegeId, major.majorId) { mutableStateOf(IntSize.Zero) }
    var motionSequence by remember(major.majorId, viewportSize, configuration.screenWidthDp, configuration.screenHeightDp, configuration.fontScale) { mutableIntStateOf(0) }
    var listMotionActive by remember(major.majorId, viewportSize, configuration.screenWidthDp, configuration.screenHeightDp, configuration.fontScale) { mutableStateOf(false) }
    LaunchedEffect(motionSequence) {
        if (motionSequence > 0) {
            delay(330)
            listMotionActive = false
        }
    }
    fun startListMotion() { listMotionActive = true; motionSequence++ }

    var activeTab by rememberSaveable(major.majorId, stateSaver = detailTabSaver) { mutableStateOf(DetailSubTab.COURSES) }
    val tabInput = rememberCampusTabInput()
    val tabPaneMotion = rememberCampusTabPaneMotion(activeTab.ordinal, tabInput)
    var filter by rememberSaveable(major.majorId, initialDirection, stateSaver = courseFilterSaver) { mutableStateOf(CurriculumCourseFilter(directionCode = initialDirection)) }
    var showMoreFilters by rememberSaveable(major.majorId) { mutableStateOf(false) }
    var selectedSemesterTabFilter by rememberSaveable(major.majorId) { mutableStateOf<String?>(null) }
    var expandedOfferingList by rememberSaveable(major.majorId) { mutableStateOf(arrayListOf<String>()) }
    var collapsedGroupList by rememberSaveable(major.majorId) { mutableStateOf<ArrayList<String>?>(null) }
    val expandedOfferingIds = remember(expandedOfferingList) { expandedOfferingList.toSet() }
    val collapsedGroupIds = remember(collapsedGroupList) { collapsedGroupList?.toSet() }
    var geExpanded by rememberSaveable(major.majorId) { mutableStateOf(false) }
    var selectedGeModuleId by rememberSaveable(major.majorId) { mutableStateOf<String?>(null) }
    var detailAttempt by remember(major.majorId) { mutableIntStateOf(0) }
    var geAttempt by remember(major.majorId) { mutableIntStateOf(0) }
    var pendingScrollGroupId by remember(major.majorId) { mutableStateOf<String?>(null) }

    var detailState by remember(major.majorId) {
        val cached = repository.peekVisibleDetail(major.majorId)
        mutableStateOf<DetailLoadState>(
            if (cached != null) DetailLoadState.Ready(cached.first, cached.second) else DetailLoadState.Loading,
        )
    }
    LaunchedEffect(pageActive, major.majorId, detailAttempt) {
        if (!pageActive || detailState is DetailLoadState.Ready) return@LaunchedEffect
        if (major.detailRef == null) {
            repository.rememberVisibleDetail(major.majorId, null, null)
            detailState = DetailLoadState.Ready(detail = null, catalog = null)
            return@LaunchedEffect
        }
        detailState = DetailLoadState.Loading
        detailState = try {
            val detail = repository.loadMajorDetail(major)
            val catalog = repository.loadCourseCatalog()
            repository.rememberVisibleDetail(major.majorId, detail, catalog)
            DetailLoadState.Ready(detail = detail, catalog = catalog)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            DetailLoadState.Failed
        }
    }

    var geState by remember(major.majorId) {
        val cached = VisibleElectives.value?.takeIf { it.first === repository && it.second == entry.cohort }
        mutableStateOf<GeneralElectiveLoadState>(
            if (cached != null && geExpanded) GeneralElectiveLoadState.Ready(cached.third) else GeneralElectiveLoadState.Idle,
        )
    }
    LaunchedEffect(pageActive, geExpanded, entry.cohort, geAttempt) {
        if (!pageActive || !geExpanded) return@LaunchedEffect
        if (geState is GeneralElectiveLoadState.Ready) return@LaunchedEffect
        geState = GeneralElectiveLoadState.Loading
        geState = try {
            val catalog = repository.loadGeneralElectives(entry.cohort)
            VisibleElectives.value = Triple(repository, entry.cohort, catalog)
            GeneralElectiveLoadState.Ready(catalog)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            GeneralElectiveLoadState.Failed
        }
    }

    val readyPair = detailState as? DetailLoadState.Ready
    val detail = readyPair?.detail
    val catalog = readyPair?.catalog

    val resolvedCourses = remember(detail, catalog) {
        if (detail == null) emptyList() else CurriculumDetailSearchEngine.resolveAllCourses(detail, catalog)
    }
    val resolvedByGroup = remember(resolvedCourses) {
        resolvedCourses.groupBy { it.groupId }
    }
    val filteredCourses = remember(resolvedCourses, filter) {
        if (!filter.hasActiveFilter) emptyList() else CurriculumDetailSearchEngine.filterCourses(resolvedCourses, filter)
    }
    val availableSemesters = remember(detail) {
        if (detail == null) emptyList() else CurriculumDetailSearchEngine.collectAvailableSemesters(detail)
    }
    val directionNameMap = remember(detail) {
        detail?.directions?.associate { it.code to it.name }.orEmpty()
    }

    // Default-collapse only `minor` group if there are regular undergraduate courses ahead of it.
    val effectiveCollapsedGroups = remember(detail, collapsedGroupIds) {
        collapsedGroupIds ?: buildSet {
            val groups = detail?.courseGroups.orEmpty()
            val hasMajorCourses = groups.any { it.scope != "minor" && it.courses.isNotEmpty() }
            if (hasMajorCourses) {
                groups.filter { it.scope == "minor" }.forEach { add(it.groupId) }
            }
        }
    }

    LaunchedEffect(pageActive, pendingScrollGroupId, activeTab, detail) {
        if (!pageActive) return@LaunchedEffect
        val targetGid = pendingScrollGroupId ?: return@LaunchedEffect
        if (activeTab == DetailSubTab.COURSES && detail != null) {
            collapsedGroupList = ArrayList(effectiveCollapsedGroups - targetGid)
            val grpIndex = detail.courseGroups.indexOfFirst { it.groupId == targetGid }
            if (grpIndex >= 0) {
                // Header card + tab bar + search/filter bar sit in indices 0..2
                listState.animateScrollToItem((grpIndex + 3).coerceAtLeast(0))
            }
            pendingScrollGroupId = null
        }
    }

    // A short loading/error list must not clamp a restored index before its real items exist.
    // Once handed over, never swap states again when the user later expands electives.
    val placeholderListState = remember(major.majorId) { LazyListState() }
    var listHandedOver by remember(major.majorId) { mutableStateOf(false) }
    val standaloneElectives = entry.cohort == "2023" &&
        detail?.courseGroups.orEmpty().none { it.category == "general_elective" }
    val electivesVisible = activeTab == DetailSubTab.COURSES && !filter.hasActiveFilter && geExpanded &&
        (standaloneElectives || detail?.courseGroups.orEmpty().any {
            it.category == "general_elective" && it.groupId !in effectiveCollapsedGroups
        })
    val readyForHandover = detailState is DetailLoadState.Ready &&
        (!electivesVisible || geState is GeneralElectiveLoadState.Ready)
    val displayedListState = if (listHandedOver || readyForHandover) listState else placeholderListState
    SideEffect { if (readyForHandover) listHandedOver = true }
    scrollTitle?.bindScrollOffset(
        enabled = pageActive && scrollTitleEnabled,
        scrollState = displayedListState,
    ) {
        if (displayedListState.firstVisibleItemIndex == 0) displayedListState.firstVisibleItemScrollOffset else Int.MAX_VALUE
    }

    val verified = CurriculumCreditFormat.isVerified(major)
    val gradDisplay = CurriculumCreditFormat.formatValueOrPending(major.graduationMinCredits)
    val basePdfUrl = source?.let { buildOfficialPdfPageUrl(it, major.startPdfPage) }
    val reflowKey = if (reducedMotion) {
        remember(filter, effectiveCollapsedGroups, geExpanded, selectedGeModuleId, geState, filteredCourses) {
            listOf(filter, effectiveCollapsedGroups, geExpanded, selectedGeModuleId, geState, filteredCourses.map { it.offering.offeringId })
        }
    } else {
        Unit
    }
    val reflowReset = remember(entry.cohort, entry.collegeId, major.majorId, viewportSize, activeTab, pageActive, reducedMotion) {
        listOf(entry.cohort, entry.collegeId, major.majorId, viewportSize, activeTab, pageActive, reducedMotion)
    }

    LazyColumn(
        state = displayedListState,
        modifier = modifier.fillMaxSize().testTag("curriculum_detail_lazy_column")
            .onSizeChanged { viewportSize = it }
            .campusReducedReflowFade(changeKey = reflowKey, resetKey = reflowReset)
            .campusTabViewport(tabPaneMotion, retentionKey = major.majorId) {
                displayedListState.campusTabBodyTop(headerItemCount = 2)
            },
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "major_header_${major.majorId}", contentType = "major_header") {
            MajorCompactHeaderCard(
                entry = entry,
                gradDisplay = gradDisplay,
                verified = verified,
                detail = detail,
                conflictCount = detail?.conflicts?.size ?: 0,
                onJumpToConflict = {
                    activeTab = DetailSubTab.CREDITS
                    scope.launch { listState.animateScrollToItem(1) }
                },
                onOpenUrl = onOpenUrl,
                basePdfUrl = basePdfUrl,
                scrollTitle = scrollTitle?.takeIf { pageActive && scrollTitleEnabled },
            )
        }

        item(key = "detail_sub_tabs_${major.majorId}", contentType = "tab_bar") {
            CampusSegmentedTabs(
                tabs = DetailSubTab.entries.map { it.label },
                selectedIndex = activeTab.ordinal,
                onSelect = { activeTab = DetailSubTab.entries[it] },
                tabStyle = true,
                input = tabInput,
                tabTestTags = DetailSubTab.entries.map { "curriculum_tab_${it.name.lowercase()}" },
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            )
        }

        val paneItems = campusTabPaneItems(tabPaneMotion)
        when (activeTab) {
            DetailSubTab.COURSES -> {
                curriculumMotionPaneItems(tabPaneMotion, reducedMotion, listMotionActive).coursesTabItems(
                    major = major,
                    source = source,
                    detailState = detailState,
                    detail = detail,
                    resolvedByGroup = resolvedByGroup,
                    filteredCourses = filteredCourses,
                    filter = filter,
                    showMoreFilters = showMoreFilters,
                    availableSemesters = availableSemesters,
                    directions = detail?.directions.orEmpty(),
                    directionNameMap = directionNameMap,
                    effectiveCollapsedGroups = effectiveCollapsedGroups,
                    expandedOfferingIds = expandedOfferingIds,
                    geExpanded = geExpanded,
                    geState = geState,
                    standaloneElectives = standaloneElectives,
                    selectedGeModuleId = selectedGeModuleId,
                    cohortLabel = entry.cohortLabel,
                    onFilterChange = { next ->
                        if (next.copy(query = filter.query) != filter) startListMotion()
                        filter = next
                    },
                    onToggleMoreFilters = { showMoreFilters = !showMoreFilters },
                    onClearSearchFocus = { focus.clearFocus() },
                    onToggleGroup = { gid ->
                        startListMotion()
                        collapsedGroupList = ArrayList(if (gid in effectiveCollapsedGroups) {
                            effectiveCollapsedGroups - gid
                        } else {
                            effectiveCollapsedGroups + gid
                        })
                    },
                    onToggleCourseExpand = { oid ->
                        expandedOfferingList = ArrayList(if (oid in expandedOfferingIds) {
                            expandedOfferingIds - oid
                        } else {
                            expandedOfferingIds + oid
                        })
                    },
                    onToggleGeExpand = { startListMotion(); geExpanded = !geExpanded },
                    onRetryGe = { geAttempt++ },
                    onSelectGeModule = { mid ->
                        startListMotion()
                        selectedGeModuleId = if (selectedGeModuleId == mid) null else mid
                    },
                    onRetryDetail = { detailAttempt++ },
                    onOpenUrl = onOpenUrl,
                    onOpenCourseEval = onOpenCourseEval,
                )
            }

            DetailSubTab.SEMESTERS -> {
                paneItems.semestersTabItems(
                    detailState = detailState,
                    detail = detail,
                    resolvedCourses = resolvedCourses,
                    availableSemesters = availableSemesters,
                    selectedSemester = selectedSemesterTabFilter,
                    expandedOfferingIds = expandedOfferingIds,
                    directionNameMap = directionNameMap,
                    source = source,
                    onSelectSemester = { selectedSemesterTabFilter = it },
                    onToggleCourseExpand = { oid ->
                        expandedOfferingList = ArrayList(if (oid in expandedOfferingIds) {
                            expandedOfferingIds - oid
                        } else {
                            expandedOfferingIds + oid
                        })
                    },
                    onRetryDetail = { detailAttempt++ },
                    onOpenUrl = onOpenUrl,
                    onOpenCourseEval = onOpenCourseEval,
                )
            }

            DetailSubTab.CREDITS -> {
                if (progressLinks != null && progress != null) {
                    paneItems.item(key = "curriculum_target", contentType = "curriculum_target") {
                        CurriculumTargetCard(entry, detail, progressLinks, progress, onOpenGrades)
                    }
                }
                paneItems.creditsTabItems(
                    major = major,
                    detail = detail,
                    source = source,
                    basePdfUrl = basePdfUrl,
                    onOpenUrl = onOpenUrl,
                    onJumpToModuleGroup = { modName ->
                        val groups = detail?.courseGroups.orEmpty()
                        val target = groups.firstOrNull { g ->
                            g.title == modName ||
                                modName.replace("课程", "") in g.title.replace("课程", "") ||
                                g.title.replace("课程", "") in modName.replace("课程", "")
                        }
                        if (target != null) {
                            filter = CurriculumCourseFilter()
                            if (target.category == "general_elective") {
                                geExpanded = true
                            }
                            activeTab = DetailSubTab.COURSES
                            pendingScrollGroupId = target.groupId
                        } else {
                            activeTab = DetailSubTab.COURSES
                        }
                    },
                )
            }

            DetailSubTab.PROSE -> {
                paneItems.proseTabItems(
                    major = major,
                    detailState = detailState,
                    detail = detail,
                    source = source,
                    disclaimer = disclaimer,
                    basePdfUrl = basePdfUrl,
                    onRetryDetail = { detailAttempt++ },
                    onOpenUrl = onOpenUrl,
                )
            }
        }
    }
}

@Composable
private fun MajorCompactHeaderCard(
    entry: CurriculumMajorEntry,
    gradDisplay: String,
    verified: Boolean,
    detail: CurriculumMajorDetail?,
    conflictCount: Int,
    basePdfUrl: String?,
    onJumpToConflict: () -> Unit,
    onOpenUrl: (String) -> Unit,
    scrollTitle: CampusScrollTitle?,
) {
    val major = entry.major
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                major.majorName,
                onTextLayout = scrollTitle?.let { it::onSourceTextLayout } ?: {},
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
                    .then(if (scrollTitle != null) Modifier.campusScrollTitleSource(scrollTitle) else Modifier),
            )
            Text(
                listOfNotNull(
                    entry.cohortLabel,
                    entry.collegeName,
                    major.programType,
                    major.majorCode?.let { "代码 $it" },
                    major.studyYears?.let { "学制 $it" },
                    major.degreeType,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (scrollTitle != null) Modifier.campusScrollSubtitle(scrollTitle) else Modifier,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "毕业最低总学分",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        gradDisplay,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("curriculum_graduation_credits"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (major.courseCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                "${major.courseCount} 门课程",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                    Surface(
                        color = if (verified) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                if (verified) CampusIcons.Filled.CheckCircle else CampusIcons.Filled.Info,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                if (verified) "已核对" else "待核对",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            if (conflictCount > 0 || !major.verificationNote.isNullOrBlank()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        major.verificationNote ?: "该方案含需核对数据，建议查看学分与原文对照",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (conflictCount > 0) {
                        CampusTextButton(onClick = onJumpToConflict) { Text("查看对照") }
                    } else if (basePdfUrl != null) {
                        CampusTextButton(onClick = { onOpenUrl(basePdfUrl) }) {
                            Text("第${major.startPdfPage}页")
                        }
                    }
                }
            } else if (detail != null && major.detailStatus == "partial") {
                Text(
                    if (basePdfUrl != null) {
                        "部分条目或本研分流方向学分以原件表格为准（PDF p.${major.startPdfPage}–${major.endPdfPage}）"
                    } else {
                        "部分修读要求待核对，详见「说明」"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// The tab pane must remain the lazy item's outer layout for animateItem to see its parent data.
private fun LazyListScope.curriculumMotionPaneItems(
    motion: CampusTabPaneMotion,
    reduced: Boolean,
    active: Boolean,
): LazyListScope {
    val list = this
    fun eligible(key: Any?): Boolean = (key as? String)?.let {
        it.startsWith("course_row_") || it.startsWith("grp_hdr_") || it.startsWith("ge_")
    } == true
    return object : LazyListScope by list {
        override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
            list.item(key, contentType) {
                CurriculumMotionItem(motion, reduced, eligible(key), active, 0) { content() }
            }
        }
        override fun items(count: Int, key: ((Int) -> Any)?, contentType: (Int) -> Any?, itemContent: @Composable LazyItemScope.(Int) -> Unit) {
            list.items(count, key, contentType) { index ->
                CurriculumMotionItem(motion, reduced, eligible(key?.invoke(index)), active, (index * 5).coerceAtMost(25)) { itemContent(index) }
            }
        }
    }
}

@Composable
private fun LazyItemScope.CurriculumMotionItem(
    pane: CampusTabPaneMotion,
    reduced: Boolean,
    eligible: Boolean,
    active: Boolean,
    delayMillis: Int,
    content: @Composable () -> Unit,
) {
    val itemModifier = if (eligible && !reduced) Modifier.animateItem(
        fadeInSpec = if (active) tween(150, delayMillis = 135 + delayMillis) else null,
        placementSpec = if (active) tween(300, easing = FastOutSlowInEasing) else null,
        fadeOutSpec = tween(80, delayMillis = delayMillis),
    ) else Modifier
    Box(itemModifier.campusTabPane(pane)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.coursesTabItems(
    major: CurriculumMajor,
    source: CurriculumSource?,
    detailState: DetailLoadState,
    detail: CurriculumMajorDetail?,
    resolvedByGroup: Map<String, List<ResolvedCourseOffering>>,
    filteredCourses: List<ResolvedCourseOffering>,
    filter: CurriculumCourseFilter,
    showMoreFilters: Boolean,
    availableSemesters: List<String>,
    directions: List<CurriculumDirection>,
    directionNameMap: Map<String, String>,
    effectiveCollapsedGroups: Set<String>,
    expandedOfferingIds: Set<String>,
    geExpanded: Boolean,
    geState: GeneralElectiveLoadState,
    standaloneElectives: Boolean,
    selectedGeModuleId: String?,
    cohortLabel: String,
    onFilterChange: (CurriculumCourseFilter) -> Unit,
    onToggleMoreFilters: () -> Unit,
    onClearSearchFocus: () -> Unit,
    onToggleGroup: (String) -> Unit,
    onToggleCourseExpand: (String) -> Unit,
    onToggleGeExpand: () -> Unit,
    onRetryGe: () -> Unit,
    onSelectGeModule: (String) -> Unit,
    onRetryDetail: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    when (detailState) {
        DetailLoadState.Loading -> {
            item(key = "detail_loading", contentType = "state") {
                CampusSkeletonCardList(
                    itemCount = 4,
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentDescription = "正在加载培养方案详情",
                )
            }
            return
        }

        DetailLoadState.Failed -> {
            item(key = "detail_failed", contentType = "state") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("课程明细分片加载失败（上方学分汇总仍可正常浏览）", style = MaterialTheme.typography.bodyMedium)
                        CampusOutlinedButton(onClick = onRetryDetail) { Text("重试加载课程") }
                    }
                }
            }
            return
        }

        is DetailLoadState.Ready -> {
            if (detail == null || detail.courseGroups.isEmpty()) {
                item(key = "detail_empty", contentType = "state") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("当前专业仅包含学分汇总摘要", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (source?.let { buildOfficialPdfPageUrl(it, major.startPdfPage) } != null) {
                                    "可切换至「学分」查看汇总构成，或点击右上角「核对原文」查阅官网 PDF 第 ${major.startPdfPage} 页。"
                                } else {
                                    "可切换至「学分」查看汇总构成。"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                return
            }
        }
    }

    item(key = "course_search_bar_${major.majorId}", contentType = "search_bar") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassOutlinedTextField(
                value = filter.query,
                onValueChange = { onFilterChange(filter.copy(query = it)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("curriculum_course_search_field"),
                label = { Text("搜本专业课程名称、编码或英文名") },
                leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                trailingIcon = if (filter.query.isNotEmpty()) {
                    {
                        GlassIconButton(onClick = { onFilterChange(filter.copy(query = "")) }) {
                            Icon(CampusIcons.Filled.Clear, contentDescription = "清除课程搜索")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onClearSearchFocus() }),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CampusFilterChip(
                    selected = filter.requiredOnly == true,
                    onClick = {
                        onFilterChange(filter.copy(requiredOnly = if (filter.requiredOnly == true) null else true))
                    },
                    label = { Text("必修") },
                )
                CampusFilterChip(
                    selected = filter.requiredOnly == false,
                    onClick = {
                        onFilterChange(filter.copy(requiredOnly = if (filter.requiredOnly == false) null else false))
                    },
                    label = { Text("选修") },
                )
                CampusFilterChip(
                    selected = filter.practiceOnly,
                    onClick = { onFilterChange(filter.copy(practiceOnly = !filter.practiceOnly)) },
                    label = { Text("实践") },
                )
                CampusFilterChip(
                    selected = filter.coreOnly,
                    onClick = { onFilterChange(filter.copy(coreOnly = !filter.coreOnly)) },
                    label = { Text("核心课") },
                )
                if (availableSemesters.isNotEmpty() || directions.isNotEmpty()) {
                    CampusFilterChip(
                        selected = showMoreFilters || filter.semester != null || filter.directionCode != null,
                        onClick = onToggleMoreFilters,
                        label = { Text(if (showMoreFilters) "收起筛选" else "学期/方向") },
                    )
                }
                if (filter.hasActiveFilter) {
                    CampusTextButton(onClick = { onFilterChange(CurriculumCourseFilter()) }) {
                        Text("清空筛选")
                    }
                }
            }
            if (showMoreFilters) {
                if (availableSemesters.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        availableSemesters.forEach { sem ->
                            CampusFilterChip(
                                selected = filter.semester == sem,
                                onClick = {
                                    onFilterChange(filter.copy(semester = if (filter.semester == sem) null else sem))
                                },
                                label = { Text(CurriculumCreditFormat.formatSemesterLabel(sem)) },
                            )
                        }
                    }
                }
                if (directions.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        directions.forEach { dir ->
                            CampusFilterChip(
                                selected = filter.directionCode == dir.code,
                                onClick = {
                                    onFilterChange(
                                        filter.copy(directionCode = if (filter.directionCode == dir.code) null else dir.code),
                                    )
                                },
                                label = { Text(if (dir.code == dir.name) dir.name else "${dir.code}·${dir.name}") },
                            )
                        }
                    }
                }
            }
        }
    }

    if (filter.hasActiveFilter) {
        item(key = "course_filter_summary", contentType = "note") {
            Text(
                if (filteredCourses.isEmpty()) "未找到符合条件的课程，可尝试清空筛选" else "匹配 ${filteredCourses.size} 门课程",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        items(
            items = filteredCourses,
            key = { "course_row_${it.offering.offeringId}" },
            contentType = { "course_row" },
        ) { item ->
            CourseOfferingCard(
                item = item,
                showGroupTag = true,
                expanded = item.offering.offeringId in expandedOfferingIds,
                directionNameMap = directionNameMap,
                source = source,
                onToggleExpand = { onToggleCourseExpand(item.offering.offeringId) },
                onOpenUrl = onOpenUrl,
                onOpenCourseEval = onOpenCourseEval,
            )
        }
        return
    }

    fun addGeneralElectiveItems(key: String) {
        item(key = "ge_toggle_$key", contentType = "ge_banner") {
            GeneralElectiveToggleCard(
                cohortLabel = cohortLabel,
                expanded = geExpanded,
                geState = geState,
                onToggle = onToggleGeExpand,
                onRetry = onRetryGe,
            )
        }
        if (!geExpanded || geState !is GeneralElectiveLoadState.Ready) return
        val geCatalog = geState.catalog ?: return
        item(key = "ge_notice_$key", contentType = "ge_notice") {
            GeneralElectiveNoticeCard(
                catalog = geCatalog,
                selectedModuleId = selectedGeModuleId,
                onSelectModule = onSelectGeModule,
                onOpenUrl = onOpenUrl,
            )
        }
        val visibleGeModules = geCatalog.modules.filter {
            selectedGeModuleId == null || it.moduleId == selectedGeModuleId
        }
        visibleGeModules.forEach { mod ->
            item(key = "ge_mod_${key}_${mod.moduleId}", contentType = "ge_module_header") {
                Text(
                    if (mod.courses.isEmpty()) "${mod.moduleName}（本版未列课程）"
                    else "${mod.moduleName}（${mod.courses.size} 门）",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp),
                )
            }
            items(
                items = mod.courses,
                key = { "ge_c_${key}_${mod.moduleId}_${it.courseCode}" },
                contentType = { "ge_course_row" },
            ) { geCourse ->
                GeneralElectiveCourseCard(geCourse, coreLabel = if (geCatalog.cohort == "2023") "核心课程" else "核心20")
            }
        }
    }

    if (standaloneElectives) addGeneralElectiveItems("standalone")

    detail.courseGroups.forEach { group ->
        val groupCourses = resolvedByGroup[group.groupId].orEmpty()
        val isCollapsed = group.groupId in effectiveCollapsedGroups

        item(key = "grp_hdr_${group.groupId}", contentType = "group_header") {
            CourseGroupHeaderCard(
                group = group,
                courseCount = groupCourses.size,
                collapsed = isCollapsed,
                onToggle = { onToggleGroup(group.groupId) },
            )
        }

        if (!isCollapsed) {
            if (group.category == "general_elective") addGeneralElectiveItems(group.groupId)

            if (groupCourses.isNotEmpty()) {
                items(
                    items = groupCourses,
                    key = { "course_row_${it.offering.offeringId}" },
                    contentType = { "course_row" },
                ) { item ->
                    CourseOfferingCard(
                        item = item,
                        showGroupTag = false,
                        expanded = item.offering.offeringId in expandedOfferingIds,
                        directionNameMap = directionNameMap,
                        source = source,
                        onToggleExpand = { onToggleCourseExpand(item.offering.offeringId) },
                        onOpenUrl = onOpenUrl,
                        onOpenCourseEval = onOpenCourseEval,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.semestersTabItems(
    detailState: DetailLoadState,
    detail: CurriculumMajorDetail?,
    resolvedCourses: List<ResolvedCourseOffering>,
    availableSemesters: List<String>,
    selectedSemester: String?,
    expandedOfferingIds: Set<String>,
    directionNameMap: Map<String, String>,
    source: CurriculumSource?,
    onSelectSemester: (String?) -> Unit,
    onToggleCourseExpand: (String) -> Unit,
    onRetryDetail: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    if (detailState is DetailLoadState.Loading) {
        item(key = "sem_loading", contentType = "state") {
            CampusSkeletonCardList(
                itemCount = 3,
                modifier = Modifier.padding(vertical = 8.dp),
                contentDescription = "正在加载学期课程",
            )
        }
        return
    }
    if (detailState is DetailLoadState.Failed) {
        item(key = "sem_failed", contentType = "state") {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("读取课程失败")
                    CampusOutlinedButton(onClick = onRetryDetail) { Text("重试") }
                }
            }
        }
        return
    }
    if (detail == null || resolvedCourses.isEmpty()) {
        item(key = "sem_empty", contentType = "state") {
            Text(
                "当前专业暂无可按学期排布的课程明细",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val nonMinorCourses = resolvedCourses.filter { it.scope != "minor" }
    val unscheduled = nonMinorCourses.filter { it.offering.semesters.isEmpty() }

    item(key = "sem_selector", contentType = "sem_selector") {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CampusFilterChip(
                selected = selectedSemester == null,
                onClick = { onSelectSemester(null) },
                label = { Text("全部学期") },
            )
            availableSemesters.forEach { sem ->
                CampusFilterChip(
                    selected = selectedSemester == sem,
                    onClick = { onSelectSemester(if (selectedSemester == sem) null else sem) },
                    label = { Text(CurriculumCreditFormat.formatSemesterLabel(sem)) },
                )
            }
            if (unscheduled.isNotEmpty()) {
                CampusFilterChip(
                    selected = selectedSemester == "__NONE__",
                    onClick = { onSelectSemester(if (selectedSemester == "__NONE__") null else "__NONE__") },
                    label = { Text("未标明学期") },
                )
            }
        }
    }

    val targetSemesters = if (selectedSemester != null && selectedSemester != "__NONE__") {
        listOf(selectedSemester)
    } else if (selectedSemester == "__NONE__") {
        emptyList()
    } else {
        availableSemesters
    }

    targetSemesters.forEach { sem ->
        val semCourses = nonMinorCourses.filter { sem in it.offering.semesters }
        if (semCourses.isNotEmpty()) {
            item(key = "sem_hdr_$sem", contentType = "group_header") {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(CurriculumCreditFormat.formatSemesterLabel(sem), style = MaterialTheme.typography.titleSmall)
                        Text("${semCourses.size} 门主修/贯通课程", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            items(
                items = semCourses,
                key = { "sem_${sem}_${it.offering.offeringId}" },
                contentType = { "course_row" },
            ) { item ->
                CourseOfferingCard(
                    item = item,
                    showGroupTag = true,
                    expanded = item.offering.offeringId in expandedOfferingIds,
                    directionNameMap = directionNameMap,
                    source = source,
                    onToggleExpand = { onToggleCourseExpand(item.offering.offeringId) },
                    onOpenUrl = onOpenUrl,
                    onOpenCourseEval = onOpenCourseEval,
                )
            }
        }
    }

    if ((selectedSemester == null || selectedSemester == "__NONE__") && unscheduled.isNotEmpty()) {
        item(key = "sem_hdr_none", contentType = "group_header") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("跨学期 / 未标明学期", style = MaterialTheme.typography.titleSmall)
                    Text("${unscheduled.size} 门", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        items(
            items = unscheduled,
            key = { "sem_none_${it.offering.offeringId}" },
            contentType = { "course_row" },
        ) { item ->
            CourseOfferingCard(
                item = item,
                showGroupTag = true,
                expanded = item.offering.offeringId in expandedOfferingIds,
                directionNameMap = directionNameMap,
                source = source,
                onToggleExpand = { onToggleCourseExpand(item.offering.offeringId) },
                onOpenUrl = onOpenUrl,
                onOpenCourseEval = onOpenCourseEval,
            )
        }
    }
}

private fun LazyListScope.creditsTabItems(
    major: CurriculumMajor,
    detail: CurriculumMajorDetail?,
    source: CurriculumSource?,
    basePdfUrl: String?,
    onOpenUrl: (String) -> Unit,
    onJumpToModuleGroup: (String) -> Unit,
) {
    val conflicts = detail?.conflicts.orEmpty()
    if (conflicts.isNotEmpty()) {
        items(
            items = conflicts,
            key = { "conflict_${it.moduleName}_${it.summaryPdfPage}_${it.detailPdfPage}" },
            contentType = { "conflict_card" },
        ) { conflict ->
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            CampusIcons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text("原文多处数据待核对 · ${conflict.moduleName}", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        "• 学分汇总表（第 ${conflict.summaryPdfPage} 页）：${conflict.summaryValue} 学分\n" +
                            "• 课程表修读说明（第 ${conflict.detailPdfPage} 页）：${conflict.detailValue} 学分",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        conflict.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    source?.let { src ->
                        buildOfficialPdfPageUrl(src, conflict.detailPdfPage)?.let { url ->
                            CampusTextButton(onClick = { onOpenUrl(url) }) {
                                Text("打开 PDF 第 ${conflict.detailPdfPage} 页核对原文")
                            }
                        }
                    }
                }
            }
        }
    }

    item(key = "additive_modules_${major.majorId}", contentType = "credit_modules") {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "课程模块学分构成（计入毕业总学分，点击跳到对应课程）",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (major.additiveModules.isEmpty()) {
                    Text(
                        "暂未提取到标准分模块学分表，可查看「说明」标签中的各方向学分规则或打开 PDF 第 ${major.startPdfPage} 页。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    major.additiveModules.forEachIndexed { i, module ->
                        if (i > 0) HorizontalDivider()
                        Surface(
                            onClick = { onJumpToModuleGroup(module.name) },
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(module.name, style = MaterialTheme.typography.bodyMedium)
                                    if (!module.note.isNullOrBlank()) {
                                        Text(
                                            module.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    CurriculumCreditFormat.formatValueOrPending(module.minCredits),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (major.nonAdditiveStats.isNotEmpty()) {
        item(key = "non_additive_${major.majorId}", contentType = "non_additive") {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "实践教学等重叠统计口径（不计入毕业总学分加和）",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    major.nonAdditiveStats.forEachIndexed { i, stat ->
                        if (i > 0) HorizontalDivider()
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(stat.name, style = MaterialTheme.typography.bodyMedium)
                                if (!stat.note.isNullOrBlank()) {
                                    Text(
                                        stat.note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                CurriculumCreditFormat.formatValueOrPending(stat.credits),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            }
        }
    }

    major.secondClassroom?.let { sc ->
        item(key = "second_classroom_${major.majorId}", contentType = "second_classroom") {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (sc.includedInTotal) "第二课堂（计入毕业总学分）" else "第二课堂（不计入毕业总学分）",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            sc.ruleText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                        )
                        Text(
                            CurriculumCreditFormat.formatValueOrPending(sc.minCredits),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }
    }

    if (basePdfUrl != null) {
        item(key = "credits_pdf_footer_${major.majorId}", contentType = "footer") {
            CampusOutlinedButton(
                onClick = { onOpenUrl(basePdfUrl) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(CampusIcons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("打开官方 PDF 第 ${major.startPdfPage} 页核对学分汇总")
            }
        }
    }
}

private fun LazyListScope.proseTabItems(
    major: CurriculumMajor,
    detailState: DetailLoadState,
    detail: CurriculumMajorDetail?,
    source: CurriculumSource?,
    disclaimer: String,
    basePdfUrl: String?,
    onRetryDetail: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val directions = detail?.directions.orEmpty()
    if (directions.isNotEmpty()) {
        item(key = "prose_directions_${major.majorId}", contentType = "prose_card") {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "专业方向分组说明",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    directions.forEach { d ->
                        val label = if (d.code == d.name) d.name else "${d.code} 方向：${d.name}"
                        Text("• $label", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    val combinedRules = (major.trackRules + major.notes + detail?.detailNotes.orEmpty()).distinct()
    if (combinedRules.isNotEmpty()) {
        item(key = "prose_rules_${major.majorId}", contentType = "prose_card") {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "修读规则与分流说明",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    combinedRules.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    when (detailState) {
        DetailLoadState.Loading -> {
            item(key = "prose_loading", contentType = "state") {
                CampusSkeletonCardList(
                    itemCount = 3,
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentDescription = "正在加载正文内容",
                )
            }
        }

        DetailLoadState.Failed -> {
            item(key = "prose_failed", contentType = "state") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("正文分片加载失败")
                        CampusOutlinedButton(onClick = onRetryDetail) { Text("重试") }
                    }
                }
            }
        }

        is DetailLoadState.Ready -> {
            val sections = detail?.sections.orEmpty()
            items(
                items = sections,
                key = { "sec_${it.id}" },
                contentType = { "prose_section" },
            ) { sec ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                sec.title,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f).semantics { heading() },
                            )
                            Text(
                                "p.${sec.pdfPage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (sec.sectionType == "topology_ref") {
                            Text(
                                "课程体系拓扑图以官方 PDF 原图与教务处发布页为准，应用内不打包原图。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            source?.let { src ->
                                buildOfficialPdfPageUrl(src, sec.pdfPage)?.let { topoUrl ->
                                    CampusTonalButton(
                                        onClick = { onOpenUrl(topoUrl) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(CampusIcons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("查看官网课程体系拓扑图（PDF 第 ${sec.pdfPage} 页）")
                                    }
                                }
                            }
                        } else {
                            sec.paragraphs.forEach { p ->
                                Text(p, style = MaterialTheme.typography.bodySmall)
                            }
                            sec.bullets.forEach { b ->
                                Text("• $b", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    item(key = "prose_source_${major.majorId}", contentType = "source_card") {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (basePdfUrl != null) "官方培养方案原文溯源" else "培养方案来源",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (source != null) {
                    Text(
                        buildString {
                            append("来源文本：${source.title}\n")
                            source.sourceEdition?.let { append("$it\n") }
                            if (basePdfUrl != null) {
                                append("PDF 页码范围：第 ${major.startPdfPage}–${major.endPdfPage} 页")
                            } else {
                                append("此版本 PDF 第 ${major.startPdfPage}–${major.endPdfPage} 页")
                            }
                            major.printedPage?.let { append("（方案内起止页第 $it 页）") }
                            append(" · 核对日期：${source.checkedOn}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (basePdfUrl != null) {
                    CampusTonalButton(
                        onClick = { onOpenUrl(basePdfUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(CampusIcons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("打开官方 PDF（PDF 第 ${major.startPdfPage} 页）")
                    }
                }
                source?.sourcePageUrl?.takeIf { isAllowedUpcHttpsUrl(it) }?.let { pageUrl ->
                    CampusOutlinedButton(
                        onClick = { onOpenUrl(pageUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("查看学校官网发布页")
                    }
                }
                Text(
                    disclaimer,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun CourseGroupHeaderCard(
    group: CurriculumCourseGroup,
    courseCount: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    val scopeBadge = when (group.scope) {
        "postgrad" -> "本研硕博"
        "minor" -> "辅修"
        else -> "主修"
    }
    val creditLabel = group.minCredits?.let { CurriculumCreditFormat.formatValueOrPending(it) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onToggle,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = if (group.scope == "postgrad") {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = MaterialTheme.shapes.extraSmall,
                    ) {
                        Text(
                            scopeBadge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(group.title, style = MaterialTheme.typography.titleSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        listOfNotNull(
                            creditLabel,
                            if (group.category == "general_elective") "参考目录" else "${courseCount}门",
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        if (collapsed) CampusIcons.Filled.ExpandMore else CampusIcons.Filled.ExpandLess,
                        contentDescription = if (collapsed) "展开" else "收起",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (!group.selectionRule.isNullOrBlank()) {
                Text(
                    group.selectionRule,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GeneralElectiveToggleCard(
    cohortLabel: String,
    expanded: Boolean,
    geState: GeneralElectiveLoadState,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
) {
    val comma = LocalUiStyle.current == UiStyle.COMMA_GLASS
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = onToggle,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        shape = shape,
        modifier = Modifier.fillMaxWidth().testTag("curriculum_ge_expand_button"),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .then(if (comma) Modifier.glassHighlight(shape) else Modifier)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (expanded) "收起 $cohortLabel 通识选修参考目录" else "展开 $cohortLabel 通识选修参考目录",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "按需加载通识选修五大模块目录快照",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (geState) {
                GeneralElectiveLoadState.Loading -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                GeneralElectiveLoadState.Failed -> CampusTextButton(onClick = onRetry) { Text("重试") }
                else -> Icon(
                    if (expanded) CampusIcons.Filled.ExpandLess else CampusIcons.Filled.ExpandMore,
                    contentDescription = null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneralElectiveNoticeCard(
    catalog: GeneralElectiveCatalog,
    selectedModuleId: String?,
    onSelectModule: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                catalog.snapshotNotice,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "来源：${catalog.sourceTitle}（核对日期 ${catalog.checkedOn}）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                catalog.modules.forEach { mod ->
                    CampusFilterChip(
                        selected = selectedModuleId == mod.moduleId,
                        onClick = { onSelectModule(mod.moduleId) },
                        label = { Text("${mod.moduleName} (${mod.courses.size})") },
                    )
                }
            }
            catalog.officialUrl?.takeIf(::isAllowedUpcHttpsUrl)?.let { url ->
                CampusTextButton(onClick = { onOpenUrl(url) }) {
                    Text("查看学校通识选修原文")
                }
            }
        }
    }
}

@Composable
private fun GeneralElectiveCourseCard(course: GeneralElectiveCourse, coreLabel: String) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(course.courseName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    listOfNotNull(
                        course.courseCode,
                        course.weeksText ?: course.totalHours?.takeIf { it.isNotBlank() && it != "0" }?.let {
                            if ("周" in it) it else "${it}学时"
                        },
                        course.semesterRaw?.let { "学期 $it" },
                        coreLabel.takeIf { course.isCore20 && course.note?.contains(it) != true },
                        course.note,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                CurriculumCreditFormat.formatValueOrPending(course.credits),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseOfferingCard(
    item: ResolvedCourseOffering,
    showGroupTag: Boolean,
    expanded: Boolean,
    directionNameMap: Map<String, String>,
    source: CurriculumSource?,
    onToggleExpand: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    val o = item.offering
    val workloadDetails = remember(o) { curriculumWorkload(o) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onToggleExpand,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    item.zhName,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                )
                Text(
                    CurriculumCreditFormat.formatValueOrPending(o.credits),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (o.credits == null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (showGroupTag) {
                    CourseBadgeChip(item.groupTitle, highlight = false)
                }
                CourseBadgeChip(if (o.required) "必修" else "选修", highlight = o.required)
                (o.semesterRaw ?: o.semesters.takeIf { it.isNotEmpty() }?.joinToString(","))?.let {
                    CourseBadgeChip("第${it}学期", highlight = false)
                }
                val workload = workloadDetails.weeks ?: o.totalHours?.takeIf { it.isNotBlank() && it != "0" }?.let {
                    curriculumHoursLabel(it)
                }
                if (workload != null) {
                    CourseBadgeChip(workload, highlight = false)
                }
                if (o.isCore) CourseBadgeChip("核心课", highlight = true)
                if (o.isPractice) CourseBadgeChip("实践", highlight = false)
                if (o.stage == "M") CourseBadgeChip("本研M阶段", highlight = true)
                if (o.stage == "D") CourseBadgeChip("本研D阶段", highlight = true)
                if (o.directionCodes.isNotEmpty()) {
                    CourseBadgeChip("方向 ${o.directionCodes.joinToString("/")}", highlight = false)
                }
                if (o.needsReview) CourseBadgeChip("待核对", highlight = true)
            }

            if (expanded) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (!o.courseCode.isNullOrBlank()) {
                        Text(
                            "课程编码：${o.courseCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!item.enName.isNullOrBlank()) {
                        Text(
                            "英文名称：${item.enName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val totalRepeatsWeeks = workloadDetails.practiceUnit == PracticeUnit.WEEKS &&
                        CurriculumCreditFormat.parseDecimalOrNull(o.totalHours)?.let { total ->
                            CurriculumCreditFormat.parseDecimalOrNull(o.practiceHours)?.compareTo(total) == 0
                        } == true
                    if (!workloadDetails.militaryWeeks && !totalRepeatsWeeks && !o.totalHours.isNullOrBlank()) {
                        Text("原表课内总量：${curriculumHoursLabel(o.totalHours)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("理论讲授", style = MaterialTheme.typography.titleSmall)
                    val theoryCredit = workloadDetails.componentCredits?.get("讲授")?.let { " · 计 ${it.stripTrailingZeros().toPlainString()} 学分" }.orEmpty()
                    Text("讲授：${curriculumHoursLabel(o.lectureHours)}$theoryCredit", style = MaterialTheme.typography.bodySmall)
                    Text("实践类合计", style = MaterialTheme.typography.titleSmall)
                    val practiceLabel = workloadDetails.practice?.let { "${it.stripTrailingZeros().toPlainString()} 学时" } ?: "原表未标注或无法合计"
                    Text("合计：$practiceLabel", style = MaterialTheme.typography.bodySmall)
                    listOf("实验" to o.labHours, "上机" to o.computerHours, "实践" to o.practiceHours).forEach { (name, raw) ->
                        if (!raw.isNullOrBlank() && !(name == "实践" && workloadDetails.practiceUnit == PracticeUnit.WEEKS)) {
                            if (name == "实践" && workloadDetails.practiceUnit == PracticeUnit.UNKNOWN) {
                                Text("原表实践栏：$raw（单位待核）", style = MaterialTheme.typography.bodySmall)
                            } else {
                            val credit = workloadDetails.componentCredits?.get(name)?.let { " · 计 ${it.stripTrailingZeros().toPlainString()} 学分" }.orEmpty()
                            Text("$name：${curriculumHoursLabel(raw)}$credit", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    workloadDetails.componentCredits?.let { components ->
                        val totalCredits = components.values.fold(java.math.BigDecimal.ZERO) { sum, credit -> sum.add(credit) }
                        Text("合计 ${totalCredits.stripTrailingZeros().toPlainString()} 学分", style = MaterialTheme.typography.bodySmall)
                        Text("按学时折算参考", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    workloadDetails.weeks?.takeIf { it.isNotBlank() }?.let {
                        Text("集中实践：$it", style = MaterialTheme.typography.bodySmall)
                    }
                    workloadDetails.extra?.takeIf { it.isNotBlank() }?.let {
                        Text("课外：${curriculumHoursLabel(it)}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (o.directionCodes.isNotEmpty()) {
                        val namedDirs = o.directionCodes.joinToString("、") { code ->
                            val nm = directionNameMap[code]
                            if (nm != null && nm != code) "$code（$nm）" else code
                        }
                        Text(
                            "适用方向：$namedDirs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!o.note.isNullOrBlank()) {
                        Text(
                            "备注：${o.note}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    source?.let { src ->
                        buildOfficialPdfPageUrl(src, o.pdfPage)?.let { pageUrl ->
                            CampusTextButton(onClick = { onOpenUrl(pageUrl) }) {
                                Icon(CampusIcons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("核对原表 PDF 第 ${o.pdfPage} 页")
                            }
                        }
                    }
                    if (onOpenCourseEval != null) {
                        CampusTextButton(onClick = { onOpenCourseEval(item.zhName) }) {
                            Text("查课程评价")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseBadgeChip(label: String, highlight: Boolean) {
    Surface(
        color = if (highlight) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
