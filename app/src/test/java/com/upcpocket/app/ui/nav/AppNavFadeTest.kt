package com.upcpocket.app.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusBackTransition
import com.upcpocket.app.ui.components.CampusSharedKey
import com.upcpocket.app.ui.components.CampusSharedLayout
import com.upcpocket.app.ui.components.CampusSharedScene
import com.upcpocket.app.ui.components.LocalCampusSharedOrigins
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.campusSharedOrigin
import com.upcpocket.app.ui.components.campusSharedSurface
import com.upcpocket.app.ui.components.campusSharedTitle
import com.upcpocket.app.ui.components.campusSharedTitleFocus
import com.upcpocket.app.ui.components.rememberCampusBackFocus
import com.upcpocket.app.ui.components.rememberCampusBackTransition
import com.upcpocket.app.ui.components.rememberCampusSharedOrigins
import com.upcpocket.app.ui.components.track
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class AppNavFadeTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun destinationsPairWithTheActualOverviewCardAndBackStackEntry() {
        val viewport = IntSize(430, 800)
        val balance = mainSharedDrill(
            AppRoutes.HOME, "home:metric:balance", "main-entry", "balance-entry", "card.balance", viewport, true,
        )!!
        val expense = mainSharedDrill(
            AppRoutes.HOME, "home:metric:monthly_expense", "main-entry", "expense-entry", "card.balance", viewport, true,
        )!!
        assertEquals("home:metric:balance", balance.key.itemId)
        assertEquals("home:metric:monthly_expense", expense.key.itemId)
        assertTrue(balance.key != expense.key)
        assertEquals(MainSharedNavMode.SHARED, mainSharedNavMode(
            "main-entry", "main", "expense-entry", "card.balance", expense, AppRoutes.HOME, viewport, false,
        ))
        assertEquals(MainSharedNavMode.FADE, mainSharedNavMode(
            "main-entry", "main", "expense-entry", "card.balance", balance, AppRoutes.HOME, viewport, false,
        ))
    }

    @Test
    fun focusStatisticsPairsOnlyVisibleTimerSource() {
        val viewport = IntSize(430, 800)
        val focusRoute = com.upcpocket.app.focus.FOCUS_MAIN_ROUTE.value
        val statsRoute = com.upcpocket.app.focus.FOCUS_STATS_ROUTE.value
        val drill = mainSharedDrill(focusRoute, "focus:timer-ring", "main-entry", "stats-entry", statsRoute, viewport, true)!!
        assertEquals(MainSharedNavMode.SHARED, mainSharedNavMode(
            "main-entry", "main", "stats-entry", statsRoute, drill, focusRoute, viewport, false,
        ))
        assertEquals(null, mainSharedDrill(focusRoute, "focus:stats:toolbar", "main-entry", "stats-entry", statsRoute, viewport, true))
        assertEquals(null, mainSharedDrill(focusRoute, "focus:timer-ring", "main-entry", "stats-entry", statsRoute, viewport, false))
        assertEquals(null, mainSharedDrill(AppRoutes.HOME, "focus:timer-ring", "main-entry", "stats-entry", statsRoute, viewport, true))
        assertEquals(MainSharedNavMode.DEFAULT, mainSharedNavMode(
            "main-entry", "main", "stats-entry", statsRoute, null, focusRoute, viewport, false,
        ))
    }

    @Test
    fun sharedPowerEntryRespectsVisiblePagerAndWindow() {
        val viewport = IntSize(430, 800)
        val homePower = mainSharedDrill(
            AppRoutes.HOME, "home:metric:power", "main-entry", "tangdaowan", "power.tangdaowan", viewport, true,
        )!!
        val servicePower = mainSharedDrill(
            AppRoutes.SERVICES, "services:power", "main-entry", "electricity", "power.electricity", viewport, true,
        )!!
        assertEquals("power.tangdaowan", homePower.targetRoute)
        assertEquals("power.electricity", servicePower.targetRoute)
        assertEquals(null, mainSharedDrill(
            AppRoutes.HOME, "home:metric:power", "main-entry", "tangdaowan", "power.tangdaowan", viewport, false,
        ))
        assertEquals(MainSharedNavMode.FADE, mainSharedNavMode(
            "main-entry", "main", "electricity", "power.electricity", servicePower, AppRoutes.HOME, viewport, false,
        ))
        assertEquals(MainSharedNavMode.NONE, mainSharedNavMode(
            "main-entry", "main", "tangdaowan", "power.tangdaowan", homePower, AppRoutes.HOME, IntSize(800, 430), false,
        ))
        assertEquals(MainSharedNavMode.NONE, mainSharedNavMode(
            "main-entry", "main", "tangdaowan", "power.tangdaowan", homePower, AppRoutes.HOME, viewport, true,
        ))
    }

    @Test
    fun sharedDestinationKeepsItsTitleAcrossLoadingAndFailureAndRestoresSourceFocus() {
        lateinit var controller: NavHostController
        val pair = mutableStateOf<CampusSharedKey?>(null)
        val failed = mutableStateOf(false)
        rule.setContent {
            controller = rememberNavController()
            val entry = controller.currentBackStackEntryAsState().value
            val origins = rememberCampusSharedOrigins()
            val focus = rememberCampusBackFocus()
            val originActive = entry?.destination?.route == "source"
            val trail = remember { MainFocusTrail() }
            LaunchedEffect(entry?.id) {
                trail.observe(entry?.id, AppRoutes.HOME, originActive)?.let(focus::request)
            }
            CompositionLocalProvider(LocalCampusSharedOrigins provides origins) {
                CampusSharedLayout(Modifier.size(300.dp, 400.dp)) {
                    NavHost(
                        controller,
                        startDestination = "source",
                        enterTransition = { fadeIn(tween(150)) },
                        exitTransition = { fadeOut(tween(150)) },
                    ) {
                        composable("source") { sourceEntry ->
                            CampusSharedScene(pair.value, this, destination = false) {
                                Column {
                                    val sourceId = "home:metric:monthly_expense"
                                    Box(
                                        Modifier.size(130.dp, 70.dp).testTag("expense")
                                            .campusSharedOrigin(sourceId, originActive)
                                            .campusSharedSurface(sourceId)
                                            .campusBackFocus(focus, sourceId, originActive)
                                            .clickable {
                                                assertTrue(origins.isVisible(sourceId))
                                                trail.record(sourceId, sourceEntry.id, AppRoutes.HOME)
                                                controller.navigate("card.balance")
                                                pair.value = CampusSharedKey(
                                                    AppRoutes.HOME, sourceId, controller.currentBackStackEntry!!.id,
                                                )
                                            },
                                    ) {
                                        Text("本月支出", Modifier.campusSharedTitle("本月支出", sourceId))
                                    }
                                }
                            }
                        }
                        composable("card.balance") { targetEntry ->
                            CampusSharedScene(
                                pair.value?.takeIf { it.destinationEntryId == targetEntry.id },
                                this,
                                destination = true,
                            ) {
                                Column(Modifier.fillMaxSize().campusSharedSurface()) {
                                    Text(
                                        "校园卡余额",
                                        Modifier.testTag("balance_title").campusSharedTitle("校园卡余额")
                                            .campusSharedTitleFocus(active = entry === targetEntry),
                                    )
                                    Text(if (failed.value) "加载失败" else "正在加载")
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag("expense").performClick()
        rule.onNodeWithText("正在加载").assertExists()
        rule.onNodeWithTag("balance_title").assertIsFocused()
        val activePair = rule.runOnIdle { pair.value }
        rule.runOnIdle { failed.value = true }
        rule.onNodeWithText("加载失败").assertExists()
        rule.onNodeWithTag("balance_title").assertIsFocused()
        rule.runOnIdle {
            assertEquals(activePair, pair.value)
            assertTrue(controller.popBackStack())
        }
        rule.onNodeWithTag("expense").assertIsFocused()
        rule.onNodeWithTag("balance_title").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34])
    fun mainPagerPreviewCancelAndCommitUseTheSameHome() {
        lateinit var pager: PagerState
        lateinit var transition: CampusBackTransition
        lateinit var scope: CoroutineScope
        var homeInstances = 0
        var active = false
        var commits = 0
        var gesture: Job? = null
        var events = Channel<Float>(Channel.UNLIMITED)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            pager = rememberPagerState(initialPage = 1, pageCount = { 2 })
            scope = rememberCoroutineScope()
            transition = rememberCampusBackTransition(pager.settledPage, pager.settledPage != 0)
            val home = remember {
                movableContentOf {
                    val pageActive = LocalPluginPageActive.current
                    DisposableEffect(Unit) { homeInstances++; onDispose { homeInstances-- } }
                    SideEffect { active = pageActive }
                    Text("home", Modifier.testTag("home"))
                }
            }
            MainPagerLayer(
                showPreview = transition.showPreview,
                interactive = true,
                previewHome = { CompositionLocalProvider(LocalPluginPageActive provides false) { home() } },
            ) {
                HorizontalPager(state = pager, beyondViewportPageCount = 1) { page ->
                    CompositionLocalProvider(LocalPluginPageActive provides (pager.settledPage == page)) {
                        if (page == 0 && !transition.showPreview) home()
                    }
                }
            }
        }
        fun start() {
            events = Channel(Channel.UNLIMITED)
            gesture = scope.launch {
                transition.track(events.receiveAsFlow(), progress = { it }, edge = { 1 }) {
                    commits++
                    pager.scrollToPage(0)
                }
            }
        }
        rule.runOnIdle { start(); events.trySend(0.4f) }
        rule.mainClock.advanceTimeBy(32)
        rule.runOnIdle { assertEquals(1, pager.settledPage); assertEquals(1, homeInstances); assertTrue(!active) }
        rule.onNodeWithTag("home").assertDoesNotExist()
        rule.runOnIdle { gesture?.cancel() }
        rule.mainClock.advanceTimeBy(1000)
        rule.runOnIdle { assertEquals(1, pager.settledPage); assertEquals(0, commits); start(); events.trySend(0.4f) }
        rule.mainClock.advanceTimeBy(32)
        rule.runOnIdle { events.close() }
        rule.mainClock.advanceTimeBy(1000)
        rule.runOnIdle { assertEquals(0, pager.settledPage); assertEquals(1, commits); assertEquals(1, homeInstances); assertTrue(active) }
        rule.onNodeWithTag("home").assertExists()
    }

    @Test
    @Config(sdk = [34])
    fun threeButtonBackThenTabClickAllowsNextBack() {
        lateinit var transition: CampusBackTransition
        lateinit var scope: CoroutineScope
        val gate = MainBackGate()
        var page = "services"
        var commits = 0
        rule.setContent {
            scope = rememberCoroutineScope()
            transition = rememberCampusBackTransition(Unit, enabled = true)
        }
        fun back() {
            scope.launch {
                val token = gate.start("main", page)
                transition.track(emptyFlow<Float>(), progress = { it }, edge = { 0 }) {
                    if (gate.commit(token, "main", page)) {
                        commits++
                        page = "home"
                    }
                }
            }
        }
        rule.runOnIdle { back() }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals("home", page)
            interruptMainBack(transition, gate, rebound = true)
            page = "services"
            back()
        }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals("home", page); assertEquals(2, commits) }
    }

    @Test fun focusTrailSurvivesSaveAndRestore() {
        val trail = MainFocusTrail()
        trail.record("home:services", "main-entry", "home")
        trail.observe("main-entry", "services", true)
        trail.record("services:card", "main-entry", "services")
        trail.observe("detail-entry", "services", false)
        val restored = MainFocusTrail.restore(trail.save())
        assertEquals("services:card", restored.observe("main-entry", "services", true))
        assertEquals("home:services", restored.observe("main-entry", "home", true))
    }

    @Test fun focusTrailRestoresSecondarySourceBeforeOriginalTabSource() {
        val trail = MainFocusTrail()
        trail.record("home:services", "main", "home")
        assertEquals(null, trail.observe("main", "home", true))
        assertEquals(null, trail.observe("main", "services", true))
        trail.record("services:card", "main", "services")
        assertEquals(null, trail.observe("detail", "services", true))
        assertEquals(null, trail.observe("main", "services", false))
        assertEquals("services:card", trail.observe("main", "services", true))
        assertEquals(null, trail.observe("main", "services", true))
        assertEquals("home:services", trail.observe("main", "home", true))
        assertEquals(null, trail.observe("main", "home", true))
    }

    @Test fun mainBackGateRejectsStaleOrRepeatedCommits() {
        val gate = MainBackGate()
        val main = Any()
        val otherEntry = Any()
        val cancelled = gate.start(main, "services")
        gate.interrupt()
        assertTrue(!gate.commit(cancelled, main, "services"))

        val changedTab = gate.start(main, "services")
        assertTrue(!gate.commit(changedTab, main, "timetable"))
        assertTrue(!gate.commit(changedTab, otherEntry, "services"))
        val latest = gate.start(main, "services")
        assertTrue(!gate.commit(changedTab, main, "services"))
        assertTrue(gate.commit(latest, main, "services"))
        assertTrue(!gate.commit(latest, main, "services"))
    }

    @Test fun fourPageDockScrollIsContinuousAndLatestTargetWinsInBothDirections() {
        val direction = mutableStateOf(LayoutDirection.Ltr)
        lateinit var pager: PagerState
        lateinit var scope: CoroutineScope
        var job: Job? = null
        var bounds = IntSize.Zero
        val sizes = mutableSetOf<IntSize>()
        var firstPageX = 0f
        rule.setContent {
            pager = rememberPagerState(pageCount = { 4 })
            scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.size(240.dp).onSizeChanged {
                        bounds = it
                        sizes.add(it)
                    },
                ) { page ->
                    Box(Modifier.fillMaxSize().onGloballyPositioned {
                        if (page == 0) firstPageX = it.positionInRoot().x
                    })
                }
            }
        }
        rule.mainClock.autoAdvance = false
        for (layoutDirection in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            rule.runOnIdle {
                direction.value = layoutDirection
                job = scope.launch { pager.scrollToPage(0) }
            }
            rule.mainClock.advanceTimeBy(32)
            rule.waitForIdle()
            val startX = firstPageX
            val originalBounds = bounds
            rule.runOnIdle { job = scope.launch { pager.scrollDockContinuously(3, tween(420)) } }
            rule.mainClock.advanceTimeBy(64)
            rule.runOnIdle {
                val position = pager.currentPage + pager.currentPageOffsetFraction
                assertTrue("first frames must not pre-position", position > 0f && position < 1f)
                assertEquals(originalBounds, bounds)
                assertTrue(if (layoutDirection == LayoutDirection.Ltr) firstPageX < startX else firstPageX > startX)
                job?.cancel()
                job = scope.launch { pager.scrollDockContinuously(0, tween(420)) }
            }
            rule.mainClock.advanceTimeBy(500)
            rule.runOnIdle {
                assertEquals(0, pager.settledPage)
                assertEquals(0, pager.currentPage)
                assertEquals(0f, pager.currentPageOffsetFraction, 0f)
                assertEquals(originalBounds, bounds)
                job = scope.launch { pager.scrollDockContinuously(3, tween(420)) }
            }
            rule.mainClock.advanceTimeBy(500)
            rule.runOnIdle {
                assertEquals(3, pager.settledPage)
                assertEquals(3, pager.currentPage)
                assertEquals(0f, pager.currentPageOffsetFraction, 0f)
            }
        }
        assertEquals(1, sizes.size)
    }

    @Test fun swipeThresholdAndDirectionRespectBoundsAndRtl() {
        assertEquals(1, swipeTarget(1, 4, -15f, 20f, false))
        assertEquals(2, swipeTarget(1, 4, -30f, 20f, false))
        assertEquals(0, swipeTarget(1, 4, -30f, 20f, true))
        assertEquals(0, swipeTarget(0, 4, 30f, 20f, false))
    }

    @Test fun rapidSlotChangesUseLatestTarget() {
        val selected = mutableIntStateOf(0)
        var alphas = emptyList<androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>>()
        rule.mainClock.autoAdvance = false
        rule.setContent { alphas = rememberReducedSlotAlphas(selected.intValue, 3) }
        rule.mainClock.advanceTimeBy(32)
        rule.runOnIdle { selected.intValue = 1 }
        rule.mainClock.advanceTimeBy(64)
        rule.runOnIdle { selected.intValue = 2 }
        rule.mainClock.advanceTimeBy(250)
        rule.runOnIdle {
            assertTrue(alphas[0].value < 0.01f)
            assertTrue(alphas[1].value < 0.01f)
            assertTrue(alphas[2].value > 0.99f)
        }
    }

    @Test
    @Config(qualifiers = "w480dp-h800dp")
    fun sceneChangeDoesNotRetainOldSemantics() {
        val scene = mutableStateOf("first")
        var disposals = 0
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                AppNavFade(
                    scene.value, retainScene = true, enabled = true, securityKey = Unit,
                    modifier = Modifier.size(240.dp),
                ) {
                    DisposableEffect(Unit) { onDispose { disposals++ } }
                    Box(Modifier.fillMaxSize().appNavScene(scene.value)) { Text(scene.value) }
                }
            }
        }
        rule.onNodeWithText("first").assertExists()
        rule.mainClock.autoAdvance = false
        fun show(value: String) {
            rule.runOnIdle { scene.value = value }
            repeat(2) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
            }
        }
        show("second")
        rule.onNodeWithText("first").assertDoesNotExist()
        rule.onNodeWithText("second").assertExists()
        show("third")
        rule.onNodeWithText("first").assertDoesNotExist()
        rule.onNodeWithText("second").assertDoesNotExist()
        rule.onNodeWithText("third").assertExists()
        show("first")
        rule.onNodeWithText("first").assertExists()
        rule.onNodeWithText("second").assertDoesNotExist()
        rule.onNodeWithText("third").assertDoesNotExist()
        show("second")
        rule.mainClock.advanceTimeBy(250)
        rule.waitForIdle()
        rule.onNodeWithText("first").assertDoesNotExist()
        rule.onNodeWithText("second").assertExists()
        rule.runOnIdle { assertEquals(0, disposals) }
    }

    @Test fun cancelledHorizontalGestureDoesNotSelectPage() {
        var selected = 1
        rule.setContent {
            Box(Modifier.size(200.dp).testTag("pager").reducedPagerGesture(
                enabled = true, page = { selected }, count = 3, rtl = false,
                onSelect = { selected = it },
            ))
        }
        rule.onNodeWithTag("pager").performTouchInput {
            down(Offset(centerX, centerY))
            moveBy(Offset(-80f, 0f))
            cancel()
        }
        rule.runOnIdle { assertEquals(1, selected) }
    }

    @Test fun gestureUsesLatestSelectionCallback() {
        val generation = mutableIntStateOf(0)
        var called = -1
        rule.setContent {
            val current = generation.intValue
            Box(Modifier.size(200.dp).testTag("pager").reducedPagerGesture(
                enabled = true, page = { 1 }, count = 3, rtl = false,
                onSelect = { called = current },
            ))
        }
        rule.runOnIdle { generation.intValue = 1 }
        rule.onNodeWithTag("pager").performTouchInput {
            down(Offset(centerX, centerY))
            moveBy(Offset(-120f, 0f))
            up()
        }
        rule.runOnIdle { assertEquals(1, called) }
    }
}
