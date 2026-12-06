package com.upcpocket.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class CampusTabMotionTest {
    @Test
    fun frontEdgeLeadsThenTheCapsuleCompressesAndRebounds() {
        val from = Rect(36f, 4f, 76f, 44f)
        val to = Rect(140f, 4f, 180f, 44f)
        fun frame(progress: Float) = campusCapsuleRect(from, to, progress, viewportWidth = 220f)

        assertEquals(from, frame(0f))
        val early = frame(0.1f)
        assertTrue(early.right - from.right > early.left - from.left)
        val mostStretched = (0..100).map { frame(it / 100f) }.maxBy { it.width }
        assertTrue(mostStretched.width > from.width)
        assertEquals(from.height * 0.85f, mostStretched.height, 0.1f)
        assertTrue(frame(0.88f).width > to.width)
        assertTrue(frame(0.96f).width < to.width)
        assertEquals(to, frame(1f))
    }

    @Test
    fun retargetingStartsFromTheLastDrawnFrameAndResizingSnapsToTheCurrentSlot() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val bounds = listOf(
                Rect(8f, 4f, 48f, 44f),
                Rect(61f, 4f, 149f, 44f),
                Rect(167f, 4f, 219f, 44f),
            )
            val motion = CampusCapsuleMotion(0)
            fun frame(index: Int, width: Int = 230) =
                motion.frame(index, IntSize(width, 48), LayoutDirection.Ltr, null, bounds.size, bounds::get)

            assertEquals(bounds.first(), frame(0))
            val first = launch(start = CoroutineStart.UNDISPATCHED) { motion.select(2, 420) }
            clock.sendFrame(0L)
            yield()
            assertEquals(bounds.first(), frame(2))
            clock.sendFrame(104_000_000L)
            yield()
            val interrupted = frame(2)
            assertTrue(interrupted != bounds.first() && interrupted != bounds.last())

            first.cancelAndJoin()
            val second = launch(start = CoroutineStart.UNDISPATCHED) { motion.select(1, 280) }
            clock.sendFrame(112_000_000L)
            yield()
            assertEquals(interrupted, frame(1))
            clock.sendFrame(380_000_000L)
            yield()
            assertTrue(second.isActive)
            clock.sendFrame(392_000_000L)
            withTimeout(3_000) { second.join() }
            assertEquals(bounds[1], frame(1))

            val third = launch(start = CoroutineStart.UNDISPATCHED) { motion.select(2, 420) }
            clock.sendFrame(400_000_000L)
            yield()
            assertEquals(bounds[2], frame(2, width = 260))
            third.cancelAndJoin()
        }
    }

    @Test
    fun unequalWrappedLabelsTurnAtTheRowEdgeInBothLayoutDirections() {
        val from = Rect(100f, 0f, 180f, 40f)
        val to = Rect(8f, 56f, 68f, 106f)
        val width = 240f
        val first = campusCapsuleRect(from, to, 0.2f, viewportWidth = width)
        val turn = campusCapsuleRect(from, to, 0.36f, viewportWidth = width)
        val turnLater = campusCapsuleRect(from, to, 0.50f, viewportWidth = width)
        val last = campusCapsuleRect(from, to, 0.8f, viewportWidth = width)
        assertEquals(from.center.y, first.center.y, 0.01f)
        assertEquals(200f, turn.center.x, 0.01f)
        assertEquals(turn.center.x, turnLater.center.x, 0.01f)
        assertTrue(turnLater.center.y > turn.center.y)
        assertEquals(to.center.y, last.center.y, 0.01f)
        assertEquals(to, campusCapsuleRect(from, to, 1f, viewportWidth = width))

        fun Rect.mirror() = Rect(width - right, top, width - left, bottom)
        val rtlTurn = campusCapsuleRect(from.mirror(), to.mirror(), 0.50f, LayoutDirection.Rtl, width)
        assertEquals(width - turnLater.center.x, rtlTurn.center.x, 0.01f)
        assertEquals(turnLater.center.y, rtlTurn.center.y, 0.01f)

        val tallInSameRow = Rect(8f, 0f, 68f, 52f)
        val early = campusCapsuleRect(from, tallInSameRow, 0.1f, viewportWidth = width)
        assertTrue(early.center.x < from.center.x)
        assertEquals(
            Rect(8f, 8f, 68f, 52f),
            campusFilterChipVisualBounds(Rect(8f, 0f, 68f, 60f), Density(1f), IntSize(44, 44)),
        )
        assertEquals(
            Rect(2f, 8f, 46f, 40f),
            campusFilterChipVisualBounds(Rect(0f, 0f, 48f, 48f), Density(1f), IntSize(28, 20)),
        )
    }

    @Test
    fun animationTimeMatchesTouchDesktopAndKeyboard() {
        assertEquals(420, campusTabDurationMillis(desktop = false, keyboardOrMouse = false))
        assertEquals(280, campusTabDurationMillis(desktop = true, keyboardOrMouse = false))
        assertEquals(280, campusTabDurationMillis(desktop = false, keyboardOrMouse = true))
    }

    @Test
    fun unsqueezedTrackCapsuleKeepsHeightAndAnchorsOuterEdgesDuringSettle() {
        val leftSlot = Rect(0f, 4f, 100f, 44f)
        val rightSlot = Rect(100f, 4f, 200f, 44f)
        val mid = campusCapsuleRect(leftSlot, rightSlot, 0.42f, viewportWidth = 200f, squeeze = false)
        assertEquals(leftSlot.height, mid.height, 0.01f)

        val settlingLeft = campusCapsuleRect(
            rightSlot, leftSlot, 0.96f, viewportWidth = 200f,
            squeeze = false, anchorLeft = true, anchorRight = false,
        )
        assertEquals(leftSlot.left, settlingLeft.left, 0.01f)

        val settlingRight = campusCapsuleRect(
            leftSlot, rightSlot, 0.96f, viewportWidth = 200f,
            squeeze = false, anchorLeft = false, anchorRight = true,
        )
        assertEquals(rightSlot.right, settlingRight.right, 0.01f)
    }

    @Test
    fun reboundDisabledSettlesSmoothlyWithoutPostArrivalOscillation() {
        val from = Rect(36f, 4f, 76f, 44f)
        val to = Rect(140f, 4f, 180f, 44f)
        fun frame(progress: Float) = campusCapsuleRect(from, to, progress, viewportWidth = 220f, rebound = false)

        val mid = frame(0.5f)
        assertTrue(mid.width > to.width)
        val minWidth = minOf(from.width, to.width)
        val samples = (0..100).map { frame(it / 100f).width }
        assertTrue(samples.all { it >= minWidth - 0.01f })
        val tail = (50..100).map { frame(it / 100f).width }
        tail.zipWithNext().forEach { (prev, next) ->
            assertTrue("Expected monotonic settling width, prev=$prev next=$next", next <= prev + 0.01f)
        }
        assertEquals(to, frame(1f))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h640dp-finger")
class CampusTabMotionUiTest {
    private val durationScale = mutableFloatStateOf(0f)
    private val testScale = object : MotionDurationScale {
        override val scaleFactor: Float get() = durationScale.floatValue
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = testScale)

    @Test
    fun reducedSelectionFadesAtFixedSlotsAndReversesFromItsCurrentAlpha() {
        val selection = mutableIntStateOf(0)
        lateinit var alphas: List<Animatable<Float, AnimationVector1D>>
        composeRule.setContent {
            MaterialTheme {
                val slotAlphas = rememberCampusTabSlotAlphas(selection.intValue, 2)
                SideEffect { alphas = slotAlphas }
                CampusSegmentedTabs(listOf("Short", "Longer label"), selection.intValue, { selection.intValue = it })
            }
        }
        val left = composeRule.onNodeWithText("Short").assertIsSelected()
        val right = composeRule.onNodeWithText("Longer label").assertIsNotSelected()
        val leftBounds = left.fetchSemanticsNode().boundsInRoot
        val rightBounds = right.fetchSemanticsNode().boundsInRoot
        composeRule.mainClock.autoAdvance = false

        fun select(index: Int) {
            composeRule.runOnIdle {
                selection.intValue = index
                Snapshot.sendApplyNotifications()
            }
        }
        fun frame() = composeRule.runOnIdle { alphas.map { it.value } }

        assertEquals(listOf(1f, 0f), frame())
        select(1)
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        val firstFrame = frame()
        assertEquals(0f, firstFrame[1], 0.12f)
        composeRule.mainClock.advanceTimeBy(64)
        val middle = frame()
        assertTrue(middle[0] in 0.35f..0.7f && middle[1] in 0.3f..0.65f)
        assertEquals(1f, middle.sum(), 0.01f)
        right.assertIsSelected()
        assertEquals(leftBounds, left.fetchSemanticsNode().boundsInRoot)
        assertEquals(rightBounds, right.fetchSemanticsNode().boundsInRoot)

        select(0)
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        assertEquals(middle[1], frame()[1], 0.12f)
        composeRule.mainClock.advanceTimeBy(CampusMotion.REDUCED_FADE_MS.toLong())
        assertEquals(listOf(1f, 0f), frame())
        left.assertIsSelected()
        right.assertIsNotSelected()
    }

    @Test
    fun fullyTransparentNewContentCannotBeClickedOrAnnounced() {
        val selection = mutableIntStateOf(0)
        var clicks = 0
        composeRule.setContent {
            val input = rememberCampusTabInput()
            val motion = rememberCampusTabPaneMotion(selection.intValue, input)
            MaterialTheme {
                Box(Modifier.testTag("pane").size(120.dp).campusTabViewport(motion).campusTabPane(motion)) {
                    Text("Pane ${selection.intValue}", Modifier.matchParentSize().clickable { clicks++ })
                }
            }
        }
        composeRule.onNodeWithText("Pane 0").assertExists()
        composeRule.mainClock.autoAdvance = false
        for ((attempt, scale) in listOf(0f, 1f).withIndex()) {
            val index = attempt + 1
            composeRule.runOnIdle {
                durationScale.floatValue = scale
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeBy(48L)
            composeRule.runOnIdle {
                selection.intValue = index
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithText("Pane $index").assertDoesNotExist()
            composeRule.onNodeWithTag("pane").performTouchInput { click() }
            composeRule.runOnIdle { assertEquals(attempt, clicks) }
            composeRule.mainClock.advanceTimeBy(480L)
            composeRule.onNodeWithText("Pane $index").performClick()
            composeRule.runOnIdle { assertEquals(index, clicks) }
        }
    }

    @Test
    fun movingContentAcceptsTouchesWhereItIsDrawn() {
        durationScale.floatValue = 1f
        val selection = mutableIntStateOf(0)
        var clicks = 0
        composeRule.setContent {
            val input = CampusTabInput(desktop = false)
            val motion = rememberCampusTabPaneMotion(selection.intValue, input)
            MaterialTheme {
                Box(Modifier.size(120.dp).testTag("viewport")) {
                    Box(Modifier.matchParentSize().campusTabPane(motion)) {
                        Text("Tap target", Modifier.size(64.dp).clickable { clicks++ })
                    }
                }
            }
        }
        val target = composeRule.onNodeWithText("Tap target")
        val viewport = composeRule.onNodeWithTag("viewport")
        val rest = target.fetchSemanticsNode().boundsInRoot
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            selection.intValue = 1
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(112L)
        val moving = target.fetchSemanticsNode().boundsInRoot
        assertTrue(moving.right > rest.right)
        val viewportBounds = viewport.fetchSemanticsNode().boundsInRoot
        val touch = Offset((moving.right + rest.right) / 2f, moving.center.y) - viewportBounds.topLeft
        viewport.performTouchInput { click(touch) }
        composeRule.runOnIdle { assertEquals(1, clicks) }
        composeRule.mainClock.advanceTimeBy(420L)
        assertEquals(rest, target.fetchSemanticsNode().boundsInRoot)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun keyboardActivationKeepsFocusOnTheSelectedNativeTab() {
        val selection = mutableIntStateOf(0)
        val input = CampusTabInput(desktop = false)
        lateinit var inputModeManager: InputModeManager
        var duration = 0
        composeRule.setContent {
            inputModeManager = LocalInputModeManager.current
            MaterialTheme {
                CampusSegmentedTabs(
                    tabs = listOf("Overview", "Details"),
                    selectedIndex = selection.intValue,
                    onSelect = {
                        duration = input.durationMillis
                        selection.intValue = it
                    },
                    tabStyle = true,
                    input = input,
                )
            }
        }
        val details = composeRule.onNodeWithText("Details")
        details.assertIsNotSelected()
        composeRule.runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
        details.performSemanticsAction(SemanticsActions.RequestFocus)
        details.assertIsFocused().performKeyInput {
            keyDown(Key.Enter)
            keyUp(Key.Enter)
        }
        details.assertIsFocused().assertIsSelected()
        composeRule.runOnIdle { assertEquals(280, duration) }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-finger")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun segmentedTabsFillSegmentCornersWithoutGapsAndClipOuterCaps() {
        durationScale.floatValue = 1f
        val fourSelection = mutableIntStateOf(1)
        val twoSelection = mutableIntStateOf(0)
        val scheme = lightColorScheme(
            secondaryContainer = Color(0xFFCCE0FF),
            onSecondaryContainer = Color(0xFF0A2540),
            outline = Color(0xFF70757A),
            surface = Color.White,
            background = Color.White,
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = scheme) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(16.dp),
                ) {
                    Box(Modifier.fillMaxWidth().testTag("four_segments")) {
                        CampusSegmentedTabs(
                            tabs = listOf("7天", "30天", "90天", "全部"),
                            selectedIndex = fourSelection.intValue,
                            onSelect = { fourSelection.intValue = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(Modifier.padding(top = 64.dp).fillMaxWidth().testTag("two_segments")) {
                        CampusSegmentedTabs(
                            tabs = listOf("半年", "一年"),
                            selectedIndex = twoSelection.intValue,
                            onSelect = { twoSelection.intValue = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        fun capturePixels(boundsInWindow: Rect): Bitmap {
            lateinit var result: Bitmap
            composeRule.runOnIdle {
                val decor = composeRule.activity.window.decorView
                val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
                fun invalidateTree(view: View) {
                    view.invalidate()
                    if (view is ViewGroup) {
                        for (i in 0 until view.childCount) invalidateTree(view.getChildAt(i))
                    }
                }
                invalidateTree(decor)
                decor.draw(Canvas(bitmap))
                val loc = IntArray(2)
                decor.getLocationInWindow(loc)
                val left = (boundsInWindow.left - loc[0]).toInt().coerceAtLeast(0)
                val top = (boundsInWindow.top - loc[1]).toInt().coerceAtLeast(0)
                val right = (boundsInWindow.right - loc[0]).toInt().coerceAtMost(bitmap.width)
                val bottom = (boundsInWindow.bottom - loc[1]).toInt().coerceAtMost(bitmap.height)
                result = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
            }
            return result
        }

        fun isFill(pixel: Int): Boolean {
            val r = android.graphics.Color.red(pixel)
            val b = android.graphics.Color.blue(pixel)
            return r in 185..220 && b >= 240 && b - r >= 35
        }

        fun verticalFillSpan(bmp: Bitmap, x: Int): IntRange {
            var first = -1
            var last = -1
            for (y in 0 until bmp.height) {
                if (isFill(bmp.getPixel(x, y))) {
                    if (first < 0) first = y
                    last = y
                }
            }
            assertTrue("Expected fill pixels at x=$x", first >= 0 && last > first)
            return first..last
        }

        // Middle segment ("30天"): all 4 corners just inside the 1dp borders must be filled.
        val seg30 = composeRule.onNodeWithText("30天").fetchSemanticsNode().boundsInWindow
        val seg30Bmp = capturePixels(seg30)
        val seg30Span = verticalFillSpan(seg30Bmp, seg30Bmp.width / 2)
        val inset = 4
        val corners30 = listOf(
            inset to seg30Span.first + 1,
            seg30Bmp.width - 1 - inset to seg30Span.first + 1,
            inset to seg30Span.last - 1,
            seg30Bmp.width - 1 - inset to seg30Span.last - 1,
        )
        corners30.forEach { (x, y) ->
            val p = seg30Bmp.getPixel(x, y)
            assertTrue(
                "30天 corner ($x,$y) should be filled, got argb=${Integer.toHexString(p)}",
                isFill(p),
            )
        }

        // First segment ("半年"): inner right corners must be square-filled; outer top-left must stay white.
        val segHalfYear = composeRule.onNodeWithText("半年").fetchSemanticsNode().boundsInWindow
        val halfBmp = capturePixels(segHalfYear)
        val halfSpan = verticalFillSpan(halfBmp, halfBmp.width / 2)
        listOf(
            halfBmp.width - 1 - inset to halfSpan.first + 1,
            halfBmp.width - 1 - inset to halfSpan.last - 1,
        ).forEach { (x, y) ->
            val p = halfBmp.getPixel(x, y)
            assertTrue(
                "半年 inner corner ($x,$y) should be filled, got argb=${Integer.toHexString(p)}",
                isFill(p),
            )
        }
        val outsideOuterCorner = halfBmp.getPixel(1, halfSpan.first)
        assertTrue(
            "Outer rounded cap corner must not leak fill, got argb=${Integer.toHexString(outsideOuterCorner)}",
            android.graphics.Color.red(outsideOuterCorner) > 240,
        )

        // Mid-animation from "30天" (1) to "全部" (3) must preserve full fill height without vertical squeeze gaps.
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            fourSelection.intValue = 3
            Snapshot.sendApplyNotifications()
        }
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.advanceTimeBy(160L)
        val rowBounds = composeRule.onNodeWithTag("four_segments").fetchSemanticsNode().boundsInWindow
        val rowBmp = capturePixels(rowBounds)
        var maxMidHeight = 0
        for (x in 0 until rowBmp.width) {
            var count = 0
            for (y in 0 until rowBmp.height) if (isFill(rowBmp.getPixel(x, y))) count++
            if (count > maxMidHeight) maxMidHeight = count
        }
        val restHeight = seg30Span.last - seg30Span.first + 1
        assertEquals(restHeight.toFloat(), maxMidHeight.toFloat(), 2f)

        // Settling on the last segment ("全部"): inner left corners must be square-filled; outer cap must stay clipped.
        composeRule.mainClock.advanceTimeBy(500L)
        val segAll = composeRule.onNodeWithText("全部").fetchSemanticsNode().boundsInWindow
        val allBmp = capturePixels(segAll)
        val allSpan = verticalFillSpan(allBmp, allBmp.width / 2)
        listOf(
            inset to allSpan.first + 1,
            inset to allSpan.last - 1,
        ).forEach { (x, y) ->
            val p = allBmp.getPixel(x, y)
            assertTrue(
                "全部 inner corner ($x,$y) should be filled, got argb=${Integer.toHexString(p)}",
                isFill(p),
            )
        }
        val outsideLastCorner = allBmp.getPixel(allBmp.width - 2, allSpan.first)
        assertTrue(
            "Last segment outer rounded cap corner must not leak fill, got argb=${Integer.toHexString(outsideLastCorner)}",
            android.graphics.Color.red(outsideLastCorner) > 240,
        )
    }

    @Test
    fun glassTabRowHasBorderedTrackAndConcentricCapsuleFillAcrossStyles() {
        val styles = listOf(
            com.upcpocket.app.designsystem.UiStyle.MATERIAL3 to false,
            com.upcpocket.app.designsystem.UiStyle.MATERIAL3 to true,
            com.upcpocket.app.designsystem.UiStyle.UPC to false,
            com.upcpocket.app.designsystem.UiStyle.COMMA_GLASS to false,
        )
        var selected by mutableIntStateOf(0)
        var stylePair by mutableStateOf(styles.first())
        composeRule.setContent {
            val (uiStyle, dark) = stylePair
            CompositionLocalProvider(
                com.upcpocket.app.ui.theme.LocalUiStyle provides uiStyle,
            ) {
                com.upcpocket.app.ui.theme.UpcPocketTheme(
                    darkMode = if (dark) com.upcpocket.app.designsystem.DarkMode.DARK else com.upcpocket.app.designsystem.DarkMode.LIGHT,
                    uiStyle = uiStyle,
                ) {
                    GlassEnvironment {
                        CampusSegmentedTabs(
                            tabs = listOf("办公单位", "教师名录"),
                            selectedIndex = selected,
                            onSelect = { selected = it },
                            tabStyle = true,
                            tabTestTags = listOf("tab_units", "tab_faculty"),
                            modifier = Modifier.testTag("bordered_tab_row"),
                        )
                    }
                }
            }
        }
        styles.forEachIndexed { idx, pair ->
            composeRule.runOnIdle {
                stylePair = pair
                selected = idx % 2
            }
            composeRule.waitForIdle()
            val rowBounds = composeRule.onNodeWithTag("bordered_tab_row").fetchSemanticsNode().boundsInWindow
            val tabTag = if (idx % 2 == 0) "tab_units" else "tab_faculty"
            val tabNode = composeRule.onNodeWithTag(tabTag).fetchSemanticsNode()
            val tabBounds = tabNode.boundsInWindow
            assertTrue("Expected concentric inset inside bordered track", tabBounds.top > rowBounds.top && tabBounds.bottom < rowBounds.bottom)
            assertTrue("Expected horizontal inset inside bordered track", tabBounds.left >= rowBounds.left && tabBounds.right <= rowBounds.right)
        }
    }
}
