package com.upcpocket.app.timetable

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.api.AccountDataScope
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.upcauth.TimetableAuthenticator
import com.upcpocket.app.upcauth.UpcAuthFailure
import com.upcpocket.app.upcauth.UpcAuthResult
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimetableCustomCourseTest {

    private val directory = java.nio.file.Files.createTempDirectory("timetable-custom").toFile()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var today = LocalDate.parse("2026-10-28") // 2026-2027 第一学期 第 8 周 周三
    private var now = 1_700_000_000_000L

    private val term1 = UpcBuiltInTimetableTerms.DEFAULT.first()
    private val week8Dates = termWeekDates(term1, 8)
    private val accountRef = SchoolAccountReference(SchoolAccountId("custom_acct_01"), AccountGeneration(1))

    @After
    fun cleanup() {
        directory.deleteRecursively()
        TimetableFiles.clearAll(context)
        TimetableCustomCourseStore(context).clear()
    }

    @Test
    fun storePersistsAtomicallyAndSurvivesTimetableFilesClearAll() {
        val store = TimetableCustomCourseStore(context)
        val course = CustomTimetableCourse(
            id = "c-1",
            termYear = term1.year,
            term = term1.term,
            courseName = "科研写作",
            weekday = 3,
            startPeriod = 1,
            endPeriod = 2,
            weeks = listOf(1, 3, 5, 7, 8),
            teacher = "王老师",
            location = "南教 101",
            note = "自带电脑",
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        assertTrue(store.upsert(course))
        assertTrue(store.hasAny())
        assertEquals(listOf(course), TimetableCustomCourseStore(context).load())

        // 清空官方课表/会话/配色文件时，本机自建课程必须保留。
        assertTrue(TimetableFiles.clearAll(context))
        val reloaded = TimetableCustomCourseStore(context).load()
        assertEquals(listOf(course), reloaded)

        assertTrue(store.update("c-1") { it.copy(courseName = "学术写作") })
        assertEquals("学术写作", TimetableCustomCourseStore(context).load().single().courseName)

        assertTrue(store.delete("c-1"))
        assertFalse(TimetableCustomCourseStore(context).hasAny())
        assertTrue(TimetableCustomCourseStore(context).load().isEmpty())
    }

    @Test
    fun weeksLabelAndConflictDetectionHandleDuplicateOverlapAndIgnore() {
        assertEquals("1-16", formatCustomWeeksLabel((1..16).toList()))
        assertEquals("1-15(单)", formatCustomWeeksLabel((1..15 step 2).toList()))
        assertEquals("2-16(双)", formatCustomWeeksLabel((2..16 step 2).toList()))
        assertEquals("1-3, 5, 8-10", formatCustomWeeksLabel(listOf(1, 2, 3, 5, 8, 9, 10)))

        assertEquals(term1 to 8, resolveTermWeekForDate(today, UpcBuiltInTimetableTerms.DEFAULT))

        val official = listOf(
            TimetableMeeting(
                courseName = "高等数学(A)",
                weekday = 3,
                startPeriod = 1,
                endPeriod = 2,
                periods = listOf(1, 2),
                sourcePeriods = listOf(1, 2),
                weeks = listOf(8),
                weekLabel = "8",
                sectionsSource = "lessArr",
                date = today,
            ),
            TimetableMeeting(
                courseName = "大学物理",
                weekday = 3,
                startPeriod = 3,
                endPeriod = 4,
                periods = listOf(3, 4),
                sourcePeriods = listOf(3, 4),
                weeks = listOf(8),
                weekLabel = "8",
                sectionsSource = "lessArr",
                date = today,
            ),
        )
        val duplicate = CustomTimetableCourse(
            id = "dup",
            termYear = term1.year,
            term = term1.term,
            courseName = "高等数学 A",
            weekday = 3,
            startPeriod = 1,
            endPeriod = 2,
            weeks = listOf(8, 9),
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        val overlap = CustomTimetableCourse(
            id = "ovl",
            termYear = term1.year,
            term = term1.term,
            courseName = "创新实验",
            weekday = 3,
            startPeriod = 4,
            endPeriod = 5,
            weeks = listOf(8),
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        val conflicts = detectCustomCourseConflicts(official, listOf(duplicate, overlap), term1, 8, week8Dates)
        assertEquals(2, conflicts.size)
        assertEquals(TimetableConflictKind.DUPLICATE, conflicts[0].kind)
        assertEquals("dup", conflicts[0].customCourseId)
        assertEquals(TimetableConflictKind.TIME_OVERLAP, conflicts[1].kind)
        assertEquals("ovl", conflicts[1].customCourseId)

        val filtered = detectCustomCourseConflicts(
            official,
            listOf(duplicate.copy(ignoredConflictSignatures = setOf(conflicts[0].signature)), overlap),
            term1,
            8,
            week8Dates,
        )
        assertEquals(1, filtered.size)
        assertEquals("ovl", filtered[0].customCourseId)
    }

    @Test
    fun customCoursesWorkWithoutAccountAndSyncAcrossHomeAndAllThreeWidgets() = runTest {
        val account = LocalFakeAccount(configured = false)
        var localNotifications = 0
        val customStore = TimetableCustomCourseStore(File(directory, "custom"))
        val service = TimetableService(
            account = account,
            authenticator = NoopAuth(),
            api = TimetableApi(NoopTransport("custom courses must stay offline"), clock = { now }),
            sessionStore = TimetableSessionStore(File(directory, "session"), NoopCrypto()),
            cacheStore = TimetableCacheStore(File(directory, "cache")),
            clock = { now },
            todayProvider = { today },
            ioDispatcher = Dispatchers.Unconfined,
            colorStore = TimetableColorStore.inMemory(),
            customCourseStore = customStore,
            onLocalCoursesChanged = { localNotifications += 1 },
        )

        service.open()
        assertTrue(service.state.value.availableTerms.isNotEmpty())
        assertEquals(TimetableWidgetStatus.NO_ACCOUNT, service.readWidgetSnapshot().status)
        assertEquals(TimetableWeekWidgetStatus.NO_ACCOUNT, service.weekWidgetPlaceholderNow().status)
        assertEquals(TimetableTodayTomorrowWidgetStatus.NO_ACCOUNT, service.todayTomorrowWidgetPlaceholderNow().status)

        val added = service.addCustomCourse(
            CustomTimetableCourseDraft(
                termYear = term1.year,
                term = term1.term,
                courseName = "无账号自建课",
                weekday = today.dayOfWeek.value, // 周三
                startPeriod = 1,
                endPeriod = 2,
                weeks = listOf(8, 9),
                location = "东廊 202",
            ),
        )
        assertNotNull(added)
        assertEquals(1, localNotifications)
        assertTrue(service.state.value.hasCustomOnlyWeek)
        assertEquals(listOf("无账号自建课"), service.state.value.meetings.map { it.courseName })
        assertTrue(service.state.value.meetings.single().isCustom)
        assertEquals(TimetableConnection.NOT_CONFIGURED, service.state.value.connection)
        assertEquals(TimetableWeekState.NOT_QUERIED, service.state.value.weekState)

        // 首页七日时间轴同步显示（保留 ACCOUNT_REQUIRED 真实状态）
        val homeWeek = service.readHomeWeekCache(today)
        assertTrue(homeWeek.days.all { it.status == TimetableHomeDayStatus.ACCOUNT_REQUIRED })
        assertEquals(listOf("无账号自建课"), homeWeek.day(today)?.meetings?.map { it.courseName })

        // 今日、本周、今明三大桌面小组件全部同步
        val todayWidget = service.readWidgetSnapshot()
        assertEquals(TimetableWidgetStatus.OK, todayWidget.status)
        assertTrue(todayWidget.customOnly)
        assertEquals(listOf("无账号自建课"), todayWidget.courses.map { it.name })

        assertEquals(TimetableWeekWidgetStatus.READING, service.weekWidgetPlaceholderNow().status)
        val weekWidget = service.readWeekWidgetSnapshot()
        assertEquals(TimetableWeekWidgetStatus.PARTIAL, weekWidget.status)
        assertEquals(
            listOf("无账号自建课"),
            weekWidget.days.first { it.date == today }.courses.map { it.name },
        )

        assertEquals(TimetableTodayTomorrowWidgetStatus.READING, service.todayTomorrowWidgetPlaceholderNow().status)
        val ttWidget = service.readTodayTomorrowWidgetSnapshot()
        assertEquals(TimetableTodayTomorrowWidgetStatus.OK, ttWidget.status)
        assertEquals(listOf("无账号自建课"), ttWidget.days[0].courses.map { it.name })
        assertEquals(TimetableTodayTomorrowWidgetDayState.UNSYNCED, ttWidget.days[1].state)
    }

    @Test
    fun officialCacheMergesCustomCoursesDetectsConflictsAndSurvivesInvalidation() = runTest {
        val account = LocalFakeAccount(configured = true, ref = accountRef)
        val cacheStore = TimetableCacheStore(File(directory, "cache2"))
        val customStore = TimetableCustomCourseStore(File(directory, "custom2"))
        val officialIndex = TimetableIndex(
            terms = listOf(term1),
            currentYear = term1.year,
            currentTerm = term1.term,
            currentWeek = 8,
        )
        val officialMeeting = TimetableMeeting(
            courseName = "大学英语",
            weekday = today.dayOfWeek.value,
            startPeriod = 3,
            endPeriod = 4,
            periods = listOf(3, 4),
            sourcePeriods = listOf(3, 4),
            weeks = listOf(8),
            weekLabel = "8",
            sectionsSource = "lessArr",
            date = today,
        )
        val officialWeek = TimetableWeek(
            term = term1,
            week = 8,
            dates = week8Dates,
            meetings = listOf(officialMeeting),
            fetchedAtEpochMillis = now,
        )
        assertTrue(cacheStore.save(accountRef.accountId.value, officialIndex, officialWeek, now))

        val service = TimetableService(
            account = account,
            authenticator = NoopAuth(),
            api = TimetableApi(NoopTransport("no network expected"), clock = { now }),
            sessionStore = TimetableSessionStore(File(directory, "session2"), NoopCrypto()),
            cacheStore = cacheStore,
            clock = { now },
            todayProvider = { today },
            ioDispatcher = Dispatchers.Unconfined,
            colorStore = TimetableColorStore.inMemory(),
            customCourseStore = customStore,
        )
        val added = service.addCustomCourse(
            CustomTimetableCourseDraft(
                termYear = term1.year,
                term = term1.term,
                courseName = "大学英语",
                weekday = today.dayOfWeek.value,
                startPeriod = 3,
                endPeriod = 4,
                weeks = listOf(8, 9),
            ),
        )!!
        service.open()
        assertEquals(2, service.state.value.meetings.size)
        assertEquals(1, service.state.value.customConflicts.size)
        val conflict = service.state.value.customConflicts.single()
        assertEquals(TimetableConflictKind.DUPLICATE, conflict.kind)

        // 官方缓存文件不得被自建课程污染。
        assertEquals(
            listOf("大学英语"),
            cacheStore.load(accountRef.accountId.value).week(term1, 8)?.meetings?.map { it.courseName },
        )

        // 仅移除冲突周后第 8 周不再冲突，但第 9 周仍保留。
        assertTrue(service.removeCustomCourseWeeks(added.id, setOf(8)))
        assertTrue(service.state.value.customConflicts.isEmpty())
        assertEquals(listOf(9), customStore.load().single().weeks)

        // 删除账号并清理个人数据后，自建课程依然本机保留。
        assertTrue(service.invalidateForAccount(AccountDataScope.PERSONAL_DATA))
        assertEquals(1, customStore.load().size)
        assertTrue(cacheStore.load(accountRef.accountId.value).weeks.isEmpty())
    }

    private class LocalFakeAccount(
        configured: Boolean,
        ref: SchoolAccountReference = SchoolAccountReference(SchoolAccountId("custom_acct_01"), AccountGeneration(1)),
    ) : SchoolAccountReferenceReader {
        private val _state = MutableStateFlow(
            if (configured) {
                SchoolAccountState(SchoolAccountStatus.SAVED_UNVERIFIED, ref.credentialGeneration)
            } else {
                SchoolAccountState(SchoolAccountStatus.NOT_CONFIGURED, AccountGeneration(0))
            },
        )
        private val _ref = MutableStateFlow(if (configured) ref else null)
        override val state: StateFlow<SchoolAccountState> = _state
        override val accountReference: StateFlow<SchoolAccountReference?> = _ref
    }

    private class NoopAuth : TimetableAuthenticator {
        override suspend fun authenticate(
            expectedAccountId: SchoolAccountId,
            expectedCredentialGeneration: Long,
        ): UpcAuthResult = UpcAuthResult.Failure(UpcAuthFailure.ACCESS_DENIED)
    }

    private class NoopCrypto : ByteCrypto {
        override fun encrypt(plain: ByteArray): ByteArray = plain
        override fun decrypt(stored: ByteArray): ByteArray = stored
    }

    private class NoopTransport(private val reason: String) : TimetableHttpTransport {
        override suspend fun execute(request: TimetableHttpRequest): TimetableHttpResponse = error(reason)
    }
}
