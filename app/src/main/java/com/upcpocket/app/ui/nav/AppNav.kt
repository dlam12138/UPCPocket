/*
 * 悬浮胶囊 dock 的视觉/覆盖层结构移植自 ZZUPocket（3beuml/ZZUPocket），
 * AppNav.kt at commit dda318e9b37d8b65991a965e72fd4dd40b630a20。
 * Copyright (c) 2026 3beuml, MIT License；完整许可见 app/src/main/assets/third-party/zzupocket/LICENSE。
 * 本项目只保留首页、课表（或专注，含本机日程待办）、服务、专注四个一级入口，
 * 并补足 Pager、主题/无障碍与页面安全余量适配。
 */
package com.upcpocket.app.ui.nav

import com.upcpocket.app.ui.icons.CampusIcons
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.BackEventCompat
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.upcpocket.app.account.SchoolAccountScreen
import com.upcpocket.app.campusassistant.CampusAssistantConfigSection
import com.upcpocket.app.campusassistant.CampusAssistantPlugin
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.card.CARD_BALANCE_ROUTE
import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.data.prefs.TodoHostPlacement
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.curriculum.CurriculumPlugin
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.dining.DiningPlugin
import com.upcpocket.app.dining.LocalDiningPageBack
import com.upcpocket.app.directory.DirectoryPlugin
import com.upcpocket.app.focus.FOCUS_MAIN_ROUTE
import com.upcpocket.app.focus.FOCUS_STATS_ROUTE
import com.upcpocket.app.jwxt.JwxtPlugin
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginBottomNav
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginPageHost
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.power.POWER_ELECTRICITY_ROUTE
import com.upcpocket.app.power.POWER_GUZHENKOU_ROUTE
import com.upcpocket.app.power.POWER_TANGDAOWAN_ROUTE
import com.upcpocket.app.timetable.LocalTimetableDisplayPreference
import com.upcpocket.app.timetable.LocalTimetableHomework
import com.upcpocket.app.timetable.LocalTimetableModuleLayout
import com.upcpocket.app.timetable.LocalTimetablePersonalAgenda
import com.upcpocket.app.timetable.LocalTimetableTodoSlot
import com.upcpocket.app.timetable.TIMETABLE_ROUTE
import com.upcpocket.app.timetable.TIMETABLE_ZONE
import com.upcpocket.app.timetable.TimetableDisplayMode
import com.upcpocket.app.timetable.TimetableDisplayPreference
import com.upcpocket.app.timetable.TimetableModuleId
import com.upcpocket.app.timetable.TimetableModuleLayout
import com.upcpocket.app.timetable.TimetablePersonalAgendaTodayCard
import com.upcpocket.app.todo.TODO_ROUTE
import com.upcpocket.app.ui.agenda.HomeworkEditorHost
import com.upcpocket.app.ui.agenda.HomeworkEditorRequest
import com.upcpocket.app.ui.agenda.rememberHostHomeworkAdapters
import com.upcpocket.app.ui.agenda.rememberTimetablePersonalAgenda
import com.upcpocket.app.ui.components.CampusSheetMotionHost
import com.upcpocket.app.ui.components.CampusSheetOrigin
import com.upcpocket.app.ui.todo.AgendaEditorHost
import com.upcpocket.app.ui.todo.AgendaEditorRequest
import com.upcpocket.app.ui.todo.LocalTodoHomeworkBridge
import com.upcpocket.app.ui.todo.LocalTodoListBack
import com.upcpocket.app.ui.todo.TodoScheduleSection
import com.upcpocket.app.ui.about.AboutScreen
import com.upcpocket.app.ui.about.UpdateDialogHost
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.ProvideAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.CampusFocusNavigation
import com.upcpocket.app.ui.components.LocalCampusFocusNavigation
import com.upcpocket.app.ui.components.campusSlideEnterTransition
import com.upcpocket.app.ui.components.campusSlideExitTransition
import com.upcpocket.app.ui.components.campusSlidePopEnterTransition
import com.upcpocket.app.ui.components.campusSlidePopExitTransition
import com.upcpocket.app.ui.components.campusTabCapsule
import com.upcpocket.app.ui.components.campusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.glassBorder
import com.upcpocket.app.ui.components.glassHighlight
import com.upcpocket.app.ui.components.glassThemeBackdrop
import com.upcpocket.app.ui.components.commaGlassPane
import com.upcpocket.app.ui.components.isGlassSheetVisible
import com.upcpocket.app.ui.components.rememberModalSheetVisible
import com.upcpocket.app.ui.components.lody.LocalLodyBackdrop
import com.upcpocket.app.ui.components.lody.lodyBackdropSource
import com.upcpocket.app.ui.components.lody.rememberLodyBackdrop
import com.upcpocket.app.ui.focus.LocalFocusTodoSlot
import com.upcpocket.app.ui.guide.AutoGuidePrompt
import com.upcpocket.app.ui.guide.GuideAction
import com.upcpocket.app.ui.guide.GuideEdition
import com.upcpocket.app.ui.guide.OnboardingOverlay
import com.upcpocket.app.ui.guide.UserGuideScreen
import com.upcpocket.app.ui.guide.WhatsNewSheet
import com.upcpocket.app.ui.guide.readInstallTimeInfo
import com.upcpocket.app.ui.guide.resolveAutoGuidePrompt
import com.upcpocket.app.ui.guide.shouldSilentlySyncGuideState
import com.upcpocket.app.ui.components.CampusBackTransition
import com.upcpocket.app.ui.components.CampusBackPreview
import com.upcpocket.app.ui.components.campusBackForeground
import com.upcpocket.app.ui.components.rememberCampusBackTransition
import com.upcpocket.app.ui.components.rememberCampusBackFocus
import com.upcpocket.app.ui.components.track
import com.upcpocket.app.ui.home.HomeScreen
import com.upcpocket.app.ui.learning.LearningPlatformsScreen
import com.upcpocket.app.ui.nav.kyant.LiquidBottomTab
import com.upcpocket.app.ui.nav.kyant.LiquidBottomTabs
import com.upcpocket.app.ui.official.OfficialWebScreen
import com.upcpocket.app.ui.official.OfficialWebCatalog
import com.upcpocket.app.ui.services.ServicesScreen
import com.upcpocket.app.ui.settings.AppearanceScreen
import com.upcpocket.app.ui.settings.HomeAnniversaryScreen
import com.upcpocket.app.ui.settings.HomeSettingsScreen
import com.upcpocket.app.ui.settings.SettingsScreen
import com.upcpocket.app.ui.settings.WidgetSettingsScreen
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UPC_BRAND_BLUE
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import com.upcpocket.app.widget.WidgetLaunchTarget
import com.upcpocket.app.weizhen.WeizhenPlugin
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val outlinedIcon: ImageVector,
    val order: Int,
    val page: PluginPage? = null,
)

private const val MAIN_ROUTE = "main"

/**
 * 上游 ZZUPocket AppNav 的悬浮 dock 为滚动内容预留的底座余量（56 + 上下 8 + 16）。
 * 这里再叠加系统 navigationBars inset，由宿主统一注入一级页。
 */
private val DOCK_CLEARANCE = 88.dp

private val hostHome = Destination(
    route = AppRoutes.HOME,
    label = "首页",
    icon = CampusIcons.Filled.Home,
    outlinedIcon = CampusIcons.Outlined.Home,
    order = 0,
)

private val hostServices = Destination(
    route = AppRoutes.SERVICES,
    label = "服务",
    icon = CampusIcons.Filled.Apps,
    outlinedIcon = CampusIcons.Outlined.Apps,
    order = 6,
)

/**
 * 宿主固定首页，课表/专注 tab 来自已激活插件；待办存在时按本机偏好合入
 * 课表页顶部或专注页计时控制与标签之间，默认课表。
 *
 * 四个一级页由同一个 [HorizontalPager] 承载，tab 入口不再压入 NavController；设置、
 * 账号、WebView、完整待办列表和其他插件二级页仍走 NavHost。这样整页拖动、胶囊连续
 * 动画和通知/组件深链只共享一个页面索引事实源。
 */
