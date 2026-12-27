package com.upcpocket.app.directory

import com.upcpocket.app.ui.icons.CampusIcons
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import com.upcpocket.app.ui.components.campusReducedReflowFade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.upcpocket.app.ui.components.CampusSearchDock
import com.upcpocket.app.ui.components.campusCollapsibleSearchSlot
import com.upcpocket.app.ui.components.rememberCampusSearchMotion
import com.upcpocket.app.ui.components.campusSearchSlot
import com.upcpocket.app.ui.components.campusSearchTitle
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.campusSlideEnterTransition
import com.upcpocket.app.ui.components.campusSlideExitTransition
import com.upcpocket.app.ui.components.campusSlidePopEnterTransition
import com.upcpocket.app.ui.components.campusSlidePopExitTransition
import com.upcpocket.app.ui.components.rememberCampusStepTransition
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.components.rememberCampusBackFocus
import com.upcpocket.app.ui.components.rememberCampusBackTransition
import com.upcpocket.app.ui.components.track
import com.upcpocket.app.ui.components.CampusReducedCrossfade
import com.upcpocket.app.ui.components.CampusSkeletonCardList
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import kotlinx.coroutines.launch
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField

private const val HOME = "home"
private const val COLLEGES = "colleges"
private const val UNIT_PREFIX = "unit/"
private const val OFFICE_PREFIX = "office/"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DirectoryScreen(
    data: DirectoryData,
    initialCampus: DirectoryCampus?,
    onBack: () -> Unit,
    onOpenMap: ((DirectoryMapTarget) -> Unit)?,
    facultyRepository: FacultyRepository? = null,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    var pages by rememberSaveable { mutableStateOf(arrayListOf(HOME)) }
    var homeTabIndex by rememberSaveable { mutableStateOf(0) }
    var campusName by rememberSaveable { mutableStateOf(initialCampus?.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var facultyQuery by rememberSaveable { mutableStateOf("") }
    val searchMotion = rememberCampusSearchMotion()
    val wideFaculty = LocalConfiguration.current.screenWidthDp >= 600 && LocalDensity.current.fontScale <= 1.25f
    val campus = DirectoryCampus.entries.firstOrNull { it.name == campusName }
    val page = pages.last()
    val currentPage = rememberUpdatedState(page)
    val pageActive = LocalPluginPageActive.current
    val currentActive = rememberUpdatedState(pageActive)
    val facultyStateHolder = rememberSaveableStateHolder()
    val stateHolder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val imeVisible = WindowInsets.isImeVisible
    val reducedMotion = rememberCampusReducedMotion()
    val slideSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val back = rememberCampusBackTransition(page, enabled = pageActive && pages.size > 1)
    val backFocus = rememberCampusBackFocus()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val showFeedback: (String) -> Unit = remember(snackbarHostState, snackbarScope) {
        { message ->
            snackbarScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            }
        }
    }
    var hostEntryFocus by remember { mutableStateOf(true) }
    val previous = pages.getOrNull(pages.lastIndex - 1)
    // The previous page remains a read-only preview even when navigating back.
    val canSeekBack = previous != null
    var layoutSize by remember { mutableStateOf(IntSize.Zero) }
    val transition = key(layoutSize) {
        rememberCampusStepTransition(page, previous, back, canSeekBack, !reducedMotion)
    }
    var pendingMapOffice by rememberSaveable { mutableStateOf<String?>(null) }
    var mapWasInactive by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pageActive, page, pendingMapOffice, mapWasInactive) {
        val officeId = pendingMapOffice ?: return@LaunchedEffect
        if (!pageActive) {
            mapWasInactive = true
        } else if (mapWasInactive) {
            if (page == OFFICE_PREFIX + officeId) backFocus.request("map/$officeId")
            pendingMapOffice = null
            mapWasInactive = false
        }
    }
    val scrollStates = remember { mutableMapOf<String, LazyListState>() }
    var scrollSnapshots by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val homeTabInput = rememberCampusTabInput()
    val homePaneMotion = rememberCampusTabPaneMotion(homeTabIndex, homeTabInput)

    fun openPage(fromPage: String, route: String) {
        if (!pageActive || pages.last() != fromPage || route in pages) return
        back.interrupt()
        hostEntryFocus = false
        scrollStates[fromPage]?.let { state ->
            scrollSnapshots = ArrayList(scrollSnapshots.filterNot { it.startsWith("$fromPage|") } +
                "$fromPage|${state.firstVisibleItemIndex}|${state.firstVisibleItemScrollOffset}")
        }
        focus.clearFocus()
        backFocus.request("title/$route")
        pages = ArrayList(pages + route)
    }

    fun goBack() {
        if (!pageActive) return
        if (pages.size == 1) {
            onBack()
        } else {
            hostEntryFocus = false
            val source = pages[pages.lastIndex - 1]
            val leaving = pages.last()
            focus.clearFocus(force = true)
            backFocus.request("$source/$leaving")
            scrollStates.remove(leaving)
            scrollSnapshots = ArrayList(scrollSnapshots.filterNot { it.startsWith("$leaving|") })
            stateHolder.removeState(leaving)
            pages = ArrayList(pages.dropLast(1))
        }
    }

    PredictiveBackHandler(enabled = back.enabled && pages.size > 1) { events ->
        back.track(events, progress = { it.progress }, edge = {
            when (it.swipeEdge) {
                BackEventCompat.EDGE_LEFT -> 1
                BackEventCompat.EDGE_RIGHT -> -1
                else -> 0
            }
        }, onCommit = { _ -> goBack() })
    }

    Box(modifier = Modifier.onSizeChanged { size ->
        if (layoutSize != IntSize.Zero && layoutSize != size) back.interrupt()
        layoutSize = size
    }) {
            CampusSearchDock(
                motion = searchMotion,
                enabled = pageActive && page == HOME,
                onCancel = { if (homeTabIndex == 1) facultyQuery = "" else query = "" },
                field = { fieldModifier ->
                    val isFaculty = homeTabIndex == 1 && facultyRepository != null
                    val value = if (isFaculty) facultyQuery else query
                    GlassOutlinedTextField(
                        value = value,
                        onValueChange = { if (isFaculty) facultyQuery = it else query = it },
                        modifier = fieldModifier.testTag(if (isFaculty) "faculty_search_field" else "directory_search_field"),
                        placeholder = {
                            Text(
                                text = if (isFaculty) "搜索教师姓名、拼音/首字母或院系" else "搜索单位、事项、楼栋或电话",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                        trailingIcon = if (value.isNotEmpty()) {{
                            GlassIconButton(onClick = { if (isFaculty) facultyQuery = "" else query = "" }) {
                                Icon(CampusIcons.Filled.Clear, contentDescription = "清除搜索")
                            }
                        }} else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    )
                },
            ) {
            DirectoryScaffold(
                snackbarHostState = snackbarHostState,
                onBack = {
                    when {
                        !pageActive -> Unit
                        pages.size == 1 -> onBack()
                        !imeVisible && back.showPreview -> back.press { _ -> goBack() }
                        else -> { back.interrupt(); goBack() }
                    }
                },
                title = {
                    Box(Modifier.fillMaxWidth()) {
                    if (page == HOME) {
                        Box(Modifier.fillMaxWidth().then(
                            if (homeTabIndex == 1 && wideFaculty) Modifier.padding(start = 248.dp) else Modifier,
                        ).height(56.dp).campusSearchSlot(searchMotion, expanded = true))
                    }
                    val titleContent: @Composable (String) -> Unit = { route ->
                        val destination = remember(data, route) { data.destination(route) }
                        val useInitialTitleFocus = route == currentPage.value && hostEntryFocus && route == HOME
                        DirectoryTitle(
                            destination.title,
                            (if (route == HOME) Modifier.campusSearchTitle(searchMotion, active = currentActive.value && route == currentPage.value) else Modifier).then(
                                if (useInitialTitleFocus) Modifier
                                else if (route == currentPage.value) Modifier.campusBackFocus(backFocus, "title/$route", enabled = currentActive.value).focusable()
                                else Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {}
                            ),
                            requestTitleFocus = useInitialTitleFocus && currentActive.value,
                        )
                    }
                    if (reducedMotion) {
                        CampusReducedCrossfade(page, content = titleContent)
                    } else {
                        transition.AnimatedContent(transitionSpec = { directoryFade() using null }) { route ->
                            titleContent(route)
                        }
                    }
                    }
                },
            ) { modifier ->
                val renderPage: @Composable (String, Boolean) -> Unit = { route, preview ->
                    val destination = remember(data, route) { data.destination(route) }
                    val office = destination.office
                    val unit = destination.unit
                    val baseModifier = if (route == currentPage.value && !preview) Modifier.fillMaxSize() else DirectoryExitingPage
                    val shellModifier = baseModifier.background(com.upcpocket.app.ui.theme.appScaffoldContainerColor())
                    val body: @Composable () -> Unit = {
                        val saved = scrollSnapshots.firstOrNull { it.startsWith("$route|") }?.split('|')
                        val listState = rememberLazyListState(
                            saved?.getOrNull(1)?.toIntOrNull() ?: 0,
                            saved?.getOrNull(2)?.toIntOrNull() ?: 0,
                        )
                        SideEffect { if (!preview && route in pages) scrollStates[route] = listState }
                        val contentModifier = Modifier.fillMaxSize()
                        Box(shellModifier) {
                            when {
                                route == HOME -> Column(contentModifier) {
                                    if (facultyRepository != null) {
                                        CampusSegmentedTabs(
                                            tabs = listOf("办公单位", "教师名录"),
                                            selectedIndex = homeTabIndex,
                                            onSelect = { homeTabIndex = it },
                                            tabStyle = true,
                                            input = homeTabInput,
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                        )
                                    }
                                    val paneModifier = Modifier.weight(1f).fillMaxWidth()
                                    Box(
                                        if (preview) paneModifier else paneModifier
                                            .campusTabViewport(homePaneMotion, retentionKey = data.takeIf { route == currentPage.value })
                                            .campusTabPane(homePaneMotion),
                                    ) {
                                        if (!preview && route == currentPage.value && homeTabIndex == 1 && facultyRepository != null) {
                                            facultyStateHolder.SaveableStateProvider("faculty") {
                                                FacultyDirectoryPane(
                                                    repository = facultyRepository,
                                                    searchQuery = facultyQuery,
                                                    onSearchQueryChange = { facultyQuery = it },
                                                    searchMotion = searchMotion,
                                                    active = currentActive.value,
                                                    onFeedback = showFeedback,
                                                    onOpenCourseEval = onOpenCourseEval,
                                                    modifier = if (currentActive.value) Modifier.fillMaxSize() else DirectoryInactivePane,
                                                )
                                            }
                                        } else if (homeTabIndex != 1 || facultyRepository == null) {
                                            DirectoryHome(
                                                data = data,
                                                searchMotion = searchMotion,
                                                query = query,
                                                onQueryChange = { query = it },
                                                campus = campus,
                                                onCampusChange = { campusName = it?.name },
                                                onColleges = { openPage(route, COLLEGES) },
                                                onUnit = { openPage(route, UNIT_PREFIX + it) },
                                                onOffice = { openPage(route, OFFICE_PREFIX + it) },
                                                modifier = Modifier.fillMaxSize().imePadding(),
                                                listState = listState, backFocus = backFocus, route = route, preview = preview || route != currentPage.value || !currentActive.value,
                                            )
                                        }
                                    }
                                }

                                route == COLLEGES -> DirectoryUnits(
                                    units = remember(data, campus) { data.units(campus, colleges = true) },
                                    onUnit = { openPage(route, UNIT_PREFIX + it) },
                                    modifier = contentModifier, listState = listState, backFocus = backFocus, route = route, preview = preview || route != currentPage.value || !currentActive.value,
                                )

                                office != null -> DirectoryOfficeDetails(
                                    office, unit?.name, onOpenMap, contentModifier,
                                    backFocus = backFocus, active = currentActive.value && route == currentPage.value && !preview,
                                    onMapRequested = {
                                        pendingMapOffice = office.id
                                        mapWasInactive = false
                                    },
                                    onFeedback = showFeedback,
                                )

                                unit != null -> DirectoryUnitDetails(
                                    unit = unit,
                                    offices = remember(data, unit.id, campus) { data.offices(unit.id, campus) },
                                    onOffice = { openPage(route, OFFICE_PREFIX + it) },
                                    modifier = contentModifier, listState = listState, backFocus = backFocus, route = route, preview = preview || route != currentPage.value || !currentActive.value,
                                )
                            }
                        }
                    }
                    stateHolder.SaveableStateProvider(route) { body() }
                }
                val pageContent: @Composable (String) -> Unit = { route -> renderPage(route, false) }
                Box(modifier.clipToBounds()) {
                    val foreground = Modifier.fillMaxSize()
                    if (reducedMotion) {
                        CampusReducedCrossfade(page, modifier = foreground, content = pageContent)
                    } else {
                        transition.AnimatedContent(
                            modifier = foreground,
                            transitionSpec = {
                                val pop = directoryRouteDepth(targetState) < directoryRouteDepth(initialState)
                                val transform = if (pop) {
                                    campusSlidePopEnterTransition(slideSign) togetherWith campusSlidePopExitTransition(slideSign)
                                } else {
                                    campusSlideEnterTransition(slideSign) togetherWith campusSlideExitTransition(slideSign)
                                }
                                transform using null
                            },
                        ) { route ->
                            renderPage(route, canSeekBack && back.showPreview && route == previous)
                        }
                    }
                }
            }
            }
    }
}

private fun directoryRouteDepth(route: String): Int = when {
    route == HOME -> 0
    route == COLLEGES -> 1
    route.startsWith(UNIT_PREFIX) -> 2
    route.startsWith(OFFICE_PREFIX) -> 3
    else -> 1
}

private fun directoryFade() = fadeIn(tween(150)) togetherWith fadeOut(tween(150))

private val DirectoryInactivePane = Modifier.fillMaxSize().focusProperties { canFocus = false }
    .onPreviewKeyEvent { true }.clearAndSetSemantics {}.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }

private val DirectoryExitingPage = Modifier.fillMaxSize().focusProperties { canFocus = false }
    .clearAndSetSemantics {}.pointerInput(Unit) {
    // AnimatedContent still draws the outgoing page briefly. Its controls should no longer receive taps.
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

private data class DirectoryDestination(val title: String, val unit: DirectoryUnit?, val office: DirectoryOffice?)

private fun DirectoryData.destination(route: String): DirectoryDestination {
    val office = if (route.startsWith(OFFICE_PREFIX)) {
        offices.firstOrNull { it.id == route.removePrefix(OFFICE_PREFIX) }
    } else {
        null
    }
    val unitId = office?.unitId ?: route.removePrefix(UNIT_PREFIX)
    val unit = if (office != null || route.startsWith(UNIT_PREFIX)) {
        units.firstOrNull { it.id == unitId }
    } else {
        null
    }
    val title = when {
        office != null && office.name != unit?.name -> office.name
        unit != null -> unit.name
        route == COLLEGES -> "学院"
        else -> "校园通讯录"
    }
    return DirectoryDestination(title, unit, office)
}

@Composable
internal fun DirectoryLoadingScreen(onBack: () -> Unit, onRetry: (() -> Unit)? = null) {
    val active = LocalPluginPageActive.current
    DirectoryScaffold(onBack, title = { DirectoryTitle("校园通讯录", requestTitleFocus = active) }) { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            if (onRetry == null) {
                CampusSkeletonCardList(
                    itemCount = 5,
                    showIconPlaceholder = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    contentDescription = "正在加载通讯录",
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("通讯录加载失败")
                    CampusTextButton(onClick = onRetry) { Text("重试") }
                }
            }
        }
    }
}

@Composable
private fun DirectoryScaffold(
    onBack: () -> Unit,
    title: @Composable () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        snackbarHost = {
            if (snackbarHostState != null) GlassSnackbarHost(snackbarHostState)
        },
        topBar = {
            CampusTopAppBar(
                title = title,
                modifier = Modifier.fillMaxWidth(),
                navigationIcon = {
                    GlassIconButton(onClick = onBack) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        content(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding))
    }
}

@Composable
private fun DirectoryTitle(title: String, modifier: Modifier = Modifier, requestTitleFocus: Boolean = false) {
    val titleModifier = if (requestTitleFocus) modifier.campusTitleFocus() else modifier
    Text(title, titleModifier, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectoryHome(
    data: DirectoryData,
    searchMotion: com.upcpocket.app.ui.components.CampusSearchMotion,
    query: String,
    onQueryChange: (String) -> Unit,
    campus: DirectoryCampus?,
    onCampusChange: (DirectoryCampus?) -> Unit,
    onColleges: () -> Unit,
    onUnit: (String) -> Unit,
    onOffice: (String) -> Unit,
    modifier: Modifier,
    listState: LazyListState, backFocus: CampusBackFocus, route: String, preview: Boolean,
) {
    val focus = LocalFocusManager.current
    val browsing = query.isBlank()
    val units = remember(data, campus) { data.units(campus, colleges = false) }
    val colleges = remember(data, campus) { data.units(campus, colleges = true) }
    val results = remember(data, query, campus) {
        if (browsing) emptyList() else data.search(query, campus)
    }

    var lastQuery by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (lastQuery != query) {
            lastQuery = query
            if (!preview) listState.requestScrollToItem(0)
        }
    }
    val reduced = rememberCampusReducedMotion()
    val visibleKeys = if (reduced) {
        remember(browsing, units, results) {
            if (browsing) {
                units.map { UNIT_PREFIX + it.id }
            } else {
                results.map {
                    it.office?.let { office -> OFFICE_PREFIX + office.id } ?: UNIT_PREFIX + it.unit.id
                }
            }
        }
    } else {
        emptyList()
    }
    val reflow = if (reduced) Modifier.campusReducedReflowFade(visibleKeys, campus) else Modifier

    Column(modifier) {
        Box(Modifier.fillMaxWidth().campusCollapsibleSearchSlot(searchMotion)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(56.dp)
                .then(if (!preview) Modifier.campusSearchSlot(searchMotion) else Modifier))
        }
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val filters = remember { listOf(null) + DirectoryCampus.entries }
            filters.forEach { filter ->
                CampusFilterChip(
                    selected = campus == filter,
                    onClick = {
                        onCampusChange(filter)
                        listState.requestScrollToItem(0)
                    },
                    label = { Text(filter?.label ?: "全部") },
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).then(reflow).testTag("directory_home_list"),
            state = listState,
            contentPadding = DirectoryListPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (browsing) {
                if (colleges.isNotEmpty()) {
                    item(COLLEGES, contentType = "colleges") { DirectoryRow("学院", onClick = onColleges, sourceId = "$route/$COLLEGES", active = !preview, modifier = Modifier.campusBackFocus(backFocus, "$route/$COLLEGES", !preview)) }
                }
                items(units, key = { UNIT_PREFIX + it.id }, contentType = { "unit_row" }) { unit ->
                    DirectoryRow(unit.name, onClick = { onUnit(unit.id) }, sourceId = "$route/$UNIT_PREFIX${unit.id}", active = !preview, modifier = (if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(150, delayMillis = 150), placementSpec = tween(300, easing = FastOutSlowInEasing), fadeOutSpec = tween(90))).campusBackFocus(backFocus, "$route/$UNIT_PREFIX${unit.id}", !preview))
                }
            } else if (results.isEmpty()) {
                item("empty", contentType = "empty") {
                    Text("没有找到相关结果", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(
                    results,
                    key = { result ->
                        result.office?.let { OFFICE_PREFIX + it.id } ?: (UNIT_PREFIX + result.unit.id)
                    },
                    contentType = { result -> if (result.office == null) "unit_row" else "office_row" },
                ) { result ->
                    val office = result.office
                    if (office == null) {
                        DirectoryRow(result.unit.name, onClick = { onUnit(result.unit.id) }, sourceId = "$route/$UNIT_PREFIX${result.unit.id}", active = !preview, modifier = (if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(150, delayMillis = 150), placementSpec = tween(300, easing = FastOutSlowInEasing), fadeOutSpec = tween(90))).campusBackFocus(backFocus, "$route/$UNIT_PREFIX${result.unit.id}", !preview))
                    } else {
                        val parentName = result.unit.name.takeUnless { it == office.name }.orEmpty()
                        val subtitle = listOf(parentName, officeLocation(office))
                            .filter(String::isNotBlank).joinToString(" · ")
                        DirectoryRow(office.name, subtitle, onClick = { onOffice(office.id) }, sourceId = "$route/$OFFICE_PREFIX${office.id}", active = !preview, modifier = (if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(150, delayMillis = 150), placementSpec = tween(300, easing = FastOutSlowInEasing), fadeOutSpec = tween(90))).campusBackFocus(backFocus, "$route/$OFFICE_PREFIX${office.id}", !preview))
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryUnits(units: List<DirectoryUnit>, onUnit: (String) -> Unit, modifier: Modifier, listState: LazyListState, backFocus: CampusBackFocus, route: String, preview: Boolean) {
    LazyColumn(modifier, state = listState, contentPadding = DirectoryListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(units, key = { it.id }, contentType = { "unit_row" }) { unit ->
            DirectoryRow(unit.name, onClick = { onUnit(unit.id) }, sourceId = "$route/$UNIT_PREFIX${unit.id}", active = !preview, modifier = Modifier.campusBackFocus(backFocus, "$route/$UNIT_PREFIX${unit.id}", !preview))
        }
    }
}

@Composable
private fun DirectoryUnitDetails(
    unit: DirectoryUnit,
    offices: List<DirectoryOffice>,
    onOffice: (String) -> Unit,
    modifier: Modifier,
    listState: LazyListState, backFocus: CampusBackFocus, route: String, preview: Boolean,
) {
    LazyColumn(modifier, state = listState, contentPadding = DirectoryListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (unit.introduction.isNotBlank()) {
            item("introduction", contentType = "introduction") {
                DirectoryInfoCard {
                    DirectoryHeading("单位介绍")
                    Text(unit.introduction, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (offices.isNotEmpty()) {
            item("windows", contentType = "heading") {
                DirectoryHeading("办事窗口", modifier = Modifier.padding(top = 4.dp))
            }
        }
        items(offices, key = { OFFICE_PREFIX + it.id }, contentType = { "office_row" }) { office ->
            DirectoryRow(office.name, officeLocation(office), onClick = { onOffice(office.id) }, sourceId = "$route/$OFFICE_PREFIX${office.id}", active = !preview, modifier = Modifier.campusBackFocus(backFocus, "$route/$OFFICE_PREFIX${office.id}", !preview))
        }
    }
}

@Composable
private fun DirectoryOfficeDetails(
    office: DirectoryOffice,
    unitName: String?,
    onOpenMap: ((DirectoryMapTarget) -> Unit)?,
    modifier: Modifier,
    backFocus: CampusBackFocus,
    active: Boolean,
    onMapRequested: () -> Unit,
    onFeedback: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val sources = remember(office.sources) { office.sources.mapNotNull(::officialSource).distinct() }
    val location = officeLocation(office)
    val mapTarget = office.mapTarget

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(DirectoryListPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (unitName != null && unitName != office.name) {
            Text(
                unitName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (office.duties.isNotBlank() || office.consultations.isNotEmpty()) {
            DirectoryInfoCard {
                if (office.duties.isNotBlank()) {
                    DirectoryHeading("职责")
                    Text(office.duties, style = MaterialTheme.typography.bodyMedium)
                }
                if (office.consultations.isNotEmpty()) {
                    DirectoryHeading("可咨询事务")
                    office.consultations.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        if (office.phones.isNotEmpty() || office.email.isNotBlank()) {
            DirectoryInfoCard {
                if (office.phones.isNotEmpty()) {
                    DirectoryHeading("联系电话")
                    office.phones.forEach { phone ->
                        val label = listOf(phone.label, phone.number).filter(String::isNotBlank).joinToString("  ")
                        val dialable = dialablePhone(phone.number)
                        if (dialable == null) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        } else {
                            CampusOutlinedButton(onClick = { dialPhone(context, phone.number, dialable, onFeedback) }) {
                                Text(label)
                            }
                        }
                    }
                }
                if (office.email.isNotBlank()) {
                    DirectoryHeading("电子邮箱")
                    Text(office.email, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (location.isNotBlank() || (mapTarget != null && onOpenMap != null)) {
            DirectoryInfoCard {
                DirectoryHeading(if (office.address.isBlank() && mapTarget == null) "校区" else "位置")
                if (location.isNotBlank()) Text(location, style = MaterialTheme.typography.bodyMedium)
                if (mapTarget != null && onOpenMap != null) {
                    CampusOutlinedButton(
                        onClick = { if (active) { onMapRequested(); onOpenMap(mapTarget) } },
                        modifier = Modifier.campusBackFocus(backFocus, "map/${office.id}", enabled = active),
                    ) { Text("在校园地图查看") }
                }
            }
        }
        if (sources.isNotEmpty()) {
            DirectoryInfoCard {
                DirectoryHeading("资料来源")
                sources.forEachIndexed { index, source ->
                    CampusTextButton(onClick = { openSource(context, source, onFeedback) }) {
                        Text(if (sources.size == 1) "查看官网来源" else "查看官网来源 ${index + 1}")
                    }
                }
                if (office.checkedOn.isNotBlank()) {
                    Text("核对日期 ${office.checkedOn}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun DirectoryHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun DirectoryInfoCard(content: @Composable () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun DirectoryRow(title: String, subtitle: String = "", onClick: () -> Unit, sourceId: String, active: Boolean, modifier: Modifier = Modifier) {
    GlassCard(modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                CampusIcons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val DirectoryListPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp)

private fun officeLocation(office: DirectoryOffice): String {
    val campus = office.campus?.label.orEmpty()
    val region = when {
        office.region.isBlank() -> campus
        campus.isBlank() || office.region.contains(campus) -> office.region
        else -> "$campus${office.region}"
    }
    return when {
        office.address.isBlank() -> region
        region.isBlank() || office.address.contains(region) -> office.address
        else -> "$region · ${office.address}"
    }
}

private val DialableNumber = Regex("\\+?[0-9]{4,15}")

private fun dialablePhone(number: String): String? = number.filterNot { it == '-' || it.isWhitespace() }
    .takeIf(DialableNumber::matches)

private fun dialPhone(
    context: Context,
    displayNumber: String,
    number: String,
    onFeedback: ((String) -> Unit)? = null,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    } catch (_: ActivityNotFoundException) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val message = if (clipboard == null) {
            "没有找到可用的拨号器"
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("联系电话", displayNumber))
            "已复制电话号码"
        }
        if (onFeedback != null) onFeedback(message)
        else Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}

private fun officialSource(value: String): Uri? = Uri.parse(value).takeIf { source ->
    val host = source.host
    source.scheme == "https" && source.userInfo == null &&
        (host == "upc.edu.cn" || host?.endsWith(".upc.edu.cn") == true)
}

private fun openSource(
    context: Context,
    source: Uri,
    onFeedback: ((String) -> Unit)? = null,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, source).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        val msg = "没有找到可用的浏览器"
        if (onFeedback != null) onFeedback(msg)
        else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
}
