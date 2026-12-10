package com.upcpocket.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.upcpocket.app.card.CardOverviewReader
import com.upcpocket.app.data.prefs.PreferredCampus
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.upcpocket.app.data.prefs.HomeAnniversarySettings
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.power.PowerHomeReader
import com.upcpocket.app.todo.TodoTaskReader
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginSection
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.data.prefs.HomeMottoMode
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.data.prefs.resolveHomeHeroMotto
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.ReorderableModuleColumn
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.glassBackground
import com.upcpocket.app.ui.theme.LocalHasCustomBackground
import com.upcpocket.app.ui.components.normalizeModuleOrder
import com.upcpocket.app.ui.learning.LearningPlatformCatalog
import com.upcpocket.app.ui.nav.filledIcon
import com.upcpocket.app.ui.official.OfficialLink
import com.upcpocket.app.ui.official.OfficialWebCatalog
import com.upcpocket.app.ui.power.rememberGuzhenkouPowerHandoff
import com.upcpocket.app.ui.theme.LocalUiStyle
import java.time.Duration
import java.time.ZoneId
import java.time.YearMonth
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

private val CAMPUS_ZONE = ZoneId.of("Asia/Shanghai")

private fun homeModuleKey(module: HomeModuleId): Any = module.name
private fun homeModuleLabel(module: HomeModuleId): String = module.label
private fun homeModuleTestTag(module: HomeModuleId): String = "home_module_${module.name.lowercase()}"
private fun isHomeModuleGrouped(module: HomeModuleId): Boolean = when (module) {
    HomeModuleId.TIMETABLE, HomeModuleId.TODO, HomeModuleId.TEACHING_WEEK -> false
    HomeModuleId.SERVICES, HomeModuleId.CARD -> true
}

private data class QuickAction(
    val stableKey: String,
    val title: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val focusKey: String? = null,
    val sharedEligible: Boolean = true,
)

internal fun pinnedPluginEntries(
    availableEntries: List<PluginEntry>,
    pinnedIds: Set<String>,
): List<PluginEntry> = availableEntries.filter { it.entryId.value in pinnedIds }

/**
 * 首页固定的官方网页：按全部常规浏览器条目的稳定 ID 匹配，不限定分类或校区。
 *
 * 只包含带 [OfficialLink.serviceId] 的条目；微信交接入口没有 ID，因此不会出现在
 * 首页快捷项。点击仍由调用方交给系统浏览器，不附加登录参数或自动请求。
 */
internal fun pinnedOfficialWebLinks(pinnedIds: Set<String>): List<OfficialLink> =
    OfficialWebCatalog.all.filter { link ->
        link.serviceId?.let(pinnedIds::contains) == true
    }

/**
 * 原生服务与官方网页同名且同时固定时，只给网页版快捷项加「（网页）」后缀，
 * 官方目录本身的名称保持不变。
 */
internal fun officialWebQuickActionTitle(title: String, pinnedNativeTitles: Set<String>): String =
    if (title in pinnedNativeTitles) "$title（网页）" else title

/**
 * 「首页」= 今天的入口和校园服务，不再复制课表或“更多”的整套目录。
 *
 * 页面只展示已激活插件贡献的服务和校园卡区块；官方网页是宿主提供的只读外链
 * 目录，不冒充学校 API。首页不会打开课表服务，也不会为了摘要偷偷发起 CAS 或
 * 校园查询。
 */
