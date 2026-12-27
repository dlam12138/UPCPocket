package com.upcpocket.app.curriculum

import com.upcpocket.app.ui.icons.CampusIcons
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.CampusBackPreview
import com.upcpocket.app.ui.components.CampusScrollTitle
import com.upcpocket.app.ui.components.CampusScrollTitleHost
import com.upcpocket.app.ui.components.CampusScrollTitleScrollArea
import com.upcpocket.app.ui.components.rememberCampusScrollTitle
import com.upcpocket.app.ui.components.campusScrollTitleBar
import com.upcpocket.app.ui.components.campusScrollTitleViewport
import com.upcpocket.app.ui.components.campusScrollTitleToolbar
import com.upcpocket.app.ui.components.campusScrollRestingBarTitle
import com.upcpocket.app.ui.components.CampusSearchDock
import com.upcpocket.app.ui.components.CampusSkeletonCardList
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.horizontalScrollEdgeFade
import com.upcpocket.app.ui.components.rememberDelayedLoading
import com.upcpocket.app.ui.components.CampusSearchMotion
import com.upcpocket.app.ui.components.rememberCampusSearchMotion
import com.upcpocket.app.ui.components.campusCollapsibleSearchSlot
import com.upcpocket.app.ui.components.campusSearchSlot
import com.upcpocket.app.ui.components.campusSearchTitle
import com.upcpocket.app.ui.components.campusReducedReflowFade
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.campusBackForeground
import com.upcpocket.app.ui.components.campusSlideEnterTransition
import com.upcpocket.app.ui.components.campusSlideExitTransition
import com.upcpocket.app.ui.components.campusSlidePopEnterTransition
import com.upcpocket.app.ui.components.campusSlidePopExitTransition
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.components.rememberCampusStepTransition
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
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow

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

private data class CurriculumMajorScene(val entry: CurriculumMajorEntry?)

internal fun majorOrigin(entry: CurriculumMajorEntry, search: Boolean): String =
    "${if (search) "search" else "college"}:${entry.cohort}:${entry.collegeId}:${entry.major.majorId}"