@Composable
fun AppNav(
    launchTarget: WidgetLaunchTarget? = null,
    onLaunchConsumed: () -> Unit = {},
    openTodo: Boolean = false,
    onTodoConsumed: () -> Unit = {},
    storedPrefsOverride: UiPrefs? = null,
    hasStoredPrefsOverride: Boolean = false,
) {
    val reducedMotion = rememberCampusReducedMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var visibleBackStackEntryResumed by remember { mutableStateOf(false) }
    DisposableEffect(backStackEntry) {
        val lifecycle = backStackEntry?.lifecycle
        val observer = LifecycleEventObserver { _, _ ->
            visibleBackStackEntryResumed = lifecycle?.currentState == Lifecycle.State.RESUMED
        }
        visibleBackStackEntryResumed = lifecycle?.currentState == Lifecycle.State.RESUMED
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val owner = LocalLifecycleOwner.current
    var foreground by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val onMain = currentRoute == MAIN_ROUTE
    val pluginUi by AppGraph.uiState.collectAsState(context = kotlinx.coroutines.Dispatchers.Main.immediate)
    // These are resolved from the final post-UI-validation activation set.
    val cardService = AppGraph.cardServiceOrNull
    val powerService = AppGraph.powerServiceOrNull
    val todoStore = AppGraph.todoStoreOrNull
    val context = LocalContext.current
    val personalScheduleStore = AppGraph.personalScheduleStoreOrNull
    val learningAssignments = AppGraph.learningAssignmentsOrNull
    // 日程与作业编辑请求跨配置变更与进程重建保存；同一时刻只保留各自的一个请求。
    var agendaRequest by rememberSaveable { mutableStateOf<AgendaEditorRequest?>(null, referentialEqualityPolicy()) }
    var homeworkRequest by rememberSaveable { mutableStateOf<HomeworkEditorRequest?>(null, referentialEqualityPolicy()) }
    val homeworkAdapters = rememberHostHomeworkAdapters(
        access = learningAssignments,
        onOpenEditor = { homeworkRequest = it },
    )
    // Geometry belongs only to the exact in-memory request; restored requests have no stale anchor.
    var agendaOrigin by remember { mutableStateOf<Pair<AgendaEditorRequest, CampusSheetOrigin?>?>(null, referentialEqualityPolicy()) }
    fun openAgenda(request: AgendaEditorRequest, origin: CampusSheetOrigin?) {
        agendaOrigin = request to origin
        agendaRequest = request
    }
    val homeInteractionActiveState = remember { mutableStateOf(false) }
    val personalAgenda = rememberTimetablePersonalAgenda(
        store = personalScheduleStore,
        openCreate = { date ->
            openAgenda(AgendaEditorRequest.Add(date = date, zone = TIMETABLE_ZONE), null)
        },
        openEdit = { id ->
            openAgenda(AgendaEditorRequest.EditSchedule(id), null)
        },
        openCreateWithOrigin = { date, origin ->
            openAgenda(AgendaEditorRequest.Add(date = date, zone = TIMETABLE_ZONE), origin)
        },
        openEditWithOrigin = { id, origin ->
            openAgenda(AgendaEditorRequest.EditSchedule(id), origin)
        },
        openCreateScheduleWithOrigin = { date, origin ->
            openAgenda(AgendaEditorRequest.AddSchedule(date = date, zone = TIMETABLE_ZONE), origin)
        },
        openCreateTodoWithOrigin = { date, origin ->
            openAgenda(AgendaEditorRequest.AddTodo(date = date, zone = TIMETABLE_ZONE), origin)
        },
        openCreateHomeworkWithOrigin = homeworkAdapters?.let { adapters ->
            { date, _ -> adapters.todo.openCreate(date, TIMETABLE_ZONE) }
        },
    )
    // 课表插件缺失时首页仍以本机日程提供「今日安排」；课表模块位置保持不变。
    val personalAgendaHome: (@Composable () -> Unit)? = if (personalAgenda == null) {
        null
    } else {
        { TimetablePersonalAgendaTodayCard(agenda = personalAgenda) }
    }
    val accountState by AppGraph.account.state.collectAsStateWithLifecycle()
    val legacyCardStudentId by AppGraph.cardInputRepository.studentId
        .collectAsStateWithLifecycle(initialValue = "")
    val collectedPrefs: UiPrefs? by if (hasStoredPrefsOverride) {
        remember { mutableStateOf(null) }
    } else {
        AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = null)
    }
    val storedPrefs = if (hasStoredPrefsOverride) storedPrefsOverride else collectedPrefs
    val prefs = storedPrefs ?: UiPrefs()
    val homeMaskPreference = homeOverviewMaskPreference(storedPrefs)
    val preferredCampus = storedPrefs?.preferredCampus

    // 日程待办按本机偏好合入课表页或专注页。只有待办页面、待办能力和所选宿主
    // 同时可用时才合页；所选宿主缺失时保留原独立 tab，不改写用户保存的偏好。
    val pagerRoutes = remember(pluginUi) {
        pluginUi.bottomNav.map { it.route.value }.toSet()
    }
    val todoHost = resolveTodoHost(
        pagerRoutes = pagerRoutes,
        timetablePageRegistered = pluginUi.page(TIMETABLE_ROUTE) != null,
        focusPageRegistered = pluginUi.page(FOCUS_MAIN_ROUTE) != null,
        todoPageRegistered = pluginUi.page(TODO_ROUTE) != null,
        todoStoreAvailable = todoStore != null,
        preferredHost = storedPrefs?.todoHostPlacement,
    )
    // 只剩一个宿主且偏好尚未读到时，待办是独立 tab 还是该宿主内的二级页还未
    // 确定。这里先不挂载 NavHost、Pager 和导航 effects，等偏好到达后一次性按
    // 最终层级装配；否则会先注册临时导航图、消费通知/组件入口，再在位置确定
    // 后重建并丢失深链或 Pager 选择。两个宿主都可用时无需等待，偏好未读到时
    // 设置卡片仍显示但选项禁用，槽位暂不渲染。
    if (todoHost.awaitingPreference) {
        Box(Modifier.fillMaxSize().background(appScaffoldContainerColor()))
        return
    }
    val pluginDestinations = remember(pluginUi, todoHost.embedTodo, prefs.diningBottomTabEnabled) {
        visiblePluginTabs(pluginUi.bottomNav, todoHost.embedTodo, prefs.diningBottomTabEnabled)
            .map { tab ->
                Destination(
                    route = tab.route.value,
                    label = tab.label,
                    icon = tab.icon.filledIcon(),
                    outlinedIcon = tab.icon.outlinedIcon(),
                    order = tab.order,
                    page = pluginUi.page(tab.route),
                )
            }.sortedWith(compareBy({ it.order }, { it.route }))
    }
    // 首页由宿主固定在最左，服务广场排在课表之后；插件 tab 按各自 order 排序合并。
    val destinations = remember(pluginDestinations) {
        listOf(hostHome) +
            (pluginDestinations + hostServices).sortedWith(compareBy({ it.order }, { it.route }))
    }
    val allServiceEntries = remember(pluginUi) {
        pluginUi.entriesIn(UiSurface.HOME_SERVICES, UiSurface.SERVICE_DIRECTORY)
    }
    val destinationRoutes = remember(destinations) { destinations.map { it.route } }
    val tabRoutes = remember(destinationRoutes) { destinationRoutes.toSet() }
    // 偏好尚未读到时 host 为 null：先不渲染槽位，避免默认位置闪一下后再跳页。
    val todoScheduleSlot: (@Composable () -> Unit)? = remember(
        todoHost.host,
        todoStore,
        personalScheduleStore,
        navController,
    ) {
        val store = todoStore
        if (todoHost.host != null && store != null) {
            val slot: @Composable () -> Unit = {
                TodoScheduleSection(
                    store = store,
                    onOpenAll = {
                        navController.navigate(TODO_ROUTE.value) { launchSingleTop = true }
                    },
                    personalScheduleStore = personalScheduleStore,
                )
            }
            slot
        } else {
            null
        }
    }

    // 合页后待办完整列表是二级页；通知/组件深链不能按 tab 下标定位。仅当待办仍是
    // 独立 tab（所选宿主缺失）时才预选该页，避免跳到不存在的路由。
    val initialRoute = when {
        openTodo || launchTarget == WidgetLaunchTarget.TODO ->
            TODO_ROUTE.value.takeIf { it in tabRoutes } ?: AppRoutes.HOME
        launchTarget == WidgetLaunchTarget.TIMETABLE -> TIMETABLE_ROUTE.value
        else -> AppRoutes.HOME
    }
    val initialPage = pageIndexForRoute(destinationRoutes, initialRoute)
        .takeIf { it >= 0 }
        ?: pageIndexForRoute(destinationRoutes, AppRoutes.HOME).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { destinations.size },
    )
    LaunchedEffect(destinations.size) {
        if (pagerState.currentPage >= destinations.size && destinations.isNotEmpty()) {
            pagerState.scrollToPage(pageIndexForRoute(destinationRoutes, AppRoutes.HOME).coerceAtLeast(0))
        }
    }
    val scope = rememberCoroutineScope()
    val tabSwitch = remember { arrayOfNulls<Job>(1) }
    var dockTarget by remember { mutableStateOf<Int?>(null) }
    val switchGeneration = remember { intArrayOf(0) }
    LaunchedEffect(reducedMotion, pagerState) {
        if (reducedMotion && pagerState.isScrollInProgress) {
            val target = pagerState.targetPage
            tabSwitch[0]?.cancel()
            pagerState.scrollToPage(target)
        }
    }

    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeVisible by remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val dockVisible = onMain && !imeVisible
    val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val homePageIndex = pageIndexForRoute(destinationRoutes, AppRoutes.HOME).coerceAtLeast(0)
    val backToHomeEnabled by remember(pagerState, homePageIndex) {
        derivedStateOf {
            pagerState.currentPage != homePageIndex || pagerState.currentPageOffsetFraction != 0f
        }
    }
    val modalVisibleState = rememberModalSheetVisible()
    var activeGuide by rememberSaveable { mutableStateOf<String?>(null) }
    var autoGuideEvaluated by rememberSaveable { mutableStateOf(false) }
    val installTime = remember(context) { readInstallTimeInfo(context) }
    val currentRelease = GuideEdition.currentRelease
    val updateBlockingOverlayState = remember(modalVisibleState) {
        derivedStateOf { modalVisibleState.value || activeGuide != null }
    }
    val homePageSettled by remember(pagerState, homePageIndex, onMain) {
        derivedStateOf {
            onMain &&
                pagerState.currentPage == homePageIndex &&
                pagerState.targetPage == homePageIndex &&
                pagerState.currentPageOffsetFraction == 0f &&
                !pagerState.isScrollInProgress
        }
    }
    val backEnabled by remember(
        onMain,
        visibleBackStackEntryResumed,
        backToHomeEnabled,
        agendaRequest,
        homeworkRequest,
        modalVisibleState,
        activeGuide,
    ) {
        derivedStateOf {
            onMain &&
                visibleBackStackEntryResumed &&
                backToHomeEnabled &&
                agendaRequest == null &&
                homeworkRequest == null &&
                !modalVisibleState.value &&
                activeGuide == null &&
                !homeInteractionActiveState.value
        }
    }
    val back = rememberCampusBackTransition(
        sceneKey = backStackEntry?.id to pagerState.settledPage,
        enabled = backEnabled,
    )
    val backGate = remember { MainBackGate() }

    /**
     * 四个一级页只由一个 PagerState 表示；不把 tab 压进 NavController。
     *
     * 点击/组件/返回都走这里。二级页存在时先回 main，再平滑切页；重复调用会
     * 取消上一次动画，不会叠加返回栈。
     */
    fun switchTab(
        route: String,
        animationSpec: AnimationSpec<Float> = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        continuousDock: Boolean = false,
        backCommit: Boolean = false,
        tabClick: Boolean = false,
    ) {
        val index = pageIndexForRoute(destinationRoutes, route)
        if (index < 0) return
        if (!backCommit) interruptMainBack(back, backGate, rebound = tabClick)
        if (navController.currentDestination?.route != MAIN_ROUTE) {
            navController.popBackStack(MAIN_ROUTE, inclusive = false)
        }
        tabSwitch[0]?.cancel()
        val generation = ++switchGeneration[0]
        dockTarget = index.takeIf { continuousDock }
        tabSwitch[0] = scope.launch {
            try {
                if (reducedMotion) pagerState.scrollToPage(index)
                else if (continuousDock) pagerState.scrollDockContinuously(index, animationSpec)
                else pagerState.animateScrollToPage(page = index, animationSpec = animationSpec)
            } finally {
                if (switchGeneration[0] == generation) dockTarget = null
            }
        }
    }

    fun openPluginRoute(route: PluginRouteId) {
        backGate.interrupt()
        back.interrupt()
        if (route.value in tabRoutes) {
            switchTab(route.value)
        } else {
            navController.navigate(route.value) { launchSingleTop = true }
        }
    }

    /**
     * 通知、桌面待办组件和＋入口共用：稳定解析待办完整页。
     *
     * 合页时 todo.list 是二级页，直接压入 NavController；课表插件缺失、待办仍是
     * 独立 tab 时才按路由切 Pager。永远不会为了待办通知触发课表登录。
     */
    fun openTodoListPage() {
        backGate.interrupt()
        back.interrupt()
        val page = pluginUi.page(TODO_ROUTE)
        if (page == null) {
            switchTab(AppRoutes.HOME)
            return
        }
        if (page.routeId.value in tabRoutes) {
            switchTab(page.routeId.value)
        } else {
            navController.navigate(page.routeId.value) { launchSingleTop = true }
        }
    }

    fun openCardBalancePage() {
        val page = pluginUi.page(CARD_BALANCE_ROUTE)
        val route = resolveCardBalancePageRoute(
            expectedRoute = CARD_BALANCE_ROUTE,
            registeredRoute = page?.routeId,
            balanceCapabilityAvailable = cardService != null,
        )
        if (route == null) {
            switchTab(AppRoutes.HOME)
        } else {
            openPluginRoute(route)
        }
    }

    fun openTangdaowanPowerPage() {
        val page = pluginUi.page(POWER_TANGDAOWAN_ROUTE)
        if (powerService != null && page != null) {
            openPluginRoute(page.routeId)
        } else {
            switchTab(AppRoutes.HOME)
        }
    }

    fun openGuzhenkouPowerPage() {
        val page = pluginUi.page(POWER_GUZHENKOU_ROUTE)
        if (powerService != null && page != null) {
            openPluginRoute(page.routeId)
        } else {
            switchTab(AppRoutes.HOME)
        }
    }

    val currentOpenPluginRoute by rememberUpdatedState<(PluginRouteId) -> Unit>(::openPluginRoute)
    val pageHost = remember(navController, back, backGate) {
        object : PluginPageHost {
            override fun open(route: PluginRouteId) = currentOpenPluginRoute(route)

            override fun back() {
                backGate.interrupt()
                back.interrupt()
                navController.popBackStack()
            }

            override fun openSchoolAccountSettings() {
                backGate.interrupt()
                back.interrupt()
                navController.navigate(AppRoutes.ACCOUNT) { launchSingleTop = true }
            }
        }
    }

    val sectionHost = remember(navController, back, backGate) {
        object : PluginSectionHost {
            override fun openSchoolAccountSettings() {
                backGate.interrupt()
                back.interrupt()
                navController.navigate(AppRoutes.ACCOUNT) { launchSingleTop = true }
            }

            override fun open(route: PluginRouteId) = currentOpenPluginRoute(route)
        }
    }

    fun openSettings() {
        backGate.interrupt()
        back.interrupt()
        navController.navigate(AppRoutes.SETTINGS) { launchSingleTop = true }
    }

    fun canHandleGuideAction(action: GuideAction): Boolean = when (action) {
        is GuideAction.HostRoute -> true
        is GuideAction.MainTab -> action.tabRoute in tabRoutes
        is GuideAction.PluginRoute -> runCatching {
            pluginUi.page(PluginRouteId.parse(action.routeId)) != null
        }.getOrDefault(false)
    }

    fun dismissActiveGuide(markCurrentSeen: Boolean) {
        val current = activeGuide
        activeGuide = null
        if (!markCurrentSeen) return
        when (current) {
            "onboarding" -> scope.launch {
                AppGraph.uiPrefsStore.completeOnboarding(currentRelease.releaseId)
            }
            "whats_new" -> scope.launch {
                AppGraph.uiPrefsStore.markGuideReleaseSeen(currentRelease.releaseId)
            }
        }
    }

    fun handleGuideAction(action: GuideAction, dismissGuideFirst: Boolean) {
        if (dismissGuideFirst && activeGuide != null) {
            dismissActiveGuide(markCurrentSeen = true)
        }
        when (action) {
            is GuideAction.HostRoute -> {
                backGate.interrupt()
                back.interrupt()
                navController.navigate(action.route) { launchSingleTop = true }
            }
            is GuideAction.MainTab -> switchTab(action.tabRoute)
            is GuideAction.PluginRoute -> {
                runCatching { PluginRouteId.parse(action.routeId) }
                    .getOrNull()
                    ?.let(::openPluginRoute)
            }
        }
    }

    LaunchedEffect(
        storedPrefs,
        accountState.status,
        homePageSettled,
        visibleBackStackEntryResumed,
        launchTarget,
        openTodo,
        agendaRequest,
        homeInteractionActiveState.value,
        imeVisible,
        modalVisibleState.value,
        activeGuide,
        autoGuideEvaluated,
    ) {
        if (autoGuideEvaluated || accountState.status == SchoolAccountStatus.LOADING) return@LaunchedEffect
        val prompt = resolveAutoGuidePrompt(
            storedPrefs = storedPrefs,
            accountHasSavedCredentials = accountState.isCredentialSaved,
            installTime = installTime,
            currentReleaseId = currentRelease.releaseId,
            hasWhatsNewItems = currentRelease.highlights.isNotEmpty(),
            homePageSettled = homePageSettled,
            currentEntryResumed = visibleBackStackEntryResumed,
            pendingComponentNavigation = launchTarget != null,
            pendingTodoNavigation = openTodo,
            agendaEditorVisible = agendaRequest != null,
            homeInteractionActive = homeInteractionActiveState.value,
            imeVisible = imeVisible,
            blockingOverlayVisible = modalVisibleState.value || activeGuide != null,
            alreadyEvaluatedThisSession = autoGuideEvaluated,
        )
        when (prompt) {
            AutoGuidePrompt.ONBOARDING -> {
                autoGuideEvaluated = true
                activeGuide = "onboarding"
            }
            AutoGuidePrompt.WHATS_NEW -> {
                autoGuideEvaluated = true
                activeGuide = "whats_new"
            }
            AutoGuidePrompt.NONE -> {
                if (homePageSettled && visibleBackStackEntryResumed &&
                    shouldSilentlySyncGuideState(
                        storedPrefs = storedPrefs,
                        accountHasSavedCredentials = accountState.isCredentialSaved,
                        installTime = installTime,
                        currentReleaseId = currentRelease.releaseId,
                        hasWhatsNewItems = currentRelease.highlights.isNotEmpty(),
                    )
                ) {
                    autoGuideEvaluated = true
                    scope.launch {
                        AppGraph.uiPrefsStore.markGuideReleaseSeen(currentRelease.releaseId)
                    }
                }
            }
        }
    }

    // 通知点击进入待办完整页；具体条目由 TodoService.pendingOpenTask 交给页面。
    // 位置未定的首读时序不会走到这里（上层已延迟挂载），因此可直接按最终稳定
    // 路由消费，不会提前导航到将被移除的页面。
    LaunchedEffect(openTodo) {
        if (!openTodo) return@LaunchedEffect
        openTodoListPage()
        onTodoConsumed()
    }

    // 桌面组件的固定入口：校园卡进余额页，电费直接进唐岛湾原生查询页，课表切到合页，
    // 待办打开完整列表。只在消费一次后清空，避免重组时反复导航；不接受任意路由或
    // Intent 转发。
    LaunchedEffect(launchTarget) {
        when (launchTarget) {
            WidgetLaunchTarget.CARD_BALANCE -> {
                openCardBalancePage()
            }
            WidgetLaunchTarget.POWER_TANGDAOWAN -> {
                val campus = powerService?.cached()?.campus
                if (campus == com.upcpocket.app.data.power.PowerCampus.GUZHENKOU) {
                    openGuzhenkouPowerPage()
                } else {
                    openTangdaowanPowerPage()
                }
            }
            WidgetLaunchTarget.TIMETABLE -> {
                if (TIMETABLE_ROUTE.value in tabRoutes) {
                    switchTab(TIMETABLE_ROUTE.value)
                } else {
                    switchTab(AppRoutes.HOME)
                }
            }
            WidgetLaunchTarget.TODO -> {
                openTodoListPage()
            }
            null -> return@LaunchedEffect
        }
        onLaunchConsumed()
    }

    val returnFocus = rememberCampusBackFocus()
    val focusTrail = rememberSaveable(saver = MainFocusTrail.Saver) { MainFocusTrail() }

    val sourceNavigate: (String, () -> Unit) -> Unit = navigateFrom@{ focusKey, go ->
        val entry = navController.currentBackStackEntry
        if (entry?.destination?.route != MAIN_ROUTE) return@navigateFrom
        backGate.interrupt()
        back.interrupt()
        val origin = destinationRoutes.getOrNull(pagerState.settledPage)
        if (origin != null) {
            returnFocus.clear()
            focusTrail.record(focusKey, entry.id, origin)
        }
        go()
    }
    val currentSourceNavigate by rememberUpdatedState(sourceNavigate)
    val focusNavigation = remember(returnFocus) {
        CampusFocusNavigation(returnFocus) { focusKey, go ->
            currentSourceNavigate(focusKey, go)
        }
    }
    LaunchedEffect(backStackEntry?.id, pagerState.settledPage, pagerState.isScrollInProgress, visibleBackStackEntryResumed, destinationRoutes) {
        focusTrail.observe(
            entry = backStackEntry?.id,
            route = destinationRoutes.getOrNull(pagerState.settledPage),
            interactive = visibleBackStackEntryResumed && !pagerState.isScrollInProgress,
        )?.let(returnFocus::request)
    }
    PredictiveBackHandler(enabled = back.enabled) { events ->
        val startEntry = navController.currentBackStackEntry
        val startRoute = destinationRoutes.getOrNull(pagerState.settledPage)
        val token = backGate.start(startEntry, startRoute)
        back.trackCollected(
            progress = { it.progress },
            edge = { event ->
                when (event.swipeEdge) {
                    BackEventCompat.EDGE_LEFT -> 1
                    BackEventCompat.EDGE_RIGHT -> -1
                    else -> 0
                }
            },
            onCommit = { withPreview ->
                if (startEntry?.destination?.route != MAIN_ROUTE ||
                    !backGate.commit(token, navController.currentBackStackEntry, destinationRoutes.getOrNull(pagerState.settledPage))) return@trackCollected
                if (!focusTrail.hasSource(startEntry.id, AppRoutes.HOME)) {
                    returnFocus.request("home:settings")
                }
                if (withPreview) {
                    tabSwitch[0]?.cancel()
                    ++switchGeneration[0]
                    dockTarget = null
                    pagerState.scrollToPage(homePageIndex)
                } else {
                    switchTab(AppRoutes.HOME, backCommit = true)
                }
            },
        ) { onEvent ->
            events.collect { event -> onEvent(event) }
        }
    }

    // 长按拖动完成后只写回顺序；是否允许拖动以 UiPrefsStore 内的开关为准，
    // 关闭时界面仍按保存顺序渲染。
    val onHomeModuleOrderChange: (List<HomeModuleId>) -> Unit = remember(scope) {
        { newOrder ->
            scope.launch { AppGraph.uiPrefsStore.setHomeModuleOrder(newOrder) }
        }
    }
    val onTimetableModuleOrderChange: (List<TimetableModuleId>) -> Unit = remember(scope) {
        { newOrder ->
            scope.launch { AppGraph.uiPrefsStore.setTimetableModuleOrder(newOrder) }
        }
    }
    // 课表显示范围只写本机偏好；切换不触发学校请求，也不改变业务页状态。
    val onTimetableDisplayModeChange: (TimetableDisplayMode) -> Unit = remember(scope) {
        { mode ->
            scope.launch { AppGraph.uiPrefsStore.setTimetableDisplayMode(mode) }
        }
    }

    val dockDark = when (prefs.darkMode) {
        DarkMode.DARK -> true
        DarkMode.LIGHT -> false
        DarkMode.SYSTEM -> isSystemInDarkTheme()
    }
    val uiStyle = LocalUiStyle.current
    val commaGlass = uiStyle == UiStyle.COMMA_GLASS
    val lodyGlass = uiStyle.usesLodyGlass
    // 光学底栏只在 API 33+ 启用；新样式在 31–32 使用静态材质。
    val opticalDock = commaGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val view = LocalView.current
    val rootContainerColor = appScaffoldContainerColor()
    val slideSign = if (rtl) -1 else 1

    ProvideAdaptiveLayoutInfo(Modifier.fillMaxSize()) { adaptive ->
        val useRail = adaptive.useNavigationRail
        val mainDockClearance = if (useRail) navigationBottom else DOCK_CLEARANCE + navigationBottom
        val dockClearance = if (useRail) {
            navigationBottom
        } else if (dockVisible) {
            mainDockClearance
        } else {
            0.dp
        }
        val glassSheetVisible = isGlassSheetVisible()
        val drawBottomDock = !useRail && dockVisible && !glassSheetVisible
        val drawRail = useRail && onMain && !glassSheetVisible
        val captureHeight = dockClearance + 40.dp
        val pageBackdrop = if (opticalDock && drawBottomDock && onMain && foreground &&
            visibleBackStackEntryResumed && view.isHardwareAccelerated
        ) {
            rememberLayerBackdrop(onDraw = remember(captureHeight) {
                {
                    val contentScope = this
                    val top = (size.height - captureHeight.toPx()).coerceAtLeast(0f)
                    clipRect(top = top) {
                        contentScope.drawContent()
                    }
                }
            })
        } else null
        val themeBackdrop = if (opticalDock) glassThemeBackdrop() else null
        val dockBackdrop = if (pageBackdrop != null && themeBackdrop != null) {
            rememberCombinedBackdrop(themeBackdrop, pageBackdrop)
        } else pageBackdrop
        val lodyDockBackdrop = rememberLodyBackdrop(
            pageColor = MaterialTheme.colorScheme.surface,
            active = lodyGlass && (drawBottomDock || drawRail) && onMain && foreground && visibleBackStackEntryResumed,
        )

    CompositionLocalProvider(
        LocalDockClearance provides dockClearance,
        LocalTodoHomeworkBridge provides homeworkAdapters?.todo,
        LocalTimetableHomework provides homeworkAdapters?.timetable,
    ) {
        CampusSheetMotionHost { pageMotion ->
        Box(
            Modifier
                .fillMaxSize()
                .background(rootContainerColor),
        ) {
            Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = drawRail,
                    enter = if (reducedMotion) EnterTransition.None else {
                        fadeIn(tween(CampusMotion.MICRO_MS)) + slideInHorizontally(
                            tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                        ) { -it / 2 }
                    },
                    exit = if (reducedMotion) ExitTransition.None else {
                        fadeOut(tween(CampusMotion.EXIT_MS)) + slideOutHorizontally(
                            tween(CampusMotion.EXIT_MS, easing = FastOutLinearInEasing),
                        ) { -it / 2 }
                    },
                    modifier = Modifier.mainNavigationGuard(drawRail),
                ) {
                    CompositionLocalProvider(LocalLodyBackdrop provides lodyDockBackdrop) {
                        AdaptiveNavigationRail(
                            destinations = destinations,
                            pagerState = pagerState,
                            dockDark = dockDark,
                            onSelect = { index ->
                                destinations.getOrNull(index)?.let {
                                    switchTab(
                                        it.route,
                                        tween(durationMillis = 320, easing = FastOutSlowInEasing),
                                        tabClick = true,
                                    )
                                }
                            },
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
            AppNavFade(
                scene = backStackEntry?.let { entry ->
                    entry.id to (if (onMain) destinations.getOrNull(pagerState.settledPage)?.route else null)
                },
                retainScene = foreground && !accountState.blocksPersonalSessions &&
                    if (onMain) destinations.getOrNull(pagerState.settledPage)?.route == AppRoutes.SERVICES
                    else currentRoute in setOf(
                        AppRoutes.APPEARANCE, AppRoutes.OFFICIAL_WEB, AppRoutes.CALENDAR, AppRoutes.LEARNING_PLATFORMS,
                        AppRoutes.ABOUT, AppRoutes.USER_GUIDE, "classroom.free", "floorplan.home", "directory.home", "curriculum.home", "curriculum.target",
                    ),
                enabled = reducedMotion,
                securityKey = accountState to foreground,
                modifier = Modifier.fillMaxSize().then(pageMotion),
            ) {
            NavHost(
                navController = navController,
                startDestination = MAIN_ROUTE,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    if (reducedMotion) EnterTransition.None else mainDefaultEnterTransition(slideSign)
                },
                exitTransition = {
                    if (reducedMotion) ExitTransition.None else mainDefaultExitTransition(slideSign)
                },
                popEnterTransition = {
                    if (reducedMotion) EnterTransition.None else mainDefaultPopEnterTransition(slideSign)
                },
                popExitTransition = {
                    if (reducedMotion) ExitTransition.None else mainDefaultPopExitTransition(slideSign)
                },
            ) {
                composable(MAIN_ROUTE) { mainEntry ->
                    // Keep main-tab dock clearance stable while navigating to or from secondary screens.
                    val sourceClearance = if (useRail) navigationBottom else if (!imeVisible) mainDockClearance else 0.dp
                    val homeBody: @Composable () -> Unit = {
                        HomeScreen(
                            returnFocus = returnFocus,
                            onNavigateFrom = sourceNavigate,
                            serviceEntries = allServiceEntries,
                            timetableSections = pluginUi.sectionsFor(UiSurface.HOME_TIMETABLE),
                            cardSections = pluginUi.sectionsFor(UiSurface.HOME_CARD),
                            todoSections = pluginUi.sectionsFor(UiSurface.HOME_TODO),
                            sectionHost = sectionHost,
                            onOpenRoute = pageHost::open,
                            onOpenSettings = ::openSettings,
                            onOpenOfficialWeb = {
                                navController.navigate(AppRoutes.OFFICIAL_WEB)
                            },
                            onOpenCalendar = { navController.navigate(AppRoutes.CALENDAR) },
                            pinnedServiceIds = prefs.pinnedServiceIds,
                            onOpenServices = { switchTab(AppRoutes.SERVICES) },
                            onOpenLearningPlatforms = {
                                navController.navigate(AppRoutes.LEARNING_PLATFORMS) {
                                    launchSingleTop = true
                                }
                            },
                            moduleOrder = prefs.homeModuleOrder,
                            reorderEnabled = prefs.moduleReorderEnabled,
                            onModuleOrderChange = onHomeModuleOrderChange,
                            hiddenHomeModules = prefs.hiddenHomeModules,
                            homeOverviewEnabled = storedPrefs != null,
                            personalAgendaHome = personalAgendaHome,
                            homeAnniversary = prefs.homeAnniversary,
                            homeHeroBannerEnabled = prefs.homeHeroBannerEnabled,
                            homeMottoEnabled = prefs.homeMottoEnabled,
                            homeMottoMode = prefs.homeMottoMode,
                            homeCustomMotto = prefs.homeCustomMotto,
                            homeOverviewMasked = homeMaskPreference.masked,
                            homeOverviewMaskControlEnabled = homeMaskPreference.controlEnabled,
                            onHomeInteractionChanged = { homeInteractionActiveState.value = it },
                            onHomeOverviewMaskChange = { masked ->
                                if (homeMaskPreference.controlEnabled) {
                                    scope.launch {
                                        AppGraph.uiPrefsStore.setHomeOverviewMasked(masked)
                                    }
                                }
                            },
                            preferredCampus = preferredCampus,
                            cardService = cardService,
                            powerService = powerService,
                            todoStore = todoStore,
                            onOpenCardBalance = ::openCardBalancePage,
                            onOpenTangdaowanPower = ::openTangdaowanPowerPage,
                            onOpenGuzhenkouPower = ::openGuzhenkouPowerPage,
                            onOpenTodo = ::openTodoListPage,
                        )
                    }
                    val currentHomeBody by rememberUpdatedState(homeBody)
                    val homeContent = remember { movableContentOf { currentHomeBody() } }
                    val safeInsets = WindowInsets.safeDrawing
                    val layoutDirection = LocalLayoutDirection.current
                    MainPagerLayer(
                        showPreview = back.showPreview,
                        interactive = backStackEntry === mainEntry,
                        previewModifier = Modifier.drawWithContent {
                            val safeLeft = safeInsets.getLeft(this, layoutDirection).toFloat()
                            val safeRight = safeInsets.getRight(this, layoutDirection).toFloat()
                            val safeTop = safeInsets.getTop(this).toFloat()
                            val safeBottom = safeInsets.getBottom(this).toFloat()
                            clipRect(
                                safeLeft,
                                safeTop,
                                (size.width - safeRight).coerceAtLeast(safeLeft),
                                (size.height - safeBottom).coerceAtLeast(safeTop),
                            ) { this@drawWithContent.drawContent() }
                        },
                        previewHome = {
                            CompositionLocalProvider(
                                LocalPluginPageActive provides false,
                                LocalDockClearance provides sourceClearance,
                                LocalTimetablePersonalAgenda provides personalAgenda,
                            ) { homeContent() }
                        },
                    ) { availableWidth ->
                        val wide by remember(availableWidth, safeInsets, density, layoutDirection) {
                            derivedStateOf {
                                availableWidth - with(density) {
                                    (safeInsets.getLeft(density, layoutDirection) +
                                        safeInsets.getRight(density, layoutDirection)).toDp()
                                } >= 600.dp
                            }
                        }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                                .then(if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                                .then(if (lodyDockBackdrop != null) Modifier.lodyBackdropSource(lodyDockBackdrop) else Modifier)
                                .campusBackForeground(back, wide = wide, insets = WindowInsets.safeDrawing)
                                .reducedPagerGesture(
                                    enabled = reducedMotion && !imeVisible,
                                    page = { pagerState.settledPage }, count = destinations.size, rtl = rtl,
                                    onSelect = { index -> destinations.getOrNull(index)?.let { switchTab(it.route) } },
                                )
                                .then(if (reducedMotion && !imeVisible) Modifier.semantics {
                                    scrollBy { x, _ ->
                                        val step = if (x > 0f) 1 else if (x < 0f) -1 else 0
                                        destinations.getOrNull(pagerState.settledPage + step)?.let {
                                            if (step != 0) switchTab(it.route)
                                            step != 0
                                        } ?: false
                                    }
                                    customActions = listOf(
                                        CustomAccessibilityAction("上一页") {
                                            destinations.getOrNull(pagerState.settledPage - 1)?.let { switchTab(it.route); true } ?: false
                                        },
                                        CustomAccessibilityAction("下一页") {
                                            destinations.getOrNull(pagerState.settledPage + 1)?.let { switchTab(it.route); true } ?: false
                                        },
                                    )
                                } else Modifier),
                            // 保持相邻一页预加载以顺滑跟手左右滑动，避免启动时同时预测量全部重页面；
                            // 活动页由 LocalPluginPageActive 控制自动查询，不会触发学校登录或刷新。
                            beyondViewportPageCount = 1,
                            userScrollEnabled = !imeVisible && !reducedMotion,
                            overscrollEffect = null,
                            key = { destinations[it].route },
                        ) { page ->
                            // 只有 Pager 真正稳定落页到其他页时才切换活动状态：
                            // 预加载隐藏页在落页前保持非活动，同时首页竖滑时轻微横向抖动或边缘拖曳
                            // 不会把当前稳定页短暂置为非活动而触发内容重建或高度跳动。
                            val active by remember(pagerState, page, onMain, visibleBackStackEntryResumed) {
                                derivedStateOf { onMain && visibleBackStackEntryResumed && isPagerPageActive(pagerState, page) }
                            }
                            val pageModifier = if (active) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier.fillMaxSize().clearAndSetSemantics { }
                            }
                            CompositionLocalProvider(
                                LocalPluginPageActive provides active,
                                LocalDockClearance provides sourceClearance,
                                LocalTimetablePersonalAgenda provides personalAgenda,
                                LocalCampusFocusNavigation provides if (destinations.getOrNull(page)?.route == FOCUS_MAIN_ROUTE.value) focusNavigation else null,
                            ) {
                                Box(pageModifier.appNavScene(mainEntry.id to destinations.getOrNull(page)?.route)) {
                                    val destination = destinations.getOrNull(page)
                                    when (destination?.route) {
                                        AppRoutes.HOME -> if (!back.showPreview) homeContent()
                                        AppRoutes.SERVICES -> ServicesScreen(
                                            returnFocus = returnFocus,
                                            onNavigateFrom = sourceNavigate,
                                            entries = allServiceEntries,
                                            pinnedServiceIds = prefs.pinnedServiceIds,
                                            preferredCampus = preferredCampus,
                                            homeServicesVisible = HomeModuleId.SERVICES !in prefs.hiddenHomeModules,
                                            onShowHomeServices = {
                                                scope.launch {
                                                    AppGraph.uiPrefsStore.setHomeModuleVisible(
                                                        HomeModuleId.SERVICES,
                                                        visible = true,
                                                    )
                                                }
                                            },
                                            onTogglePin = { entryId ->
                                                scope.launch { AppGraph.uiPrefsStore.togglePinnedService(entryId) }
                                            },
                                            onOpenRoute = pageHost::open,
                                            onOpenOfficialWeb = {
                                                navController.navigate(AppRoutes.OFFICIAL_WEB)
                                            },
                                            onOpenCalendar = { navController.navigate(AppRoutes.CALENDAR) },
                                            onOpenLearningPlatforms = {
                                                navController.navigate(AppRoutes.LEARNING_PLATFORMS) {
                                                    launchSingleTop = true
                                                }
                                            },
                                        )
                                        else -> {
                                            val pageContent = destination?.page
                                            val slot = todoScheduleSlot
                                            when {
                                                destination == null || pageContent == null -> Unit
                                                // 课表页始终注入本机排序偏好；日程槽位仅在
                                                // 待办确实合入课表页时提供，避免把无槽位的
                                                // 日程模块渲染成空白。
                                                destination.route == TIMETABLE_ROUTE.value -> {
                                                    val timetableLayout = remember(
                                                        prefs.timetableModuleOrder,
                                                        prefs.moduleReorderEnabled,
                                                        onTimetableModuleOrderChange,
                                                    ) {
                                                        TimetableModuleLayout(
                                                            order = prefs.timetableModuleOrder,
                                                            reorderEnabled = prefs.moduleReorderEnabled,
                                                            onOrderChange = onTimetableModuleOrderChange,
                                                        )
                                                    }
                                                    val activeSlot = if (
                                                        slot != null &&
                                                        todoHost.host == TodoHostPlacement.TIMETABLE
                                                    ) {
                                                        slot
                                                    } else {
                                                        null
                                                    }
                                                    // 偏好未读到时保持 null，课表页据此暂不露出
                                                    // 可能被“仅看课程”隐藏的本机日程内容。
                                                    val displayPreference = remember(
                                                        storedPrefs?.timetableDisplayMode,
                                                        onTimetableDisplayModeChange,
                                                    ) {
                                                        TimetableDisplayPreference(
                                                            mode = storedPrefs?.timetableDisplayMode,
                                                            onModeChange = onTimetableDisplayModeChange,
                                                        )
                                                    }
                                                    CompositionLocalProvider(
                                                        LocalTimetableTodoSlot provides activeSlot,
                                                        LocalTimetableModuleLayout provides timetableLayout,
                                                        LocalTimetableDisplayPreference provides
                                                            displayPreference,
                                                    ) {
                                                        pageContent.content(pageHost)
                                                    }
                                                }
                                                // 专注页在计时控制与标签之间插入同一份日程。
                                                slot != null &&
                                                    destination.route == FOCUS_MAIN_ROUTE.value &&
                                                    todoHost.host == TodoHostPlacement.FOCUS -> {
                                                    CompositionLocalProvider(
                                                        LocalFocusTodoSlot provides slot,
                                                    ) {
                                                        pageContent.content(pageHost)
                                                    }
                                                }
                                                else -> pageContent.content(pageHost)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                pluginUi.pages
                    .filterNot { it.routeId.value in tabRoutes && it.routeId != DiningPlugin.ROUTE }
                    .forEach { page ->
                        composable(page.routeId.value) { entry ->
                            SecondaryNavScene(entry.id, backStackEntry === entry) {
                                CompositionLocalProvider(
                                    LocalPluginPageActive provides (backStackEntry === entry && visibleBackStackEntryResumed),
                                ) {
                                    when (page.routeId) {
                                        TODO_ROUTE -> {
                                            // 合页后的完整待办列表是二级页，顶栏提供明确返回。
                                            CompositionLocalProvider(
                                                LocalTodoListBack provides { navController.popBackStack() },
                                            ) {
                                                page.content(pageHost)
                                            }
                                        }
                                        DiningPlugin.ROUTE -> {
                                            // 食堂关闭底栏开关后从服务目录进入二级页，顶栏提供返回。
                                            CompositionLocalProvider(
                                                LocalDiningPageBack provides { navController.popBackStack() },
                                            ) {
                                                page.content(pageHost)
                                            }
                                        }
                                        else -> page.content(pageHost)
                                    }
                                }
                            }
                        }
                    }
                composable(AppRoutes.SETTINGS) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    SettingsScreen(
                        accountState = accountState,
                        schoolSections = pluginUi.sectionsFor(
                            UiSurface.MORE_SCHOOL,
                        ),
                        sectionHost = sectionHost,
                        preferredCampus = preferredCampus,
                        onPreferredCampusChange = { campus ->
                            scope.launch { AppGraph.uiPrefsStore.setPreferredCampus(campus) }
                        },
                        todoHostPlacement = storedPrefs?.todoHostPlacement,
                        showTodoHostPlacement = todoHost.canChooseHost,
                        onTodoHostPlacementChange = { placement ->
                            scope.launch {
                                AppGraph.uiPrefsStore.setTodoHostPlacement(placement)
                            }
                        },
                        diningBottomTabEnabled = storedPrefs?.diningBottomTabEnabled,
                        showDiningBottomTabToggle = pluginUi.bottomNav.any { it.route == DiningPlugin.ROUTE },
                        onDiningBottomTabEnabledChange = { enabled ->
                            scope.launch {
                                AppGraph.uiPrefsStore.setDiningBottomTabEnabled(enabled)
                            }
                        },
                        onOpenHomeSettings = {
                            navController.navigate(AppRoutes.HOME_SETTINGS) {
                                launchSingleTop = true
                            }
                        },
                        onBack = { navController.popBackStack() },
                        onOpenAccount = { navController.navigate(AppRoutes.ACCOUNT) },
                        onOpenAppearance = { navController.navigate(AppRoutes.APPEARANCE) },
                        onOpenWidgets = { navController.navigate(AppRoutes.WIDGETS) },
                        onOpenOfficialWeb = { navController.navigate(AppRoutes.OFFICIAL_WEB) },
                        onOpenAbout = { navController.navigate(AppRoutes.ABOUT) },
                    )

                    }
                }
                composable(AppRoutes.ACCOUNT) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    SchoolAccountScreen(
                        accounts = AppGraph.account,
                        onBack = { navController.popBackStack() },
                        legacyStudentIdHint = legacyCardStudentId.takeIf { it.isNotBlank() },
                        additionalSections = if (AppGraph.isPluginActive(CampusAssistantPlugin.DESCRIPTOR.id)) {
                            { CampusAssistantConfigSection(AppGraph.campusAssistantConfigStore) }
                        } else null,
                    )

                    }
                }
                composable(AppRoutes.APPEARANCE) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    AppearanceScreen(onBack = { navController.popBackStack() })

                    }
                }
                composable(AppRoutes.HOME_SETTINGS) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    HomeSettingsScreen(
                        prefs = storedPrefs,
                        onBack = { navController.popBackStack() },
                        onHomeHeroBannerChange = { enabled ->
                            scope.launch { AppGraph.uiPrefsStore.setHomeHeroBannerEnabled(enabled) }
                        },
                        onHomeMottoEnabledChange = { enabled ->
                            scope.launch { AppGraph.uiPrefsStore.setHomeMottoEnabled(enabled) }
                        },
                        onHomeMottoModeChange = { mode ->
                            scope.launch { AppGraph.uiPrefsStore.setHomeMottoMode(mode) }
                        },
                        onHomeCustomMottoChange = { motto ->
                            scope.launch { AppGraph.uiPrefsStore.setHomeCustomMotto(motto) }
                        },
                        onHomeAnniversary = {
                            navController.navigate(AppRoutes.HOME_ANNIVERSARY) {
                                launchSingleTop = true
                            }
                        },
                        onModuleReorderEnabledChange = { enabled ->
                            scope.launch { AppGraph.uiPrefsStore.setModuleReorderEnabled(enabled) }
                        },
                        onModuleVisibilityChange = { module, visible ->
                            scope.launch {
                                AppGraph.uiPrefsStore.setHomeModuleVisible(module, visible)
                            }
                        },
                    )

                    }
                }
                composable(AppRoutes.HOME_ANNIVERSARY) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    HomeAnniversaryScreen(
                        settings = storedPrefs?.homeAnniversary,
                        onSave = { AppGraph.uiPrefsStore.saveHomeAnniversary(it) },
                        // 保存期间用户可能已返回；旧路由退场组合里的迟到成功回调
                        // 只能关闭它自己，不能把当前设置页一并弹走。
                        onBack = {
                            if (navController.currentBackStackEntry === entry) {
                                navController.popBackStack()
                            }
                        },
                    )

                    }
                }
                composable(AppRoutes.WIDGETS) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    WidgetSettingsScreen(onBack = { navController.popBackStack() })

                    }
                }
                composable(AppRoutes.CALENDAR) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                        com.upcpocket.app.ui.calendar.CalendarScreen(onBack = { navController.popBackStack() })
                    }
                }
                composable(AppRoutes.OFFICIAL_WEB) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    OfficialWebScreen(onBack = { navController.popBackStack() }, active = backStackEntry === entry && visibleBackStackEntryResumed)

                    }
                }
                composable(AppRoutes.LEARNING_PLATFORMS) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                        LearningPlatformsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenWeizhen = pluginUi.page(WeizhenPlugin.ROUTE)?.let { page ->
                                { openPluginRoute(page.routeId) }
                            },
                        )
                    }
                }
                composable(AppRoutes.ABOUT) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                    AboutScreen(
                        onBack = { navController.popBackStack() },
                        onOpenUserGuide = {
                            navController.navigate(AppRoutes.USER_GUIDE) { launchSingleTop = true }
                        },
                        onOpenWhatsNew = { activeGuide = "whats_new" },
                        onOpenOnboarding = { activeGuide = "onboarding_replay" },
                    )

                    }
                }
                composable(AppRoutes.USER_GUIDE) { entry ->
                    SecondaryNavScene(entry.id, backStackEntry === entry) {
                        UserGuideScreen(
                            categories = GuideEdition.manualCategories,
                            canNavigate = ::canHandleGuideAction,
                            onAction = { action -> handleGuideAction(action, dismissGuideFirst = false) },
                            onOpenWhatsNew = { activeGuide = "whats_new" },
                            onOpenOnboarding = { activeGuide = "onboarding_replay" },
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }

            }

            androidx.compose.animation.AnimatedVisibility(
                visible = drawBottomDock,
                enter = floatingDockEnterTransition(reducedMotion),
                exit = floatingDockExitTransition(reducedMotion),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .mainNavigationGuard(drawBottomDock),
            ) {
                val dockAnimation: AnimationSpec<Float> = remember(opticalDock) {
                    if (opticalDock) {
                        spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium)
                    } else {
                        tween(durationMillis = 320, easing = FastOutSlowInEasing)
                    }
                }
                val selectTab: (Int) -> Unit = { index ->
                    destinations.getOrNull(index)?.let { switchTab(it.route, dockAnimation, tabClick = true) }
                }
                if (lodyGlass) {
                    CompositionLocalProvider(LocalLodyBackdrop provides lodyDockBackdrop) {
                        LodyBottomDock(
                            destinations = destinations,
                            pagerState = pagerState,
                            onSelect = selectTab,
                            modifier = Modifier,
                        )
                    }
                } else if (dockBackdrop != null) {
                    KyantDock(
                        destinations = destinations,
                        pagerState = pagerState,
                        backdrop = dockBackdrop,
                        dockDark = dockDark,
                        onSelect = selectTab,
                        modifier = Modifier,
                    )
                } else {
                    FloatingDock(
                        destinations = destinations,
                        pagerState = pagerState,
                        dockTarget = dockTarget,
                        dockDark = dockDark,
                        onSelect = { index, duration ->
                            destinations.getOrNull(index)?.let {
                                if (opticalDock) switchTab(it.route, dockAnimation, tabClick = true)
                                else switchTab(
                                    it.route,
                                    tween(durationMillis = duration, easing = FastOutSlowInEasing),
                                    continuousDock = true,
                                    tabClick = true,
                                )
                            }
                        },
                        modifier = Modifier,
                    )
                }
            }
                }
            }

            AppUpdateDialogHost(
                pagerState = pagerState,
                homePageIndex = homePageIndex,
                onMain = onMain,
                accountState = accountState,
                currentEntryResumed = visibleBackStackEntryResumed,
                pendingComponentNavigation = launchTarget != null,
                pendingTodoNavigation = openTodo,
                agendaEditorVisible = agendaRequest != null || homeworkRequest != null,
                homeInteractionActiveState = homeInteractionActiveState,
                imeVisible = imeVisible,
                blockingOverlayVisibleState = updateBlockingOverlayState,
                allowManualPrompt = currentRoute == AppRoutes.ABOUT,
            )

            WhatsNewSheet(
                release = currentRelease,
                visible = activeGuide == "whats_new",
                canNavigate = ::canHandleGuideAction,
                onAction = { action -> handleGuideAction(action, dismissGuideFirst = true) },
                onOpenUserGuide = {
                    dismissActiveGuide(markCurrentSeen = true)
                    navController.navigate(AppRoutes.USER_GUIDE) { launchSingleTop = true }
                },
                onDismiss = { dismissActiveGuide(markCurrentSeen = true) },
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = activeGuide == "onboarding" || activeGuide == "onboarding_replay",
                enter = if (reducedMotion) EnterTransition.None else androidx.compose.animation.fadeIn(
                    tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                ),
                exit = if (reducedMotion) ExitTransition.None else androidx.compose.animation.fadeOut(
                    tween(CampusMotion.EXIT_MS, easing = CampusMotion.EaseOutStrong),
                ),
            ) {
                OnboardingOverlay(
                    preferredCampus = prefs.preferredCampus,
                    uiStyle = prefs.uiStyle,
                    onPreferredCampusChange = { campus ->
                        scope.launch { AppGraph.uiPrefsStore.setPreferredCampus(campus) }
                    },
                    onUiStyleChange = { style ->
                        scope.launch { AppGraph.uiPrefsStore.setUiStyle(style) }
                    },
                    onComplete = { openAccount ->
                        val wasFirstRun = activeGuide == "onboarding"
                        dismissActiveGuide(markCurrentSeen = wasFirstRun)
                        if (openAccount) {
                            navController.navigate(AppRoutes.ACCOUNT) { launchSingleTop = true }
                        }
                    },
                    onOpenUserGuide = {
                        val wasFirstRun = activeGuide == "onboarding"
                        dismissActiveGuide(markCurrentSeen = wasFirstRun)
                        navController.navigate(AppRoutes.USER_GUIDE) { launchSingleTop = true }
                    },
                    isReplay = activeGuide == "onboarding_replay",
                )
            }

            // 课表日期入口、周网格日期和周课表卡片都只提交编辑请求；表单、校验
            // 与写入统一由待办插件的宿主处理。
            val pendingAgendaRequest = agendaRequest
            if (todoStore != null && personalScheduleStore != null) {
                AgendaEditorHost(
                    todoStore = todoStore,
                    personalScheduleStore = personalScheduleStore,
                    request = pendingAgendaRequest,
                    // Keep the closing request's anchor through its exit; a new request always replaces it.
                    origin = agendaOrigin?.takeIf { pendingAgendaRequest == null || it.first === pendingAgendaRequest }?.second,
                    onDismiss = {
                        // 按引用判断：旧面板异步完成不能清掉之后重新打开的同日/同 ID
                        // 请求，只有仍是同一请求实例时才关闭。
                        if (agendaRequest === pendingAgendaRequest) {
                            agendaRequest = null
                        }
                    },
                )
            }
            val pendingHomeworkRequest = homeworkRequest
            if (learningAssignments != null) {
                HomeworkEditorHost(
                    access = learningAssignments,
                    request = pendingHomeworkRequest,
                    onDismiss = {
                        if (homeworkRequest === pendingHomeworkRequest) {
                            homeworkRequest = null
                        }
                    },
                )
            }
        }
        }
    }
    }
}

