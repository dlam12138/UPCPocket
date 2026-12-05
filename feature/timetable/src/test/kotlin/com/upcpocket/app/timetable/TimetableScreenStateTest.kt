package com.upcpocket.app.timetable

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.upcauth.TimetableAuthenticator
import com.upcpocket.app.upcauth.UpcAuthCookie
import com.upcpocket.app.upcauth.UpcAuthFailure
import com.upcpocket.app.upcauth.UpcAuthResult
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class TimetableScreenStateTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val term = TimetableTerm(
        year = "2026-2027",
        term = "1",
        startDay = LocalDate.parse("2026-09-06"),
        totalWeeks = 19,
        label = "2026-2027 秋季",
    )
    private val dates = (0..6).map { LocalDate.parse("2026-10-25").plusDays(it.toLong()) }
    private val meeting = TimetableMeeting(
        courseName = "示例课程A",
        weekday = 1,
        startPeriod = 6,
        endPeriod = 7,
        periods = listOf(6, 7),
        sourcePeriods = listOf(6, 7),
        weeks = listOf(8),
        weekLabel = "8",
        teacher = null,
        location = null,
        sectionsSource = "lessArr",
        date = dates[1],
    )

    private fun state(
        weekState: TimetableWeekState,
        meetings: List<TimetableMeeting> = emptyList(),
        message: String? = null,
        connection: TimetableConnection = TimetableConnection.CONNECTED,
    ): TimetableUiState = TimetableUiState(
        accountStatusLabel = "20••••01 · 已保存",
        maskedAccount = "20••••01",
        accountSavedUnverified = true,
        connection = connection,
        terms = listOf(term),
        selectedYear = term.year,
        selectedTerm = term.term,
        selectedWeek = 8,
        weekDates = dates,
        meetings = meetings,
        weekState = weekState,
        weekFetchedAtEpochMillis = 1_700_000_000_000,
        message = message,
        canRetry = true,
    )

    private fun todayState(
        status: TimetableTodayState = TimetableTodayState.NOT_SYNCED,
        loaded: Boolean = false,
        meetings: List<TimetableMeeting> = emptyList(),
        message: String? = null,
    ): TimetableTodayUiState = TimetableTodayUiState(
        accountEpoch = 1,
        accountSavedUnverified = true,
        accountBlocked = false,
        today = LocalDate.now(ZoneId.of("Asia/Shanghai")),
        todayMeetings = meetings,
        todayState = status,
        todayMessage = message,
        todayLoaded = loaded,
    )

    private fun agendaEntry(
        id: String,
        title: String,
        date: LocalDate,
        startHour: Int,
        endHour: Int,
    ): TimetableAgendaEntry = TimetableAgendaEntry(
        id = id,
        title = title,
        startAt = date.atTime(startHour, 0)
            .atZone(TIMETABLE_ZONE)
            .toInstant()
            .toEpochMilli(),
        endAt = date.atTime(endHour, 0)
            .atZone(TIMETABLE_ZONE)
            .toInstant()
            .toEpochMilli(),
    )

    private fun homeWeekSnapshot(
        anchorDate: LocalDate,
        selectedDay: TimetableHomeDayState,
    ): TimetableHomeWeekSnapshot {
        val fetchedAt = 1_700_000_000_000L
        val days = timetableHomeWeekDates(anchorDate).map { date ->
            if (date == selectedDay.date) selectedDay else {
                TimetableHomeDayState(
                    date = date,
                    status = TimetableHomeDayStatus.EMPTY,
                    fetchedAtEpochMillis = fetchedAt,
                )
            }
        }
        return TimetableHomeWeekSnapshot(
            anchorDate = anchorDate,
            accountEpoch = 1,
            days = days,
            cacheReadGeneration = 1,
            cacheRevision = 0,
        )
    }

    private fun unboundHomeWeekSnapshot(
        anchorDate: LocalDate,
        status: TimetableHomeDayStatus,
    ): TimetableHomeWeekSnapshot = TimetableHomeWeekSnapshot(
        anchorDate = anchorDate,
        accountEpoch = 1,
        days = timetableHomeWeekDates(anchorDate).map { date ->
            TimetableHomeDayState(date = date, status = status)
        },
    )

    @Test
    fun emptyWeekIsShownAsEmptyOnlyInEmptyState() {
        rule.setContent {
            MaterialTheme { WeekPanel(state(TimetableWeekState.EMPTY), onCourseClick = {}) }
        }
        rule.onNodeWithText("本周无课程").assertIsDisplayed()
    }

    @Test
    fun notQueriedAndErrorAreNotShownAsEmptyWeek() {
        rule.setContent {
            MaterialTheme {
                WeekPanel(
                    state(TimetableWeekState.NOT_QUERIED),
                    onCourseClick = {},
                )
            }
        }
        rule.onNodeWithText("第 8 周尚未缓存", substring = true).assertIsDisplayed()
        rule.onNodeWithText("本周无课程").assertDoesNotExist()
    }

    @Test
    fun protocolErrorShowsFailureAndKeepsCachedMeeting() {
        rule.setContent {
            MaterialTheme {
                WeekPanel(
                    state(
                        TimetableWeekState.CACHED,
                        meetings = listOf(meeting),
                        message = "课表接口返回了无法确认的数据；已保留上次成功缓存，未覆盖。",
                        connection = TimetableConnection.PROTOCOL_ERROR,
                    ),
                    onCourseClick = {},
                )
            }
        }
        rule.onNodeWithText("示例课程A").assertExists()
        rule.onNodeWithText("本机缓存").assertExists()
    }

    @Test
    fun todayNotLoadedIsNotShownAsNoCourses() {
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(),
                    onCourseClick = {},
                )
            }
        }
        rule.onNodeWithText("今日课表尚未同步。").assertIsDisplayed()
    }

    @Test
    fun todayEmptyAfterLoadIsShownAsNoCourses() {
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(
                        loaded = true,
                        status = TimetableTodayState.EMPTY,
                    ),
                    onCourseClick = {},
                )
            }
        }
        rule.onNodeWithText("今天没有排课。").assertIsDisplayed()
    }

    @Test
    fun todayCacheFailureKeepsFailureCopyAndOffersTimetableAction() {
        var opened = false
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(
                        status = TimetableTodayState.READ_ERROR,
                        message = "本机课表读取失败，请前往课表页重试。",
                    ),
                    onCourseClick = {},
                    onOpenTimetable = { opened = true },
                )
            }
        }

        rule.onNodeWithText("本机课表读取失败，请前往课表页重试。").assertIsDisplayed()
        rule.onNodeWithText("去课表").performClick()
        assertEquals(true, opened)
    }

    @Test
    fun interactionStateOffersOfficialWebLoginOnly() {
        var opened = false
        rule.setContent {
            MaterialTheme {
                ConnectionBanner(
                    state = state(
                        TimetableWeekState.ERROR,
                        connection = TimetableConnection.INTERACTION_REQUIRED,
                        message = "请在学校页面继续登录。",
                    ),
                    onRetry = {},
                    onOpenAccountSettings = {},
                    onOpenLogin = { opened = true },
                    onOpenWebLogin = {},
                )
            }
        }
        rule.onNodeWithText("学校登录").performClick()
        rule.onNodeWithText("账号已保存。请打开学校登录，完成网页登录并等待课表页面加载。").assertIsDisplayed()
        assertEquals(true, opened)
    }

    @Test
    fun courseDetailShowsExplicitMissingFieldsAndSourcePeriods() {
        val split = meeting.copy(
            courseName = "非连续课程",
            startPeriod = 1,
            endPeriod = 1,
            periods = listOf(1),
            sourcePeriods = listOf(1, 3),
            sectionsSource = "lessArr_split_noncontiguous",
        )
        rule.setContent {
            MaterialTheme {
                CourseDetailBottomSheet(meeting = split, onDismiss = {}, onOpenCampusLocation = {})
            }
        }
        val expandSheet = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        rule.waitForIdle()
        val expandNodes = rule.onAllNodes(expandSheet, useUnmergedTree = true)
            .fetchSemanticsNodes()
        check(expandNodes.size <= 1) { "Expected at most one course sheet expand action" }
        if (expandNodes.isNotEmpty()) {
            rule.onNode(expandSheet, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.Expand)
            rule.waitForIdle()
        } else {
            rule.onRoot(useUnmergedTree = true).printToLog("TimetableSheetUnmergedTree")
        }
        rule.onNodeWithText("第1节、第3节").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("教师").assertExists()
        rule.onNodeWithText("地点").assertExists()
        rule.onAllNodesWithText("未提供").assertCountEquals(4)
        rule.onNodeWithText("在校园地图查看").assertDoesNotExist()
    }

    @Test
    fun courseDetailHandsOnlySelectedLocationToCampusMap() {
        val selections = mutableListOf<String>()
        var dismissed = 0
        rule.setContent {
            MaterialTheme {
                CourseDetailBottomSheet(
                    meeting = meeting.copy(location = "  南教楼 201  "),
                    onDismiss = { dismissed++ },
                    onOpenCampusLocation = { selections += it },
                )
            }
        }
        val expandSheet = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        if (rule.onAllNodes(expandSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(expandSheet, useUnmergedTree = true).performSemanticsAction(SemanticsActions.Expand)
        }
        rule.onNodeWithText("在校园地图查看")
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle {
            assertEquals(listOf("南教楼 201"), selections)
            assertEquals(1, dismissed)
        }
    }

    @Test
    fun courseSelectionRequiresCurrentCourseAndAccountEpoch() {
        val current = meeting.copy(courseId = "course-1")
        val selected = current.selection(accountEpoch = 4)

        assertEquals(current, resolveMeetingSelection(selected, 4, listOf(current)))
        assertNull(resolveMeetingSelection(selected, 5, listOf(current)))
        assertNull(resolveMeetingSelection(selected, 4, emptyList()))
    }

    @Test
    fun courseSelectionResolvesLatestFieldsFromCurrentWeekOrTodayData() {
        val initiallySelected = meeting.copy(
            courseId = "course-1",
            courseType = "选修",
            sourcePeriods = listOf(6, 7),
            weekLabel = "8",
        )
        val selected = initiallySelected.selection(accountEpoch = 4)
        val updated = initiallySelected.copy(
            courseType = "必修",
            sourcePeriods = listOf(6, 7, 8),
            weekLabel = "8、9",
        )

        assertEquals(initiallySelected.instanceId, updated.instanceId)
        assertEquals(updated, resolveMeetingSelection(selected, 4, listOf(updated)))
    }

    @Test
    fun weekSelectionShowsTermAndWeekAndInvokesCallback() {
        var selected = 0
        rule.setContent {
            MaterialTheme {
                TermAndWeekHeader(
                    state = state(TimetableWeekState.READY),
                    onSelectTerm = {},
                    onSelectWeek = { selected = it },
                )
            }
        }
        rule.onNodeWithText("2026-2027 秋季").assertIsDisplayed()
        rule.onNodeWithText("第 8 周").assertIsDisplayed()
        rule.onNodeWithText("共 19 周").assertIsDisplayed()
        // 周日起点与 ISO 星期的展示排序不同：日期范围必须按真实日期取最小/最大，
        // 不能取“周一列/周日列”的排序结果，否则会显示 10/26 – 10/25。
        rule.onNodeWithText("10/25 – 10/31").assertIsDisplayed()
        rule.onNodeWithText("第 8 周").performClick()
        rule.onNodeWithText("第 2 周").performClick()
        assertEquals(2, selected)
    }

    @Test
    fun todayMergedAgendaMarksSourcesAndKeepsUnknownCourseTime() {
        val today = LocalDate.now(TIMETABLE_ZONE)
        val known = meeting.copy(courseName = "示例课程A")
        val unknown = meeting.copy(
            courseName = "时间未知课程",
            startPeriod = 13,
            endPeriod = 13,
            periods = listOf(13),
            sourcePeriods = listOf(13),
        )
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(
                        status = TimetableTodayState.READY,
                        loaded = true,
                        meetings = listOf(known, unknown),
                    ),
                    onCourseClick = {},
                    agenda = TimetableAgendaState.Ready(
                        listOf(agendaEntry("a1", "个人安排一", today, 13, 14)),
                    ),
                    onAgendaClick = {},
                    onAgendaCreate = {},
                )
            }
        }

        rule.onNodeWithText("今日安排").assertIsDisplayed()
        rule.onNodeWithText("示例课程A").assertIsDisplayed()
        rule.onNodeWithText("时间未知课程").assertIsDisplayed()
        rule.onNodeWithText("个人安排一").assertIsDisplayed()
        rule.onAllNodesWithText("课程").assertCountEquals(2)
        rule.onNodeWithText("日程").assertIsDisplayed()
        rule.onNodeWithText("时间待确认 · 地点未提供 · 第13节").assertExists()
        val agendaTop = rule.onNodeWithText("个人安排一").fetchSemanticsNode().boundsInRoot.top
        val courseTop = rule.onNodeWithText("示例课程A").fetchSemanticsNode().boundsInRoot.top
        assertTrue("13:00 的本机日程应排在 14:00 的课程之前", agendaTop < courseTop)
    }

    @Test
    fun todayMergedAgendaNeverShowsCoursesFromAnOldDate() {
        val today = LocalDate.now(TIMETABLE_ZONE)
        val stale = todayState(
            status = TimetableTodayState.READY,
            loaded = true,
            meetings = listOf(meeting.copy(courseName = "旧日期课程")),
        ).copy(today = today.minusDays(1))
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = stale,
                    onCourseClick = {},
                    agenda = TimetableAgendaState.Ready(
                        listOf(agendaEntry("a2", "当天日程", today, 9, 10)),
                    ),
                    onAgendaClick = {},
                    onAgendaCreate = {},
                )
            }
        }

        rule.onNodeWithText("今日课表尚未同步。").assertIsDisplayed()
        rule.onNodeWithText("当天日程").assertIsDisplayed()
        rule.onNodeWithText("旧日期课程").assertDoesNotExist()
    }

    @Test
    fun todayAgendaShowsLocalListWhenSchoolIsNotSynced() {
        val today = LocalDate.now(TIMETABLE_ZONE)
        var created = 0
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(),
                    onCourseClick = {},
                    agenda = TimetableAgendaState.Ready(
                        listOf(agendaEntry("a3", "本机安排", today, 9, 10)),
                    ),
                    onAgendaClick = {},
                    onAgendaCreate = { created++ },
                )
            }
        }

        rule.onNodeWithText("今日课表尚未同步。").assertIsDisplayed()
        rule.onNodeWithText("本机安排").assertIsDisplayed()
        rule.onNodeWithText("新增日程").performClick()
        assertEquals(1, created)
    }

    @Test
    fun todayAgendaFailureIsNotShownAsEmpty() {
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(status = TimetableTodayState.READY, loaded = true),
                    onCourseClick = {},
                    agenda = TimetableAgendaState.Failed,
                )
            }
        }

        rule.onNodeWithText("本机日程读取失败。").assertIsDisplayed()
        rule.onNodeWithText("今天没有安排。").assertDoesNotExist()
        rule.onNodeWithText("今天没有个人日程。").assertDoesNotExist()
    }

    @Test
    fun todayMergedEmptyIsShownOnlyAfterBothSourcesLoad() {
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(status = TimetableTodayState.EMPTY, loaded = true),
                    onCourseClick = {},
                    agenda = TimetableAgendaState.Ready(emptyList()),
                    onAgendaClick = {},
                    onAgendaCreate = {},
                )
            }
        }

        rule.onNodeWithText("今天没有安排。").assertIsDisplayed()
        rule.onNodeWithText("今天没有个人日程。").assertDoesNotExist()
        rule.onNodeWithText("今天没有排课。").assertDoesNotExist()
    }

    @Test
    fun todayAgendaEntryOpensEditorById() {
        val today = LocalDate.now(TIMETABLE_ZONE)
        var opened: String? = null
        rule.setContent {
            MaterialTheme {
                TodayPanel(
                    state = todayState(status = TimetableTodayState.EMPTY, loaded = true),
                    onCourseClick = {},
                    agenda = TimetableAgendaState.Ready(
                        listOf(agendaEntry("a4", "待编辑日程", today, 15, 16)),
                    ),
                    onAgendaClick = { opened = it },
                    onAgendaCreate = {},
                )
            }
        }

        rule.onNodeWithText("待编辑日程").performClick()
        assertEquals("a4", opened)
    }

    @Test
    fun weekHeaderMarksAgendaDateAndOpensDayEntry() {
        var opened: LocalDate? = null
        rule.setContent {
            MaterialTheme {
                WeekPanel(
                    state = state(TimetableWeekState.READY, meetings = listOf(meeting)),
                    onCourseClick = {},
                    daysWithAgenda = setOf(dates[2]),
                    onAgendaDateClick = { opened = it },
                )
            }
        }

        rule.onNodeWithTag(
            "timetable_day_agenda_${dates[2]}",
            useUnmergedTree = true,
        ).assertExists()
        rule.onNodeWithTag("timetable_day_header_${dates[2]}").performClick()
        assertEquals(dates[2], opened)
    }

    @Test
    fun personalAgendaCardNavigatesAndOpensEntry() {
        val day = LocalDate.parse("2026-10-26")
        var selected: LocalDate? = null
        var created: LocalDate? = null
        var edited: String? = null
        rule.setContent {
            MaterialTheme {
                TimetablePersonalAgendaCard(
                    state = TimetableAgendaState.Ready(
                        listOf(agendaEntry("a5", "卡片日程", day, 8, 9)),
                    ),
                    selectedDate = day,
                    nowMinute = null,
                    showShanghaiTime = false,
                    onSelectDate = { selected = it },
                    onCreate = { created = it },
                    onEdit = { edited = it },
                )
            }
        }

        rule.onNodeWithText("卡片日程").assertIsDisplayed()
        rule.onNodeWithText("08:00–09:00").performClick()
        rule.onNodeWithText("新增").performClick()
        rule.onNodeWithTag("timetable_agenda_previous_day").performClick()
        assertEquals("a5", edited)
        assertEquals(day, created)
        assertEquals(day.minusDays(1), selected)
    }

    @Test
    fun unboundAccountStatusesRemainUsableWithoutAUserCacheOwnershipCheck() {
        val anchor = LocalDate.parse("2026-10-26")
        val unavailable = unboundHomeWeekSnapshot(
            anchor,
            TimetableHomeDayStatus.ACCOUNT_REQUIRED,
        )
        var ownershipChecks = 0
        assertTrue(
            isHomeWeekSnapshotUsable(
                snapshot = unavailable,
                anchorDate = anchor,
                accountEpoch = 1,
                cacheRevision = 0,
                accountState = TimetableTodayState.ACCOUNT_REQUIRED,
            ) {
                ownershipChecks++
                false
            },
        )
        assertEquals(0, ownershipChecks)
        val restoring = unboundHomeWeekSnapshot(
            anchor,
            TimetableHomeDayStatus.ACCOUNT_RESTORING,
        )
        assertTrue(
            isHomeWeekSnapshotUsable(
                snapshot = restoring,
                anchorDate = anchor,
                accountEpoch = 1,
                cacheRevision = 0,
                accountState = TimetableTodayState.ACCOUNT_RESTORING,
                isCurrentAccountSnapshot = { false },
            ),
        )
        val blocked = unboundHomeWeekSnapshot(anchor, TimetableHomeDayStatus.ACCOUNT_BLOCKED)
        assertTrue(
            isHomeWeekSnapshotUsable(
                snapshot = blocked,
                anchorDate = anchor,
                accountEpoch = 1,
                cacheRevision = 0,
                accountState = TimetableTodayState.ACCOUNT_BLOCKED,
                isCurrentAccountSnapshot = { false },
            ),
        )
        assertFalse(
            isHomeWeekSnapshotUsable(
                snapshot = unavailable,
                anchorDate = anchor,
                accountEpoch = 1,
                cacheRevision = 0,
                accountState = TimetableTodayState.ACCOUNT_BLOCKED,
                isCurrentAccountSnapshot = { false },
            ),
        )
        val boundSnapshot = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.EMPTY,
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        assertTrue(boundSnapshot.isAccountBoundCacheRead)
        assertFalse(
            isHomeWeekSnapshotUsable(
                snapshot = boundSnapshot,
                anchorDate = anchor,
                accountEpoch = 1,
                cacheRevision = 0,
                accountState = TimetableTodayState.READY,
                isCurrentAccountSnapshot = { false },
            ),
        )

        var openedSettings = false
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = unavailable,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = TimetableAgendaState.Ready(emptyList()),
                    liveNowMinute = null,
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = { openedSettings = true },
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }

        rule.onNodeWithText("请先保存学校账号。").assertIsDisplayed()
        rule.onNodeWithText("学校账号").performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun homeWeekPanelSelectsDateReturnsTodayAndOpensAgendaAndTimetable() {
        val anchor = LocalDate.parse("2026-10-26")
        val nextDay = anchor.plusDays(1)
        val snapshot = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.EMPTY,
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        var selectedDate by mutableStateOf(anchor)
        var createdFor: LocalDate? = null
        var editedId: String? = null
        var openedTimetable = 0
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = snapshot,
                    anchorDate = anchor,
                    selectedDate = selectedDate,
                    agenda = TimetableAgendaState.Ready(
                        listOf(agendaEntry("home-edit-1", "待编辑首页日程", nextDay, 9, 10)),
                    ),
                    liveNowMinute = null,
                    onDateSelected = { selectedDate = it },
                    onOpenTimetable = { openedTimetable++ },
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = { editedId = it },
                    onAgendaCreate = { createdFor = selectedDate },
                )
            }
        }

        rule.onNodeWithTag("home_timetable_date_$nextDay").performClick()
        assertEquals(nextDay, selectedDate)
        rule.onNodeWithText("待编辑首页日程").performClick()
        assertEquals("home-edit-1", editedId)
        rule.onNodeWithTag("home_timetable_agenda_add").performClick()
        assertEquals(nextDay, createdFor)
        rule.onNodeWithTag("home_timetable_today").performClick()
        assertEquals(anchor, selectedDate)
        rule.onNodeWithTag("home_timetable_open").performClick()
        assertEquals(1, openedTimetable)
    }

    @Test
    @Config(qualifiers = "w360dp-h900dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun homeTimelineSingleLongCourseCentersTimeAndNodeWithoutTrackSegments() {
        val anchor = LocalDate.parse("2026-10-26")
        val longCourse = meeting.copy(
            courseName = "面向复杂系统设计的跨学科课程时间轴布局验证样例" +
                "用于检查多行标题和实时进度状态下节点与旁侧时刻的对齐",
            weekday = anchor.dayOfWeek.value,
            startPeriod = 6,
            endPeriod = 7,
            periods = listOf(6, 7),
            sourcePeriods = listOf(6, 7),
            courseId = "home-timeline-long-course",
            date = anchor,
        )
        val snapshot = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.READY,
                meetings = listOf(longCourse),
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        val key = longCourse.instanceId
        val largeTextDensity = Density(rule.density.density, fontScale = 1.5f)

        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides largeTextDensity,
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                MaterialTheme {
                    TimetableHomeWeekPanel(
                        snapshot = snapshot,
                        anchorDate = anchor,
                        selectedDate = anchor,
                        agenda = null,
                        liveNowMinute = 14 * 60 + 20,
                        onDateSelected = {},
                        onOpenTimetable = {},
                        onOpenAccountSettings = {},
                        onCourseClick = {},
                        onAgendaClick = null,
                        onAgendaCreate = null,
                    )
                }
            }
        }

        val timeBounds = rule.onNodeWithTag(
            "home_timetable_timeline_time_$key",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val nodeBounds = rule.onNodeWithTag(
            "home_timetable_timeline_node_$key",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val titleLayout = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag(
            "home_timetable_timeline_title_$key",
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
            getLayout(titleLayout)
        }
        val cardBounds = rule.onNodeWithTag(
            "home_timetable_course_$key",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot

        assertEquals(timeBounds.center.y, nodeBounds.center.y, 1f)
        assertTrue("RTL 时课程卡片应位于轨道内侧", cardBounds.center.x < nodeBounds.center.x)
        assertTrue("RTL 时刻标签应位于节点外侧", nodeBounds.center.x < timeBounds.center.x)
        assertEquals("长课名应按两行测量", 2, titleLayout.single().lineCount)
        rule.onNodeWithText("上课中").assertIsDisplayed()
        rule.onNodeWithText("剩 75 分钟").assertIsDisplayed()
        rule.onNodeWithTag("home_timetable_timeline_track_in_$key").assertDoesNotExist()
        rule.onNodeWithTag("home_timetable_timeline_track_out_$key").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w393dp-h900dp")
    fun homeTimelineCoursesAndPersonalAgendaConnectMeasuredNodeCenters() {
        val anchor = LocalDate.parse("2026-10-26")
        val classes = listOf(
            meeting.copy(
                courseName = "第一节课程",
                startPeriod = 1,
                endPeriod = 2,
                periods = listOf(1, 2),
                sourcePeriods = listOf(1, 2),
                courseId = "home-timeline-first",
                date = anchor,
                weekday = anchor.dayOfWeek.value,
            ),
            meeting.copy(
                courseName = "中间课程",
                startPeriod = 3,
                endPeriod = 4,
                periods = listOf(3, 4),
                sourcePeriods = listOf(3, 4),
                courseId = "home-timeline-middle",
                date = anchor,
                weekday = anchor.dayOfWeek.value,
            ),
            meeting.copy(
                courseName = "最后一节课程",
                startPeriod = 6,
                endPeriod = 7,
                periods = listOf(6, 7),
                sourcePeriods = listOf(6, 7),
                courseId = "home-timeline-last",
                date = anchor,
                weekday = anchor.dayOfWeek.value,
            ),
        )
        val snapshot = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.READY,
                meetings = classes,
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        val agendaId = "home-timeline-agenda"
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = snapshot,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = TimetableAgendaState.Ready(
                        listOf(agendaEntry(agendaId, "中间的本机日程", anchor, 12, 13)),
                    ),
                    liveNowMinute = null,
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }

        val keys = listOf(
            classes[0].instanceId,
            classes[1].instanceId,
            agendaId,
            classes[2].instanceId,
        )
        val rowBounds = keys.map { key ->
            rule.onNodeWithTag(
                "home_timetable_timeline_row_$key",
                useUnmergedTree = true,
            ).fetchSemanticsNode().boundsInRoot
        }
        val nodeBounds = keys.map { key ->
            rule.onNodeWithTag(
                "home_timetable_timeline_node_$key",
                useUnmergedTree = true,
            ).fetchSemanticsNode().boundsInRoot
        }
        val timeBounds = keys.map { key ->
            rule.onNodeWithTag(
                "home_timetable_timeline_time_$key",
                useUnmergedTree = true,
            ).fetchSemanticsNode().boundsInRoot
        }

        rowBounds.zipWithNext().forEach { (previous, next) ->
            assertEquals("时间轴行应连续放置", previous.bottom, next.top, 1f)
        }
        nodeBounds.zip(timeBounds).forEach { (node, time) ->
            assertEquals("时刻应与节点垂直居中", node.center.y, time.center.y, 1f)
        }
        rule.onNodeWithText("中间的本机日程").assertIsDisplayed()

        val firstKey = keys.first()
        val lastKey = keys.last()
        rule.onNodeWithTag("home_timetable_timeline_track_in_$firstKey").assertDoesNotExist()
        rule.onNodeWithTag("home_timetable_timeline_track_out_$firstKey")
            .fetchSemanticsNode().boundsInRoot.let { segment ->
                assertEquals(nodeBounds.first().center.y, segment.top, 1f)
                assertEquals(rowBounds.first().bottom, segment.bottom, 1f)
            }
        for (index in 1 until keys.lastIndex) {
            val key = keys[index]
            rule.onNodeWithTag("home_timetable_timeline_track_in_$key")
                .fetchSemanticsNode().boundsInRoot.let { segment ->
                    assertEquals(rowBounds[index].top, segment.top, 1f)
                    assertEquals(nodeBounds[index].center.y, segment.bottom, 1f)
                }
            rule.onNodeWithTag("home_timetable_timeline_track_out_$key")
                .fetchSemanticsNode().boundsInRoot.let { segment ->
                    assertEquals(nodeBounds[index].center.y, segment.top, 1f)
                    assertEquals(rowBounds[index].bottom, segment.bottom, 1f)
                }
        }
        rule.onNodeWithTag("home_timetable_timeline_track_in_$lastKey")
            .fetchSemanticsNode().boundsInRoot.let { segment ->
                assertEquals(rowBounds.last().top, segment.top, 1f)
                assertEquals(nodeBounds.last().center.y, segment.bottom, 1f)
            }
        rule.onNodeWithTag("home_timetable_timeline_track_out_$lastKey").assertDoesNotExist()
        for (index in 0 until keys.lastIndex) {
            val outgoing = rule.onNodeWithTag("home_timetable_timeline_track_out_${keys[index]}")
                .fetchSemanticsNode().boundsInRoot
            val incoming = rule.onNodeWithTag("home_timetable_timeline_track_in_${keys[index + 1]}")
                .fetchSemanticsNode().boundsInRoot
            assertEquals("相邻轨道段的端点应在行间相接", outgoing.bottom, incoming.top, 1f)
            assertEquals("相邻轨道段应使用同一横向轨道", outgoing.center.x, incoming.center.x, 1f)
        }
    }

    @Test
    @Config(qualifiers = "w393dp-h900dp")
    fun homeTimelineTrimsExcessLeftMarginForClockLabelsWhileAligningTrack() {
        val anchor = LocalDate.parse("2026-10-26")
        val morning = meeting.copy(
            courseName = "化工仪表与自动化",
            startPeriod = 3,
            endPeriod = 4,
            periods = listOf(3, 4),
            sourcePeriods = listOf(3, 4),
            courseId = "home-timeline-compact-1",
            date = anchor,
            weekday = anchor.dayOfWeek.value,
        )
        val afternoon = meeting.copy(
            courseName = "化工原理(2-2)(双语)",
            startPeriod = 8,
            endPeriod = 9,
            periods = listOf(8, 9),
            sourcePeriods = listOf(8, 9),
            courseId = "home-timeline-compact-2",
            date = anchor,
            weekday = anchor.dayOfWeek.value,
        )
        val snapshot = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.READY,
                meetings = listOf(morning, afternoon),
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = snapshot,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = null,
                    liveNowMinute = null,
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }

        val cacheTimeBounds = rule.onNodeWithTag(
            "home_timetable_cache_time",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val morningTimeBounds = rule.onNodeWithTag(
            "home_timetable_timeline_time_${morning.instanceId}",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val morningNodeBounds = rule.onNodeWithTag(
            "home_timetable_timeline_node_${morning.instanceId}",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val afternoonNodeBounds = rule.onNodeWithTag(
            "home_timetable_timeline_node_${afternoon.instanceId}",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val morningCardBounds = rule.onNodeWithTag(
            "home_timetable_course_${morning.instanceId}",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot

        assertEquals(
            "时间轴左侧时间列应与课表缓存左缘对齐",
            cacheTimeBounds.left,
            morningTimeBounds.left,
            1f,
        )
        assertEquals(
            "同日多门课程的轨道圆点应保持垂直对齐",
            morningNodeBounds.center.x,
            afternoonNodeBounds.center.x,
            1f,
        )
        val leftIndentDp = with(rule.density) {
            (morningCardBounds.left - cacheTimeBounds.left).toDp()
        }
        assertTrue(
            "课程卡片左侧留白应明显短于旧版 74dp（实际 ${leftIndentDp.value}dp）",
            leftIndentDp < 60.dp,
        )
    }

    @Test
    fun homeWeekPanelKeepsNotSyncedAndCompleteEmptyDistinct() {
        val anchor = LocalDate.parse("2026-10-26")
        val boundNotSynced = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.NOT_SYNCED,
            ),
        )
        var currentSnapshot by mutableStateOf(boundNotSynced)
        var openedTimetable = 0
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = currentSnapshot,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = null,
                    liveNowMinute = null,
                    onDateSelected = {},
                    onOpenTimetable = { openedTimetable++ },
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }
        rule.onNodeWithText("这一天的课表尚未同步。").assertIsDisplayed()
        rule.onNodeWithTag("home_timetable_school_empty").assertDoesNotExist()
        rule.onNodeWithText("去课表").performClick()
        assertEquals(1, openedTimetable)

        val readError = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.READ_ERROR,
            ),
        )
        rule.runOnIdle {
            currentSnapshot = readError
        }
        rule.onNodeWithText("本机课表读取失败。").assertIsDisplayed()
        rule.onNodeWithText("这一天的课表尚未同步。").assertDoesNotExist()
        rule.onNodeWithText("去课表").performClick()
        assertEquals(2, openedTimetable)

        val completeEmpty = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.EMPTY,
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        rule.runOnIdle {
            currentSnapshot = completeEmpty
        }
        rule.onNodeWithTag("home_timetable_cache_time").assertIsDisplayed()
        rule.onNodeWithText("这一天没有排课。").assertIsDisplayed()
    }

    @Test
    fun homeWeekPanelKeepsThirteenthAndFourteenthPeriodTimeUnknown() {
        val anchor = LocalDate.parse("2026-10-26")
        val unknownTime = meeting.copy(
            courseName = "13到14节课程",
            weekday = anchor.dayOfWeek.value,
            startPeriod = 13,
            endPeriod = 14,
            periods = listOf(13, 14),
            sourcePeriods = listOf(13, 14),
            date = anchor,
        )
        val snapshot = homeWeekSnapshot(
            anchor,
            TimetableHomeDayState(
                date = anchor,
                status = TimetableHomeDayStatus.READY,
                meetings = listOf(unknownTime),
                fetchedAtEpochMillis = 1_700_000_000_000,
            ),
        )
        var opened: TimetableMeeting? = null
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = snapshot,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = null,
                    liveNowMinute = 14 * 60,
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = {},
                    onCourseClick = { opened = it },
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }

        rule.onNodeWithText("13到14节课程").performClick()
        rule.onNodeWithText("13–14节").assertIsDisplayed()
        rule.onNodeWithText("时间待确认 · 第13–14节").assertIsDisplayed()
        rule.onNodeWithText("上课中").assertDoesNotExist()
        assertEquals(unknownTime, opened)
    }

    @Test
    fun homeWeekPanelDoesNotShowLiveProgressForAnotherDate() {
        val anchor = LocalDate.parse("2026-10-26")
        val selected = anchor.plusDays(1)
        val classOnToday = meeting.copy(
            weekday = anchor.dayOfWeek.value,
            date = anchor,
        )
        val classOnSelectedDate = meeting.copy(
            weekday = selected.dayOfWeek.value,
            date = selected,
        )
        val snapshot = TimetableHomeWeekSnapshot(
            anchorDate = anchor,
            accountEpoch = 1,
            days = timetableHomeWeekDates(anchor).map { date ->
                when (date) {
                    anchor -> TimetableHomeDayState(
                        date = date,
                        status = TimetableHomeDayStatus.READY,
                        meetings = listOf(classOnToday),
                        fetchedAtEpochMillis = 1_700_000_000_000,
                    )
                    selected -> TimetableHomeDayState(
                        date = date,
                        status = TimetableHomeDayStatus.READY,
                        meetings = listOf(classOnSelectedDate),
                        fetchedAtEpochMillis = 1_700_000_000_000,
                    )
                    else -> TimetableHomeDayState(
                        date = date,
                        status = TimetableHomeDayStatus.EMPTY,
                        fetchedAtEpochMillis = 1_700_000_000_000,
                    )
                }
            },
            cacheReadGeneration = 1,
            cacheRevision = 0,
        )
        var selectedDate by mutableStateOf(selected)
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = snapshot,
                    anchorDate = anchor,
                    selectedDate = selectedDate,
                    agenda = null,
                    liveNowMinute = 14 * 60 + 10,
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }

        rule.onNodeWithText("示例课程A").assertIsDisplayed()
        rule.onNodeWithText("上课中").assertDoesNotExist()
        rule.onNodeWithText("剩 85 分钟").assertDoesNotExist()

        rule.runOnIdle {
            selectedDate = anchor
        }
        rule.onNodeWithText("上课中").assertIsDisplayed()
        rule.onNodeWithText("剩 85 分钟").assertIsDisplayed()
    }

    @Test
    fun homeCacheRefreshIconSitsToTheRightOfCacheTimeAndRetainsSnapshotAcrossRefresh() {
        val anchor = LocalDate.parse("2026-10-26")
        val initialSnapshot = TimetableHomeWeekSnapshot(
            anchorDate = anchor,
            accountEpoch = 1,
            days = timetableHomeWeekDates(anchor).map { date ->
                if (date == anchor) {
                    TimetableHomeDayState(
                        date = date,
                        status = TimetableHomeDayStatus.READY,
                        meetings = listOf(meeting.copy(weekday = anchor.dayOfWeek.value, date = anchor)),
                        fetchedAtEpochMillis = 1_700_000_000_000,
                    )
                } else {
                    TimetableHomeDayState(
                        date = date,
                        status = TimetableHomeDayStatus.EMPTY,
                        fetchedAtEpochMillis = 1_700_000_000_000,
                    )
                }
            },
            cacheReadGeneration = 1,
            cacheRevision = 0,
        )
        assertTrue(
            canRetainHomeWeekSnapshotDuringRefresh(
                snapshot = initialSnapshot,
                anchorDate = anchor,
                accountEpoch = 1,
                accountSavedUnverified = true,
                accountBlocked = false,
                accountState = TimetableTodayState.READY,
            ),
        )
        assertFalse(
            canRetainHomeWeekSnapshotDuringRefresh(
                snapshot = initialSnapshot,
                anchorDate = anchor,
                accountEpoch = 2,
                accountSavedUnverified = true,
                accountBlocked = false,
                accountState = TimetableTodayState.READY,
            ),
        )
        assertFalse(
            canRetainHomeWeekSnapshotDuringRefresh(
                snapshot = initialSnapshot,
                anchorDate = anchor,
                accountEpoch = 1,
                accountSavedUnverified = true,
                accountBlocked = true,
                accountState = TimetableTodayState.ACCOUNT_BLOCKED,
            ),
        )
        assertFalse(
            canRetainHomeWeekSnapshotDuringRefresh(
                snapshot = initialSnapshot,
                anchorDate = anchor.plusDays(1),
                accountEpoch = 1,
                accountSavedUnverified = true,
                accountBlocked = false,
                accountState = TimetableTodayState.READY,
            ),
        )

        var currentSnapshot by mutableStateOf(initialSnapshot)
        var refreshClicks = 0
        var refreshSequence by mutableStateOf(0)
        rule.setContent {
            MaterialTheme {
                TimetableHomeWeekPanel(
                    snapshot = currentSnapshot,
                    anchorDate = anchor,
                    selectedDate = anchor,
                    agenda = null,
                    liveNowMinute = null,
                    isCacheRefreshing = false,
                    cacheRefreshSequence = refreshSequence,
                    onRefreshCache = { refreshClicks++ },
                    onDateSelected = {},
                    onOpenTimetable = {},
                    onOpenAccountSettings = {},
                    onCourseClick = {},
                    onAgendaClick = null,
                    onAgendaCreate = null,
                )
            }
        }

        val cacheTimeBounds = rule.onNodeWithTag(
            "home_timetable_cache_time",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val refreshBounds = rule.onNodeWithTag(
            "home_timetable_cache_refresh",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "刷新图标应位于课表缓存时间右侧",
            refreshBounds.left >= cacheTimeBounds.right,
        )

        rule.onNodeWithTag("home_timetable_cache_refresh", useUnmergedTree = true).performClick()
        assertEquals(1, refreshClicks)

        rule.runOnIdle {
            refreshSequence = 1
            currentSnapshot = initialSnapshot.copy(cacheReadGeneration = 2)
        }
        rule.onNodeWithText("示例课程A").assertIsDisplayed()
        rule.onNodeWithText("正在读取本机课表…").assertDoesNotExist()
        rule.onNodeWithTag("home_timetable_cache_refresh", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun homeSectionRetainsCoursesAndCachedAgendaWithoutLoadingFlashAcrossSettingsReturn() {
        val today = LocalDate.now(TIMETABLE_ZONE)
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        val weekDates = (0L..6L).map(weekStart::plusDays)
        val testTerm = TimetableTerm(
            year = "2026-2027",
            term = "1",
            startDay = weekStart,
            totalWeeks = 19,
            label = "2026-2027 秋季",
        )
        val todayCourse = TimetableMeeting(
            courseName = "返程稳定课程",
            weekday = today.dayOfWeek.value,
            startPeriod = 1,
            endPeriod = 2,
            periods = listOf(1, 2),
            sourcePeriods = listOf(1, 2),
            weeks = listOf(1),
            weekLabel = "1",
            sectionsSource = "lessArr",
            date = today,
        )
        val directory = kotlin.io.path.createTempDirectory("timetable-home-return").toFile()
        try {
            val cacheStore = TimetableCacheStore(directory)
            val saved = cacheStore.save(
                accountId = "acct_synthetic_1",
                index = TimetableIndex(
                    terms = listOf(testTerm),
                    currentYear = testTerm.year,
                    currentTerm = testTerm.term,
                    currentWeek = 1,
                    currentWeekdays = weekDates,
                    currentWeekday = today.dayOfWeek.value,
                ),
                week = TimetableWeek(
                    term = testTerm,
                    week = 1,
                    dates = weekDates,
                    meetings = listOf(todayCourse),
                    fetchedAtEpochMillis = 1_700_000_000_000,
                ),
                nowEpochMillis = 1_700_000_000_000,
            )
            assertTrue(saved)

            val account = object : SchoolAccountReferenceReader {
                override val state: StateFlow<SchoolAccountState> = MutableStateFlow(
                    SchoolAccountState(
                        status = SchoolAccountStatus.SAVED_UNVERIFIED,
                        generation = AccountGeneration(1),
                        maskedAccount = "20••••01",
                        savedAtEpochMillis = 1,
                    ),
                )
                override val accountReference: StateFlow<SchoolAccountReference?> = MutableStateFlow(
                    SchoolAccountReference(SchoolAccountId("acct_synthetic_1"), AccountGeneration(1)),
                )
            }
            val auth = object : TimetableAuthenticator {
                override suspend fun authenticate(
                    expectedAccountId: SchoolAccountId,
                    expectedCredentialGeneration: Long,
                ): UpcAuthResult = error("home cache test must not authenticate")
            }
            val crypto = object : ByteCrypto {
                override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()
                override fun decrypt(stored: ByteArray): ByteArray = stored.reversedArray()
            }
            val service = TimetableService(
                account = account,
                authenticator = auth,
                api = TimetableApi(
                    object : TimetableHttpTransport {
                        override suspend fun execute(
                            request: TimetableHttpRequest,
                        ): TimetableHttpResponse = error("home cache test must not hit network")
                    },
                    clock = { 1_700_000_000_000 },
                ),
                sessionStore = TimetableSessionStore(directory, crypto),
                cacheStore = cacheStore,
                clock = { 1_700_000_000_000 },
                todayProvider = { today },
                ioDispatcher = Dispatchers.Unconfined,
            )
            val agendaEntry = TimetableAgendaEntry(
                id = "agenda-return-1",
                title = "返程稳定日程",
                startAt = today.atTime(12, 0).atZone(TIMETABLE_ZONE).toInstant().toEpochMilli(),
                endAt = today.atTime(13, 0).atZone(TIMETABLE_ZONE).toInstant().toEpochMilli(),
            )
            val cachedAgendaState = TimetableAgendaState.Ready(listOf(agendaEntry))
            var agendaReentryReads = 0
            val agenda = object : TimetablePersonalAgenda {
                override fun cachedWindowState(window: TimetableAgendaWindow): TimetableAgendaState =
                    cachedAgendaState

                @androidx.compose.runtime.Composable
                override fun windowState(window: TimetableAgendaWindow): TimetableAgendaState {
                    agendaReentryReads++
                    return cachedAgendaState
                }

                override fun openCreate(date: LocalDate) = Unit
                override fun openEdit(id: String) = Unit
            }

            var showHome by mutableStateOf(true)
            var pageActive by mutableStateOf(true)
            rule.setContent {
                MaterialTheme {
                    CompositionLocalProvider(
                        LocalPluginPageActive provides pageActive,
                        LocalTimetablePersonalAgenda provides agenda,
                    ) {
                        if (showHome) {
                            TimetableHomeSection(
                                service = service,
                                onOpenTimetable = {},
                                onOpenAccountSettings = {},
                            )
                        }
                    }
                }
            }

            rule.onNodeWithText("返程稳定课程").assertIsDisplayed()
            rule.onNodeWithText("返程稳定日程").assertIsDisplayed()
            val initialCardHeight = rule.onNodeWithTag("home_timetable_week_card")
                .fetchSemanticsNode().boundsInRoot.height

            // Leave Home for Settings (disposes TimetableHomeSection), then return with active=false
            // during popEnterTransition before becoming active=true on resume.
            rule.runOnIdle {
                showHome = false
                pageActive = false
            }
            rule.waitForIdle()

            rule.runOnIdle {
                showHome = true
            }
            rule.waitForIdle()
            rule.onNodeWithText("返程稳定课程").assertIsDisplayed()
            rule.onNodeWithText("返程稳定日程").assertIsDisplayed()
            rule.onNodeWithText("正在读取本机课表…").assertDoesNotExist()
            rule.onNodeWithText("正在读取本机日程…").assertDoesNotExist()
            assertTrue(agendaReentryReads > 0)
            assertEquals(
                initialCardHeight,
                rule.onNodeWithTag("home_timetable_week_card").fetchSemanticsNode().boundsInRoot.height,
                0.5f,
            )

            rule.runOnIdle {
                pageActive = true
            }
            rule.waitForIdle()
            rule.onNodeWithText("返程稳定课程").assertIsDisplayed()
            rule.onNodeWithText("返程稳定日程").assertIsDisplayed()
            rule.onNodeWithText("正在读取本机课表…").assertDoesNotExist()
            rule.onNodeWithText("正在读取本机日程…").assertDoesNotExist()
            assertEquals(
                initialCardHeight,
                rule.onNodeWithTag("home_timetable_week_card").fetchSemanticsNode().boundsInRoot.height,
                0.5f,
            )
        } finally {
            directory.deleteRecursively()
        }
    }
}