@Composable
internal fun CurriculumScreen(
    index: CurriculumIndex,
    repository: CurriculumRepository,
    onBack: () -> Unit,
    progressLinks: CurriculumProgressLinks? = null,
    progress: CurriculumProgressPresenter? = null,
    onOpenGrades: () -> Unit = {},
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val pageActive = LocalPluginPageActive.current
    val currentPageActive by rememberUpdatedState(pageActive)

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
        val cohortId = majorCohortId ?: return@LaunchedEffect
        val collegeId = majorCollegeId ?: return@LaunchedEffect
        val majorId = selectedMajorId ?: return@LaunchedEffect
        try {
            val restored = repository.resolveMajor(cohortId, collegeId, majorId) ?: return@LaunchedEffect
            if (majorCohortId != cohortId || majorCollegeId != collegeId || selectedMajorId != majorId ||
                selectedMajorEntry != null || !currentPageActive
            ) return@LaunchedEffect
            selectedMajorEntry = restored
            repository.rememberVisibleMajor(restored)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            // Keep the saved identifiers so a later activation can retry recovery.
        }
    }

    val masterListState = rememberLazyListState()
    val collegeListState = rememberLazyListState()
    var queryRevision by remember { mutableIntStateOf(0) }
    var committedRevision by remember { mutableIntStateOf(0) }
    fun clearPendingDetail() {
        if (selectedMajorEntry == null) {
            selectedMajorId = null
            majorCohortId = null
            majorCollegeId = null
            majorFromSearch = false
        }
    }
    fun updateQuery(value: String) {
        if (query != value) {
            clearPendingDetail()
            query = value
            queryRevision++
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
        val requestRevision = queryRevision
        if (completedSearchKey == requestKey && searchState is CurriculumSearchState.Results) return@LaunchedEffect
        if (searchState !is CurriculumSearchState.Results) searchState = CurriculumSearchState.Searching
        delay(120)
        searchState = try {
            val results = repository.searchMajors(trimmed, cohortFilter = null)
            if (requestRevision != committedRevision) {
                masterListState.requestScrollToItem(0)
                committedRevision = requestRevision
            }
            completedSearchKey = requestKey
            CurriculumSearchState.Results(results)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            CurriculumSearchState.Failed
        }
    }

    val scrollTitle = rememberCampusScrollTitle(Triple(majorCohortId, majorCollegeId, selectedMajorId))
    val detailStateHolder = rememberSaveableStateHolder()
    fun detailStateKey(entry: CurriculumMajorEntry): String =
        "${entry.cohort}/${entry.collegeId}/${entry.major.majorId}"
    var targetDirection by rememberSaveable { mutableStateOf<String?>(null) }
    val currentIndex by rememberUpdatedState(index)
    val currentSources by rememberUpdatedState(sourceById)
    val currentRepository by rememberUpdatedState(repository)
    val currentContext by rememberUpdatedState(context)
    val currentProgressLinks by rememberUpdatedState(progressLinks)
    val currentProgress by rememberUpdatedState(progress)
    val currentOpenGrades by rememberUpdatedState(onOpenGrades)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val openCurriculumUrl: (String) -> Unit = remember(currentContext, snackbarHostState, scope) {
        { url ->
            openUpcCurriculumUrl(currentContext, url) { message ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                }
            }
        }
    }
    val currentOpenCurriculumUrl by rememberUpdatedState(openCurriculumUrl)
    val detailContent = remember(detailStateHolder) {
        movableContentOf<CurriculumMajorEntry, CampusScrollTitle, Boolean> { entry, title, titleEnabled ->
            detailStateHolder.SaveableStateProvider(detailStateKey(entry)) {
                MajorDetailWorkspace(
                    entry = entry,
                    source = currentSources[entry.major.sourceId],
                    disclaimer = currentIndex.disclaimer,
                    repository = currentRepository,
                    onOpenUrl = { currentOpenCurriculumUrl(it) },
                    modifier = Modifier.fillMaxSize(),
                    scrollTitle = title,
                    scrollTitleEnabled = titleEnabled,
                    progressLinks = currentProgressLinks,
                    progress = currentProgress,
                    onOpenGrades = currentOpenGrades,
                    initialDirection = targetDirection,
                    onOpenCourseEval = onOpenCourseEval,
                )
            }
        }
    }
    val searchMotion = rememberCampusSearchMotion()
    val returnFocus = rememberCampusBackFocus()
    val titleFocus = remember { FocusRequester() }
    val wideDetailFocus = remember { FocusRequester() }
    var initialTitleFocus by remember { mutableStateOf(selectedMajorId == null && selectedCollegeId == null) }
    var focusDestination by remember { mutableStateOf(false) }
    val reducedMotion = rememberCampusReducedMotion()
    val slideSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val returnAlpha = remember { Animatable(1f) }
    val currentTarget by (progressLinks?.target ?: flowOf(null)).collectAsState(initial = null)
    var targetResolveFailed by remember { mutableStateOf(false) }
    var targetRequestGeneration by remember { mutableIntStateOf(0) }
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
        initialTitleFocus = false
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
            selectedMajorId != null -> {
                returnFocus.request("major:$selectedMajorId")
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

        LaunchedEffect(pageActive, reducedMotion, isWidePane, maxWidth, maxHeight, density.density, density.fontScale) {
            snapshotGeneration++
            snapshotJob?.cancel()
            snapshotJob = null
            snapshotFrozen = false
            returnAlpha.snapTo(1f)
        }

        fun chooseMajor(entry: CurriculumMajorEntry, direction: String? = null) {
            targetDirection = direction
            clearPendingDetail()
            if ((!isWidePane && !reducedMotion) || selectedMajorEntry?.let(::detailStateKey) == detailStateKey(entry)) {
                selectMajor(entry)
                return
            }
            snapshotGeneration++
            val generation = snapshotGeneration
            snapshotJob?.cancel()
            snapshotFrozen = false
            snapshotJob = scope.launch {
                returnAlpha.snapTo(0f)
                selectMajor(entry)
                snapshotFrozen = true
                if (reducedMotion) CampusMotion.animateReducedAlphaTo(returnAlpha, 1f)
                else returnAlpha.animateTo(1f, tween(320))
                if (snapshotGeneration == generation) {
                    snapshotFrozen = false
                    snapshotJob = null
                }
            }
        }

        fun openTarget() {
            val target = currentTarget ?: return
            val targetFlow = progressLinks?.target ?: return
            val generation = ++targetRequestGeneration
            targetResolveFailed = false
            scope.launch {
                val entry = try { repository.resolveMajor(target.cohort, target.collegeId, target.majorId) } catch (_: IOException) { null }
                if (isCurrentTargetRequest(targetFlow, target, generation) { targetRequestGeneration }) {
                    if (entry == null) targetResolveFailed = true else {
                        detailStateHolder.removeState(detailStateKey(entry))
                        chooseMajor(entry, target.directionCode)
                    }
                }
            }
        }
        val targetCard: @Composable () -> Unit = {
            progress?.Summary(onSelectTarget = { targetResolveFailed = false; selectedCollegeId = null; scope.launch { masterListState.scrollToItem(0) } }, onViewTarget = { openTarget() })
            if (targetResolveFailed) Text("目标方案无法解析，请重新选择或清除目标", color = MaterialTheme.colorScheme.error)
        }

        val canNavigateUp = pageActive && !isWidePane && (selectedMajorId != null || selectedCollege != null)
        val back = rememberCampusBackTransition(
            sceneKey = Triple(isWidePane, selectedCollegeId, selectedMajorId),
            enabled = canNavigateUp,
        )
        val majorScene = CurriculumMajorScene(selectedMajorEntry)
        val listScene = CurriculumMajorScene(null)
        val majorTransition = key(maxWidth, maxHeight, density.density, density.fontScale) {
            rememberCampusStepTransition(
                current = majorScene,
                previous = if (selectedMajorEntry != null) listScene else null,
                back = back,
                seekBack = selectedMajorEntry != null,
                motionEnabled = pageActive && !isWidePane && !reducedMotion,
            )
        }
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
            } else if (focusDestination && !isWidePane && selectedMajorEntry != null) {
                focusDestination = false
            } else if (focusDestination && !isWidePane && selectedCollege != null && query.isBlank()) {
                titleFocus.requestFocus()
                focusDestination = false
            } else if (focusDestination && isWidePane && selectedMajorEntry != null) {
                wideDetailFocus.requestFocus()
                focusDestination = false
            } else if (isWidePane) focusDestination = false
        }

        val activeMajor = selectedMajorEntry
        val activePdfUrl = activeMajor?.let { entry ->
            sourceById[entry.major.sourceId]?.let { src ->
                buildOfficialPdfPageUrl(src, entry.major.startPdfPage)
            }
        }

        CampusSearchDock(
            motion = searchMotion,
            enabled = pageActive && (isWidePane || (activeMajor == null && (selectedCollege == null || query.isNotBlank()))),
            onCancel = { updateQuery("") },
            modifier = Modifier.fillMaxSize(),
            field = { fieldModifier ->
                if (pageActive && (isWidePane || (activeMajor == null && (selectedCollege == null || query.isNotBlank())))) GlassOutlinedTextField(
                    value = query,
                    onValueChange = ::updateQuery,
                    modifier = fieldModifier.testTag("curriculum_search_field"),
                    placeholder = { Text("跨年级搜索专业、代码或学院", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) { {
                        GlassIconButton(onClick = { updateQuery("") }) {
                            Icon(CampusIcons.Filled.Clear, contentDescription = "清除搜索")
                        }
                    } } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                )
            },
        ) {
        CampusScrollTitleHost(scrollTitle, Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = appScaffoldContainerColor(),
            snackbarHost = { GlassSnackbarHost(snackbarHostState) },
            topBar = {
                Box(Modifier.fillMaxWidth().clipToBounds().curriculumReturnFade(
                    key = selectedMajorId to selectedCollegeId,
                    enabled = pageActive && reducedMotion && !isWidePane,
                    fading = snapshotFrozen,
                    progress = { returnAlpha.value },
                )) {
                    if (back.showPreview && activeMajor == null) {
                        CampusBackPreview(Modifier.fillMaxWidth()) {
                            CampusTopAppBar(
                                title = { Text("公开培养方案", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                navigationIcon = {
                                    GlassIconButton(onClick = {}) {
                                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                                    }
                                },
                            )
                        }
                    }
                    Box(if (activeMajor != null) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().campusBackForeground(back, wide = false)) {
                    CampusTopAppBar(
                    modifier = if (!isWidePane && activeMajor != null) Modifier.campusScrollTitleToolbar(scrollTitle) else Modifier,
                    title = {
                        Box(
                            Modifier
                                .then(if (isWidePane) Modifier.widthIn(max = 188.dp) else Modifier)
                                .fillMaxWidth()
                                .then(if (pageActive && (isWidePane || activeMajor == null)) {
                                    Modifier.campusSearchSlot(searchMotion, expanded = true)
                                } else Modifier),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                        majorTransition.AnimatedContent(
                            transitionSpec = { (fadeIn(tween(150)) togetherWith fadeOut(tween(150))).using(null) },
                        ) { scene ->
                            val label = if (!isWidePane && scene.entry != null) scene.entry.major.majorName else if (!isWidePane && selectedCollege != null && query.isBlank()) "${selectedCohort?.label.orEmpty()} · ${selectedCollege.collegeName}" else "公开培养方案"
                            val searchTitleActive = pageActive && scene == majorScene &&
                                (isWidePane || (scene.entry == null && (selectedCollege == null || query.isNotBlank())))
                            if (label == "公开培养方案" && !majorTransition.isRunning) {
                                Text(label, modifier = Modifier.then(if (isWidePane || scene.entry == null) Modifier.campusSearchTitle(searchMotion, active = searchTitleActive) else Modifier).campusTitleFocus(pageActive && initialTitleFocus), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else {
                                val scrollTitleActive = !isWidePane && scene.entry != null &&
                                    scene == majorScene && !majorTransition.isRunning && pageActive
                                Box(
                                    Modifier.fillMaxWidth()
                                        .then(if (scrollTitleActive) Modifier.campusScrollTitleBar(scrollTitle) else Modifier),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        label,
                                        onTextLayout = if (scrollTitleActive) scrollTitle::onTargetTextLayout else { _ -> },
                                        modifier = Modifier
                                            .then(if (isWidePane || scene.entry == null) Modifier.campusSearchTitle(searchMotion, active = searchTitleActive) else Modifier)
                                            .then(if (scrollTitleActive) Modifier.campusScrollRestingBarTitle(scrollTitle) else Modifier)
                                            .then(when {
                                                scene != majorScene -> Modifier.clearAndSetSemantics { }
                                                scene.entry != null && !isWidePane -> Modifier.campusTitleFocus(pageActive)
                                                label != "公开培养方案" -> Modifier.focusRequester(titleFocus).focusable()
                                                else -> Modifier
                                            }),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        }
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
                                } else {
                                    clearPendingDetail()
                                    onBack()
                                }
                            },
                        ) {
                            Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        if (activePdfUrl != null) {
                            CampusTextButton(
                                onClick = { openCurriculumUrl(activePdfUrl) },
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
                        searchMotion = searchMotion,
                        wide = true,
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
                            clearPendingDetail()
                            selectedCohortId = cohortId
                            selectedCollegeId = null
                        },
                        onCollegeSelect = { cid -> clearPendingDetail(); selectedCollegeId = cid },
                        onMajorSelect = { entry ->
                            focus.clearFocus()
                            chooseMajor(entry)
                        },
                        onRetryShard = { shardAttempt++ },
                        onRetrySearch = { searchAttempt++ },
                        onOpenExternalUrl = openCurriculumUrl,
                        modifier = Modifier.width(260.dp).fillMaxHeight(),
                    )
                    HorizontalDivider(Modifier.fillMaxHeight().width(1.dp))
                    Box(Modifier.weight(1f).fillMaxHeight().focusRequester(wideDetailFocus).curriculumReturnFade(
                        key = activeMajor?.let(::detailStateKey),
                        enabled = pageActive,
                        fading = snapshotFrozen,
                        progress = { returnAlpha.value },
                    )) {
                        if (activeMajor == null && currentTarget != null && progress != null) {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                                item(key = "target_progress") { targetCard() }
                            }
                        } else if (activeMajor == null) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "请在左侧选择年级、学院及专业，查看全量课程明细、学期计划与毕业学分方案。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Box(Modifier.fillMaxSize().campusScrollTitleViewport(scrollTitle)) {
                                detailContent(activeMajor, scrollTitle, pageActive)
                            }
                            Box(
                                Modifier.fillMaxWidth().height(56.dp).campusScrollTitleBar(scrollTitle),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    activeMajor.major.majorName,
                                    onTextLayout = if (pageActive) scrollTitle::onTargetTextLayout else { _ -> },
                                    modifier = Modifier.campusScrollRestingBarTitle(scrollTitle, showAtStart = false),
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            CampusScrollTitleScrollArea(scrollTitle, Modifier.fillMaxWidth())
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
                    if (back.showPreview && activeMajor == null) {
                        CampusBackPreview(Modifier.fillMaxSize()) {
                            CurriculumMasterPane(
                                searchMotion = searchMotion, wide = false,
                                index = index, selectedCohort = selectedCohort, selectedCollege = null,
                                shardState = shardState, query = query, searchState = searchState, selectedMajorId = null,
                                onCohortSelect = {}, onCollegeSelect = {}, onMajorSelect = {},
                                onRetryShard = {}, onRetrySearch = {}, onOpenExternalUrl = {},
                                listState = rememberLazyListState(masterListState.firstVisibleItemIndex, masterListState.firstVisibleItemScrollOffset),
                                collegeListState = collegeListState, returnFocus = returnFocus, focusEnabled = false,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Box(if (activeMajor != null) Modifier.fillMaxSize() else Modifier.fillMaxSize().campusBackForeground(back, wide = false)) {
                      majorTransition.AnimatedContent(
                          transitionSpec = {
                              when {
                                  reducedMotion -> (fadeIn(tween(150)) togetherWith fadeOut(tween(150))).using(null)
                                  targetState.entry != null && initialState.entry == null ->
                                      (campusSlideEnterTransition(slideSign) togetherWith campusSlideExitTransition(slideSign)).using(null)
                                  targetState.entry == null && initialState.entry != null ->
                                      (campusSlidePopEnterTransition(slideSign) togetherWith campusSlidePopExitTransition(slideSign)).using(null)
                                  else -> (fadeIn(tween(150)) togetherWith fadeOut(tween(150))).using(null)
                              }
                          },
                      ) { scene ->
                        val body: @Composable () -> Unit = { when {
                            scene.entry != null -> Box(Modifier.fillMaxSize().background(appScaffoldContainerColor())) {
                                detailContent(scene.entry, scrollTitle, pageActive && scene == majorScene && !majorTransition.isRunning)
                            }
                            selectedCollege != null && selectedCohort != null && query.isBlank() -> CollegeMajorsStepView(
                                cohort = selectedCohort, college = selectedCollege, shardState = shardState,
                                selectedMajorId = null, disclaimer = index.disclaimer,
                                onMajorSelect = { chooseMajor(it) }, onRetryShard = { shardAttempt++ },
                                listState = collegeListState, returnFocus = returnFocus,
                                focusEnabled = pageActive && scene == majorScene, modifier = Modifier.fillMaxSize(),
                            )
                            else -> CurriculumMasterPane(
                                searchMotion = searchMotion, wide = false,
                                index = index, selectedCohort = selectedCohort, selectedCollege = selectedCollege,
                                shardState = shardState, query = query, searchState = searchState, selectedMajorId = null,
                                onCohortSelect = { clearPendingDetail(); selectedCohortId = it; selectedCollegeId = null },
                                onCollegeSelect = { clearPendingDetail(); if (snapshotFrozen) discardSnapshot(); if (it != null) initialTitleFocus = false; focusDestination = it != null; selectedCollegeId = it },
                                onMajorSelect = { focus.clearFocus(); chooseMajor(it) },
                                onRetryShard = { shardAttempt++ }, onRetrySearch = { searchAttempt++ },
                                onOpenExternalUrl = openCurriculumUrl,
                                listState = masterListState, collegeListState = collegeListState,
                                returnFocus = returnFocus, focusEnabled = pageActive && scene == majorScene, modifier = Modifier.fillMaxSize(),
                                progressCard = if (currentTarget != null && query.isBlank() && selectedCollege == null && progress != null) targetCard else null,
                            )
                        } }
                        if (scene != majorScene) {
                            CompositionLocalProvider(LocalPluginPageActive provides false) {
                                CampusBackPreview(Modifier.fillMaxSize()) { body() }
                            }
                        } else body()
                      }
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

@Composable
private fun CurriculumMasterPane(
    searchMotion: CampusSearchMotion,
    wide: Boolean,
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
    onRetryShard: () -> Unit,
    onRetrySearch: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    listState: LazyListState,
    collegeListState: LazyListState,
    returnFocus: CampusBackFocus,
    focusEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    progressCard: (@Composable () -> Unit)? = null,
) {
    val reduced = rememberCampusReducedMotion()
    val searching = query.isNotBlank()
    val activeListState = if (searching || selectedCollege == null) listState else collegeListState
    val results = (searchState as? CurriculumSearchState.Results)?.items.orEmpty()
    val structure = remember(searching, selectedCollege, shardState, results) {
        listOf(searching, selectedCollege?.collegeId, shardState, results.map { it.major.majorId })
    }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().campusCollapsibleSearchSlot(searchMotion)) {
            Box(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 16.dp, vertical = 6.dp).then(
                if (focusEnabled) Modifier.campusSearchSlot(searchMotion) else Modifier
            ))
        }
        if (!searching && selectedCohort != null) {
            val cohortRowState = rememberLazyListState()
            val selectedCohortIndex = index.cohorts.indexOfFirst { it.cohort == selectedCohort.cohort }
            LaunchedEffect(selectedCohortIndex) {
                if (selectedCohortIndex >= 0) {
                    cohortRowState.animateScrollToItem(selectedCohortIndex)
                }
            }
            LazyRow(
                state = cohortRowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScrollEdgeFade(cohortRowState)
                    .testTag("curriculum_cohort_row"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = index.cohorts,
                    key = { it.cohort },
                    contentType = { "cohort_chip" },
                ) { cohort ->
                    CampusFilterChip(
                        selected = cohort.cohort == selectedCohort.cohort,
                        onClick = {
                            onCohortSelect(cohort.cohort)
                            listState.requestScrollToItem(0)
                        },
                        label = {
                            Text(
                                text = cohort.label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            if (selectedCollege != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CampusOutlinedButton(onClick = { onCollegeSelect(null) }) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("全部学院")
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(selectedCollege.collegeName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().campusReducedReflowFade(structure, resetKey = listOf(wide, focusEnabled)),
            state = activeListState, contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (progressCard != null) item(key = "target_progress", contentType = "target_progress") { progressCard() }
            if (searching) {
                when (searchState) {
                    CurriculumSearchState.Idle, CurriculumSearchState.Searching -> item(key = "search_loading", contentType = "state") {
                        val showSkeleton = rememberDelayedLoading(loading = true, delayMillis = 180L, minDisplayMillis = 500L)
                        if (showSkeleton) {
                            CampusSkeletonCardList(
                                itemCount = 3,
                                modifier = Modifier.padding(vertical = 4.dp),
                                contentDescription = "正在搜索培养方案",
                            )
                        } else {
                            Spacer(Modifier.height(120.dp))
                        }
                    }
                    CurriculumSearchState.Failed -> item(key = "search_failed", contentType = "state") {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("搜索培养方案失败")
                            CampusOutlinedButton(onClick = onRetrySearch) { Text("重试") }
                        }
                    }
                    is CurriculumSearchState.Results -> {
                        item(key = "search_summary", contentType = "note") {
                            Text(if (results.isEmpty()) "未找到匹配的专业，请尝试专业简称、专业代码或学院名" else "跨年级匹配 ${results.size} 条结果", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                        items(results, key = { it.major.majorId }, contentType = { "major_card" }) { item ->
                            MajorSummaryCard(item, item.major.majorId == selectedMajorId, true, { onMajorSelect(item) }, returnFocus, focusEnabled,
                                modifier = if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(150, delayMillis = 135), placementSpec = tween(300, easing = FastOutSlowInEasing), fadeOutSpec = tween(90)))
                        }
                    }
                }
            } else if (selectedCollege != null && selectedCohort != null) {
                when (shardState) {
                    CurriculumShardState.Idle, CurriculumShardState.Loading -> item(key = "college_loading", contentType = "state") {
                        CampusSkeletonCardList(
                            itemCount = 4,
                            modifier = Modifier.padding(vertical = 4.dp),
                            contentDescription = "正在读取培养方案",
                        )
                    }
                    CurriculumShardState.Failed -> item(key = "college_failed", contentType = "state") {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("读取 ${selectedCollege.collegeName} 培养方案失败")
                            CampusOutlinedButton(onClick = onRetryShard) { Text("重试") }
                        }
                    }
                    is CurriculumShardState.Ready -> {
                        item(key = "disclaimer_${selectedCollege.collegeId}", contentType = "note") {
                            Text("${selectedCohort.label} · ${selectedCollege.collegeName}（${index.disclaimer}）", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                        items(shardState.shard.majors, key = { it.majorId }, contentType = { "major_card" }) { major ->
                            val entry = CurriculumMajorEntry(selectedCohort.cohort, selectedCohort.label, selectedCollege.collegeId, selectedCollege.collegeName, major)
                            MajorSummaryCard(entry, major.majorId == selectedMajorId, false, { onMajorSelect(entry) }, returnFocus, focusEnabled,
                                modifier = if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(150, delayMillis = 135), placementSpec = tween(300, easing = FastOutSlowInEasing), fadeOutSpec = tween(90)))
                        }
                    }
                }
            } else if (selectedCohort != null) {
                item(key = "coverage_${selectedCohort.cohort}", contentType = "note") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${selectedCohort.label}覆盖说明", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                            Text(selectedCohort.coverageNote, style = MaterialTheme.typography.bodySmall)
                            Text(index.disclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                items(selectedCohort.colleges, key = { "${selectedCohort.cohort}_${it.collegeId}" }, contentType = { "college_card" }) { college ->
                    val statusHint = if (college.needsReviewCount > 0) "${college.majorCount} 个专业/方向（其中 ${college.needsReviewCount} 项含待核对备注）" else "${college.majorCount} 个专业/方向 · 全部已核对"
                    GlassCard(modifier = Modifier.fillMaxWidth().campusBackFocus(returnFocus, "college:${college.collegeId}", focusEnabled).testTag("curriculum_college_${college.collegeId}"), onClick = { onCollegeSelect(college.collegeId) }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(college.collegeName, style = MaterialTheme.typography.titleMedium)
                                Text(statusHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(CampusIcons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(selectedCohort.externalLinks, key = { "ext_${selectedCohort.cohort}_${it.collegeId}" }, contentType = { "external_link_card" }) { ext ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(ext.collegeName, style = MaterialTheme.typography.titleSmall)
                            if (!ext.note.isNullOrBlank()) Text(ext.note, style = MaterialTheme.typography.bodySmall)
                            if (isAllowedUpcHttpsUrl(ext.officialUrl)) CampusOutlinedButton(onClick = { onOpenExternalUrl(ext.officialUrl) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(CampusIcons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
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
        -> Box(modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            CampusSkeletonCardList(
                itemCount = 4,
                contentDescription = "正在读取 ${college.collegeName} 培养方案",
            )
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
    modifier: Modifier = Modifier,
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
        modifier = modifier.fillMaxWidth().campusBackFocus(returnFocus, "major:${major.majorId}", focusEnabled).testTag("curriculum_major_${major.majorId}"),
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
                CampusIcons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val ListPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp)

private fun openUpcCurriculumUrl(
    context: Context,
    rawUrl: String,
    onFeedback: ((String) -> Unit)? = null,
) {
    if (!isAllowedUpcHttpsUrl(rawUrl)) {
        val msg = "仅支持打开校园网 HTTPS 官方文档链接"
        if (onFeedback != null) onFeedback(msg)
        else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).addCategory(Intent.CATEGORY_BROWSABLE),
        )
    } catch (_: ActivityNotFoundException) {
        val msg = "没有找到可打开链接或 PDF 的应用"
        if (onFeedback != null) onFeedback(msg)
        else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
}

internal suspend fun isCurrentTargetRequest(
    targets: Flow<CurriculumTarget?>,
    requested: CurriculumTarget,
    generation: Int,
    currentGeneration: () -> Int,
): Boolean = targets.first() == requested && generation == currentGeneration()