internal suspend fun PagerState.scrollDockContinuously(index: Int, animationSpec: AnimationSpec<Float>) {
    scroll {
        updateTargetPage(index)
        val pageExtent = layoutInfo.pageSize + layoutInfo.pageSpacing
        val distance = (index - currentPage - currentPageOffsetFraction) * pageExtent
        var previous = 0f
        animate(0f, distance, animationSpec = animationSpec) { value, _ ->
            scrollBy(value - previous)
            previous = value
        }
        // Correct subpixel rounding only after the animation completes, never after cancellation.
        updateCurrentPage(index, 0f)
    }
}

@Composable
private fun KyantDock(
    destinations: List<Destination>,
    pagerState: PagerState,
    backdrop: Backdrop,
    dockDark: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetPage = remember(pagerState) { { pagerState.targetPage } }
    val selectTab: (Int) -> Unit = { index ->
        if (index != pagerState.targetPage) onSelect(index)
    }
    LiquidBottomTabs(
        selectedIndex = targetPage,
        onTabSelected = selectTab,
        backdrop = backdrop,
        tabsCount = destinations.size,
        darkTheme = dockDark,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("floating_dock"),
    ) {
        destinations.forEachIndexed { index, destination ->
            val selected = pagerState.targetPage == index
            LiquidBottomTab(
                selected = selected,
                onClick = { selectTab(index) },
                modifier = Modifier
                    .semantics { contentDescription = destination.label }
                    .testTag("tab_${destination.route}"),
            ) {
                Icon(
                    imageVector = if (selected) destination.icon else destination.outlinedIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(23.dp),
                )
            }
        }
    }
}

