package com.upcpocket.app.ui.nav

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.lody.LocalLodyBackdrop
import com.upcpocket.app.ui.components.lody.lodyBackdropSource
import com.upcpocket.app.ui.components.lody.rememberLodyBackdrop
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpcFloatingDockUiTest {

    private val durationScale = mutableFloatStateOf(0f)
    private val motionScale = object : MotionDurationScale {
        override val scaleFactor: Float get() = durationScale.floatValue
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>(effectContext = motionScale)

    private val testDestinations = listOf(
        Destination(
            route = AppRoutes.HOME,
            label = "首页",
            icon = Icons.Filled.Home,
            outlinedIcon = Icons.Outlined.Home,
            order = 0,
        ),
        Destination(
            route = "timetable.week",
            label = "课表",
            icon = Icons.Filled.CalendarMonth,
            outlinedIcon = Icons.Outlined.CalendarMonth,
            order = 1,
        ),
        Destination(
            route = AppRoutes.SERVICES,
            label = "服务",
            icon = Icons.Filled.GridView,
            outlinedIcon = Icons.Outlined.GridView,
            order = 2,
        ),
        Destination(
            route = "focus",
            label = "专注",
            icon = Icons.Filled.Timer,
            outlinedIcon = Icons.Outlined.Timer,
            order = 3,
        ),
    )

    @Test
    fun `upc floating dock renders tabs switches selection and exposes accessibility descriptions`() {
        var dark by mutableStateOf(false)
        val selectedCallbacks = mutableListOf<Int>()

        rule.setContent {
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            val scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme(
                    darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT,
                    uiStyle = UiStyle.UPC,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(testDestinations[page].route)
                            }
                        }
                        FloatingDock(
                            destinations = testDestinations,
                            pagerState = pagerState,
                            dockTarget = null,
                            dockDark = dark,
                            onSelect = { index, _ ->
                                selectedCallbacks += index
                                scope.launch { pagerState.scrollToPage(index) }
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }

        listOf(false, true).forEach { isDark ->
            rule.runOnIdle { dark = isDark }
            rule.onNodeWithTag("floating_dock").assertIsDisplayed()

            testDestinations.forEach { destination ->
                rule.onNodeWithTag("tab_${destination.route}")
                    .assertIsDisplayed()
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                rule.onNodeWithContentDescription(destination.label).assertIsDisplayed()
            }

            val dockBounds = rule.onNodeWithTag("floating_dock").fetchSemanticsNode().boundsInRoot
            val tabBounds = testDestinations.map {
                rule.onNodeWithTag("tab_${it.route}").fetchSemanticsNode().boundsInRoot
            }
            assertTrue(tabBounds.all { it.left >= dockBounds.left && it.right <= dockBounds.right })
            tabBounds.zipWithNext().forEach { (left, right) ->
                assertEquals(left.width, right.width, 1f)
                assertEquals(left.right, right.left, 1f)
            }

            selectedCallbacks.clear()
            listOf(1, 2, 3, 0).forEach { targetIndex ->
                val target = testDestinations[targetIndex]
                rule.onNodeWithTag("tab_${target.route}").performClick()
                rule.waitForIdle()

                testDestinations.forEachIndexed { index, destination ->
                    val node = rule.onNodeWithTag("tab_${destination.route}")
                    if (index == targetIndex) {
                        node.assertIsSelected()
                    } else {
                        node.assertIsNotSelected()
                    }
                }
            }
            assertEquals(listOf(1, 2, 3, 0), selectedCallbacks)
        }
    }
    private fun dockPixels(): Bitmap {
        val bounds = rule.onNodeWithTag("floating_dock").fetchSemanticsNode().boundsInWindow
        lateinit var result: Bitmap
        rule.runOnIdle {
            val decor = rule.activity.window.decorView
            val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            fun invalidateTree(view: android.view.View) {
                view.invalidate()
                if (view is android.view.ViewGroup) {
                    for (index in 0 until view.childCount) invalidateTree(view.getChildAt(index))
                }
            }
            invalidateTree(decor)
            decor.draw(Canvas(bitmap))
            val location = IntArray(2)
            decor.getLocationInWindow(location)
            val left = (bounds.left - location[0]).toInt().coerceAtLeast(0)
            val top = (bounds.top - location[1]).toInt().coerceAtLeast(0)
            val right = (bounds.right - location[0]).toInt().coerceAtMost(bitmap.width)
            val bottom = (bounds.bottom - location[1]).toInt().coerceAtMost(bitmap.height)
            result = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        }
        return result
    }

    @Test
    fun `reduced motion fades in fixed slots and reverses from the current frame`() {
        var target by mutableStateOf(0)
        rule.setContent {
            val pager = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            UpcPocketTheme(darkMode = DarkMode.LIGHT, uiStyle = UiStyle.UPC) {
                CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                    Box(Modifier.fillMaxSize()) {
                        FloatingDock(
                            destinations = testDestinations,
                            pagerState = pager,
                            dockTarget = target,
                            dockDark = false,
                            onSelect = { index, _ -> target = index },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        rule.mainClock.autoAdvance = false
        fun reds(): Pair<Float, Float> {
            val image = dockPixels()
            // Sample inside each pill, away from the icon and rounded edges.
            val y = image.height / 4
            return android.graphics.Color.red(image.getPixel(image.width / 8, y)) / 255f to
                android.graphics.Color.red(image.getPixel(image.width * 3 / 8, y)) / 255f
        }
        val initial = reds()
        rule.runOnIdle { target = 1; Snapshot.sendApplyNotifications() }
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.advanceTimeBy(64)
        val middle = reds()
        assertTrue("initial=$initial middle=$middle", middle.first > initial.first && middle.second < initial.second)
        rule.runOnIdle { target = 0; Snapshot.sendApplyNotifications() }
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        val reversed = reds()
        assertTrue(kotlin.math.abs(reversed.first - middle.first) < 0.2f)
        rule.mainClock.advanceTimeBy(200)
        val end = reds()
        assertTrue(kotlin.math.abs(end.first - initial.first) < 0.05f)
        assertTrue(kotlin.math.abs(end.second - initial.second) < 0.05f)
    }

    @Test
    fun `icon scale stays fixed across selection when motion is reduced`() {
        listOf(0f, 0.5f, 1f).forEach { amount ->
            assertEquals(1f, upcDockIconScale(amount, reducedMotion = true), 0f)
        }
        assertEquals(1.08f, upcDockIconScale(1f, reducedMotion = false), 0.0001f)
    }

    @Test
    fun `normal motion stretches between slots and settles on target`() {
        durationScale.floatValue = 1f
        var target by mutableStateOf(0)
        rule.setContent {
            val pager = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            UpcPocketTheme(darkMode = DarkMode.LIGHT, uiStyle = UiStyle.UPC) {
                CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                    Box(Modifier.fillMaxSize()) {
                        FloatingDock(
                            destinations = testDestinations,
                            pagerState = pager,
                            dockTarget = target,
                            dockDark = false,
                            onSelect = { index, _ -> target = index },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        rule.mainClock.autoAdvance = false
        fun pillBounds(): androidx.compose.ui.geometry.Rect {
            val pixels = dockPixels()
            var left = pixels.width
            var right = -1
            var top = pixels.height
            var bottom = -1
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val color = pixels.getPixel(x, y)
                val red = android.graphics.Color.red(color)
                val blue = android.graphics.Color.blue(color)
                if (red < 64 && blue > red * 1.2f) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                    top = minOf(top, y)
                    bottom = maxOf(bottom, y)
                }
            }
            assertTrue("Pill pixels must be visible", right >= left && bottom >= top)
            return androidx.compose.ui.geometry.Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        }
        val initial = pillBounds()
        rule.runOnIdle { target = 1; Snapshot.sendApplyNotifications() }
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.advanceTimeBy(112)
        val middle = pillBounds()
        assertTrue("initial=$initial middle=$middle", middle.center.x > initial.center.x)
        assertTrue(middle.width > initial.width)
        assertTrue(middle.height < initial.height)
        rule.mainClock.advanceTimeBy(500)
        val end = pillBounds()
        assertTrue(middle.center.x < end.center.x)
        assertEquals(initial.width, end.width, 3f)
        assertEquals(initial.height, end.height, 3f)
    }

    @Test
    fun `cross page pager movement keeps uncovered target icon dark on light dock`() {
        durationScale.floatValue = 1f
        var target by mutableStateOf<Int?>(null)
        lateinit var observedPager: PagerState
        rule.setContent {
            val pager = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            observedPager = pager
            val scope = rememberCoroutineScope()
            UpcPocketTheme(darkMode = DarkMode.LIGHT, uiStyle = UiStyle.UPC) {
                CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                    Box(Modifier.fillMaxSize()) {
                        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { }
                        FloatingDock(
                            destinations = testDestinations,
                            pagerState = pager,
                            dockTarget = target,
                            dockDark = false,
                            onSelect = { index, _ ->
                                target = index
                                scope.launch {
                                    pager.scrollDockContinuously(index, tween(420))
                                    target = null
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        rule.mainClock.autoAdvance = false
        fun slotInk(index: Int): Pair<Int, Int> {
            val image = dockPixels()
            val centerX = image.width * (index * 2 + 1) / 8
            val centerY = image.height / 2
            val radius = image.height / 5
            var darkPixels = 0
            for (y in centerY - radius..centerY + radius) {
                for (x in centerX - radius..centerX + radius) {
                    val color = image.getPixel(x, y)
                    val red = android.graphics.Color.red(color)
                    val green = android.graphics.Color.green(color)
                    val blue = android.graphics.Color.blue(color)
                    if (red in 45..160 && green in 45..170 && blue in 45..190) darkPixels++
                }
            }
            return darkPixels to android.graphics.Color.red(image.getPixel(centerX, image.height / 4))
        }
        rule.onNodeWithTag("tab_focus").performClick()
        Snapshot.sendApplyNotifications()
        var uncoveredPage = -1
        var uncoveredInk = 0
        repeat(24) {
            rule.mainClock.advanceTimeByFrame()
            val page = rule.runOnIdle { observedPager.currentPage }
            if (page in 1..3 && uncoveredPage < 0) {
                val (ink, backgroundRed) = slotInk(page)
                if (backgroundRed > 200) {
                    uncoveredPage = page
                    uncoveredInk = ink
                }
            }
        }
        assertTrue("Pager must reach an uncovered slot", uncoveredPage in 1..3)
        assertTrue("The uncovered page icon must remain visible", uncoveredInk > 5)
        rule.mainClock.advanceTimeBy(500)
        assertEquals(3, rule.runOnIdle { observedPager.currentPage })
        assertTrue("The settled selected icon must not leave a dark outline", slotInk(3).first < uncoveredInk)

    }

    @Test
    fun `upc dock pill settles without post-arrival width jitter`() {
        durationScale.floatValue = 1f
        var target by mutableStateOf(0)
        rule.setContent {
            val pager = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            UpcPocketTheme(darkMode = DarkMode.LIGHT, uiStyle = UiStyle.UPC) {
                CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                    Box(Modifier.fillMaxSize()) {
                        FloatingDock(
                            destinations = testDestinations,
                            pagerState = pager,
                            dockTarget = target,
                            dockDark = false,
                            onSelect = { index, _ -> target = index },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        rule.mainClock.autoAdvance = false
        fun pillWidth(): Float {
            val pixels = dockPixels()
            var left = pixels.width
            var right = -1
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val color = pixels.getPixel(x, y)
                val red = android.graphics.Color.red(color)
                val blue = android.graphics.Color.blue(color)
                if (red < 64 && blue > red * 1.2f) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                }
            }
            assertTrue("Pill pixels must be visible", right >= left)
            return (right - left).toFloat()
        }

        rule.runOnIdle { target = 2; Snapshot.sendApplyNotifications() }
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.advanceTimeBy(280)
        val tailWidths = mutableListOf<Float>()
        repeat(10) {
            rule.mainClock.advanceTimeBy(16)
            tailWidths += pillWidth()
        }
        rule.mainClock.advanceTimeBy(200)
        val settledWidth = pillWidth()
        assertTrue(
            "Expected no contraction below settled width ($settledWidth), tail=$tailWidths",
            tailWidths.all { it >= settledWidth - 2f },
        )
    }

    @Test
    fun `lody bottom dock renders tabs switches selection and exposes accessibility descriptions`() {
        var dark by mutableStateOf(false)
        val selectedCallbacks = mutableListOf<Int>()

        rule.setContent {
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { testDestinations.size })
            val scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalUiStyle provides UiStyle.LODY_GLASS) {
                UpcPocketTheme(
                    darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT,
                    uiStyle = UiStyle.LODY_GLASS,
                ) {
                    val backdrop = rememberLodyBackdrop(MaterialTheme.colorScheme.surface, active = true)
                    CompositionLocalProvider(LocalLodyBackdrop provides backdrop) {
                        Box(Modifier.fillMaxSize()) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .lodyBackdropSource(backdrop),
                            ) { page ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(testDestinations[page].route)
                                }
                            }
                            LodyBottomDock(
                                destinations = testDestinations,
                                pagerState = pagerState,
                                onSelect = { index ->
                                    selectedCallbacks += index
                                    scope.launch { pagerState.scrollToPage(index) }
                                },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }

        listOf(false, true).forEach { isDark ->
            rule.runOnIdle { dark = isDark }
            rule.onNodeWithTag("floating_dock").assertIsDisplayed()

            testDestinations.forEach { destination ->
                rule.onNodeWithTag("tab_${destination.route}")
                    .assertIsDisplayed()
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                rule.onNodeWithContentDescription(destination.label).assertIsDisplayed()
            }

            val dockBounds = rule.onNodeWithTag("floating_dock").fetchSemanticsNode().boundsInRoot
            val tabBounds = testDestinations.map {
                rule.onNodeWithTag("tab_${it.route}").fetchSemanticsNode().boundsInRoot
            }
            assertTrue(tabBounds.all { it.left >= dockBounds.left && it.right <= dockBounds.right })
            tabBounds.zipWithNext().forEach { (left, right) ->
                assertEquals(left.width, right.width, 1f)
                assertEquals(left.right, right.left, 1f)
            }

            selectedCallbacks.clear()
            listOf(1, 2, 3, 0).forEach { targetIndex ->
                val target = testDestinations[targetIndex]
                rule.onNodeWithTag("tab_${target.route}").performClick()
                rule.waitForIdle()

                testDestinations.forEachIndexed { index, destination ->
                    val node = rule.onNodeWithTag("tab_${destination.route}")
                    if (index == targetIndex) {
                        node.assertIsSelected()
                    } else {
                        node.assertIsNotSelected()
                    }
                }
            }
            assertEquals(listOf(1, 2, 3, 0), selectedCallbacks)
        }
    }

}
