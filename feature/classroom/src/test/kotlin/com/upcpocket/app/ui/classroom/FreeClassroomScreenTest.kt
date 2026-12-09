package com.upcpocket.app.ui.classroom

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.classroom.CLASSROOM_ALL_PERIODS
import com.upcpocket.app.data.classroom.ClassroomPeriodGroup
import com.upcpocket.app.data.classroom.FreeClassroomCampus
import com.upcpocket.app.data.classroom.FreeClassroomCampusStore
import com.upcpocket.app.data.classroom.FreeClassroomDayCourse
import com.upcpocket.app.data.classroom.FreeClassroomDaySchedule
import com.upcpocket.app.data.classroom.FreeClassroomDetailRepository
import com.upcpocket.app.data.classroom.FreeClassroomPeriodSlot
import com.upcpocket.app.data.classroom.FreeClassroomQuery
import com.upcpocket.app.data.classroom.FreeClassroomRepository
import com.upcpocket.app.data.classroom.FreeClassroomResult
import com.upcpocket.app.data.classroom.FreeClassroomRoom
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class FreeClassroomScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `inline wing selection filters cells and counts locally and restores all on campus change`() {
        val repository = RecordingRepository(withRooms = true)
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU))
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()

        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_wing_ALL").assertIsSelected()
        clickInlineTag("classroom_wing_A")
        rule.onNodeWithTag("classroom_wing_A").assertIsSelected()

        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("卓越A233，卓越教学楼，空闲"))
        rule.onNodeWithContentDescription("卓越A234，卓越教学楼，占用").assertDoesNotExist()
        scrollToFilterPanel()
        rule.onNodeWithText("仅看空闲").performClick()
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("卓越A234，卓越教学楼，占用"))
        rule.onNodeWithContentDescription("卓越A234，卓越教学楼，占用").assertIsDisplayed()
        scrollToFilterPanel()
        rule.onNodeWithText("仅看空闲").performClick()
        assertEquals(1, repository.queries.size)

        clickInlineTag("classroom_wing_B")
        scrollToText("查看全部")
        clickInlineTag("classroom_wing_ALL")
        assertEquals(1, repository.queries.size)

        clickInlineTag("classroom_wing_A")
        rule.onNodeWithContentDescription("后一天").performClick()
        rule.waitUntil(5_000) { repository.queries.size == 2 }
        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_wing_A").assertIsSelected()

        rule.onNodeWithContentDescription("唐岛湾校区").performClick()
        rule.waitUntil(5_000) { repository.queries.size == 3 }
        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_wing_ALL").assertDoesNotExist()

        rule.onNodeWithContentDescription("古镇口校区").performClick()
        rule.waitUntil(5_000) { repository.queries.size == 4 }
        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_wing_ALL").assertIsSelected()
    }

    @Test
    fun `empty wing is distinct from an empty school directory`() {
        val repository = FreeClassroomRepository { query ->
            FreeClassroomResult(
                query = query,
                buildings = listOf("全部", "卓越教学楼"),
                rooms = listOf(FreeClassroomRoom("opaque-1", "卓越A233", "卓越教学楼", query.campus.label, 60, true)),
                fetchedAt = Instant.now(),
            )
        }
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU))
        waitForCurrentResult()
        clickInlineTag("classroom_wing_B")
        scrollToText("没有符合分类的教室。")
        rule.onNodeWithText("学校未返回教室目录，无法判断空闲情况。").assertDoesNotExist()
        rule.onNodeWithText("所选节次无空闲，以下房间均为占用。").assertDoesNotExist()
    }

    @Test
    fun `wing selection survives saved state recreation`() {
        val repository = RecordingRepository(withRooms = true)
        val store = FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU)
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            MaterialTheme { FreeClassroomScreen(onBack = {}, repository = repository, campusStore = store) }
        }
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()
        clickInlineTag("classroom_wing_B")
        rule.onNodeWithTag("classroom_wing_B").assertIsSelected()
        restoration.emulateSavedInstanceStateRestore()
        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_wing_B").assertIsSelected()
    }

    @Test
    fun `inline building chips immediately query selected building and return to all`() {
        val repository = RecordingRepository(withRooms = true)
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU))
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()

        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_building_卓越教学楼").assertIsDisplayed().performClick()
        rule.waitUntil(5_000) { repository.queries.size == 2 }
        assertEquals("卓越教学楼", repository.queries.last().building)

        rule.onNodeWithTag("classroom_building_全部").assertIsDisplayed().performClick()
        rule.waitUntil(5_000) { repository.queries.size == 3 }
        assertEquals("全部", repository.queries.last().building)
    }

    @Test
    fun `inline period grid exposes all thirteen periods and coalesces quick taps`() {
        val repository = RecordingRepository()
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.TANGDAOWAN))
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()

        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_list").performTouchInput { swipeUp() }
        rule.waitForIdle()
        CLASSROOM_ALL_PERIODS.forEach { period ->
            rule.onNodeWithTag("classroom_period_$period").assertExists()
        }
        rule.onNodeWithTag("classroom_clear_periods").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1, repository.queries.size)

        rule.onNodeWithTag("classroom_period_3").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("classroom_period_4").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1, repository.queries.size)
        ShadowLooper.idleMainLooper(
            FreeClassroomViewModel.DEFAULT_PERIOD_TAP_DEBOUNCE_MS + 100L,
            TimeUnit.MILLISECONDS,
        )
        rule.waitUntil(5_000) { repository.queries.size == 2 }
        assertEquals(setOf(3, 4), repository.queries.last().periods)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `horizontal drag selects and re-dragging selected periods deselects without long press`() {
        val repository = RecordingRepository()
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.TANGDAOWAN))
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()

        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_period_grid").assertIsDisplayed()
        val gridBounds = rule.onNodeWithTag("classroom_period_grid").fetchSemanticsNode().boundsInRoot
        fun centerOf(period: Int) =
            rule.onNodeWithTag("classroom_period_$period").fetchSemanticsNode().boundsInRoot.center - gridBounds.topLeft

        // Default is 1..5; horizontal drag across 3..5 immediately deselects 3..5 -> {1, 2}.
        rule.onNodeWithTag("classroom_period_grid").performTouchInput {
            down(centerOf(3))
            moveTo(centerOf(4))
            moveTo(centerOf(5))
            up()
        }
        rule.waitUntil(5_000) { repository.queries.size == 2 }
        assertEquals(setOf(1, 2), repository.queries.last().periods)
        rule.onNodeWithTag("classroom_period_1").assertIsSelected()
        rule.onNodeWithTag("classroom_period_2").assertIsSelected()

        // Horizontal drag across unselected 6..7 immediately adds 6..7 -> {1, 2, 6, 7}.
        rule.onNodeWithTag("classroom_period_grid").performTouchInput {
            down(centerOf(6))
            moveTo(centerOf(7))
            up()
        }
        rule.waitUntil(5_000) { repository.queries.size == 3 }
        assertEquals(setOf(1, 2, 6, 7), repository.queries.last().periods)
        rule.onNodeWithTag("classroom_period_6").assertIsSelected()
        rule.onNodeWithTag("classroom_period_7").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `clearing periods keeps full classroom directory clickable to inspect day schedule`() {
        val repository = RecordingRepository(withRooms = true)
        val detailRepository = FreeClassroomDetailRepository { roomCode, date ->
            FreeClassroomDaySchedule(
                roomCode = roomCode,
                date = date,
                weekLabel = "12.06-12.12 第14周",
                slots = (1..13).map { p ->
                    FreeClassroomPeriodSlot(p, occupied = p == 1, label = if (p == 1) "合成课程" else null)
                },
                courses = listOf(FreeClassroomDayCourse(listOf(1), "合成课程")),
            )
        }
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU), detailRepository)
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()

        scrollToFilterPanel()
        rule.onNodeWithTag("classroom_clear_periods").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1, repository.queries.size)
        rule.onNodeWithText("仅看空闲").assertIsNotEnabled().assertIsOn()

        rule.onNodeWithTag("classroom_list")
            .performScrollToNode(hasContentDescription("卓越A233，卓越教学楼，查看课表"))
        rule.onNodeWithContentDescription("卓越A233，卓越教学楼，查看课表").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("classroom_detail_status").assertDoesNotExist()
        rule.onNodeWithText("第 1 节 · 合成课程").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `room detail loads full day schedule and retries after failure`() {
        val repository = RecordingRepository(withRooms = true)
        var detailCalls = 0
        val detailRepository = FreeClassroomDetailRepository { roomCode, date ->
            detailCalls++
            if (detailCalls == 1) throw IOException("synthetic network error")
            FreeClassroomDaySchedule(
                roomCode = roomCode,
                date = date,
                weekLabel = "12.06-12.12 第14周",
                slots = (1..13).map { p ->
                    FreeClassroomPeriodSlot(
                        period = p,
                        occupied = p in 6..7,
                        label = if (p in 6..7) "合成课程" else null,
                    )
                },
                courses = listOf(FreeClassroomDayCourse(listOf(6, 7), "合成课程")),
            )
        }
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU), detailRepository)
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        waitForCurrentResult()

        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("卓越A233，卓越教学楼，空闲"))
        rule.onNodeWithContentDescription("卓越A233，卓越教学楼，空闲").performClick()
        rule.waitForIdle()
        assertEquals(1, detailCalls)
        rule.onNodeWithTag("classroom_detail_schedule_error").assertExists()
        rule.onNodeWithTag("classroom_detail_schedule_retry")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(2, detailCalls)
        rule.onNodeWithText("当日全天节次 · 12.06-12.12 第14周").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("第 6–7 节 · 合成课程").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `same key refresh failure keeps old room result visible`() {
        var calls = 0
        val repository = FreeClassroomRepository { query ->
            calls++
            if (calls == 2) throw IOException("synthetic raw response detail")
            FreeClassroomResult(
                query = query,
                buildings = listOf("全部", "卓越教学楼"),
                rooms = listOf(FreeClassroomRoom("synthetic-room", "卓越A233", "卓越教学楼", query.campus.label, 36, true)),
                fetchedAt = Instant.parse("2026-11-15T02:00:00Z"),
            )
        }
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU))
        rule.waitUntil(5_000) { calls == 1 }
        waitForCurrentResult()
        rule.onNodeWithContentDescription("刷新空闲教室").performClick()
        rule.onNodeWithTag("classroom_list").performScrollToIndex(1)
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("更新失败，显示上次结果").fetchSemanticsNodes().isNotEmpty()
        }
        scrollToText("更新失败，显示上次结果")
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasText("读取于 11-15 10:00", substring = true))
        rule.onNodeWithText("读取于 11-15 10:00", substring = true).assertIsDisplayed()
        scrollToText("更新失败，显示上次结果")
        rule.onNodeWithText("重试").performClick()
        rule.waitUntil(5_000) { calls == 3 }
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("卓越A233，卓越教学楼，空闲"))
        rule.onNodeWithContentDescription("卓越A233，卓越教学楼，空闲").assertIsDisplayed()
        assertEquals(3, calls)
    }

    @Test
    fun `room detail reflects availability after same key refresh when only free is off`() {
        var calls = 0
        val repository = FreeClassroomRepository { query ->
            calls++
            FreeClassroomResult(
                query = query,
                buildings = listOf("全部", "卓越教学楼"),
                rooms = listOf(
                    FreeClassroomRoom(
                        "synthetic-room",
                        "卓越A233",
                        "卓越教学楼",
                        query.campus.label,
                        36,
                        available = calls == 1,
                    ),
                ),
                fetchedAt = Instant.parse(if (calls == 1) "2026-11-15T02:00:00Z" else "2026-11-15T02:01:00Z"),
            )
        }
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU))
        rule.waitUntil(5_000) { calls == 1 }
        waitForCurrentResult()
        rule.onNodeWithText("仅看空闲").performClick()
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("卓越A233，卓越教学楼，空闲"))
        rule.onNodeWithContentDescription("卓越A233，卓越教学楼，空闲").performClick()
        rule.onNodeWithTag("classroom_detail_status").assertTextEquals("空闲")

        lateinit var model: FreeClassroomViewModel
        rule.runOnIdle {
            model = ViewModelProvider(rule.activity).get(FreeClassroomViewModel::class.java)
            model.search()
        }
        rule.waitUntil(5_000) {
            calls == 2 && rule.onAllNodesWithText("占用").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("classroom_detail_status").assertTextEquals("占用")
        rule.onNode(isDialog() and hasAnyDescendant(hasText("卓越A233"))).assertIsDisplayed()
    }

    @Test
    fun `large font keeps room grid content reachable`() {
        val repository = RecordingRepository(withRooms = true)
        val store = FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                MaterialTheme {
                    FreeClassroomScreen(
                        onBack = {},
                        repository = repository,
                        campusStore = store,
                    )
                }
            }
        }
        rule.waitUntil(5_000) { repository.queries.size == 1 }
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("卓越A233，卓越教学楼，空闲"))
        rule.onNodeWithContentDescription("卓越A233，卓越教学楼，空闲").assertIsDisplayed()
    }

    @Test
    fun `first entry queries once and has no today shortcut`() {
        val repository = RecordingRepository()
        setContent(repository, FakeCampusStore())

        rule.waitUntil(5_000) { repository.queries.size == 1 }
        rule.onNodeWithText("今天").assertDoesNotExist()
        rule.onNodeWithContentDescription("前一天").assertIsDisplayed()
        rule.onNodeWithContentDescription("后一天").assertIsDisplayed()

        rule.onNodeWithTag("classroom_date").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("取消").performClick()
        rule.waitForIdle()
        assertEquals(1, repository.queries.size)
    }

    @Test
    fun `saved campus is used for the single initial query`() {
        val repository = RecordingRepository()
        setContent(repository, FakeCampusStore(saved = FreeClassroomCampus.GUZHENKOU))

        rule.waitUntil(5_000) { repository.queries.size == 1 }
        assertEquals(FreeClassroomCampus.GUZHENKOU, repository.queries.single().campus)
        rule.onNodeWithContentDescription("古镇口校区").assertIsSelected()
        assertEquals(ClassroomPeriodGroup.MORNING.periods, repository.queries.single().periods)
    }

    @Test
    @Config(qualifiers = "w800dp-h800dp")
    fun `narrow content in wide window places four rooms in first row and fifth in next row`() {
        val names = listOf("卓越A001", "卓越A002短备注", "卓越A003很长的合成备注用于测试换行", "卓越A004", "卓越A005短备注")
        val repository = FreeClassroomRepository { query ->
            FreeClassroomResult(
                query = query,
                buildings = listOf("全部", "卓越教学楼"),
                rooms = names.mapIndexed { index, name -> FreeClassroomRoom("room-$index", name, "卓越教学楼", query.campus.label, 30, true) },
                fetchedAt = Instant.parse("2026-11-15T02:00:00Z"),
            )
        }
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(360.dp)) {
                    FreeClassroomScreen(onBack = {}, repository = repository, campusStore = FakeCampusStore())
                }
            }
        }
        waitForCurrentResult()
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("${names.last()}，卓越教学楼，空闲"))
        val bounds = names.map { rule.onNodeWithContentDescription("$it，卓越教学楼，空闲").fetchSemanticsNode().boundsInRoot }
        assertEquals(bounds[0].top, bounds[1].top, 0.1f)
        assertEquals(bounds[0].top, bounds[2].top, 0.1f)
        assertEquals(bounds[0].top, bounds[3].top, 0.1f)
        bounds.forEach { assertEquals(bounds[0].height, it.height, 0.1f) }
        (1..3).forEach { assertEquals(bounds[0].bottom, bounds[it].bottom, 0.1f) }
        org.junit.Assert.assertTrue(bounds[4].top > bounds[0].top)

        clickInlineTag("classroom_clear_periods")
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("${names.last()}，卓越教学楼，查看课表"))
        val directoryBounds = names.map { rule.onNodeWithContentDescription("$it，卓越教学楼，查看课表").fetchSemanticsNode().boundsInRoot }
        directoryBounds.forEach { assertEquals(directoryBounds[0].height, it.height, 0.1f) }
        (1..3).forEach { assertEquals(directoryBounds[0].bottom, directoryBounds[it].bottom, 0.1f) }
    }

    @Test
    fun `grid columns follow adaptive breakpoints`() {
        assertEquals(4, classroomGridColumns(360f))
        assertEquals(6, classroomGridColumns(600f))
        assertEquals(8, classroomGridColumns(840f))
    }

    @Test
    @Config(qualifiers = "w1200dp-h1400dp")
    fun `six column query and directory align mixed cells at large font`() {
        assertWideGridAlignment(width = 650, columns = 6)
    }

    @Test
    @Config(qualifiers = "w1200dp-h1400dp")
    fun `eight column query and directory align mixed cells at large font`() {
        assertWideGridAlignment(width = 900, columns = 8)
    }

    private fun assertWideGridAlignment(width: Int, columns: Int) {
        val names = (0..columns).map { index ->
            val suffix = when (index % 3) {
                0 -> ""
                1 -> "合成备注"
                else -> "很长的合成备注仅用于布局与省略验证"
            }
            "卓越A${(index + 1).toString().padStart(3, '0')}$suffix"
        }
        val repository = FreeClassroomRepository { query ->
            FreeClassroomResult(query, listOf("全部", "卓越教学楼"),
                names.mapIndexed { index, name -> FreeClassroomRoom("fixture-$index", name, "卓越教学楼", query.campus.label, 30, true) },
                Instant.parse("2026-11-15T02:00:00Z"))
        }
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                MaterialTheme {
                    Box(Modifier.width(width.dp)) {
                        FreeClassroomScreen(onBack = {}, repository = repository, campusStore = FakeCampusStore())
                    }
                }
            }
        }
        waitForCurrentResult()
        fun checkCells(status: String) {
            rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("${names.last()}，卓越教学楼，$status"))
            val bounds = names.map { name ->
                rule.onNodeWithContentDescription("$name，卓越教学楼，$status").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            bounds.take(columns).forEach {
                assertEquals(bounds[0].top, it.top, 0.1f)
                assertEquals(bounds[0].bottom, it.bottom, 0.1f)
            }
            bounds.forEach { assertEquals(bounds[0].height, it.height, 0.1f) }
            org.junit.Assert.assertTrue(bounds[columns].top > bounds[0].top)
            rule.onNodeWithContentDescription("${names[2]}，卓越教学楼，$status").performClick()
            rule.onNode(isDialog() and hasAnyDescendant(hasText(names[2]))).assertIsDisplayed()
            rule.onNodeWithText("关闭").performClick()
        }
        checkCells("空闲")
        clickInlineTag("classroom_clear_periods")
        checkCells("查看课表")
    }

    @Test
    @Config(qualifiers = "w800dp-h800dp")
    fun `large font directory keeps mixed qualifiers aligned and fully described`() {
        val names = listOf("卓越A011", "卓越A012合成备注", "卓越A013很长的合成备注用于布局验证", "卓越A014")
        val repository = FreeClassroomRepository { query ->
            FreeClassroomResult(query, listOf("全部", "卓越教学楼"),
                names.mapIndexed { i, name -> FreeClassroomRoom("synthetic-$i", name, "卓越教学楼", query.campus.label, 30, true) },
                Instant.parse("2026-11-15T02:00:00Z"))
        }
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        FreeClassroomScreen(onBack = {}, repository = repository, campusStore = FakeCampusStore())
                    }
                }
            }
        }
        waitForCurrentResult()
        clickInlineTag("classroom_clear_periods")
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasContentDescription("${names.last()}，卓越教学楼，查看课表"))
        val bounds = names.map { rule.onNodeWithContentDescription("$it，卓越教学楼，查看课表").fetchSemanticsNode().boundsInRoot }
        bounds.forEach { assertEquals(bounds[0].top, it.top, 0.1f); assertEquals(bounds[0].bottom, it.bottom, 0.1f) }
    }

    @Test
    fun `hit test helpers locate direct and gap nearest periods`() {
        val bounds = mapOf(
            1 to Rect(0f, 0f, 40f, 40f),
            2 to Rect(50f, 0f, 90f, 40f),
        )
        assertEquals(1, findPeriodAt(bounds, Offset(20f, 20f)))
        assertNull(findPeriodAt(bounds, Offset(45f, 20f)))
        assertEquals(1, findPeriodOrNearest(bounds, Offset(43f, 20f)))
        assertEquals(2, findPeriodOrNearest(bounds, Offset(47f, 20f)))
    }

    private fun scrollToFilterPanel() {
        rule.onNodeWithTag("classroom_list").performScrollToIndex(0)
        rule.waitForIdle()
    }

    private fun clickInlineTag(tag: String) {
        scrollToFilterPanel()
        rule.onNodeWithTag(tag).assertExists().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun scrollToText(text: String) {
        rule.onNodeWithTag("classroom_list").performScrollToNode(hasText(text))
        rule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun waitForCurrentResult() {
        rule.waitUntil(5_000) {
            val model = ViewModelProvider(rule.activity)[FreeClassroomViewModel::class.java]
            !model.loading && !model.restoringCampus && model.result != null
        }
    }

    private fun setContent(
        repository: FreeClassroomRepository,
        store: FreeClassroomCampusStore,
        detailRepository: FreeClassroomDetailRepository? = null,
    ) {
        rule.setContent {
            MaterialTheme {
                FreeClassroomScreen(
                    onBack = {},
                    repository = repository,
                    campusStore = store,
                    detailRepository = detailRepository,
                )
            }
        }
    }

    private class FakeCampusStore(
        var saved: FreeClassroomCampus? = null,
    ) : FreeClassroomCampusStore {
        override suspend fun read(): FreeClassroomCampus? = saved

        override suspend fun write(campus: FreeClassroomCampus) {
            saved = campus
        }
    }

    private class RecordingRepository(private val withRooms: Boolean = false) : FreeClassroomRepository {
        val queries = mutableListOf<FreeClassroomQuery>()

        override suspend fun query(query: FreeClassroomQuery): FreeClassroomResult {
            queries += query
            val allRooms = if (withRooms) listOf(
                FreeClassroomRoom("opaque-1", "卓越A233", "卓越教学楼", query.campus.label, 60, true),
                FreeClassroomRoom("opaque-2", "卓越A234", "卓越教学楼", query.campus.label, 60, false),
                FreeClassroomRoom("opaque-3", "卓越B328", "卓越教学楼", query.campus.label, 60, false),
            ) else emptyList()
            return FreeClassroomResult(
                query = query,
                buildings = if (withRooms) listOf("全部", "卓越教学楼") else listOf("全部"),
                rooms = allRooms.filter { query.building == "全部" || it.building == query.building },
                fetchedAt = Instant.now(),
            )
        }
    }
}