internal fun pageIndexForRoute(routes: List<String>, route: String): Int = routes.indexOf(route)

internal fun isPagerPageActive(pagerState: PagerState, page: Int): Boolean =
    pagerState.settledPage == page

internal fun resolveCardBalancePageRoute(
    expectedRoute: PluginRouteId,
    registeredRoute: PluginRouteId?,
    balanceCapabilityAvailable: Boolean,
): PluginRouteId? = registeredRoute?.takeIf {
    balanceCapabilityAvailable && it == expectedRoute
}

internal data class HomeOverviewMaskPreference(
    val masked: Boolean,
    val controlEnabled: Boolean,
)

internal fun homeOverviewMaskPreference(storedPrefs: UiPrefs?): HomeOverviewMaskPreference =
    storedPrefs?.let { HomeOverviewMaskPreference(it.homeOverviewMasked, controlEnabled = true) }
        ?: HomeOverviewMaskPreference(masked = true, controlEnabled = false)

/**
 * 日程待办在一级页中的最终归属。
 *
 * [embedTodo] 为 true 时待办独立 tab 从 Pager 移除，[host] 是应渲染
 * `TodoScheduleSection` 的一级页。两个宿主都可用时一级入口始终为四项；所选
 * 宿主缺失时保留已注册的待办 tab，不自动改挂另一页，也不覆盖保存的偏好。
 * [awaitingPreference] 只在一级/二级归属会随尚未读到的偏好改变时置位；
 * 调用方应推迟挂载导航图与消费待办深链，等偏好到达后再按最终层级装配。
 */