@Composable
internal fun HomeScreen(
    serviceEntries: List<PluginEntry>,
    timetableSections: List<PluginSection>,
    cardSections: List<PluginSection>,
    todoSections: List<PluginSection>,
    sectionHost: PluginSectionHost,
    onOpenRoute: (PluginRouteId) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOfficialWeb: () -> Unit,
    onOpenCalendar: () -> Unit = {},
    pinnedServiceIds: Set<String> = UiPrefs.DEFAULT_PINNED_SERVICES,
    onOpenServices: (() -> Unit)? = null,
    onOpenLearningPlatforms: () -> Unit = {},
    moduleOrder: List<HomeModuleId> = HomeModuleId.DEFAULT_ORDER,
    reorderEnabled: Boolean = false,
    onModuleOrderChange: (List<HomeModuleId>) -> Unit = {},
    hiddenHomeModules: Set<HomeModuleId> = emptySet(),
    homeOverviewEnabled: Boolean = true,
    personalAgendaHome: (@Composable () -> Unit)? = null,
    homeAnniversary: HomeAnniversarySettings = HomeAnniversarySettings(),
    homeHeroBannerEnabled: Boolean = true,
    homeMottoEnabled: Boolean = true,
    homeMottoMode: HomeMottoMode = HomeMottoMode.RANDOM_POEM,
    homeCustomMotto: String = "",
    homeOverviewMasked: Boolean = false,
    homeOverviewMaskControlEnabled: Boolean = true,
    onHomeOverviewMaskChange: (Boolean) -> Unit = {},
    onHomeInteractionChanged: (Boolean) -> Unit = {},
    preferredCampus: PreferredCampus? = PreferredCampus.ALL,
    cardService: CardOverviewReader? = null,
    powerService: PowerHomeReader? = null,
    todoStore: TodoTaskReader? = null,
    onOpenCardBalance: () -> Unit = {},
    onOpenTangdaowanPower: () -> Unit = {},
    onOpenGuzhenkouPower: () -> Unit = {},
    onOpenTodo: () -> Unit = {},
    overviewStateOverride: HomeOverviewState? = null,
    returnFocus: CampusBackFocus? = null,
    onNavigateFrom: (String, () -> Unit) -> Unit = { _, go -> go() },
) {
    val context = LocalContext.current
    val pageActive = LocalPluginPageActive.current
    val powerHandoff = rememberGuzhenkouPowerHandoff(pageActive)
    val moment = rememberCampusMoment()
    val today = moment.toLocalDate()
    val localToday = moment.withZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
    val period = homeDayPeriod(moment.hour)
    val dockClearance = LocalDockClearance.current
    val scrollState = rememberScrollState()
    val latestOnHomeInteractionChanged by rememberUpdatedState(onHomeInteractionChanged)
    val heroPoem = remember(today) { selectHomeHeroPoem(today, period) }
    val heroMotto = remember(homeMottoEnabled, homeMottoMode, homeCustomMotto, heroPoem) {
        resolveHomeHeroMotto(
            enabled = homeMottoEnabled,
            mode = homeMottoMode,
            customMotto = homeCustomMotto,
            randomPoem = heroPoem,
        )
    }
    val anniversaryLine = remember(homeAnniversary, today) {
        homeAnniversaryLine(homeAnniversary, today)
    }
    val todoOverviewVisible = HomeModuleId.TODO !in hiddenHomeModules
    val overviewState = overviewStateOverride ?: rememberHomeOverviewState(
        cardService = cardService,
        powerService = powerService,
        todoStore = todoStore,
        month = YearMonth.from(moment),
        enabled = homeOverviewEnabled &&
            HomeModuleId.CARD !in hiddenHomeModules &&
            (cardService != null || powerService != null || (todoOverviewVisible && todoStore != null)),
        includeTodo = todoOverviewVisible,
    )
    val showHeroIllustration = shouldShowHomeHeroIllustration(
        bannerEnabled = homeHeroBannerEnabled,
        hasCustomBackground = LocalHasCustomBackground.current,
    )
    val pinnedEntries = remember(serviceEntries, pinnedServiceIds) {
        pinnedPluginEntries(serviceEntries, pinnedServiceIds)
    }
    val pinnedOfficialLinks = remember(pinnedServiceIds) {
        pinnedOfficialWebLinks(pinnedServiceIds)
    }
    val pinnedEntryTitles = remember(pinnedEntries) {
        pinnedEntries.mapTo(mutableSetOf()) { it.title }
    }
    val actions = remember(
        pinnedEntries,
        pinnedOfficialLinks,
        pinnedEntryTitles,
        pinnedServiceIds,
        onOpenRoute,
        onOpenServices,
        onOpenOfficialWeb,
        onOpenCalendar,
        onOpenLearningPlatforms,
        context,
        powerHandoff,
        onNavigateFrom,
    ) {
        buildList {
            pinnedEntries.forEach { entry ->
                add(
                    QuickAction(
                        stableKey = "entry:${entry.entryId.value}",
                        title = entry.title,
                        icon = entry.icon.filledIcon(),
                        focusKey = "home:entry:${entry.entryId.value}",
                        sharedEligible = entry.route != null,
                        onClick = {
                            entry.route?.let { route ->
                                onNavigateFrom("home:entry:${entry.entryId.value}") { onOpenRoute(route) }
                            }
                        },
                    ),
                )
            }
            pinnedOfficialLinks.forEach { link ->
                add(
                    QuickAction(
                        stableKey = "official:${link.serviceId}",
                        title = officialWebQuickActionTitle(link.title, pinnedEntryTitles),
                        icon = link.icon,
                        onClick = { if (link.serviceId == OfficialWebCatalog.CALENDAR_SERVICE_ID) onNavigateFrom("home:official:calendar", onOpenCalendar) else OfficialWebCatalog.open(context, link, powerHandoff::open) },
                    ),
                )
            }
            // 学习平台是宿主二级页，不是外链；固定后仍打开同一聚合页。
            if (LearningPlatformCatalog.SERVICE_ID in pinnedServiceIds) {
                add(
                    QuickAction(
                        stableKey = "entry:${LearningPlatformCatalog.SERVICE_ID}",
                        title = LearningPlatformCatalog.TITLE,
                        icon = LearningPlatformCatalog.icon,
                        focusKey = "home:entry:${LearningPlatformCatalog.SERVICE_ID}",
                        onClick = {
                            onNavigateFrom("home:entry:${LearningPlatformCatalog.SERVICE_ID}", onOpenLearningPlatforms)
                        },
                    ),
                )
            }
            if (isEmpty()) {
                add(
                    QuickAction(
                        stableKey = "services:choose",
                        title = "选择常用服务",
                        icon = Icons.Outlined.Apps,
                        focusKey = "home:services:choose",
                        onClick = { onNavigateFrom("home:services:choose", onOpenServices ?: onOpenOfficialWeb) },
                    ),
                )
            }
        }
    }
    val normalizedOrder = remember(moduleOrder) {
        normalizeModuleOrder(moduleOrder, HomeModuleId.DEFAULT_ORDER)
    }
    val hasVisibleOverviewCapability = overviewState.hasBalance || overviewState.hasPower ||
        (overviewState.hasTodo && todoOverviewVisible)
    val visibleModules = remember(
        normalizedOrder,
        hiddenHomeModules,
        timetableSections.isNotEmpty(),
        personalAgendaHome != null,
        todoSections.isNotEmpty(),
        cardSections.isNotEmpty(),
        actions.isNotEmpty(),
        overviewState.hasBalance,
        overviewState.hasPower,
        overviewState.hasTodo && todoOverviewVisible,
    ) {
        normalizedOrder.filter { module ->
            module !in hiddenHomeModules && when (module) {
                HomeModuleId.TIMETABLE ->
                    timetableSections.isNotEmpty() || personalAgendaHome != null
                HomeModuleId.TODO -> todoSections.isNotEmpty()
                HomeModuleId.SERVICES -> actions.isNotEmpty()
                HomeModuleId.CARD -> hasVisibleOverviewCapability || cardSections.isNotEmpty()
                HomeModuleId.TEACHING_WEEK -> true
            }
        }
    }
    val onReorderFinished = remember(onModuleOrderChange) {
        { reordered: List<HomeModuleId> ->
            onModuleOrderChange(reordered)
        }
    }

    Scaffold(
        modifier = Modifier
            .glassBackground()
            .pointerInput(pageActive) {
                if (pageActive) awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    latestOnHomeInteractionChanged(true)
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        latestOnHomeInteractionChanged(false)
                    }
                }
            },
        containerColor = if (LocalUiStyle.current.usesGlassMaterials) {
            Color.Transparent
        } else {
            com.upcpocket.app.ui.theme.appScaffoldContainerColor()
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        // Draw the hero behind the status bar; the hero reserves its own status-bar inset.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(
                    state = scrollState,
                    overscrollEffect = null,
                )
                .padding(bottom = 28.dp + dockClearance),
        ) {
            Box(
                modifier = if (returnFocus != null) {
                    Modifier.campusBackFocus(returnFocus, "home:settings", pageActive)
                } else Modifier,
            ) {
                HomeHeroHeader(
                    poem = heroMotto.orEmpty(),
                    showPoem = heroMotto != null,
                    period = period,
                    anniversary = anniversaryLine,
                    showIllustration = showHeroIllustration,
                    onOpenSettings = { onNavigateFrom("home:settings", onOpenSettings) },
                    preferredCampus = preferredCampus,
                    today = today,
                )
            }

                    if (visibleModules.isNotEmpty()) {
                        val adaptive = LocalAdaptiveLayoutInfo.current
                        val renderModule: @Composable (HomeModuleId) -> Unit = { module ->
                            when (module) {
                                HomeModuleId.TIMETABLE -> {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        if (timetableSections.isNotEmpty()) {
                                            timetableSections.forEach { section ->
                                                androidx.compose.runtime.key(section.entryId) {
                                                    section.content(sectionHost)
                                                }
                                            }
                                        } else {
                                            // 课表插件缺失但待办提供个人日历时，首页仍保留
                                            // 稳定的课表模块位置，只展示本机「今日安排」。
                                            personalAgendaHome?.invoke()
                                        }
                                    }
                                }
                                HomeModuleId.TODO -> {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        todoSections.forEach { section ->
                                            androidx.compose.runtime.key(section.entryId) {
                                                section.content(sectionHost)
                                            }
                                        }
                                    }
                                }
                                HomeModuleId.SERVICES -> {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        SectionHeader(
                                            title = "常用服务",
                                            actionLabel = if (onOpenServices != null) "全部服务" else null,
                                            onAction = onOpenServices?.let { go -> { onNavigateFrom("home:services", go) } },
                                            modifier = (if (returnFocus != null) {
                                                Modifier.campusBackFocus(returnFocus, "home:services", pageActive)
                                            } else Modifier).padding(bottom = 2.dp),
                                        )
                                        HomeServiceGrid(actions, keyOf = { it.stableKey }) { action, tileModifier ->
                                            ServiceTile(
                                                action = action,
                                                modifier = tileModifier.then(
                                                    if (returnFocus != null && action.focusKey != null) {
                                                        Modifier.campusBackFocus(returnFocus, action.focusKey, pageActive)
                                                    } else Modifier,
                                                ),
                                            )
                                        }
                                    }
                                }
                                HomeModuleId.TEACHING_WEEK -> HomeTeachingWeekCard(
                                    today = today,
                                    onOpenCalendar = { onNavigateFrom("home:teaching-week", onOpenCalendar) },
                                    modifier = if (returnFocus != null) {
                                        Modifier.campusBackFocus(returnFocus, "home:teaching-week", pageActive)
                                    } else Modifier,
                                )
                                HomeModuleId.CARD -> {
                                    if (hasVisibleOverviewCapability) {
                                        HomeCampusOverview(
                                            state = overviewState,
                                            today = localToday,
                                            campusToday = today,
                                            preferredCampus = preferredCampus,
                                            masked = homeOverviewMasked,
                                            showTodoSummary = todoOverviewVisible,
                                            maskControlEnabled = homeOverviewMaskControlEnabled,
                                            onMaskToggle = onHomeOverviewMaskChange,
                                            onOpenBalance = onOpenCardBalance,
                                            onOpenPower = onOpenTangdaowanPower,
                                            onOpenGuzhenkouPower = onOpenGuzhenkouPower,
                                            onOpenTodo = onOpenTodo,
                                            returnFocus = returnFocus,
                                            onNavigateFrom = onNavigateFrom,
                                        )
                                    } else {
                                        cardSections.forEach { section ->
                                            androidx.compose.runtime.key(section.entryId) {
                                                section.content(sectionHost)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val primaryModules = remember(visibleModules) {
                            visibleModules.filter { it == HomeModuleId.TIMETABLE || it == HomeModuleId.TODO }
                        }
                        val secondaryModules = remember(visibleModules) {
                            visibleModules.filterNot { it == HomeModuleId.TIMETABLE || it == HomeModuleId.TODO }
                        }
                        val useDashboardTwoPane = adaptive.useTwoPaneLayout &&
                            !reorderEnabled &&
                            primaryModules.isNotEmpty() &&
                            secondaryModules.isNotEmpty()

                        Spacer(Modifier.height(if (adaptive.useTwoPaneLayout) 14.dp else 10.dp))
                        if (useDashboardTwoPane) {
                            Row(
                                modifier = Modifier
                                    .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                                    .align(Alignment.CenterHorizontally)
                                    .padding(horizontal = adaptive.horizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1.12f),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    primaryModules.forEach { module ->
                                        androidx.compose.runtime.key(homeModuleKey(module)) {
                                            Box(Modifier.fillMaxWidth().testTag(homeModuleTestTag(module))) {
                                                renderModule(module)
                                            }
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    secondaryModules.forEach { module ->
                                        androidx.compose.runtime.key(homeModuleKey(module)) {
                                            Box(Modifier.fillMaxWidth().testTag(homeModuleTestTag(module))) {
                                                renderModule(module)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            ReorderableModuleColumn(
                                items = visibleModules,
                                key = ::homeModuleKey,
                                scrollState = scrollState,
                                modifier = Modifier
                                    .widthIn(
                                        max = if (adaptive.widthClass == WindowWidthClass.COMPACT) 720.dp else 840.dp,
                                    )
                                    .fillMaxWidth()
                                    .align(Alignment.CenterHorizontally)
                                    .padding(horizontal = adaptive.horizontalPadding),
                                spacing = 14.dp,
                                enabled = reorderEnabled,
                                itemLabel = ::homeModuleLabel,
                                itemTestTag = ::homeModuleTestTag,
                                itemGrouped = ::isHomeModuleGrouped,
                                onReorderFinished = onReorderFinished,
                            ) { module, _ ->
                                renderModule(module)
                            }
                        }
                    }
        }
    }
}

@Composable
private fun rememberCampusMoment(): ZonedDateTime {
    val pageActive = LocalPluginPageActive.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var moment by remember { mutableStateOf(ZonedDateTime.now(CAMPUS_ZONE)) }

    // 只在首页可见且应用处于前台时计时。到时段边界、上海午夜或设备本地午夜
    // 更新一次，分别刷新问候、课表日期和按设备日期计算的待办截止摘要。
    LaunchedEffect(pageActive, lifecycle) {
        if (!pageActive) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = ZonedDateTime.now(CAMPUS_ZONE)
                moment = now
                val nextShanghaiChange = sequenceOf(0, 5, 11, 14, 18)
                    .map { hour -> now.toLocalDate().atTime(hour, 0).atZone(CAMPUS_ZONE) }
                    .map { candidate ->
                        if (candidate.isAfter(now)) candidate else candidate.plusDays(1)
                    }
                    .minBy(ZonedDateTime::toInstant)
                val localNow = now.withZoneSameInstant(ZoneId.systemDefault())
                val nextLocalMidnight = localNow.toLocalDate().plusDays(1)
                    .atStartOfDay(localNow.zone)
                    .withZoneSameInstant(CAMPUS_ZONE)
                val nextChange = if (nextLocalMidnight.toInstant().isBefore(nextShanghaiChange.toInstant())) {
                    nextLocalMidnight
                } else {
                    nextShanghaiChange
                }
                delay(Duration.between(now, nextChange).toMillis().coerceAtLeast(1L))
            }
        }
    }
    return moment
}

@Composable
private fun ServiceTile(
    action: QuickAction,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier.heightIn(min = 56.dp),
        onClick = action.onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = action.icon,
                contentDescription = null,
                size = 32.dp,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = action.title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                // 两列卡片宽度有限，较长的官方网页名可换到第二行，避免只剩省略号。
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
