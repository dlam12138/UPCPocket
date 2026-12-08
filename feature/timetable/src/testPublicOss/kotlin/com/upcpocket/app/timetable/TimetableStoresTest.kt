package com.upcpocket.app.timetable

import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimetableStoresTest {

    private val directory = java.nio.file.Files.createTempDirectory("timetable-store").toFile()
    private val crypto = FakeCrypto()

    @After
    fun cleanup() {
        directory.deleteRecursively()
    }

    @Test
    fun sessionRoundTripIsEncryptedAndBoundToAccountAndGeneration() {
        val store = TimetableSessionStore(directory, crypto)
        val session = session(account = "acct_synthetic_1", generation = 3)
        assertTrue(store.save(session))
        val raw = File(directory, TimetableStorage.SESSION_FILE).readText()
        assertFalse(raw.contains("synthetic-session-value"))
        assertFalse(raw.contains("acct_synthetic_1"))

        val loaded = store.load("acct_synthetic_1", 3)!!
        assertEquals(session.cookies, loaded.cookies)
        assertEquals(session.credentialGeneration, loaded.credentialGeneration)
        assertNull(store.load("acct_synthetic_1", 4))
        assertNull(store.load("acct_synthetic_2", 3))
    }

    @Test
    fun corruptedOrWrongCiphertextSessionIsUnavailable() {
        val store = TimetableSessionStore(directory, crypto)
        assertTrue(store.save(session("acct_synthetic_1", 1)))
        val file = File(directory, TimetableStorage.SESSION_FILE)
        file.writeText("not-json")
        assertNull(store.load("acct_synthetic_1", 1))

        assertTrue(store.save(session("acct_synthetic_1", 1)))
        val other = TimetableSessionStore(directory, FakeCrypto(seed = 9))
        assertNull(other.load("acct_synthetic_1", 1))
    }

    @Test
    fun clearRemovesBaseAndBackupNames() {
        val store = TimetableSessionStore(directory, crypto)
        assertTrue(store.save(session("acct_synthetic_1", 1)))
        File(directory, "${TimetableStorage.SESSION_FILE}.bak").writeText("synthetic")
        assertTrue(store.clear())
        assertFalse(File(directory, TimetableStorage.SESSION_FILE).exists())
        assertFalse(File(directory, "${TimetableStorage.SESSION_FILE}.bak").exists())
        assertFalse(File(directory, "${TimetableStorage.SESSION_FILE}.new").exists())
    }

    @Test
    fun cacheIsAccountScopedAndKeepsSuccessfulWeeks() {
        val store = TimetableCacheStore(directory)
        val index = index()
        val week = week(index.terms.first(), 8, includeMeeting = true)
        assertTrue(store.save("acct_synthetic_1", index, week, 1_000))
        val loaded = store.load("acct_synthetic_1")
        assertEquals(index, loaded.index)
        assertEquals(1, loaded.weeks.size)
        assertEquals("示例课程A", loaded.week(index.terms.first(), 8)!!.meetings.first().courseName)

        assertEquals(null, store.load("acct_synthetic_2").index)
        assertTrue(store.load("acct_synthetic_2").weeks.isEmpty())
    }

    @Test
    fun generationsFilterAssistantReadsWithoutDeletingEarlierWeeks() {
        val store = TimetableCacheStore(directory)
        val index = index()
        val term = index.terms.first()
        assertTrue(store.save("acct_synthetic_1", index, week(term, 8, true), 1_000, 1))
        assertTrue(store.save("acct_synthetic_1", index, null, 1_100, 2))
        assertTrue(store.save("acct_synthetic_1", index, week(term, 9, false), 1_200, 2))
        assertEquals(setOf(8, 9), store.load("acct_synthetic_1").weeks.map { it.week }.toSet())
        val current = store.loadResult("acct_synthetic_1", 2) as TimetableCacheReadResult.Available
        assertEquals(listOf(9), current.cache.weeks.map { it.week })
        val prior = store.loadResult("acct_synthetic_1", 1) as TimetableCacheReadResult.Available
        assertEquals(listOf(8), prior.cache.weeks.map { it.week })
        assertTrue(store.save("acct_synthetic_1", index, week(term, 10, false), 1_300))
        val stillCurrent = store.loadResult("acct_synthetic_1", 2) as TimetableCacheReadResult.Available
        assertEquals(listOf(9), stillCurrent.cache.weeks.map { it.week })
    }

    @Test
    fun emptySuccessfulWeekIsCachedAsEmptyNotMissing() {
        val store = TimetableCacheStore(directory)
        val index = index()
        val empty = week(index.terms.first(), 9, includeMeeting = false)
        assertTrue(store.save("acct_synthetic_1", index, empty, 2_000))
        val loaded = store.load("acct_synthetic_1")
        val cached = loaded.week(index.terms.first(), 9)!!
        assertTrue(cached.complete)
        assertTrue(cached.isEmpty)
    }

    @Test
    fun incompleteWeekIsRejectedWithoutReplacingCompleteWeek() {
        val store = TimetableCacheStore(directory)
        val index = index()
        val complete = week(index.terms.first(), 8, includeMeeting = true)
        assertTrue(store.save("acct_synthetic_1", index, complete, 1_000))
        val incomplete = complete.copy(complete = false)
        assertFalse(store.save("acct_synthetic_1", index, incomplete, 2_000))
        val loaded = store.load("acct_synthetic_1")
        assertTrue(loaded.week(index.terms.first(), 8)!!.complete)
        assertEquals("示例课程A", loaded.week(index.terms.first(), 8)!!.meetings.first().courseName)
    }

    @Test
    fun corruptCacheDoesNotBecomeEmptyWeekOrCrash() {
        val store = TimetableCacheStore(directory)
        File(directory, TimetableStorage.CACHE_FILE).writeText("{broken")
        val loaded = store.load("acct_synthetic_1")
        assertNull(loaded.index)
        assertTrue(loaded.weeks.isEmpty())
    }

    @Test
    fun cacheReadResultDistinguishesMissingCorruptUnreadableAndAvailable() {
        val store = TimetableCacheStore(directory)
        val cacheFile = File(directory, TimetableStorage.CACHE_FILE)

        assertEquals(TimetableCacheReadResult.Missing, store.loadResult("acct_synthetic_1"))

        cacheFile.writeText("{broken")
        assertEquals(TimetableCacheReadResult.Corrupted, store.loadResult("acct_synthetic_1"))

        assertTrue(cacheFile.delete())
        assertTrue(cacheFile.mkdir())
        assertEquals(TimetableCacheReadResult.Unreadable, store.loadResult("acct_synthetic_1"))

        assertTrue(cacheFile.deleteRecursively())
        val index = index()
        assertTrue(store.save("acct_synthetic_1", index, week(index.terms.first(), 8, false), 1_000))
        assertTrue(store.loadResult("acct_synthetic_1") is TimetableCacheReadResult.Available)
        assertEquals(
            TimetableCacheReadResult.WrongAccount,
            store.loadResult("acct_synthetic_2"),
        )
        assertNull(store.load("acct_synthetic_2").index)
    }

    @Test
    fun hostLevelClearWorksWithoutActivePlugin() {
        val context = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        val dir = TimetableStorage.directory(context)
        dir.mkdirs()
        File(dir, TimetableStorage.SESSION_FILE).writeText("synthetic-session")
        File(dir, TimetableStorage.CACHE_FILE).writeText("synthetic-cache")
        assertTrue(TimetableFiles.clearAll(context))
        assertFalse(File(dir, TimetableStorage.SESSION_FILE).exists())
        assertFalse(File(dir, TimetableStorage.CACHE_FILE).exists())
    }

    @Test
    fun cacheClearDeletesFile() {
        val store = TimetableCacheStore(directory)
        val index = index()
        assertTrue(store.save("acct_synthetic_1", index, week(index.terms.first(), 8, true), 1))
        assertTrue(store.clear())
        assertFalse(File(directory, TimetableStorage.CACHE_FILE).exists())
    }

    private fun session(account: String, generation: Long): TimetableSession =
        TimetableSession(
            accountId = account,
            credentialGeneration = generation,
            businessGeneration = 0,
            savedAtEpochMillis = 1_000,
            cookies = listOf(
                TimetableCookie(
                    name = "eai-sess",
                    value = "synthetic-session-value",
                    domain = "closed-source.invalid",
                    path = "/",
                    secure = true,
                ),
            ),
        )

    private fun index(): TimetableIndex = TimetableIndex(
        terms = listOf(
            TimetableTerm("2026-2027", "1", LocalDate.parse("2026-09-06"), 19, "31", "2026-2027 秋季"),
            TimetableTerm("2026-2027", "2", LocalDate.parse("2027-02-21"), 18, "32", "2026-2027 春季"),
        ),
        currentYear = "2026-2027", currentTerm = "1", currentWeek = 8,
        currentWeekdays = (0..6).map { LocalDate.parse("2026-10-25").plusDays(it.toLong()) },
        currentWeekday = 6,
    )

    private fun week(term: TimetableTerm, week: Int, includeMeeting: Boolean): TimetableWeek {
        val start = term.startDay.plusDays((week - 1).toLong() * 7)
        val dates = (0..6).map { start.plusDays(it.toLong()) }
        val meetings = if (!includeMeeting) {
            emptyList()
        } else {
            listOf(
                TimetableMeeting(
                    courseName = "示例课程A",
                    weekday = 1,
                    startPeriod = 6,
                    endPeriod = 7,
                    periods = listOf(6, 7),
                    sourcePeriods = listOf(6, 7),
                    weeks = listOf(8),
                    weekLabel = "8",
                    teacher = "教师甲",
                    location = "教学楼A-101",
                    sectionsSource = "lessArr",
                    date = dates[1],
                ),
            )
        }
        return TimetableWeek(term, week, dates, meetings, 1_000)
    }
}

private class FakeCrypto(private val seed: Int = 5) : ByteCrypto {
    override fun encrypt(plain: ByteArray): ByteArray =
        ByteArray(plain.size) { (plain[it].toInt() xor seed).toByte() }

    override fun decrypt(stored: ByteArray): ByteArray =
        ByteArray(stored.size) { (stored[it].toInt() xor seed).toByte() }
}