internal data class TodoHostResolution(
    val embedTodo: Boolean,
    val host: TodoHostPlacement?,
    val canChooseHost: Boolean,
    val awaitingPreference: Boolean,
)

/**
 * 以最终 UI 快照、实际注册的 Pager 入口和待办能力解析待办宿主。
 *
 * 不按模块名或硬编码插件开关决定；`pagerRoutes` 必须来自最终可见的 bottomNav，
 * 这样未注册为一级入口的页面不会被误当成合页宿主。
 */
internal fun resolveTodoHost(
    pagerRoutes: Set<String>,
    timetablePageRegistered: Boolean,
    focusPageRegistered: Boolean,
    todoPageRegistered: Boolean,
    todoStoreAvailable: Boolean,
    preferredHost: TodoHostPlacement?,
): TodoHostResolution {
    val todoReady = todoPageRegistered && todoStoreAvailable
    val timetableHostAvailable =
        timetablePageRegistered && TIMETABLE_ROUTE.value in pagerRoutes
    val focusHostAvailable = focusPageRegistered && FOCUS_MAIN_ROUTE.value in pagerRoutes
    val bothHostsAvailable = timetableHostAvailable && focusHostAvailable
    val availableHost = when {
        timetableHostAvailable -> TodoHostPlacement.TIMETABLE
        focusHostAvailable -> TodoHostPlacement.FOCUS
        else -> null
    }
    // 待办页面或本机存储缺失时没有槽位，也没有位置可选项。
    // 两个宿主都在时一级入口始终四项，位置只决定槽位所在页；只剩一个宿主时
    // 只有偏好正好指向它才合页，所选宿主缺失则保留独立 tab 且不改写偏好。
    val embedTodo = todoReady && availableHost != null &&
        (bothHostsAvailable || preferredHost == availableHost)
    // 两个宿主且偏好未读到时先不渲染槽位（避免闪错页），但无需等待。
    val selectedHost = if (embedTodo) preferredHost else null
    val canChoose = todoReady && bothHostsAvailable
    // 只剩一个宿主且偏好未读到时，待办是独立 tab 还是二级页还未定，
    // 调用方需等偏好到达后再装配导航图。
    val awaiting = todoReady && availableHost != null &&
        !bothHostsAvailable && preferredHost == null
    return TodoHostResolution(
        embedTodo = embedTodo,
        host = selectedHost,
        canChooseHost = canChoose,
        awaitingPreference = awaiting,
    )
}

