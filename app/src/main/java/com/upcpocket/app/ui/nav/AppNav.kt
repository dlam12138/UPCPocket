/*
 * 悬浮胶囊 dock 的视觉/覆盖层结构移植自 ZZUPocket（3beuml/ZZUPocket），
 * AppNav.kt at commit dda318e9b37d8b65991a965e72fd4dd40b630a20。
 * Copyright (c) 2026 3beuml, MIT License；完整许可见仓库根 LICENSE。
 * 本项目只保留首页、课表（或专注，含本机日程待办）、服务、专注四个一级入口，
 * 并补足 Pager、主题/无障碍与页面安全余量适配。
 */
package com.upcpocket.app.ui.nav

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.AnimationSpec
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kyant.backdrop.Backdrop
import com.upcpocket.app.account.SchoolAccountScreen
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.card.CARD_BALANCE_ROUTE
import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.data.prefs.TodoHostPlacement
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.focus.FOCUS_MAIN_ROUTE
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginBottomNav
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginPageHost
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.power.POWER_TANGDAOWAN_ROUTE
import com.upcpocket.app.timetable.LocalTimetableDisplayPreference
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
import com.upcpocket.app.ui.agenda.rememberTimetablePersonalAgenda
import com.upcpocket.app.ui.todo.AgendaEditorHost
import com.upcpocket.app.ui.todo.AgendaEditorRequest
import com.upcpocket.app.ui.todo.LocalTodoListBack
import com.upcpocket.app.ui.todo.TodoScheduleSection
import com.upcpocket.app.ui.about.AboutScreen
import com.upcpocket.app.ui.about.UpdateDialogHost
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.glassBorder
import com.upcpocket.app.ui.components.glassHighlight
import com.upcpocket.app.ui.components.glassThemeBackdrop
import com.upcpocket.app.ui.components.isGlassSheetVisible
import com.upcpocket.app.ui.components.isModalSheetVisible
import com.upcpocket.app.ui.focus.LocalFocusTodoSlot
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
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class Destination(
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
    icon = Icons.Filled.Home,
    outlinedIcon = Icons.Outlined.Home,
    order = 0,
)

