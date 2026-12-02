package com.upcpocket.app.curriculum

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.CampusBackPreview
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.campusBackForeground
import com.upcpocket.app.ui.components.rememberCampusBackFocus
import com.upcpocket.app.ui.components.rememberCampusBackTransition
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.track
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

internal sealed interface CurriculumShardState {
    data object Idle : CurriculumShardState
    data object Loading : CurriculumShardState
    data class Ready(val shard: CurriculumCollegeShard) : CurriculumShardState
    data object Failed : CurriculumShardState
}

internal sealed interface CurriculumSearchState {
    data object Idle : CurriculumSearchState
    data object Searching : CurriculumSearchState
    data class Results(val items: List<CurriculumMajorEntry>) : CurriculumSearchState
    data object Failed : CurriculumSearchState
}

@Composable
internal fun CurriculumScreen(
    index: CurriculumIndex,
    repository: CurriculumRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val pageActive = LocalPluginPageActive.current

    var selectedCohortId by rememberSaveable {
        mutableStateOf(index.cohorts.firstOrNull()?.cohort.orEmpty())
    }
    var selectedCollegeId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMajorId by rememberSaveable { mutableStateOf<String?>(null) }
    var majorCohortId by rememberSaveable { mutableStateOf<String?>(null) }
    var majorCollegeId by rememberSaveable { mutableStateOf<String?>(null) }
    var majorFromSearch by rememberSaveable { mutableStateOf(false) }
    var selectedMajorEntry by remember {
        mutableStateOf(repository.peekVisibleMajor(majorCohortId, majorCollegeId, selectedMajorId))
    }
    var query by rememberSaveable { mutableStateOf("") }
    var shardAttempt by rememberSaveable { mutableIntStateOf(0) }
    var searchAttempt by rememberSaveable { mutableIntStateOf(0) }

    val selectedCohort = remember(index, selectedCohortId) {
        index.cohorts.firstOrNull { it.cohort == selectedCohortId } ?: index.cohorts.firstOrNull()
    }
    val selectedCollege = remember(selectedCohort, selectedCollegeId) {
        selectedCollegeId?.let { cid -> selectedCohort?.colleges?.firstOrNull { it.collegeId == cid } }
    }
    val sourceById = remember(index) { index.sources.associateBy { it.sourceId } }

    var shardState by remember { mutableStateOf<CurriculumShardState>(CurriculumShardState.Idle) }
    var completedShardKey by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(pageActive, selectedCollege?.shardFile, shardAttempt) {
        if (!pageActive) return@LaunchedEffect
        val target = selectedCollege
        if (target == null) {
            shardState = CurriculumShardState.Idle
            return@LaunchedEffect
        }
        val requestKey = target.shardFile to shardAttempt
        if (completedShardKey == requestKey && shardState is CurriculumShardState.Ready) return@LaunchedEffect
        shardState = CurriculumShardState.Loading
        shardState = try {
            val shard = repository.loadCollegeShard(target.shardFile)
            completedShardKey = requestKey
            CurriculumShardState.Ready(shard)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            CurriculumShardState.Failed
        }
    }

    LaunchedEffect(pageActive, majorCohortId, majorCollegeId, selectedMajorId) {
        if (selectedMajorEntry != null || selectedMajorId == null) return@LaunchedEffect
        repository.peekVisibleMajor(majorCohortId, majorCollegeId, selectedMajorId)?.let {
            selectedMajorEntry = it
            return@LaunchedEffect
        }
        if (!pageActive) return@LaunchedEffect
        val cohort = index.cohorts.firstOrNull { it.cohort == majorCohortId } ?: return@LaunchedEffect
        val college = cohort.colleges.firstOrNull { it.collegeId == majorCollegeId } ?: return@LaunchedEffect
        try {
            val major = repository.loadCollegeShard(college.shardFile).majors.firstOrNull { it.majorId == selectedMajorId }
                ?: return@LaunchedEffect
            selectedMajorEntry = CurriculumMajorEntry(cohort.cohort, cohort.label, college.collegeId, college.collegeName, major)
            repository.rememberVisibleMajor(selectedMajorEntry!!)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            // Keep the saved identifiers so a later activation can retry recovery.
        }
    }

    var searchState by remember { mutableStateOf<CurriculumSearchState>(CurriculumSearchState.Idle) }
    var completedSearchKey by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(pageActive, query, searchAttempt) {
        if (!pageActive) return@LaunchedEffect
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchState = CurriculumSearchState.Idle
            return@LaunchedEffect
        }
        val requestKey = trimmed to searchAttempt
        if (completedSearchKey == requestKey && searchState is CurriculumSearchState.Results) return@LaunchedEffect
        searchState = CurriculumSearchState.Searching
        delay(120)
        searchState = try {
            val results = repository.searchMajors(trimmed, cohortFilter = null)
            completedSearchKey = requestKey
            CurriculumSearchState.Results(results)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            CurriculumSearchState.Failed
        }
    }

    val detailStateHolder = rememberSaveableStateHolder()
    fun detailStateKey(entry: CurriculumMajorEntry): String =
        "${entry.cohort}/${entry.collegeId}/${entry.major.majorId}"
    val detailContent = remember(detailStateHolder, index, repository, context) {
        movableContentOf<CurriculumMajorEntry> { entry ->
            detailStateHolder.SaveableStateProvider(detailStateKey(entry)) {
                MajorDetailWorkspace(
                    entry = entry,
                    source = sourceById[entry.major.sourceId],
                    disclaimer = index.disclaimer,
                    repository = repository,
                    onOpenUrl = { openUpcCurriculumUrl(context, it) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    val returnFocus = rememberCampusBackFocus()
    val masterListState = rememberLazyListState()
    val collegeListState = rememberLazyListState()
    val titleFocus = remember { FocusRequester() }
    var focusDestination by remember { mutableStateOf(false) }
    val reducedMotion = rememberCampusReducedMotion()
    val returnAlpha = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var snapshotFrozen by remember { mutableStateOf(false) }
    var snapshotGeneration by remember { mutableIntStateOf(0) }
    var snapshotJob by remember { mutableStateOf<Job?>(null) }

    fun discardSnapshot() {
        snapshotGeneration++
        snapshotJob?.cancel()
        snapshotJob = null
        snapshotFrozen = false
        scope.launch { returnAlpha.snapTo(1f) }
    }

    fun selectMajor(entry: CurriculumMajorEntry) {
        selectedMajorEntry?.takeIf { detailStateKey(it) != detailStateKey(entry) }
            ?.let { detailStateHolder.removeState(detailStateKey(it)) }
        if (snapshotFrozen) discardSnapshot()
        focusDestination = true
        selectedMajorId = entry.major.majorId
        majorCohortId = entry.cohort
        majorCollegeId = entry.collegeId
        majorFromSearch = query.isNotBlank()
        selectedMajorEntry = entry
        repository.rememberVisibleMajor(entry)
    }

    fun navigateUpInNarrow(): Boolean {
        return when {
            selectedMajorEntry != null -> {
                returnFocus.request("major:${selectedMajorEntry!!.major.majorId}")
                detailStateHolder.removeState(detailStateKey(selectedMajorEntry!!))
                selectedMajorEntry = null
                selectedMajorId = null
                majorCohortId = null
                majorCollegeId = null
                majorFromSearch = false
                true
            }
            selectedCollege != null -> {
                if (query.isBlank()) returnFocus.request("college:${selectedCollege.collegeId}")
                else returnFocus.clear()
                selectedCollegeId = null
                true
            }
            else -> false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // Require >= 720.dp and moderate fontScale so 260.dp left pane leaves >= 420.dp right reader pane
        val isWidePane = maxWidth >= 720.dp && density.fontScale <= 1.25f

        LaunchedEffect(pageActive, reducedMotion, isWidePane) {
            snapshotGeneration++
            snapshotJob?.cancel()
            snapshotJob = null
            snapshotFrozen = false
            returnAlpha.snapTo(1f)
        }

        val canNavigateUp = pageActive && !isWidePane && (selectedMajorEntry != null || selectedCollege != null)
        val back = rememberCampusBackTransition(
            sceneKey = Triple(isWidePane, selectedCollegeId, selectedMajorId),
            enabled = canNavigateUp,
        )
        suspend fun commitBack(withPreview: Boolean) {
            if (snapshotFrozen) {
                snapshotGeneration++
                snapshotJob?.cancel()
                snapshotJob = null
            }
            if (reducedMotion && !withPreview) {
                snapshotGeneration++
                val generation = snapshotGeneration
                snapshotFrozen = true
                returnAlpha.snapTo(0f)
                if (navigateUpInNarrow()) {
                    snapshotJob = scope.launch {
                        CampusMotion.animateReducedAlphaTo(returnAlpha, 1f)
                        if (snapshotGeneration == generation) {
                            snapshotFrozen = false
                            snapshotJob = null
                        }
                    }
                } else {
                    snapshotFrozen = false
                    returnAlpha.snapTo(1f)
                }
            } else navigateUpInNarrow()
        }
        PredictiveBackHandler(enabled = back.enabled && canNavigateUp) { events ->
            back.track(events, progress = { it.progress },
                edge = { when (it.swipeEdge) { BackEventCompat.EDGE_LEFT -> 1; BackEventCompat.EDGE_RIGHT -> -1; else -> 0 } },
                onCommit = { commitBack(it) })
        }
        LaunchedEffect(pageActive, isWidePane, selectedCollegeId, selectedMajorId) {
            if (!pageActive) {
                returnFocus.clear()
                focusDestination = false
            } else if (focusDestination && !isWidePane && (selectedMajorEntry != null || (selectedCollege != null && query.isBlank()))) {
                titleFocus.requestFocus()
                focusDestination = false
            } else if (isWidePane) focusDestination = false
        }

        val activeMajor = selectedMajorEntry
        val activePdfUrl = activeMajor?.let { entry ->
            sourceById[entry.major.sourceId]?.let { src ->
                buildOfficialPdfPageUrl(src, entry.major.startPdfPage)
            }
        }

        val topTitle = when {
            isWidePane -> "公开培养方案"
            activeMajor != null -> activeMajor.major.majorName
            selectedCollege != null && query.isBlank() -> "${selectedCohort?.label.orEmpty()} · ${selectedCollege.collegeName}"
            else -> "公开培养方案"
        }

        Scaffold(
            containerColor = appScaffoldContainerColor(),
            topBar = {
                Box(Modifier.fillMaxWidth().clipToBounds().curriculumReturnFade(
                    key = selectedMajorId to selectedCollegeId,
                    enabled = pageActive && reducedMotion && !isWidePane,
                    fading = snapshotFrozen,
                    progress = { returnAlpha.value },
                )) {
                    if (back.showPreview) {
                        val previewTitle = if (activeMajor != null && !majorFromSearch && query.isBlank() && selectedCollege != null) {
                            "${selectedCohort?.label.orEmpty()} · ${selectedCollege.collegeName}"
                        } else "公开培养方案"
                        CampusBackPreview(Modifier.fillMaxWidth()) {
                            CampusTopAppBar(
                                title = { Text(previewTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                navigationIcon = {
                                    GlassIconButton(onClick = {}) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                                    }
                                },
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().campusBackForeground(back, wide = false)) {
                    CampusTopAppBar(
                    title = {
                        Text(topTitle, modifier = Modifier.focusRequester(titleFocus).focusable(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        GlassIconButton(
                            onClick = {
                                if (canNavigateUp) {
                                    if (back.enabled) back.press { commitBack(it) }
                                    else {
                                        focus.clearFocus()
                                        scope.launch { commitBack(false) }
                                    }
                                } else onBack()
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        if (activePdfUrl != null) {
                            CampusTextButton(
                                onClick = { openUpcCurriculumUrl(context, activePdfUrl) },
                                modifier = Modifier.testTag("curriculum_verify_original_button"),
                            ) {
                                Text("核对原文")
                            }
                        }
                    },
                )
                    }

                }
            },
        ) { padding ->
            val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()

            if (isWidePane) {
                Row(contentModifier) {
                    CurriculumMasterPane(
                        index = index,
                        selectedCohort = selectedCohort,
                        selectedCollege = selectedCollege,
                        shardState = shardState,
                        query = query,
                        searchState = searchState,
                        selectedMajorId = activeMajor?.major?.majorId,
                        listState = masterListState,
                        collegeListState = collegeListState,
                        returnFocus = returnFocus,
                        focusEnabled = pageActive,
                        onCohortSelect = { cohortId ->
                            selectedCohortId = cohortId
                            selectedCollegeId = null
                        },
                        onCollegeSelect = { cid -> selectedCollegeId = cid },
                        onMajorSelect = { entry ->
                            focus.clearFocus()
                            selectMajor(entry)
                        },
                        onQueryChange = { query = it },
                        onRetryShard = { shardAttempt++ },
                        onRetrySearch = { searchAttempt++ },
                        onOpenExternalUrl = { url -> openUpcCurriculumUrl(context, url) },
                        modifier = Modifier.width(260.dp).fillMaxHeight(),
                    )
                    HorizontalDivider(Modifier.fillMaxHeight().width(1.dp))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (activeMajor == null) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "请在左侧选择年级、学院及专业，查看全量课程明细、学期计划与毕业学分方案。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            detailContent(activeMajor)
                        }
                    }
                }
            } else {
                Box(contentModifier.clipToBounds().curriculumReturnFade(
                    key = selectedMajorId to selectedCollegeId,
                    enabled = pageActive && reducedMotion && !isWidePane,
                    fading = snapshotFrozen,
                    progress = { returnAlpha.value },
                )) {
                    Box(Modifier.fillMaxSize()) {
                    if (back.showPreview) {
                        CampusBackPreview(Modifier.fillMaxSize()) {
                            if (activeMajor != null && !majorFromSearch && query.isBlank() && selectedCollege != null && selectedCohort != null) {
                                CollegeMajorsStepView(
                                    cohort = selectedCohort, college = selectedCollege, shardState = shardState,
                                    selectedMajorId = null, disclaimer = index.disclaimer,
                                    onMajorSelect = {}, onRetryShard = {},
                                    listState = rememberLazyListState(collegeListState.firstVisibleItemIndex, collegeListState.firstVisibleItemScrollOffset),
                                    returnFocus = returnFocus, focusEnabled = false, modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                CurriculumMasterPane(
                                    index = index, selectedCohort = selectedCohort, selectedCollege = null,
                                    shardState = shardState, query = query, searchState = searchState, selectedMajorId = null,
                                    onCohortSelect = {}, onCollegeSelect = {}, onMajorSelect = {}, onQueryChange = {},
                                    onRetryShard = {}, onRetrySearch = {}, onOpenExternalUrl = {},
                                    listState = rememberLazyListState(masterListState.firstVisibleItemIndex, masterListState.firstVisibleItemScrollOffset),
                                    collegeListState = collegeListState, returnFocus = returnFocus, focusEnabled = false,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                    Box(Modifier.fillMaxSize().campusBackForeground(back, wide = false)) {
                        when {
                            activeMajor != null -> detailContent(activeMajor)
                            selectedCollege != null && selectedCohort != null && query.isBlank() -> CollegeMajorsStepView(
                                cohort = selectedCohort, college = selectedCollege, shardState = shardState,
                                selectedMajorId = null, disclaimer = index.disclaimer,
                                onMajorSelect = { selectMajor(it) }, onRetryShard = { shardAttempt++ },
                                listState = collegeListState, returnFocus = returnFocus, focusEnabled = pageActive, modifier = Modifier.fillMaxSize(),
                            )
                            else -> CurriculumMasterPane(
                                index = index, selectedCohort = selectedCohort, selectedCollege = null,
                                shardState = shardState, query = query, searchState = searchState, selectedMajorId = null,
                                onCohortSelect = { selectedCohortId = it; selectedCollegeId = null },
                                onCollegeSelect = { if (snapshotFrozen) discardSnapshot(); focusDestination = it != null; selectedCollegeId = it },
                                onMajorSelect = { focus.clearFocus(); selectMajor(it) }, onQueryChange = { query = it },
                                onRetryShard = { shardAttempt++ }, onRetrySearch = { searchAttempt++ },
                                onOpenExternalUrl = { openUpcCurriculumUrl(context, it) },
                                listState = masterListState, collegeListState = collegeListState,
                                returnFocus = returnFocus, focusEnabled = pageActive, modifier = Modifier.fillMaxSize(),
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
private fun Modifier.curriculumReturnFade(
    key: Any?,
    enabled: Boolean,
    fading: Boolean,
    progress: () -> Float,
): Modifier {
    val graphics = LocalGraphicsContext.current
    val frames = remember(graphics) { CurriculumReturnFrames(graphics) }
    DisposableEffect(frames) { onDispose { frames.clear() } }
    return if (!enabled) {
        LaunchedEffect(frames, enabled) { frames.clear() }
        this
    } else drawWithContent { frames.draw(this, key, fading, progress()) }
}

private class CurriculumReturnFrames(private val graphics: GraphicsContext) {
    private class Frame(val layer: GraphicsLayer) {
        var alpha = 1f
        var startAlpha = 1f
    }
    private var current: Frame? = null
    private var currentKey: Any? = null
    private var width = 0f
    private var height = 0f
    private val outgoing = mutableListOf<Frame>()

    fun draw(scope: ContentDrawScope, key: Any?, fading: Boolean, progress: Float) = with(scope) {
        if (width != size.width || height != size.height) clear()
        width = size.width
        height = size.height
        if (current == null || currentKey != key) {
            if (fading) {
                outgoing.forEach { it.startAlpha = it.alpha }
                current?.let {
                    it.startAlpha = it.alpha
                    outgoing.add(it)
                }
                while (outgoing.size > 4) graphics.releaseGraphicsLayer(outgoing.removeAt(0).layer)
            } else releaseOutgoing()
            if (!fading) current?.let { graphics.releaseGraphicsLayer(it.layer) }
            current = Frame(graphics.createGraphicsLayer())
            currentKey = key
        }
        val live = checkNotNull(current)
        live.layer.record { scope.drawContent() }
        live.alpha = if (fading) progress.coerceIn(0f, 1f) else 1f
        live.layer.alpha = live.alpha
        drawLayer(live.layer)
        if (fading) {
            val remaining = (1f - progress).coerceIn(0f, 1f)
            for (index in outgoing.lastIndex downTo 0) {
                val frame = outgoing[index]
                frame.alpha = frame.startAlpha * remaining
                frame.layer.alpha = frame.alpha
                drawLayer(frame.layer)
            }
        } else releaseOutgoing()
    }

    fun clear() {
        releaseOutgoing()
        current?.let { graphics.releaseGraphicsLayer(it.layer) }
        current = null
        currentKey = null
        width = 0f
        height = 0f
    }

    private fun releaseOutgoing() {
        outgoing.forEach { graphics.releaseGraphicsLayer(it.layer) }
        outgoing.clear()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurriculumMasterPane(
    index: CurriculumIndex,
    selectedCohort: CurriculumCohortEntry?,
    selectedCollege: CurriculumCollegeSummary?,
    shardState: CurriculumShardState,
    query: String,
    searchState: CurriculumSearchState,
    selectedMajorId: String?,
    onCohortSelect: (String) -> Unit,
    onCollegeSelect: (String?) -> Unit,
    onMajorSelect: (CurriculumMajorEntry) -> Unit,
    onQueryChange: (String) -> Unit,
    onRetryShard: () -> Unit,
    onRetrySearch: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    listState: LazyListState,
    collegeListState: LazyListState,
    returnFocus: CampusBackFocus,
    focusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current

    Column(modifier) {
        GlassOutlinedTextField(
            value = query,
            onValueChange = {
                onQueryChange(it)
                listState.requestScrollToItem(0)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("curriculum_search_field"),
            label = { Text("跨年级搜索专业、代码或学院") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    GlassIconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "清除搜索")
                    }
                }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )

        if (query.isNotBlank()) {
            when (searchState) {
                CurriculumSearchState.Idle,
                CurriculumSearchState.Searching,
                -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }

                CurriculumSearchState.Failed -> Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("搜索培养方案失败")
                        CampusOutlinedButton(onClick = onRetrySearch) { Text("重试") }
                    }
                }

                is CurriculumSearchState.Results -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        state = listState,
                        contentPadding = ListPadding,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "search_summary", contentType = "note") {
                            Text(
                                text = if (searchState.items.isEmpty()) {
                                    "未找到匹配的专业，请尝试专业简称、专业代码或学院名"
                                } else {
                                    "跨年级匹配 ${searchState.items.size} 条结果"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        items(
                            items = searchState.items,
                            key = { it.major.majorId },
                            contentType = { "major_card" },
                        ) { item ->
                            MajorSummaryCard(
                                entry = item,
                                returnFocus = returnFocus, focusEnabled = focusEnabled,
                                selected = item.major.majorId == selectedMajorId,
                                showContext = true,
                                onClick = { onMajorSelect(item) },
                            )
                        }
                    }
                }
            }
            return
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            index.cohorts.forEach { cohort ->
                CampusFilterChip(
                    selected = cohort.cohort == selectedCohort?.cohort,
                    onClick = {
                        onCohortSelect(cohort.cohort)
                        listState.requestScrollToItem(0)
                    },
                    label = { Text(cohort.label) },
                )
            }
        }

        if (selectedCohort == null) return

        if (selectedCollege != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CampusOutlinedButton(onClick = { onCollegeSelect(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("全部学院")
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    selectedCollege.collegeName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CollegeMajorsStepView(
                cohort = selectedCohort,
                college = selectedCollege,
                shardState = shardState,
                selectedMajorId = selectedMajorId,
                disclaimer = index.disclaimer,
                onMajorSelect = onMajorSelect,
                onRetryShard = onRetryShard,
                listState = collegeListState, returnFocus = returnFocus, focusEnabled = focusEnabled,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = ListPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "coverage_${selectedCohort.cohort}", contentType = "note") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${selectedCohort.label}覆盖说明",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                selectedCohort.coverageNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                index.disclaimer,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                items(
                    items = selectedCohort.colleges,
                    key = { "${selectedCohort.cohort}_${it.collegeId}" },
                    contentType = { "college_card" },
                ) { college ->
                    val statusHint = if (college.needsReviewCount > 0) {
                        "${college.majorCount} 个专业/方向（其中 ${college.needsReviewCount} 项含待核对备注）"
                    } else {
                        "${college.majorCount} 个专业/方向 · 全部已核对"
                    }
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().campusBackFocus(returnFocus, "college:${college.collegeId}", focusEnabled).testTag("curriculum_college_${college.collegeId}"),
                        onClick = { onCollegeSelect(college.collegeId) },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(college.collegeName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    statusHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(
                    items = selectedCohort.externalLinks,
                    key = { "ext_${selectedCohort.cohort}_${it.collegeId}" },
                    contentType = { "external_link_card" },
                ) { ext ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(ext.collegeName, style = MaterialTheme.typography.titleSmall)
                            if (!ext.note.isNullOrBlank()) {
                                Text(
                                    ext.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isAllowedUpcHttpsUrl(ext.officialUrl)) {
                                CampusOutlinedButton(
                                    onClick = { onOpenExternalUrl(ext.officialUrl) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("打开官网原件")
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
private fun CollegeMajorsStepView(
    cohort: CurriculumCohortEntry,
    college: CurriculumCollegeSummary,
    shardState: CurriculumShardState,
    selectedMajorId: String?,
    disclaimer: String,
    onMajorSelect: (CurriculumMajorEntry) -> Unit,
    onRetryShard: () -> Unit,
    listState: LazyListState,
    returnFocus: CampusBackFocus,
    focusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    when (shardState) {
        CurriculumShardState.Idle,
        CurriculumShardState.Loading,
        -> Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp))
        }

        CurriculumShardState.Failed -> Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("读取 ${college.collegeName} 培养方案失败")
                CampusOutlinedButton(onClick = onRetryShard) { Text("重试") }
            }
        }

        is CurriculumShardState.Ready -> {
            val majors = shardState.shard.majors
            LazyColumn(
                modifier = modifier,
                state = listState,
                contentPadding = ListPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "disclaimer_${college.collegeId}", contentType = "note") {
                    Text(
                        "${cohort.label} · ${college.collegeName}（$disclaimer）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                items(
                    items = majors,
                    key = { it.majorId },
                    contentType = { "major_card" },
                ) { major ->
                    val entry = CurriculumMajorEntry(
                        cohort = cohort.cohort,
                        cohortLabel = cohort.label,
                        collegeId = college.collegeId,
                        collegeName = college.collegeName,
                        major = major,
                    )
                    MajorSummaryCard(
                        entry = entry,
                        returnFocus = returnFocus, focusEnabled = focusEnabled,
                        selected = major.majorId == selectedMajorId,
                        showContext = false,
                        onClick = { onMajorSelect(entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MajorSummaryCard(
    entry: CurriculumMajorEntry,
    selected: Boolean,
    showContext: Boolean,
    onClick: () -> Unit,
    returnFocus: CampusBackFocus,
    focusEnabled: Boolean,
) {
    val major = entry.major
    val gradText = CurriculumCreditFormat.formatValueOrPending(major.graduationMinCredits)
    val verifiedLabel = if (CurriculumCreditFormat.isVerified(major)) "已核对" else "待核对"
    val metaParts = buildList {
        if (showContext) add("${entry.cohortLabel} · ${entry.collegeName}")
        add(major.programType)
        if (major.courseCount > 0) add("${major.courseCount} 门课程")
        add("毕业要求：$gradText")
        add(verifiedLabel)
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth().campusBackFocus(returnFocus, "major:${major.majorId}", focusEnabled).testTag("curriculum_major_${major.majorId}"),
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    major.majorName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val ListPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp)

private fun openUpcCurriculumUrl(context: Context, rawUrl: String) {
    if (!isAllowedUpcHttpsUrl(rawUrl)) {
        Toast.makeText(context, "仅支持打开校园网 HTTPS 官方文档链接", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).addCategory(Intent.CATEGORY_BROWSABLE),
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "没有找到可打开链接或 PDF 的应用", Toast.LENGTH_SHORT).show()
    }
}