/**
 * 合页时从最终插件 tab 快照中移除待办；完整待办列表改由稳定的二级路由承载。
 * 单独保留该过滤规则，便于用真实装配的 bottomNav 做回归，而不是手写路由表。
 */
internal fun visiblePluginTabs(
    tabs: List<PluginBottomNav>,
    todoEmbedded: Boolean,
    diningTabEnabled: Boolean = true,
): List<PluginBottomNav> = tabs.filterNot {
    (todoEmbedded && it.route.value == TODO_ROUTE.value) ||
        (!diningTabEnabled && it.route.value == DiningPlugin.ROUTE.value)
}

/**
 * 五项悬浮胶囊 dock（基于 3beuml/ZZUPocket MIT AppNav 的视觉/覆盖结构）。
 *
 * 触摸区域限于胶囊的矩形边界，页面手势可从周围的透明留白起手。胶囊内的点击
 * 由 Tab 处理，选中泡和图标过渡随 PagerState 的连续位置更新。
 */
@Composable
internal fun FloatingDock(
    destinations: List<Destination>,
    pagerState: PagerState,
    dockTarget: Int?,
    dockDark: Boolean,
    onSelect: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (destinations.isEmpty()) return
    val selectedIndex by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
    val tabInput = rememberCampusTabInput()
    val reducedMotion = rememberCampusReducedMotion()
    val style = LocalUiStyle.current
    if (style == UiStyle.UPC) {
        UpcFloatingDock(
            destinations = destinations,
            pagerState = pagerState,
            dockTarget = dockTarget,
            dockDark = dockDark,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    val glass = style == UiStyle.COMMA_GLASS
    val capsuleTarget = dockTarget ?: selectedIndex
    val reducedAlphas = if (reducedMotion && !glass) {
        rememberReducedSlotAlphas(capsuleTarget, destinations.size)
    } else null
    val scheme = MaterialTheme.colorScheme
    val dockShape = RoundedCornerShape(28.dp)
    val dockColor = when {
        glass -> scheme.surfaceContainerHigh.copy(alpha = if (dockDark) 0.90f else 0.88f)
        dockDark -> scheme.surface
        else -> scheme.surface.copy(alpha = 0.5f)
    }
    val dockElevation = when {
        glass -> if (dockDark) 2.dp else 4.dp
        dockDark -> 1.dp
        else -> 6.dp
    }
    val selectedBubble = when {
        glass -> scheme.onSurface.copy(alpha = if (dockDark) 0.20f else 0.12f)
        dockDark -> scheme.primaryContainer
        else -> scheme.secondaryContainer.copy(alpha = 0.85f)
    }
    val selectedTint = when {
        glass -> scheme.onSurface
        dockDark && !glass -> scheme.onPrimaryContainer
        else -> scheme.primary
    }
    val unselectedTint = scheme.onSurfaceVariant
    val liquidIndicator = if (glass) {
        Modifier.liquidDockIndicator(pagerState, destinations.size, selectedBubble, glassBorder())
    } else Modifier
    val tabIndication = if (glass) null else LocalIndication.current
    val lastIndex = destinations.lastIndex

    val dockContent: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().glassHighlight(dockShape)) {
            val capsule = if (!glass) {
                Modifier.campusTabCapsule(
                    selectedIndex = capsuleTarget,
                    count = destinations.size,
                    color = selectedBubble,
                    input = tabInput,
                    dragPosition = {
                        if (dockTarget == null && pagerState.isScrollInProgress) {
                            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, lastIndex.toFloat())
                        } else null
                    },
                ) { index, size, density, direction ->
                    val slot = size.width.toFloat() / destinations.size
                    val bubble = with(density) { 40.dp.roundToPx() }
                    val logicalLeft = (slot * index + (slot - with(density) { 40.dp.toPx() }) / 2f).roundToInt()
                    val left = (if (direction == LayoutDirection.Rtl) size.width - logicalLeft - bubble else logicalLeft).toFloat()
                    val top = with(density) { 8.dp.roundToPx().toFloat() }
                    Rect(left, top, left + bubble, top + bubble)
                }.campusTabInput(tabInput)
            } else Modifier
            Row(
                Modifier.fillMaxSize().then(liquidIndicator).then(capsule).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                destinations.forEachIndexed { index, destination ->
                    val focusIndicator = if (glass) {
                        val focused = remember { mutableStateOf(false) }
                        Modifier.onFocusChanged { focused.value = it.isFocused }
                            .then(
                                if (focused.value) Modifier.border(1.dp, scheme.primary, CircleShape)
                                else Modifier,
                            )
                    } else Modifier
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(focusIndicator)
                            .selectable(
                                selected = index == selectedIndex,
                                role = Role.Tab,
                                interactionSource = null,
                                indication = tabIndication,
                                onClick = { onSelect(index, tabInput.durationMillis) },
                            )
                            .semantics {
                                contentDescription = destination.label
                            }
                            .testTag("tab_${destination.route}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        DockTabIcon(
                            destination = destination,
                            pagerState = pagerState,
                            index = index,
                            lastIndex = lastIndex,
                            unselectedTint = unselectedTint,
                            selectedTint = selectedTint,
                            reducedSelection = reducedAlphas?.get(index)?.let { alpha -> { alpha.value } },
                        )
                    }
                }
            }
        }
    }

    if (glass) {
        val shadowColor = Color.Black.copy(alpha = if (dockDark) 0.28f else 0.12f)
        Box(
            modifier = modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(56.dp)
                .pointerInput(Unit) { detectTapGestures { } }
                .shadow(
                    elevation = dockElevation,
                    shape = dockShape,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .commaGlassPane(dockShape, dockColor)
                .testTag("floating_dock"),
        ) {
            dockContent()
        }
    } else {
        Surface(
            shape = dockShape,
            color = dockColor,
            tonalElevation = dockElevation,
            shadowElevation = 0.dp,
            border = BorderStroke(
                0.5.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.25f),
                        scheme.outlineVariant.copy(alpha = 0.6f),
                        scheme.outlineVariant.copy(alpha = 0.6f),
                    ),
                ),
            ),
            modifier = modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(56.dp)
                .pointerInput(Unit) { detectTapGestures { } }
                .shadow(
                    elevation = dockElevation,
                    shape = dockShape,
                    clip = false,
                )
                .testTag("floating_dock"),
        ) {
            dockContent()
        }
    }
}