private val hostServices = Destination(
    route = AppRoutes.SERVICES,
    label = "服务",
    icon = Icons.Filled.Apps,
    outlinedIcon = Icons.Outlined.Apps,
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
) {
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
    val onMain = currentRoute == MAIN_ROUTE
    val pluginUi = AppGraph.ui
    // These are resolved from the final post-UI-validation activation set.
    val cardService = AppGraph.cardServiceOrNull
    val powerService = AppGraph.powerServiceOrNull
    val todoStore = AppGraph.todoStoreOrNull
    val context = LocalContext.current
    val personalScheduleStore = AppGraph.personalScheduleStoreOrNull
    // 日程编辑请求跨配置变更与进程重建保存；同一时刻只保留一个请求，
    // 新建与按 ID 编辑互斥，避免同时叠两个表单。
    var agendaRequest by rememberSaveable { mutableStateOf<AgendaEditorRequest?>(null) }
    var homeInteractionActive by remember { mutableStateOf(false) }
    val personalAgenda = rememberTimetablePersonalAgenda(
        store = personalScheduleStore,
        openCreate = { date ->
            agendaRequest = AgendaEditorRequest.Add(date = date, zone = TIMETABLE_ZONE)
        },
        openEdit = { id ->
            agendaRequest = AgendaEditorRequest.EditSchedule(id)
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
    val storedPrefs: UiPrefs? by AppGraph.uiPrefsStore.flow
        .collectAsStateWithLifecycle(initialValue = null)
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
    val pluginDestinations = visiblePluginTabs(pluginUi.bottomNav, todoHost.embedTodo)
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
    // 首页由宿主固定在最左，服务广场排在课表之后；插件 tab 按各自 order 排序合并。
    val destinations = listOf(hostHome) +
        (pluginDestinations + hostServices).sortedWith(compareBy({ it.order }, { it.route }))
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
    val scope = rememberCoroutineScope()
    val tabSwitch = remember { arrayOfNulls<Job>(1) }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val dockVisible = onMain && !imeVisible
    val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = if (dockVisible) DOCK_CLEARANCE + navigationBottom else 0.dp

    /**
     * 四个一级页只由一个 PagerState 表示；不把 tab 压进 NavController。
     *
     * 点击/组件/返回都走这里。二级页存在时先回 main，再平滑切页；重复调用会
     * 取消上一次动画，不会叠加返回栈。
     */
    fun switchTab(
        route: String,
        animationSpec: AnimationSpec<Float> = tween(durationMillis = 320, easing = FastOutSlowInEasing),
    ) {
        val index = pageIndexForRoute(destinationRoutes, route)
        if (index < 0) return
        if (navController.currentDestination?.route != MAIN_ROUTE) {
            navController.popBackStack(MAIN_ROUTE, inclusive = false)
        }
        tabSwitch[0]?.cancel()
        tabSwitch[0] = scope.launch {
            pagerState.animateScrollToPage(
                page = index,
                animationSpec = animationSpec,
            )
        }
    }

    fun openPluginRoute(route: PluginRouteId) {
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
        val link = OfficialWebCatalog.all.firstOrNull {
            it.serviceId == OfficialWebCatalog.GUZHENKOU_POWER_SERVICE_ID
        }
        if (link != null) {
            OfficialWebCatalog.open(context, link)
        } else {
            switchTab(AppRoutes.HOME)
        }
    }

    val pageHost = remember(navController, pagerState, tabRoutes) {
        object : PluginPageHost {
            override fun open(route: PluginRouteId) = openPluginRoute(route)

            override fun back() {
                navController.popBackStack()
            }

            override fun openSchoolAccountSettings() {
                navController.navigate(AppRoutes.ACCOUNT) { launchSingleTop = true }
            }
        }
    }

    val sectionHost = remember(navController, pagerState, tabRoutes) {
        object : PluginSectionHost {
            override fun openSchoolAccountSettings() {
                navController.navigate(AppRoutes.ACCOUNT) { launchSingleTop = true }
            }

            override fun open(route: PluginRouteId) = openPluginRoute(route)
        }
    }

    fun openSettings() {
        navController.navigate(AppRoutes.SETTINGS) { launchSingleTop = true }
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
                openTangdaowanPowerPage()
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

    val homePageIndex = pageIndexForRoute(destinationRoutes, AppRoutes.HOME).coerceAtLeast(0)
    val homePageSettled by remember(pagerState, homePageIndex, onMain) {
        derivedStateOf {
            onMain &&
                pagerState.currentPage == homePageIndex &&
                pagerState.targetPage == homePageIndex &&
                pagerState.currentPageOffsetFraction == 0f &&
                !pagerState.isScrollInProgress
        }
    }
    val allowAutomaticUpdatePrompt = shouldAllowAutomaticUpdatePrompt(
        homePageSettled = homePageSettled,
        accountState = accountState,
        currentEntryResumed = visibleBackStackEntryResumed,
        pendingComponentNavigation = launchTarget != null,
        pendingTodoNavigation = openTodo,
        agendaEditorVisible = agendaRequest != null,
        homeInteractionActive = homeInteractionActive,
        imeVisible = imeVisible,
        blockingOverlayVisible = isModalSheetVisible(),
    )
    val allowManualUpdatePrompt = currentRoute == AppRoutes.ABOUT
    val backToHomeEnabled by remember(pagerState, homePageIndex) {
        derivedStateOf {
            pagerState.currentPage != homePageIndex || pagerState.currentPageOffsetFraction != 0f
        }
    }
    BackHandler(
        enabled = onMain && backToHomeEnabled,
    ) {
        tabSwitch[0]?.cancel()
        tabSwitch[0] = scope.launch {
            pagerState.animateScrollToPage(
                page = homePageIndex,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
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
    val glass = LocalUiStyle.current == UiStyle.LIQUID_GLASS
    // 光学底栏只在 API 33+ 启用；31–32 保留现有 Material 3 底栏。
    val opticalDock = glass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val drawDock = dockVisible && !isGlassSheetVisible()
    val dockBackdrop = if (drawDock && opticalDock) glassThemeBackdrop() else null
    val rootContainerColor = appScaffoldContainerColor()

    CompositionLocalProvider(LocalDockClearance provides dockClearance) {
        Box(
            Modifier
                .fillMaxSize()
                .background(rootContainerColor),
        ) {
            NavHost(
                navController = navController,
                startDestination = MAIN_ROUTE,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    fadeIn(
                        animationSpec = tween(
                            durationMillis = 220,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                    ) + slideInHorizontally(
                        animationSpec = tween(
                            durationMillis = 240,
                            easing = CampusMotion.EaseDrawer,
                        ),
                        initialOffsetX = { width -> width / 10 },
                    )
                },
                exitTransition = {
                    fadeOut(
                        animationSpec = tween(
                            durationMillis = 160,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                    ) + slideOutHorizontally(
                        animationSpec = tween(
                            durationMillis = CampusMotion.EXIT_MS,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                        targetOffsetX = { width -> -width / 12 },
                    )
                },
                popEnterTransition = {
                    fadeIn(
                        animationSpec = tween(
                            durationMillis = 220,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                    ) + slideInHorizontally(
                        animationSpec = tween(
                            durationMillis = 240,
                            easing = CampusMotion.EaseDrawer,
                        ),
                        initialOffsetX = { width -> -width / 10 },
                    )
                },
                popExitTransition = {
                    fadeOut(
                        animationSpec = tween(
                            durationMillis = 160,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                    ) + slideOutHorizontally(
                        animationSpec = tween(
                            durationMillis = CampusMotion.EXIT_MS,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                        targetOffsetX = { width -> width / 12 },
                    )
                },
            ) {
                composable(MAIN_ROUTE) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        // 全部一级页保留状态；活动页由 LocalPluginPageActive 控制自动查询/
                        // 权限/通知消费，预加载不会触发学校登录或刷新。
                        beyondViewportPageCount = destinations.lastIndex.coerceAtLeast(0),
                        userScrollEnabled = !imeVisible,
                        overscrollEffect = null,
                        key = { destinations[it].route },
                    ) { page ->
                        // 只有 Pager 真正稳定落页到其他页时才切换活动状态：
                        // 预加载隐藏页在落页前保持非活动，同时首页竖滑时轻微横向抖动或边缘拖曳
                        // 不会把当前稳定页短暂置为非活动而触发内容重建或高度跳动。
                        val active by remember(pagerState, page) {
                            derivedStateOf { isPagerPageActive(pagerState, page) }
                        }
                        val pageModifier = if (active) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier.fillMaxSize().clearAndSetSemantics { }
                        }
                        CompositionLocalProvider(
                            LocalPluginPageActive provides active,
                            LocalTimetablePersonalAgenda provides personalAgenda,
                        ) {
                            Box(pageModifier) {
                                val destination = destinations.getOrNull(page)
                                when (destination?.route) {
                                    AppRoutes.HOME -> HomeScreen(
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
                                        homePoemEnabled = prefs.homePoemEnabled,
                                        homeOverviewMasked = homeMaskPreference.masked,
                                        homeOverviewMaskControlEnabled = homeMaskPreference.controlEnabled,
                                        onHomeInteractionChanged = { homeInteractionActive = it },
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
                                    AppRoutes.SERVICES -> ServicesScreen(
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
                pluginUi.pages
                    .filterNot { it.routeId.value in tabRoutes }
                    .forEach { page ->
                        composable(page.routeId.value) {
                            if (page.routeId == TODO_ROUTE) {
                                // 合页后的完整待办列表是二级页，顶栏提供明确返回；
                                // 独立 tab 场景不会进入此分支。
                                CompositionLocalProvider(
                                    LocalTodoListBack provides {
                                        navController.popBackStack()
                                    },
                                ) {
                                    page.content(pageHost)
                                }
                            } else {
                                page.content(pageHost)
                            }
                        }
                    }
                composable(AppRoutes.SETTINGS) {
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
                composable(AppRoutes.ACCOUNT) {
                    SchoolAccountScreen(
                        accounts = AppGraph.account,
                        onBack = { navController.popBackStack() },
                        legacyStudentIdHint = legacyCardStudentId.takeIf { it.isNotBlank() },
                    )
                }
                composable(AppRoutes.APPEARANCE) {
                    AppearanceScreen(onBack = { navController.popBackStack() })
                }
                composable(AppRoutes.HOME_SETTINGS) {
                    HomeSettingsScreen(
                        prefs = storedPrefs,
                        onBack = { navController.popBackStack() },
                        onHomeHeroBannerChange = { enabled ->
                            scope.launch { AppGraph.uiPrefsStore.setHomeHeroBannerEnabled(enabled) }
                        },
                        onHomePoemChange = { enabled ->
                            scope.launch { AppGraph.uiPrefsStore.setHomePoemEnabled(enabled) }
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
                composable(AppRoutes.HOME_ANNIVERSARY) { entry ->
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
                composable(AppRoutes.WIDGETS) {
                    WidgetSettingsScreen(onBack = { navController.popBackStack() })
                }
                composable(AppRoutes.OFFICIAL_WEB) {
                    OfficialWebScreen(onBack = { navController.popBackStack() })
                }
                composable(AppRoutes.LEARNING_PLATFORMS) {
                    LearningPlatformsScreen(onBack = { navController.popBackStack() })
                }
                composable(AppRoutes.ABOUT) {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
            }

            UpdateDialogHost(
                allowAutomaticPrompt = allowAutomaticUpdatePrompt,
                allowManualPrompt = allowManualUpdatePrompt,
            )

            // 课表日期入口、周网格日期和周课表卡片都只提交编辑请求；表单、校验
            // 与写入统一由待办插件的宿主处理。
            val pendingAgendaRequest = agendaRequest
            if (pendingAgendaRequest != null && todoStore != null && personalScheduleStore != null) {
                AgendaEditorHost(
                    todoStore = todoStore,
                    personalScheduleStore = personalScheduleStore,
                    request = pendingAgendaRequest,
                    onDismiss = {
                        // 按引用判断：旧面板异步完成不能清掉之后重新打开的同日/同 ID
                        // 请求，只有仍是同一请求实例时才关闭。
                        if (agendaRequest === pendingAgendaRequest) {
                            agendaRequest = null
                        }
                    },
                )
            }

            if (drawDock) {
                val dockAnimation: AnimationSpec<Float> = remember(opticalDock) {
                    if (opticalDock) {
                        spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium)
                    } else {
                        tween(durationMillis = 320, easing = FastOutSlowInEasing)
                    }
                }
                val selectTab: (Int) -> Unit = { index ->
                    destinations.getOrNull(index)?.let { switchTab(it.route, dockAnimation) }
                }
                if (dockBackdrop != null) {
                    KyantDock(
                        destinations = destinations,
                        pagerState = pagerState,
                        backdrop = dockBackdrop,
                        dockDark = dockDark,
                        onSelect = selectTab,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                } else {
                    FloatingDock(
                        destinations = destinations,
                        pagerState = pagerState,
                        dockDark = dockDark,
                        onSelect = selectTab,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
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
): List<PluginBottomNav> = tabs.filterNot {
    todoEmbedded && it.route.value == TODO_ROUTE.value
}

/**
 * 五项悬浮胶囊 dock（基于 3beuml/ZZUPocket MIT AppNav 的视觉/覆盖结构）。
 *
 * 触摸区域限于胶囊的矩形边界，页面手势可从周围的透明留白起手。胶囊内的点击
 * 由 Tab 处理，选中泡和图标过渡随 PagerState 的连续位置更新。
 */
@Composable
private fun FloatingDock(
    destinations: List<Destination>,
    pagerState: PagerState,
    dockDark: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (destinations.isEmpty()) return
    val style = LocalUiStyle.current
    if (style == UiStyle.UPC) {
        UpcFloatingDock(
            destinations = destinations,
            pagerState = pagerState,
            dockDark = dockDark,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    val selectedIndex by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
    // API 31–32 不使用玻璃底栏，保持现有 Material 3 底栏。
    val glass = style == UiStyle.LIQUID_GLASS &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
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
        glass -> scheme.primary.copy(alpha = if (dockDark) 0.24f else 0.16f)
        dockDark -> scheme.primaryContainer
        else -> scheme.secondaryContainer.copy(alpha = 0.85f)
    }
    val selectedTint = when {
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
        BoxWithConstraints(Modifier.fillMaxSize().glassHighlight(dockShape)) {
            val slotWidth = maxWidth / destinations.size
            if (!glass) {
                val bubbleSize = 40.dp
                Box(
                    Modifier
                        .offset {
                            val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, lastIndex.toFloat())
                            val bubbleX = slotWidth * position + (slotWidth - bubbleSize) / 2
                            IntOffset(bubbleX.roundToPx(), 8.dp.roundToPx())
                        }
                        .size(bubbleSize)
                        .background(selectedBubble, CircleShape),
                )
            }
            Row(
                Modifier.fillMaxSize().then(liquidIndicator).selectableGroup(),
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
                                onClick = { onSelect(index) },
                            )
                            .semantics {
                                contentDescription = destination.label
                            }
                            .testTag("tab_${destination.route}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        DockTabIcon(destination, pagerState, index, lastIndex, unselectedTint, selectedTint)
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
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .clip(dockShape)
                .background(dockColor, dockShape)
                .border(glassBorder(0.85.dp), dockShape)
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
 * - 浅色采用纯净微光白底与深海校色 `#133F62` 实心宽胶囊滑块 + 纯白图文；
 * - 深色采用明显抬升的烟熏曜石底（#282D38 → #1D212A）+ 顶部高光细边与饱和校色蓝滑块，
 *   保证在纯黑画布与深色卡片之上都清晰悬浮、选中焦点一目了然。
 */
@Composable
private fun UpcFloatingDock(
    destinations: List<Destination>,
    pagerState: PagerState,
    dockDark: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
    val showLabels = LocalDensity.current.fontScale <= 1.25f
    val dockHeight = 58.dp
    val dockShape = RoundedCornerShape(29.dp)
    val pillHeight = 46.dp
    val pillShape = RoundedCornerShape(23.dp)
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
            listOf(Color(0xFF1F69A8), Color(0xFF144975)),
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
                    Color(0xFF9AD0FF).copy(alpha = 0.50f),
                    Color(0xFF66B8FF).copy(alpha = 0.16f),
                ),
            ),
        )
    } else {
        BorderStroke(0.5.dp, Color.White.copy(alpha = 0.22f))
    }
    val selectedTint = Color.White
    val unselectedTint = if (dockDark) Color(0xFFA0A9B8) else Color(0xFF566170)
    val focusRingColor = if (dockDark) Color(0xFF66B8FF) else UPC_BRAND_BLUE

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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
        ) {
            val slotWidth = maxWidth / destinations.size
            val verticalInset = (dockHeight - pillHeight) / 2
            Box(
                modifier = Modifier
                    .offset {
                        val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, lastIndex.toFloat())
                        IntOffset((slotWidth * position).roundToPx(), verticalInset.roundToPx())
                    }
                    .size(width = slotWidth, height = pillHeight)
                    .clip(pillShape)
                    .background(activePillBrush, pillShape)
                    .border(activePillBorder, pillShape),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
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
                                onClick = { onSelect(index) },
                            )
                            .semantics {
                                contentDescription = destination.label
                            }
                            .testTag("tab_${destination.route}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        UpcDockTabItem(
                            destination = destination,
                            pagerState = pagerState,
                            index = index,
                            lastIndex = lastIndex,
                            unselectedTint = unselectedTint,
                            selectedTint = selectedTint,
                            showLabel = showLabels,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcDockTabItem(
    destination: Destination,
    pagerState: PagerState,
    index: Int,
    lastIndex: Int,
    unselectedTint: Color,
    selectedTint: Color,
    showLabel: Boolean,
) {
    val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, lastIndex.toFloat())
    val selectedAmount = (1f - abs(position - index)).coerceIn(0f, 1f)
    val tint = lerp(unselectedTint, selectedTint, selectedAmount)
    val iconSize = if (showLabel) 20.dp else 23.dp
    val iconScale = 1f + 0.05f * selectedAmount

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = destination.outlinedIcon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { alpha = 1f - selectedAmount },
            )
            Icon(
                imageVector = destination.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { alpha = selectedAmount },
            )
        }
        if (showLabel) {
            Text(
                text = destination.label,
                color = tint,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontWeight = if (selectedAmount > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun DockTabIcon(
    destination: Destination,
    pagerState: PagerState,
    index: Int,
    lastIndex: Int,
    unselectedTint: Color,
    selectedTint: Color,
) {
    val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, lastIndex.toFloat())
    val selectedAmount = (1f - abs(position - index)).coerceIn(0f, 1f)
    val tint = lerp(unselectedTint, selectedTint, selectedAmount)

    Box(Modifier.size(23.dp), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = destination.outlinedIcon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(23.dp).graphicsLayer { alpha = 1f - selectedAmount },
        )
        Icon(
            imageVector = destination.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(23.dp).graphicsLayer { alpha = selectedAmount },
        )
    }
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
