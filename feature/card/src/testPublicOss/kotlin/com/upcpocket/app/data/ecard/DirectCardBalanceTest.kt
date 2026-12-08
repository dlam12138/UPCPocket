package com.upcpocket.app.data.ecard

import java.io.File
import java.io.IOException
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.upcpocket.app.data.AtomicFileCommitFailure
import com.upcpocket.app.data.AtomicFileHostReplacementShadow
import com.upcpocket.app.data.card.CardDiagnosticRecorder
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.DiagnosticSink
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], shadows = [AtomicFileHostReplacementShadow::class])
class DirectCardBalanceTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val recorder = CardDiagnosticRecorder()

    @After
    fun detachDiagnostics() {
        Diagnostics.install(null)
        AtomicFileCommitFailure.clear()
    }

    @Test
    fun `closed source boundary and offline value 1`(): Unit { assertThrows(CampusCardException::class.java) { requestDirectCardBalance("synthetic", "http://127.0.0.1:1") } }

    private val id = "2099000123" // fictitious; never sent to school

    private fun body(balance: String = "12345", transition: String = "678") =
        """{"fixtureStatus":"0","fixtureItems":[{"fixtureStudentId":"$id","fixtureBalance":"$balance","fixtureTransition":"$transition","name":"discard-fixture"}]}"""

    private fun accountBinding(studentId: String = id): FakeAccountIdentity = FakeAccountIdentity().also {
        it.bind(studentId = studentId)
    }

    private fun store(): DirectCardBalanceStore = DirectCardBalanceStore(temp.newFolder())

    @Test
    fun `closed source boundary and offline value 2`(): Unit { assertThrows(CampusCardException::class.java) { DirectCardBalanceProtocol.form(id) } }

    @Test
    fun `closed source boundary and offline value 3`(): Unit { assertTrue(DirectCardBalanceProtocol.validStudentId("S99999999")); assertTrue(DirectCardBalanceProtocol.validStudentId("BZ99999999")) }

    @Test
    fun `closed source boundary and offline value 4`(): Unit { val value = DirectCardSnapshot("local", id, 1, 12345, -1, 123); assertEquals("123.45", value.balanceText); assertEquals("-0.01", value.transitionText) }

    @Test
    fun `closed source boundary and offline value 5`(): Unit { assertThrows(CampusCardException::class.java) { DirectCardBalanceProtocol.parse("{}", id, 123) } }

    @Test
    fun `closed source boundary and offline value 6`(): Unit { val error = assertThrows(CampusCardException::class.java) { DirectCardBalanceProtocol.parse("private-fixture", id, 1) }; assertFalse(error.message.orEmpty().contains("private-fixture")) }

    @Test
    fun `successful snapshot survives restart with same owner and clear keeps binding`() = runBlocking {
        val cache = store()
        val account = accountBinding()
        val repository = offlineBalanceRepository(cache, account) { body() }
        val value = repository.refreshCurrent()
        assertEquals(id, value.studentId)
        assertEquals("acct_test_account_a", value.accountId)
        assertEquals(value, offlineBalanceRepository(cache, accountBinding()) { error("no network") }.cached())
        assertEquals("123.45", repository.snapshot.first()?.balanceText)
        repository.clearCache()
        assertNull(repository.cached())
        // 清余额缓存不删除账号绑定。
        assertNotNull(repository.currentBinding())
        assertEquals(id, repository.currentBinding()?.studentId)
    }

    @Test
    fun `late cache read cannot refill null snapshot after clear wins before publish`() = runBlocking {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val account = accountBinding()
        offlineBalanceRepository(cache, account) { body() }.refreshCurrent()

        lateinit var reader: DirectCardBalanceRepository
        var cleared = false
        reader = offlineBalanceRepository(
            store = cache,
            account = account,
            beforeCacheReadPublish = {
                if (!cleared) {
                    cleared = true
                    runBlocking { reader.clearCache() }
                }
            },
            request = { error("cache read must not query") },
        )
        val startingRevision = reader.snapshotRevisionNow()

        assertNull(reader.cachedBlocking())

        assertTrue(cleared)
        assertEquals(startingRevision + 1, reader.snapshotRevisionNow())
        assertNull(reader.cachedBlocking())
        assertFalse(cache.hasCurrent())
    }

    @Test
    fun `manual clear gate failure still hides cached values and notifies components`() = runBlocking {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val repository = offlineBalanceRepository(cache, accountBinding()) { body() }
        val previousSnapshot = repository.refreshCurrent()
        val binding = repository.currentBinding()!!
        val month = YearMonth.of(2026, 11)
        val summary = StoredCardMonthlySummary(month, 123, 4, 2, 1_700_000_000_000L)
        repository.saveMonthlySummaries(
            binding,
            repository.businessEpochNow(),
            mapOf(month to summary),
        )
        val startingEpoch = repository.businessEpochNow()
        val blockedGateWrite = File(directory, "card-balance-clear-v2.json.new")
        var callbackCount = 0
        var snapshotAtCallback: DirectCardSnapshot? = previousSnapshot

        val failure = runCatching {
            repository.clearCache(onStarted = {
                callbackCount++
                snapshotAtCallback = repository.cachedBlocking()
                assertNull(snapshotAtCallback)
                assertEquals(startingEpoch + 1, repository.businessEpochNow())
                assertFalse(cache.isClearPending())
                assertTrue(blockedGateWrite.mkdir())
            })
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals(1, callbackCount)
        assertNull(snapshotAtCallback)
        assertEquals(startingEpoch + 1, repository.businessEpochNow())
        assertNull(repository.cached())
        assertTrue(cache.hasCurrent())
        assertTrue(cache.hasBalanceHistory())
        assertEquals(summary, cache.loadMonthlySummaries(binding).getValue(month))
        assertFalse(File(directory, "card-balance-clear-v2.json").exists())
    }

    @Test
    fun `network and validation failures preserve same-owner previous snapshot`() = runBlocking {
        val cache = store()
        val account = accountBinding()
        val original = offlineBalanceRepository(cache, account) { body() }.refreshCurrent()
        val broken = offlineBalanceRepository(cache, accountBinding()) {
            throw java.io.IOException("offline fixture")
        }
        try {
            broken.refreshCurrent()
            fail()
        } catch (_: java.io.IOException) {
        }
        assertEquals(original, broken.cached())

        val mismatch = offlineBalanceRepository(cache, accountBinding()) { body().replace(id, "2099000124") }
        try {
            mismatch.refreshCurrent()
            fail()
        } catch (_: CampusCardException) {
        }
        assertEquals(original, mismatch.cached())
    }

    @Test
    fun `no configured account makes zero network requests and no cache`() = runBlocking {
        Diagnostics.install(recorder)
        var requests = 0
        val repository = offlineBalanceRepository(store(), FakeAccountIdentity()) {
            requests++
            body()
        }
        try {
            repository.refreshCurrent()
            fail("no binding must not query")
        } catch (_: com.upcpocket.app.platform.RefreshInvalidatedException) {
        }
        assertNull(repository.cached())
        assertNull(repository.cachedBlocking())
        assertEquals(0, requests)
        assertEquals(DiagnosticResult.BLOCKED,
            recorder.terminals(DiagnosticDetail.CARD_BALANCE_QUERY).single().result)
        assertEquals(DiagnosticReason.ACCOUNT,
            recorder.terminals(DiagnosticDetail.CARD_BALANCE_QUERY).single().reason)
    }

    @Test
    fun `saved account without valid student id never queries`() = runBlocking {
        var requests = 0
        val account = FakeAccountIdentity().also { it.savedWithoutStudentId() }
        val repository = offlineBalanceRepository(store(), account) {
            requests++
            body()
        }
        try {
            repository.refreshCurrent()
            fail("invalid student id must not query")
        } catch (_: com.upcpocket.app.platform.RefreshInvalidatedException) {
        }
        assertEquals(0, requests)
        assertEquals(CardBindingAvailability.STUDENT_ID_UNAVAILABLE, cardBindingStatus(account).availability)
    }

    @Test
    fun `bound account without prior snapshot still queries current student id`() = runBlocking {
        var requested: String? = null
        val account = accountBinding()
        val repository = offlineBalanceRepository(store(), account) { form ->
            requested = form
            body()
        }
        assertNull(repository.cachedBlocking())
        repository.refreshCurrent()
        assertEquals(id, requested)
    }

    @Test
    fun `v1 cache is never displayed without a matching binding`() = runBlocking {
        val directory = temp.newFolder()
        File(directory, "card-balance-v1.json").writeText(
            """{"studentId":"$id","balanceCents":12345,"transitionCents":678,"fetchedAt":1234}""",
        )
        val repository = offlineBalanceRepository(
            DirectCardBalanceStore(directory),
            FakeAccountIdentity(),
        ) { body() }
        assertNull(repository.cached())
    }

    @Test
    fun `balance query records success only after its snapshot is stored and published`() = runBlocking {
        Diagnostics.install(recorder)
        val repository = offlineBalanceRepository(store(), accountBinding()) { body() }

        val value = repository.refreshCurrent()

        assertEquals(value, repository.cached())
        val events = recorder.forDetail(DiagnosticDetail.CARD_BALANCE_QUERY)
        assertEquals(listOf(DiagnosticResult.PENDING, DiagnosticResult.OK), events.map { it.result })
        assertEquals(DiagnosticPhase.PUBLISH, events.last().phase)
        assertEquals(1, events.map { it.operationId }.distinct().size)
    }

    @Test
    fun `balance parser and storage failures keep old cache without a false success event`() = runBlocking {
        Diagnostics.install(recorder)
        val cache = store()
        val account = accountBinding()
        val original = offlineBalanceRepository(cache, account) { body() }.refreshCurrent()
        recorder.events.clear()

        val invalid = offlineBalanceRepository(cache, accountBinding()) { "not-json" }
        assertTrue(runCatching { invalid.refreshCurrent() }.exceptionOrNull() is CampusCardException)
        assertEquals(DiagnosticReason.SCHEMA, recorder.terminals(DiagnosticDetail.CARD_BALANCE_QUERY).single().reason)
        assertEquals(listOf(DiagnosticResult.PENDING, DiagnosticResult.FAIL),
            recorder.forDetail(DiagnosticDetail.CARD_BALANCE_QUERY).map { it.result })
        assertEquals(original, invalid.cached())

        recorder.events.clear()
        val storageFailure = offlineBalanceRepository(
            cache,
            accountBinding(),
            beforeStoreSave = { throw IOException("storage canary") },
            request = { body() },
        )
        assertTrue(runCatching { storageFailure.refreshCurrent() }.exceptionOrNull() is CampusCardException)
        assertEquals(DiagnosticReason.STORAGE, recorder.terminals(DiagnosticDetail.CARD_BALANCE_QUERY).single().reason)
        assertEquals(listOf(DiagnosticResult.PENDING, DiagnosticResult.FAIL),
            recorder.forDetail(DiagnosticDetail.CARD_BALANCE_QUERY).map { it.result })
        assertEquals(original, storageFailure.cached())
    }

    @Test
    fun `balance cancellation and account rotation close with real terminal states`() = runBlocking {
        Diagnostics.install(recorder)
        val cache = store()
        val account = accountBinding()
        val original = offlineBalanceRepository(cache, account) { body() }.refreshCurrent()
        recorder.events.clear()

        val requestStarted = CountDownLatch(1)
        val cancelled = offlineBalanceRepository(cache, accountBinding()) {
            requestStarted.countDown()
            awaitCancellation()
        }
        val job = async(Dispatchers.IO) { cancelled.refreshCurrent() }
        assertTrue(requestStarted.await(2, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertEquals(DiagnosticResult.CANCELLED,
            recorder.terminals(DiagnosticDetail.CARD_BALANCE_QUERY).single().result)
        assertEquals(original, cancelled.cached())

        recorder.events.clear()
        val rotatingAccount = accountBinding()
        val rotated = offlineBalanceRepository(cache, rotatingAccount) {
            rotatingAccount.bind(generation = 2)
            body()
        }
        assertTrue(runCatching { rotated.refreshCurrent() }.exceptionOrNull() is
            com.upcpocket.app.platform.RefreshInvalidatedException)
        val terminal = recorder.terminals(DiagnosticDetail.CARD_BALANCE_QUERY).single()
        assertEquals(DiagnosticResult.BLOCKED, terminal.result)
        assertEquals(DiagnosticReason.STALE, terminal.reason)
    }

    @Test
    fun `balance diagnostics sink failure never changes a saved query`() = runBlocking {
        Diagnostics.install(object : DiagnosticSink {
            override fun record(event: com.upcpocket.app.platform.diagnostics.DiagnosticEvent) {
                error("diagnostic sink failure")
            }
        })
        val repository = offlineBalanceRepository(store(), accountBinding()) { body() }

        assertEquals("123.45", repository.refreshCurrent().balanceText)
    }

    @Test
    fun `trend history deduplicates exact components within thirty minutes only`() = runBlocking {
        val cache = store()
        val account = accountBinding()
        var now = 1_700_000_000_000L
        var response = body("100", "20")
        val repository = offlineBalanceRepository(
            store = cache,
            account = account,
            clock = { now },
            request = { response },
        )

        repository.refreshCurrent()
        now += 15 * 60 * 1000L
        repository.refreshCurrent()
        var samples = repository.observeBalanceHistory().first()
        assertEquals(1, samples.size)
        assertEquals(now, samples.single().fetchedAt)

        // Same displayed total, different card/transition components: keep a separate sample.
        response = body("110", "10")
        now += 60_000L
        repository.refreshCurrent()
        samples = repository.observeBalanceHistory().first()
        assertEquals(2, samples.size)
        assertEquals(110L, samples.last().balanceCents)
        assertEquals(10L, samples.last().transitionCents)
    }

    @Test
    fun `balance snapshot and appended sample roll back when binding changes after append`() = runBlocking {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val account = accountBinding()
        var invalidateAfterAppend = false
        var response = body("100", "20")
        val repository = offlineBalanceRepository(
            store = cache,
            account = account,
            afterBalanceSampleAppend = {
                if (invalidateAfterAppend) account.bind(studentId = id, generation = 2)
            },
            request = { response },
        )
        val binding = repository.currentBinding()!!
        val previous = repository.refreshCurrent()
        val previousHistory = cache.loadBalanceHistory(binding)

        response = body("200", "10")
        invalidateAfterAppend = true
        val failure = runCatching { repository.refreshCurrent() }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
        assertEquals(previous, cache.loadCurrent(binding))
        assertEquals(previousHistory, cache.loadBalanceHistory(binding))
    }

    @Test
    fun `monthly cache is capped to the newest twenty four months`() = runBlocking {
        val directory = temp.newFolder()
        val account = accountBinding()
        val cache = DirectCardBalanceStore(directory)
        val binding = offlineBalanceRepository(cache, account) { body() }.currentBinding()!!
        val months = (0L..24L).map { YearMonth.of(2024, 1).plusMonths(it) }
        val updates = months.associateWithIndexed { index, month ->
            StoredCardMonthlySummary(
                yearMonth = month,
                expenseFen = index.toLong(),
                incomeFen = 0,
                transactionCount = index,
                fetchedAt = 1_700_000_000_000L + index,
            )
        }

        cache.mergeMonthlySummaries(binding, updates)

        val stored = cache.loadMonthlySummaries(binding)
        assertEquals(24, stored.size)
        assertFalse(stored.containsKey(months.first()))
        assertTrue(stored.containsKey(months.last()))
        assertTrue(File(directory, "card-monthly-summary-v1.json").length() <= 32 * 1024)
    }

    @Test
    fun `monthly store rejects invalid aggregates instead of silently dropping them`() {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val binding = offlineBalanceRepository(cache, accountBinding()) { body() }.currentBinding()!!
        val month = YearMonth.of(2026, 11)

        assertThrows(IOException::class.java) {
            cache.mergeMonthlySummaries(
                binding,
                mapOf(
                    month to StoredCardMonthlySummary(
                        yearMonth = month,
                        expenseFen = -1,
                        incomeFen = 0,
                        transactionCount = null,
                        fetchedAt = 1_700_000_000_000L,
                    ),
                ),
            )
        }
        assertFalse(File(directory, "card-monthly-summary-v1.json").exists())
    }

    @Test
    fun `new cache read errors preserve the original files`() {
        val directory = temp.newFolder()
        val account = accountBinding()
        val binding = offlineBalanceRepository(DirectCardBalanceStore(directory), account) { body() }
            .currentBinding()!!
        val blocked = listOf("card-balance-history-v1.json", "card-monthly-summary-v1.json")
            .map { File(directory, it).apply { mkdir() } }
        val children = blocked.mapIndexed { index, folder -> File(folder, "original-$index").apply { writeText("keep") } }
        val store = DirectCardBalanceStore(directory)

        assertEquals(CardStoreRead.ReadError, store.readBalanceHistory(binding))
        assertEquals(CardStoreRead.ReadError, store.readMonthlySummaries(binding))
        children.forEach { assertTrue(it.exists()) }
        blocked.forEach { assertTrue(it.isDirectory) }
    }

    @Test
    fun `monthly write after binding becomes temporarily unavailable restores prior owner data`() = runBlocking {
        val directory = temp.newFolder()
        val account = accountBinding()
        val cache = DirectCardBalanceStore(directory)
        val initialRepository = offlineBalanceRepository(cache, account) { body() }
        val binding = initialRepository.currentBinding()!!
        val month = YearMonth.of(2026, 10)
        val previous = StoredCardMonthlySummary(month, 120, 40, 2, 1_700_000_000_000L)
        cache.mergeMonthlySummaries(binding, mapOf(month to previous))
        val updated = previous.copy(expenseFen = 250)
        val repository = offlineBalanceRepository(
            store = cache,
            account = account,
            afterMonthlyStoreSave = { account.savedWithoutStudentId(generation = 2) },
            request = { body() },
        )

        val failure = runCatching {
            repository.saveMonthlySummaries(binding, repository.businessEpochNow(), mapOf(month to updated))
        }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
        assertEquals(previous, cache.loadMonthlySummaries(binding).getValue(month))
    }

    @Test
    fun `monthly write rolls back when source session epoch changes after disk write`() = runBlocking {
        val directory = temp.newFolder()
        val account = accountBinding()
        val cache = DirectCardBalanceStore(directory)
        var sourceCurrent = true
        val repository = offlineBalanceRepository(
            store = cache,
            account = account,
            afterMonthlyStoreSave = { sourceCurrent = false },
            request = { body() },
        )
        val binding = repository.currentBinding()!!
        val month = YearMonth.of(2026, 10)
        val previous = StoredCardMonthlySummary(month, 120, 40, 2, 1_700_000_000_000L)
        cache.mergeMonthlySummaries(binding, mapOf(month to previous))
        val updated = previous.copy(expenseFen = 250)

        val failure = runCatching {
            repository.saveMonthlySummaries(
                binding,
                repository.businessEpochNow(),
                mapOf(month to updated),
                sourceStillCurrent = { sourceCurrent },
            )
        }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
        assertEquals(previous, cache.loadMonthlySummaries(binding).getValue(month))
    }

    @Test
    fun `monthly merge commit failure restores the previous aggregate`() = runBlocking {
        val directory = temp.newFolder()
        val account = accountBinding()
        val cache = DirectCardBalanceStore(directory)
        val repository = offlineBalanceRepository(cache, account) { body() }
        val binding = repository.currentBinding()!!
        val month = YearMonth.of(2026, 10)
        val previous = StoredCardMonthlySummary(month, 120, 40, 2, 1_700_000_000_000L)
        val updated = previous.copy(expenseFen = 250)
        cache.mergeMonthlySummaries(binding, mapOf(month to previous))

        AtomicFileCommitFailure.failNextFor("card-monthly-summary-v1.json")
        val failure = try {
            runCatching {
                repository.saveMonthlySummaries(
                    binding,
                    repository.businessEpochNow(),
                    mapOf(month to updated),
                )
            }.exceptionOrNull()
        } finally {
            AtomicFileCommitFailure.clear()
        }

        assertTrue(failure is IOException)
        assertEquals(previous, cache.loadMonthlySummaries(binding).getValue(month))
        assertFalse(cache.isClearPending())
    }

    @Test
    fun `unconfirmed history append restores prior file for refresh and cold backfill`() = runBlocking {
        val directory = temp.newFolder()
        val account = accountBinding()
        val cache = DirectCardBalanceStore(directory)
        var response = body("100", "20")
        val repository = offlineBalanceRepository(cache, account) { response }
        repository.refreshCurrent()
        val binding = repository.currentBinding()!!
        val previousHistory = cache.loadBalanceHistory(binding)!!
        response = body("200", "10")

        AtomicFileCommitFailure.failNextFor("card-balance-history-v1.json")
        try {
            repository.refreshCurrent()
        } finally {
            AtomicFileCommitFailure.clear()
        }

        assertEquals(previousHistory, cache.loadBalanceHistory(binding))
        assertFalse(cache.isClearPending())

        val coldDirectory = temp.newFolder()
        val coldCache = DirectCardBalanceStore(coldDirectory)
        val coldAccount = accountBinding()
        val coldBinding = offlineBalanceRepository(coldCache, coldAccount) { body() }.currentBinding()!!
        coldCache.saveCurrent(
            DirectCardSnapshot(
                accountId = coldBinding.accountId.value,
                studentId = coldBinding.studentId,
                credentialGeneration = coldBinding.credentialGeneration.value,
                balanceCents = 12_345,
                transitionCents = 678,
                fetchedAt = 1_700_000_000_000L,
            ),
        )

        AtomicFileCommitFailure.failNextFor("card-balance-history-v1.json")
        val read = try {
            offlineBalanceRepository(coldCache, coldAccount) { error("cache backfill must not query") }
                .observeBalanceHistoryRead()
                .first()
        } finally {
            AtomicFileCommitFailure.clear()
        }

        assertTrue(read is DirectCardCacheRead.ReadError)
        assertFalse(coldCache.hasBalanceHistory())
        assertFalse(coldCache.isClearPending())
    }

    @Test
    fun `monthly sync start refuses to pass an uncleared persistent gate`() = runBlocking {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val repository = offlineBalanceRepository(cache, accountBinding()) { body() }
        val blocked = File(directory, "card-monthly-summary-v1.json.new")
        assertTrue(blocked.mkdir())
        File(blocked, "retry-required").writeText("keep")
        cache.beginClear()

        val failure = runCatching {
            repository.captureMonthlySyncBinding(repository.currentBinding()!!, repository.businessEpochNow())
        }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
        assertTrue(cache.isClearPending())
    }

    @Test
    fun `monthly sync start rejects clear that wins after the caller captured its epoch`() = runBlocking {
        val account = accountBinding()
        lateinit var repository: DirectCardBalanceRepository
        repository = offlineBalanceRepository(
            store = store(),
            account = account,
            beforeMonthlySyncLock = { runBlocking { repository.clearCache() } },
            request = { body() },
        )

        val expectedBinding = repository.currentBinding()!!
        val expectedEpoch = repository.businessEpochNow()

        val failure = runCatching {
            repository.captureMonthlySyncBinding(expectedBinding, expectedEpoch)
        }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
    }

    @Test
    fun `clear all removes new cache artifacts and releases the failure gate`() = runBlocking {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val names = listOf("card-balance-history-v1.json", "card-monthly-summary-v1.json")
        names.forEach { name ->
            listOf("", ".bak", ".new").forEach { suffix ->
                File(directory, name + suffix).writeText("fixture")
            }
        }
        cache.beginClear()
        assertTrue(cache.isClearPending())

        cache.clearAll()

        names.forEach { name ->
            listOf("", ".bak", ".new").forEach { suffix ->
                assertFalse(File(directory, name + suffix).exists())
            }
        }
        assertFalse(cache.isClearPending())
    }

    @Test
    fun `failed new artifact deletion keeps clear gate until retry succeeds`() {
        val directory = temp.newFolder()
        val cache = DirectCardBalanceStore(directory)
        val blockedArtifact = File(directory, "card-monthly-summary-v1.json.new")
        assertTrue(blockedArtifact.mkdir())
        val child = File(blockedArtifact, "retain-until-retry")
        child.writeText("fixture")

        assertThrows(IOException::class.java) { cache.clearAll() }
        assertTrue(cache.isClearPending())

        assertTrue(child.delete())
        assertTrue(blockedArtifact.delete())
        cache.clearAll()
        assertFalse(cache.isClearPending())
    }

    @Test
    fun `monthly save after credential rotation is rejected before disk write`() = runBlocking {
        val directory = temp.newFolder()
        val account = accountBinding()
        val cache = DirectCardBalanceStore(directory)
        val repository = offlineBalanceRepository(
            store = cache,
            account = account,
            beforeMonthlyStoreSave = { account.bind(generation = 2) },
            request = { body() },
        )
        val binding = repository.currentBinding()!!
        val month = YearMonth.of(2026, 11)
        val summary = StoredCardMonthlySummary(
            yearMonth = month,
            expenseFen = 500,
            incomeFen = 0,
            transactionCount = 2,
            fetchedAt = 1_700_000_000_000L,
        )

        val failure = runCatching {
            repository.saveMonthlySummaries(binding, repository.businessEpochNow(), mapOf(month to summary))
        }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
        val currentBinding = repository.currentBinding()!!
        assertTrue(cache.loadMonthlySummaries(currentBinding).isEmpty())
    }
}

private inline fun <K, V> List<K>.associateWithIndexed(value: (Int, K) -> V): Map<K, V> =
    indices.associate { index -> this[index] to value(index, this[index]) }