/**
 * 「石油大学」风格专属悬浮胶囊底栏：参考 Apple Music 悬浮标签栏的宽体滑块与高对比层级。
 *
 * - 纯图标宽体胶囊导航（无文字说明），与同心圆角滑块保持 `6.dp` 四周等距呼吸空间；
 * - 浅色采用纯净微光白底与深海校色 `#133F62` 实心宽胶囊滑块 + 纯白高亮图标；
 * - 深色采用明显抬升的烟熏曜石底（#282D38 → #1D212A）+ 顶部高光细边与饱和校色蓝滑块，
 *   保证在纯黑画布与深色卡片之上都清晰悬浮、选中焦点一目了然。
 */
@Composable
internal fun UpcFloatingDock(
    destinations: List<Destination>,
    pagerState: PagerState,
    dockTarget: Int?,
    dockDark: Boolean,
    onSelect: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
    val tabInput = rememberCampusTabInput()
    val reducedMotion = rememberCampusReducedMotion()
    val capsuleTarget = dockTarget ?: selectedIndex
    val dockHeight = 56.dp
    val dockShape = RoundedCornerShape(28.dp)
    val pillHeight = 44.dp
    val pillShape = RoundedCornerShape(22.dp)
    val lastIndex = destinations.lastIndex

    val dockBrush = if (dockDark) {
        Brush.verticalGradient(
            listOf(Color(0xFF282D38), Color(0xFF1D212A)),
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFFFFFFFF), Color(0xFFF6F8FB)),
        )
    }
    val dockBorder = if (dockDark) {
        BorderStroke(
            0.75.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.24f),
                    Color.White.copy(alpha = 0.08f),
                ),
            ),
        )
    } else {
        BorderStroke(
            0.75.dp,
            Brush.verticalGradient(
                listOf(Color(0xFFE3EAF2), Color(0xFFCFD9E4)),
            ),
        )
    }
    val ambientShadow = if (dockDark) {
        Color.Black.copy(alpha = 0.45f)
    } else {
        Color(0xFF0A243B).copy(alpha = 0.14f)
    }
    val spotShadow = if (dockDark) {
        Color.Black.copy(alpha = 0.65f)
    } else {
        Color(0xFF0A243B).copy(alpha = 0.20f)
    }
    val activePillBrush = if (dockDark) {
        Brush.verticalGradient(
            listOf(Color(0xFF174E7D), Color(0xFF11395C)),
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFF1A527E), UPC_BRAND_BLUE),
        )
    }
    val activePillBorder = if (dockDark) {
        BorderStroke(
            0.75.dp,
            Brush.verticalGradient(
                listOf(
                    Color(0xFF6BA8DF).copy(alpha = 0.36f),
                    Color(0xFF4F94D4).copy(alpha = 0.14f),
                ),
            ),
        )
    } else {
        BorderStroke(0.5.dp, Color.White.copy(alpha = 0.22f))
    }
    val selectedPainters = destinations.map { rememberVectorPainter(it.icon) }
    val outlinedPainters = destinations.map { rememberVectorPainter(it.outlinedIcon) }
    val pillClip = remember { Path() }
    val selectedFilter = remember { ColorFilter.tint(Color.White) }
    val unselectedTint = if (dockDark) Color(0xFFA0A9B8) else Color(0xFF566170)
    val unselectedFilter = remember(unselectedTint) { ColorFilter.tint(unselectedTint) }
    val focusRingColor = if (dockDark) Color(0xFF4F94D4) else UPC_BRAND_BLUE

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(dockHeight)
            .pointerInput(Unit) { detectTapGestures { } }
            .shadow(
                elevation = if (dockDark) 12.dp else 10.dp,
                shape = dockShape,
                clip = false,
                ambientColor = ambientShadow,
                spotColor = spotShadow,
            )
            .clip(dockShape)
            .background(dockBrush, dockShape)
            .border(dockBorder, dockShape)
            .testTag("floating_dock"),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
        ) {
            val capsule = Modifier.campusTabCapsule(
                selectedIndex = capsuleTarget,
                count = destinations.size,
                color = Color.White,
                input = tabInput,
                brush = activePillBrush,
                border = activePillBorder,
                rebound = false,
                drawOverlay = { bounds, slotAlpha ->
                    if (bounds != null) {
                        pillClip.rewind()
                        pillClip.addRoundRect(RoundRect(bounds, CornerRadius(minOf(bounds.width, bounds.height) / 2f)))
                    }
                    val slotWidth = size.width / destinations.size
                    fun drawIcon(index: Int, selected: Boolean, opacity: Float) {
                        if (opacity <= 0f) return
                        val visualIndex = if (layoutDirection == LayoutDirection.Rtl) destinations.lastIndex - index else index
                        val scale = if (selected) upcDockIconScale(1f, reducedMotion) else 1f
                        val iconSize = 24.dp.toPx() * scale
                        val left = (visualIndex + 0.5f) * slotWidth - iconSize / 2f
                        val top = (size.height - iconSize) / 2f
                        translate(left, top) {
                            val painter = if (selected) selectedPainters[index] else outlinedPainters[index]
                            val filter = if (selected) selectedFilter else unselectedFilter
                            with(painter) { draw(Size(iconSize, iconSize), alpha = opacity, colorFilter = filter) }
                        }
                    }
                    if (slotAlpha != null) {
                        destinations.indices.forEach { index ->
                            val alpha = slotAlpha(index)
                            drawIcon(index, selected = false, opacity = 1f - alpha)
                            drawIcon(index, selected = true, opacity = alpha)
                        }
                    } else if (bounds != null) {
                        clipPath(pillClip, clipOp = ClipOp.Difference) {
                            destinations.indices.forEach { drawIcon(it, selected = false, opacity = 1f) }
                        }
                        clipPath(pillClip) {
                            destinations.indices.forEach { drawIcon(it, selected = true, opacity = 1f) }
                        }
                    } else {
                        destinations.indices.forEach { drawIcon(it, selected = false, opacity = 1f) }
                    }
                },
                dragPosition = {
                    if (dockTarget == null && pagerState.isScrollInProgress) {
                        (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, lastIndex.toFloat())
                    } else null
                },
            ) { index, size, density, direction ->
                val slot = size.width.toFloat() / destinations.size
                val logicalLeft = slot * index
                val left = if (direction == LayoutDirection.Rtl) size.width - logicalLeft - slot else logicalLeft
                val top = with(density) { ((dockHeight - pillHeight) / 2).toPx() }
                Rect(left, top, left + slot, top + with(density) { pillHeight.toPx() })
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(capsule)
                    .campusTabInput(tabInput)
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                destinations.forEachIndexed { index, destination ->
                    val focused = remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(pillShape)
                            .onFocusChanged { focused.value = it.isFocused }
                            .then(
                                if (focused.value) {
                                    Modifier.border(1.dp, focusRingColor, pillShape)
                                } else {
                                    Modifier
                                },
                            )
                            .selectable(
                                selected = index == selectedIndex,
                                role = Role.Tab,
                                interactionSource = null,
                                indication = null,
                                onClick = { onSelect(index, tabInput.durationMillis) },
                            )
                            .semantics {
                                contentDescription = destination.label
                            }
                            .testTag("tab_${destination.route}"),
                    )
                }
            }
        }
    }
}

