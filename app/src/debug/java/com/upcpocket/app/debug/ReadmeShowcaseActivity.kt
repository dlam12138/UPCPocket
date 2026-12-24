package com.upcpocket.app.debug

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.upcpocket.app.MainActivity
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.curriculum.CurriculumPlugin
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.CardBindingStatus
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.directory.DirectoryCampus
import com.upcpocket.app.directory.DirectoryPlugin
import com.upcpocket.app.focus.FocusService
import com.upcpocket.app.grades.ui.GradesAccountState
import com.upcpocket.app.grades.ui.GradesCourse
import com.upcpocket.app.grades.ui.GradesCourseNature
import com.upcpocket.app.grades.ui.GradesLevel
import com.upcpocket.app.grades.ui.GradesScore
import com.upcpocket.app.grades.ui.GradesScreenContent
import com.upcpocket.app.grades.ui.GradesSyncState
import com.upcpocket.app.grades.ui.GradesTerm
import com.upcpocket.app.grades.ui.GradesUiState
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginPageHost
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginSection
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.timetable.PromotionTodaySection
import com.upcpocket.app.todo.TodoStore
import com.upcpocket.app.todo.data.TodoTask
import com.upcpocket.app.todo.reminder.TodoReminderAccess
import com.upcpocket.app.ui.calendar.CalendarScreen
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.components.ProvideAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.glassThemeBackdrop
import com.upcpocket.app.ui.components.lody.LocalLodyBackdrop
import com.upcpocket.app.ui.components.lody.lodyBackdropSource
import com.upcpocket.app.ui.components.lody.rememberLodyBackdrop
import com.upcpocket.app.ui.focus.FocusScreen
import com.upcpocket.app.ui.focus.LocalFocusTodoSlot
import com.upcpocket.app.ui.home.HomeMonthlySummary
import com.upcpocket.app.ui.home.HomeOverviewState
import com.upcpocket.app.ui.home.HomePowerCacheReadState
import com.upcpocket.app.ui.home.HomeScreen
import com.upcpocket.app.ui.nav.Destination
import com.upcpocket.app.ui.nav.FloatingDock
import com.upcpocket.app.ui.nav.LodyBottomDock
import com.upcpocket.app.ui.nav.kyant.LiquidBottomTab
import com.upcpocket.app.ui.nav.kyant.LiquidBottomTabs
import com.upcpocket.app.ui.services.ServicesScreen
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import com.upcpocket.app.ui.todo.TodoHomeSection
import com.upcpocket.app.ui.todo.TodoScheduleSection
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Debug-only showcase Activity for capturing real README screenshots across all 4 [UiStyle]s.
 * Login-required data is strictly synthetic in-memory fixtures; never merged into Release.
 */
class ReadmeShowcaseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val screen = intent.getStringExtra("screen") ?: "home"
        val dark = intent.getBooleanExtra("dark", false)
        val uiStyle = intent.getStringExtra("style")
            ?.let { name -> UiStyle.entries.firstOrNull { it.name == name } }
            ?: UiStyle.UPC
        val defaultPreset = when (uiStyle) {
            UiStyle.UPC -> ThemePreset.UPC_BLUE
            UiStyle.LODY_GLASS -> ThemePreset.BLUE
            UiStyle.COMMA_GLASS -> ThemePreset.TEAL
            UiStyle.MATERIAL3 -> ThemePreset.PURPLE
        }
        val preset = intent.getStringExtra("preset")
            ?.let { name -> ThemePreset.entries.firstOrNull { it.name == name } }
            ?: defaultPreset

        setContent {
            CompositionLocalProvider(
                LocalUiStyle provides uiStyle,
                LocalPluginPageActive provides true,
            ) {
                UpcPocketTheme(
                    darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT,
                    preset = preset,
                    uiStyle = uiStyle,
                ) {
                    val lightBars = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                    LaunchedEffect(lightBars, screen) {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = if (screen == "home") false else lightBars
                            isAppearanceLightNavigationBars = lightBars
                        }
                    }
                    ProvideAdaptiveLayoutInfo {
                        GlassEnvironment {
                            val todoStore = remember { ShowcaseTodoStore() }
                            when (screen) {
                                "services" -> ShowcaseMainShell(selectedTab = 2, uiStyle = uiStyle, dark = dark) {
                                    ShowcaseServices(preferredCampus = PreferredCampus.TANGDAOWAN)
                                }
                                "focus" -> ShowcaseMainShell(selectedTab = 3, uiStyle = uiStyle, dark = dark) {
                                    ShowcaseFocus(todoStore)
                                }
                                "grades" -> ShowcaseGrades(onBack = ::finish)
                                "calendar" -> CalendarScreen(onBack = ::finish)
                                "curriculum" -> ShowcaseCurriculum(onBack = ::finish)
                                "directory" -> ShowcaseDirectory(onBack = ::finish)
                                else -> ShowcaseMainShell(selectedTab = 0, uiStyle = uiStyle, dark = dark) {
                                    ShowcaseHome(todoStore)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ShowcaseFocus(todoStore: TodoStore) {
        val service = remember(applicationContext) {
            FocusService(applicationContext) {
                PendingIntent.getActivity(
                    applicationContext,
                    0,
                    Intent(applicationContext, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            }
        }
        CompositionLocalProvider(
            LocalFocusTodoSlot provides {
                TodoScheduleSection(
                    store = todoStore,
                    onOpenAll = {},
                )
            },
        ) {
            FocusScreen(service = service, onOpenStats = {})
        }
    }

    @Composable
    private fun ShowcaseCurriculum(onBack: () -> Unit) {
        val page = remember(applicationContext) {
            val registry = PluginUiRegistry()
            CurriculumPlugin(applicationContext).contribute(registry)
            registry.build().pages.first { it.routeId == CurriculumPlugin.ROUTE }
        }
        val host = remember {
            object : PluginPageHost {
                override fun open(route: PluginRouteId) = Unit
                override fun back() = onBack()
            }
        }
        page.content(host)
    }

    @Composable
    private fun ShowcaseDirectory(onBack: () -> Unit) {
        val page = remember(applicationContext) {
            val registry = PluginUiRegistry()
            DirectoryPlugin(
                context = applicationContext,
                initialCampus = { DirectoryCampus.TANGDAOWAN },
            ).contribute(registry)
            registry.build().pages.first { it.routeId == DirectoryPlugin.ROUTE }
        }
        val host = remember {
            object : PluginPageHost {
                override fun open(route: PluginRouteId) = Unit
                override fun back() = onBack()
            }
        }
        page.content(host)
    }
}

@Composable
private fun ShowcaseMainShell(
    selectedTab: Int,
    uiStyle: UiStyle,
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    val destinations = remember {
        listOf(
            Destination("home", "首页", Icons.Filled.Home, Icons.Outlined.Home, 0),
            Destination("timetable", "课表", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, 5),
            Destination("services", "服务", Icons.Filled.Apps, Icons.Outlined.Apps, 8),
            Destination("focus", "专注", Icons.Filled.Timer, Icons.Outlined.Timer, 10),
        )
    }
    val pagerState = rememberPagerState(initialPage = selectedTab) { destinations.size }
    val lodyBackdrop = rememberLodyBackdrop(
        pageColor = MaterialTheme.colorScheme.surface,
        active = uiStyle == UiStyle.LODY_GLASS,
    )
    val opticalComma = uiStyle == UiStyle.COMMA_GLASS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val pageBackdrop = if (opticalComma) rememberLayerBackdrop() else null
    val themeBackdrop = if (opticalComma) glassThemeBackdrop() else null
    val dockBackdrop = if (pageBackdrop != null && themeBackdrop != null) {
        rememberCombinedBackdrop(themeBackdrop, pageBackdrop)
    } else pageBackdrop

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                .then(if (lodyBackdrop != null) Modifier.lodyBackdropSource(lodyBackdrop) else Modifier),
        ) {
            CompositionLocalProvider(LocalDockClearance provides 96.dp) {
                content()
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            when {
                uiStyle == UiStyle.LODY_GLASS -> {
                    CompositionLocalProvider(LocalLodyBackdrop provides lodyBackdrop) {
                        LodyBottomDock(
                            destinations = destinations,
                            pagerState = pagerState,
                            onSelect = {},
                        )
                    }
                }
                dockBackdrop != null -> {
                    LiquidBottomTabs(
                        selectedIndex = { selectedTab },
                        onTabSelected = {},
                        backdrop = dockBackdrop,
                        tabsCount = destinations.size,
                        darkTheme = dark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            val selected = index == selectedTab
                            LiquidBottomTab(
                                selected = selected,
                                onClick = {},
                                modifier = Modifier.semantics { contentDescription = destination.label },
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
                else -> {
                    FloatingDock(
                        destinations = destinations,
                        pagerState = pagerState,
                        dockTarget = null,
                        dockDark = dark,
                        onSelect = { _, _ -> },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowcaseHome(todoStore: ShowcaseTodoStore) {
    val host = remember {
        object : PluginSectionHost {
            override fun openSchoolAccountSettings() = Unit
            override fun open(route: PluginRouteId) = Unit
        }
    }
    val services = remember { showcaseServiceEntries(UiSurface.HOME_SERVICES) }
    val today = remember {
        PluginSection(
            UiEntryId.parse("timetable.showcase"),
            PluginId.parse("timetable"),
            UiSurface.HOME_TIMETABLE,
            0,
        ) { PromotionTodaySection() }
    }
    val todo = remember(todoStore) {
        PluginSection(
            UiEntryId.parse("todo.showcase"),
            PluginId.parse("todo"),
            UiSurface.HOME_TODO,
            0,
        ) { TodoHomeSection(todoStore, host) }
    }
    val now = System.currentTimeMillis()
    val binding = CardBalanceBinding(
        accountId = SchoolAccountId("preview_readme"),
        studentId = "2099000999",
        credentialGeneration = AccountGeneration(1L),
    )
    val todoTasks by todoStore.tasks.collectAsState()
    val overview = remember(todoTasks) {
        HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, binding),
            balanceSnapshot = DirectCardSnapshot(
                accountId = binding.accountId.value,
                studentId = binding.studentId,
                credentialGeneration = binding.credentialGeneration.value,
                balanceCents = 12850L,
                transitionCents = 0L,
                fetchedAt = now,
            ),
            balanceLoaded = true,
            monthlySummary = HomeMonthlySummary(expenseFen = 38640L, fetchedAt = now),
            monthlyBinding = binding,
            monthlyLoaded = true,
            hasPower = true,
            powerSnapshot = PowerSnapshot(
                building = "14号楼",
                room = "308",
                kwh = "64.2",
                fetchedAt = now,
                campus = PowerCampus.TANGDAOWAN,
            ),
            powerCacheReadState = HomePowerCacheReadState.READY,
            powerHasTarget = true,
            hasTodo = true,
            todoTasks = todoTasks,
        )
    }
    val pinned = remember(services) { services.take(4).map { it.entryId.value }.toSet() }
    HomeScreen(
        serviceEntries = services,
        timetableSections = listOf(today),
        cardSections = emptyList(),
        todoSections = listOf(todo),
        sectionHost = host,
        onOpenRoute = {},
        onOpenSettings = {},
        onOpenOfficialWeb = {},
        pinnedServiceIds = pinned,
        onOpenServices = {},
        preferredCampus = PreferredCampus.TANGDAOWAN,
        homeOverviewMasked = false,
        overviewStateOverride = overview,
    )
}

@Composable
private fun ShowcaseServices(preferredCampus: PreferredCampus) {
    val entries = remember { showcaseServiceEntries(UiSurface.SERVICE_DIRECTORY) }
    val pinned = remember(entries) { entries.take(4).map { it.entryId.value }.toSet() }
    ServicesScreen(
        entries = entries,
        pinnedServiceIds = pinned,
        preferredCampus = preferredCampus,
        onTogglePin = {},
        onOpenRoute = {},
        onOpenOfficialWeb = {},
    )
}

@Composable
private fun ShowcaseGrades(onBack: () -> Unit) {
    val state = remember {
        GradesUiState(
            account = GradesAccountState.READY,
            sync = GradesSyncState.Ready(syncedAtMillis = System.currentTimeMillis()),
            terms = listOf(
                GradesTerm("2025-2026-2", "2025-2026 春季"),
                GradesTerm("2025-2026-1", "2025-2026 秋季"),
            ),
            courses = listOf(
                GradesCourse("c1", "2025-2026-2", "数据结构与算法", "94", GradesScore.Percent(94.0), 4.0, GradesCourseNature("必修", true)),
                GradesCourse("c2", "2025-2026-2", "操作系统原理", "89", GradesScore.Percent(89.0), 3.5, GradesCourseNature("必修", true)),
                GradesCourse("c3", "2025-2026-2", "计算机网络", "91", GradesScore.Percent(91.0), 3.0, GradesCourseNature("必修", true)),
                GradesCourse("c4", "2025-2026-2", "大学英语（四）", "良好", GradesScore.Level(GradesLevel.GOOD), 2.0, GradesCourseNature("必修", true)),
                GradesCourse("c5", "2025-2026-2", "科技写作", "86", GradesScore.Percent(86.0), 1.5, GradesCourseNature("选修", false)),
                GradesCourse("c6", "2025-2026-1", "高等数学（上）", "92", GradesScore.Percent(92.0), 5.0, GradesCourseNature("必修", true)),
                GradesCourse("c7", "2025-2026-1", "线性代数", "95", GradesScore.Percent(95.0), 3.0, GradesCourseNature("必修", true)),
                GradesCourse("c8", "2025-2026-1", "程序设计基础", "优秀", GradesScore.Level(GradesLevel.EXCELLENT), 4.0, GradesCourseNature("必修", true)),
                GradesCourse("c9", "2025-2026-1", "艺术鉴赏", "84", GradesScore.Percent(84.0), 2.0, GradesCourseNature("选修", false)),
            ),
        )
    }
    GradesScreenContent(
        state = state,
        onBack = onBack,
        onSync = {},
        onOpenAccount = {},
        onOpenOfficialPage = {},
    )
}

private fun showcaseServiceEntries(surface: UiSurface): List<PluginEntry> = listOf(
    Triple("assistant.home", "小石子", Triple("AI 校园助手与离线培养方案查询", UiIcon.INSIGHTS, UiCategory.STUDY)),
    Triple("curriculum.home", "公开培养方案", Triple("2023–2026 级课程目录与学分", UiIcon.LIBRARY, UiCategory.STUDY)),
    Triple("grades.home", "成绩与学分", Triple("绩点统计与课程明细分析", UiIcon.INSIGHTS, UiCategory.STUDY)),
    Triple("classroom.free", "空闲教室", Triple("按校区楼栋与节次查询", UiIcon.CLASSROOM, UiCategory.STUDY)),
    Triple("library.seats", "图书馆座位", Triple("楼层区域余位与预约", UiIcon.LIBRARY, UiCategory.STUDY)),
    Triple("card.balance", "校园卡余额", Triple("余额趋势与月度消费汇总", UiIcon.WALLET, UiCategory.LIFE)),
    Triple("power.tangdaowan", "宿舍电量", Triple("唐岛湾与古镇口余电查询", UiIcon.ELECTRICITY, UiCategory.LIFE)),
    Triple("directory.home", "校园通讯录", Triple("办公电话与教师公开名录", UiIcon.APPS, UiCategory.LIFE)),
    Triple("shiguang.home", "石光", Triple("活动信息与学分学时汇总", UiIcon.INSIGHTS, UiCategory.CAMPUS)),
    Triple("serviceportal.home", "e站通", Triple("办事指南与本人事项进度", UiIcon.TODO, UiCategory.CAMPUS)),
).mapIndexed { index, (id, title, meta) ->
    PluginEntry(
        entryId = UiEntryId.parse(id),
        pluginId = PluginId.parse(id.substringBefore('.')),
        surface = surface,
        order = index,
        title = title,
        subtitle = meta.first,
        icon = meta.second,
        route = PluginRouteId.parse(id),
        category = meta.third,
    )
}

private class ShowcaseTodoStore : TodoStore {
    private val now = System.currentTimeMillis()
    override val tasks = MutableStateFlow(
        listOf(
            TodoTask("s1", "整理数据结构实验报告", false, now - 300_000, now, null, null, null, 1, dueAt = now + 7_200_000),
            TodoTask("s2", "复习操作系统第三章", false, now - 240_000, now, null, null, null, 1, dueAt = now + 86_400_000),
            TodoTask("s3", "准备英语课堂展示", false, now - 180_000, now, null, null, null, 1, dueAt = now + 172_800_000),
            TodoTask("s4", "归还图书馆借阅书籍", true, now - 360_000, now, now - 60_000, null, null, 2, dueAt = null),
        ),
    )
    override val pendingOpenTask = MutableStateFlow<String?>(null)
    override fun reminderAccess() = TodoReminderAccess(true, true)
    override suspend fun add(title: String, reminderAt: Long?): TodoTask =
        TodoTask(UUID.randomUUID().toString(), title, false, now, now, null, reminderAt, null, 1)
    override suspend fun edit(id: String, title: String, reminderAt: Long?): Boolean = true
    override suspend fun setCompleted(id: String, completed: Boolean): Boolean = true
    override suspend fun setCompletedIfRevision(id: String, revision: Int, completed: Boolean): TodoTask? = null
    override suspend fun delete(id: String): TodoTask? = null
    override suspend fun restore(task: TodoTask): Boolean = true
    override fun openTask(taskId: String) = Unit
    override fun consumeOpenTask() = Unit
    override fun ensureNotificationChannel() = Unit
    override suspend fun reconcileAll() = Unit
}