internal fun upcDockIconScale(selectedAmount: Float, reducedMotion: Boolean): Float =
    if (reducedMotion) 1f else 1f + 0.08f * selectedAmount

@Composable
private fun DockTabIcon(
    destination: Destination,
    pagerState: PagerState,
    index: Int,
    lastIndex: Int,
    unselectedTint: Color,
    selectedTint: Color,
    reducedSelection: (() -> Float)?,
) {
    fun selectedAmount(): Float = reducedSelection?.invoke() ?: run {
        val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, lastIndex.toFloat())
        (1f - abs(position - index)).coerceIn(0f, 1f)
    }

    Box(Modifier.size(23.dp), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = destination.outlinedIcon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(23.dp).graphicsLayer {
                val amount = selectedAmount()
                alpha = 1f - amount
                colorFilter = ColorFilter.tint(lerp(unselectedTint, selectedTint, amount))
            },
        )
        Icon(
            imageVector = destination.icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(23.dp).graphicsLayer {
                val amount = selectedAmount()
                alpha = amount
                colorFilter = ColorFilter.tint(lerp(unselectedTint, selectedTint, amount))
            },
        )
    }
}

@Composable
private fun AppUpdateDialogHost(
    pagerState: PagerState,
    homePageIndex: Int,
    onMain: Boolean,
    accountState: SchoolAccountState,
    currentEntryResumed: Boolean,
    pendingComponentNavigation: Boolean,
    pendingTodoNavigation: Boolean,
    agendaEditorVisible: Boolean,
    homeInteractionActiveState: State<Boolean>,
    imeVisible: Boolean,
    blockingOverlayVisibleState: State<Boolean>,
    allowManualPrompt: Boolean,
) {
    val homePageSettled by remember(pagerState, homePageIndex, onMain) {
        derivedStateOf {
            onMain &&
                pagerState.currentPage == homePageIndex &&
                pagerState.targetPage == homePageIndex &&
                pagerState.currentPageOffsetFraction == 0f &&
                !pagerState.isScrollInProgress
        }
    }
    val allowAutomaticPrompt = shouldAllowAutomaticUpdatePrompt(
        homePageSettled = homePageSettled,
        accountState = accountState,
        currentEntryResumed = currentEntryResumed,
        pendingComponentNavigation = pendingComponentNavigation,
        pendingTodoNavigation = pendingTodoNavigation,
        agendaEditorVisible = agendaEditorVisible,
        homeInteractionActive = homeInteractionActiveState.value,
        imeVisible = imeVisible,
        blockingOverlayVisible = blockingOverlayVisibleState.value,
    )
    UpdateDialogHost(
        allowAutomaticPrompt = allowAutomaticPrompt,
        allowManualPrompt = allowManualPrompt,
    )
}

internal fun shouldAllowAutomaticUpdatePrompt(
    homePageSettled: Boolean,
    accountState: SchoolAccountState,
    currentEntryResumed: Boolean,
    pendingComponentNavigation: Boolean,
    pendingTodoNavigation: Boolean,
    agendaEditorVisible: Boolean,
    homeInteractionActive: Boolean,
    imeVisible: Boolean,
    blockingOverlayVisible: Boolean,
): Boolean = homePageSettled &&
    !accountState.blocksPersonalSessions &&
    currentEntryResumed &&
    !pendingComponentNavigation &&
    !pendingTodoNavigation &&
    !agendaEditorVisible &&
    !homeInteractionActive &&
    !imeVisible &&
    !blockingOverlayVisible

/** Guards a suspended gesture against later navigation or a changed Pager source. */
internal class MainBackGate {
    private var generation = 0
    private var origin: Pair<Any?, String?>? = null

    fun start(entry: Any?, page: String?): Int {
        generation++
        origin = entry to page
        return generation
    }

    fun interrupt() { generation++; origin = null }

    fun commit(token: Int, entry: Any?, page: String?): Boolean {
        val source = origin
        if (token != generation || source == null || source.first !== entry || source.second != page) return false
        interrupt()
        return true
    }
}

/** Keeps independent origins when a tab opens another tab and then a secondary page. */
internal class MainFocusTrail {
    private data class Source(val key: String, val entry: String, val route: String, var departed: Boolean = false)
    private val sources = mutableListOf<Source>()

    internal fun save(): ArrayList<String> = ArrayList(sources.flatMap {
        listOf(it.key, it.entry, it.route, if (it.departed) "1" else "0")
    })

    companion object {
        fun restore(saved: List<String>): MainFocusTrail = MainFocusTrail().apply {
            saved.chunked(4).filter { it.size == 4 }.forEach {
                sources.add(Source(it[0], it[1], it[2], it[3] == "1"))
            }
        }
        val Saver: Saver<MainFocusTrail, ArrayList<String>> = Saver(
            save = { it.save() },
            restore = { restore(it) },
        )
    }

    fun record(key: String, entry: String, route: String) {
        sources.removeAll { it.entry == entry && it.route == route }
        sources.add(Source(key, entry, route))
    }

    fun hasSource(entry: String, route: String): Boolean = sources.any { it.entry == entry && it.route == route }

    fun observe(entry: String?, route: String?, interactive: Boolean): String? {
        sources.forEach { if (it.entry != entry || it.route != route) it.departed = true }
        if (!interactive) return null
        val index = sources.indexOfLast { it.departed && it.entry == entry && it.route == route }
        if (index < 0) return null
        return sources.removeAt(index).key
    }
}

@Composable
internal fun MainPagerLayer(
    showPreview: Boolean,
    interactive: Boolean,
    previewModifier: Modifier = Modifier,
    previewHome: @Composable () -> Unit,
    content: @Composable (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val fallbackWidth = LocalAdaptiveLayoutInfo.current.widthDp
    var containerWidth by remember(fallbackWidth) { mutableStateOf(fallbackWidth) }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                val measured = with(density) { size.width.toDp() }
                if (measured > 0.dp && measured != containerWidth) {
                    containerWidth = measured
                }
            }
            .mainNavigationGuard(interactive),
    ) {
        if (showPreview) CampusBackPreview(Modifier.fillMaxSize().then(previewModifier)) { previewHome() }
        content(containerWidth)
    }
}

internal fun interruptMainBack(back: CampusBackTransition, gate: MainBackGate, rebound: Boolean) {
    gate.interrupt()
    back.interrupt(rebound = rebound)
}

private fun Modifier.mainNavigationGuard(interactive: Boolean): Modifier {
    if (interactive) return this
    return focusProperties { canFocus = false }
        .onPreviewKeyEvent { true }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
        .clearAndSetSemantics { hideFromAccessibility() }
}

@Composable
private fun SecondaryNavScene(entryId: String, interactive: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().mainNavigationGuard(interactive).appNavScene(entryId to null)) { content() }
}

internal fun mainDefaultEnterTransition(slideSign: Int): EnterTransition =
    campusSlideEnterTransition(slideSign)

internal fun mainDefaultExitTransition(slideSign: Int): ExitTransition =
    campusSlideExitTransition(slideSign)

internal fun mainDefaultPopEnterTransition(slideSign: Int): EnterTransition =
    campusSlidePopEnterTransition(slideSign)

internal fun mainDefaultPopExitTransition(slideSign: Int): ExitTransition =
    campusSlidePopExitTransition(slideSign)

internal fun floatingDockEnterTransition(reducedMotion: Boolean): EnterTransition =
    if (reducedMotion) {
        EnterTransition.None
    } else {
        fadeIn(
            animationSpec = tween(
                durationMillis = 220,
                easing = CampusMotion.EaseOutStrong,
            ),
        ) + slideInVertically(
            animationSpec = tween(
                durationMillis = CampusMotion.TRANSITION_MS,
                easing = CampusMotion.EaseDrawer,
            ),
            initialOffsetY = { height -> height / 2 },
        )
    }

internal fun floatingDockExitTransition(reducedMotion: Boolean): ExitTransition =
    if (reducedMotion) {
        ExitTransition.None
    } else {
        fadeOut(
            animationSpec = tween(
                durationMillis = 160,
                easing = CampusMotion.EaseOutStrong,
            ),
        ) + slideOutVertically(
            animationSpec = tween(
                durationMillis = CampusMotion.EXIT_MS,
                easing = CampusMotion.EaseOutStrong,
            ),
            targetOffsetY = { height -> height / 2 },
        )
    }
