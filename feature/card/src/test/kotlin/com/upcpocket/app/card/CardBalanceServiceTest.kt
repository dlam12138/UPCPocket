package com.upcpocket.app.card

import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.SchoolAccountStudentIdentityReader
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolStudentIdentity
import com.upcpocket.app.data.cardhistory.CardHistoryAuthenticator
import com.upcpocket.app.data.cardhistory.CardHistoryClient
import com.upcpocket.app.data.cardhistory.CardHistoryException
import com.upcpocket.app.data.cardhistory.CardHistoryFailure
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.DirectCardBalanceRepository
import com.upcpocket.app.data.ecard.DirectCardBalanceStore
import com.upcpocket.app.data.ecard.FakeAccountIdentity
import com.upcpocket.app.data.ecard.StoredCardMonthlySummary
import com.upcpocket.app.platform.RefreshInvalidatedException
import java.io.File
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import java.util.concurrent.atomic.AtomicInteger
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CardBalanceServiceTest {

    @Test
    fun `assistant refreshes current balance and falls back only on network failure`() = runBlocking {
        val account = FakeAccountIdentity().also { it.bind() }
        var offline = false
        val service = service(account, MemoryInput(), request = { form ->
            if (offline) throw java.io.IOException("offline")
            val studentId = java.net.URLDecoder.decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
            """{"retcode":"0","card":[{"sno":"$studentId","db_balance":"100","unsettle_amount":"25"}]}"""
        })
        val reader = ServiceCurrentCardBalanceReader(service)
        val live = reader.read() as CurrentCardBalanceResult.Balance
        assertEquals(125L, live.balanceCents + live.transitionCents)
        assertFalse(live.stale)
        val directCache = requireNotNull(reader.cachedRead())
        assertTrue(directCache.stale)
        assertEquals(live.balanceCents, directCache.balanceCents)
        offline = true
        val cached = reader.read() as CurrentCardBalanceResult.Balance
        assertTrue(cached.stale)
        assertEquals(live.balanceCents, cached.balanceCents)
        account.unbind()
        assertEquals(CurrentCardBalanceResult.VerificationRequired, reader.read())
        assertNull(reader.cachedRead())
    }

    @get:Rule
    val temp = TemporaryFolder()

    private val id = "2099000999"

    private class MemoryInput : CardInputStore {
        override val studentId: Flow<String> = MutableStateFlow("")
        var clears = 0
        override suspend fun save(studentId: String) = Unit
        override suspend fun clear() {
            clears++
        }
    }

    /** 统计受控读取面被访问的次数；构造仓库后重置，验证失效器不反向读取账号。 */
    private class CountingReader(
        private val delegate: SchoolAccountStudentIdentityReader,
    ) : SchoolAccountStudentIdentityReader {
        var reads = 0

        override val state: StateFlow<SchoolAccountState>
            get() {
                reads++
                return delegate.state
            }

        override val studentIdentity: StateFlow<SchoolStudentIdentity?>
            get() {
                reads++
                return delegate.studentIdentity
            }
    }

    private fun service(
        account: FakeAccountIdentity,
        input: MemoryInput,
        directory: File = temp.newFolder(),
        beforeMonthlySyncLock: () -> Unit = {},
        request: suspend (String) -> String = { form ->
            val studentId = java.net.URLDecoder
                .decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
            """{"retcode":"0","card":[{"sno":"$studentId","db_balance":"100","unsettle_amount":"0"}]}"""
        },
    ): CardBalanceService {
        return CardBalanceService(
            repositoryProvider = {
                DirectCardBalanceRepository(
                    store = DirectCardBalanceStore(directory),
                    account = account,
                    beforeMonthlySyncLock = beforeMonthlySyncLock,
                    request = request,
                )
            },
            account = account,
            legacyInput = input,
            onSnapshotChanged = {},
        )
    }

    @Test
    fun `target gate follows loading cleanup and valid student id`() {
        val account = FakeAccountIdentity()
        val service = service(account, MemoryInput())
        assertEquals(CardBindingAvailability.NO_ACCOUNT, service.bindingStatus().availability)
        assertFalse(service.canRefreshNow())

        account.bind(studentId = id)
        assertEquals(CardBindingAvailability.READY, service.bindingStatus().availability)
        assertTrue(service.canRefreshNow())
        assertNull(service.widgetStateNow().snapshot)
        val oldToken = service.bindingToken()
        assertTrue(service.isBindingTokenCurrent(oldToken))
        assertTrue(service.isBindingTokenCurrent(null))
        // 任务指纹只含内部归属与代次，不能泄露学号。
        assertFalse(oldToken.orEmpty().contains(id))

        account.cleaning()
        assertEquals(CardBindingAvailability.CLEANING, service.bindingStatus().availability)
        assertFalse(service.canRefreshNow())
        assertFalse(service.isBindingTokenCurrent(oldToken))
        assertNull(service.widgetStateNow().snapshot)
        assertNull(service.widgetStateNow().status.binding)

        account.unbind()
        assertFalse(service.canRefreshNow())
        assertEquals(CardBindingAvailability.NO_ACCOUNT, service.bindingStatus().availability)
    }

    @Test
    fun `monthly summary observation reads only the current owner and clear cache withdraws it`() = runBlocking {
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val directory = temp.newFolder()
        val service = service(account, MemoryInput(), directory)
        val month = YearMonth.of(2026, 11)
        val binding = CardBalanceBinding(
            accountId = SchoolAccountId("acct_test_account_a"),
            studentId = id,
            credentialGeneration = AccountGeneration(1),
        )
        DirectCardBalanceStore(directory).mergeMonthlySummaries(
            binding,
            mapOf(
                month to StoredCardMonthlySummary(
                    yearMonth = month,
                    expenseFen = 2384,
                    incomeFen = 100,
                    transactionCount = 21,
                    fetchedAt = 1_700_000_000_000L,
                ),
            ),
        )

        val visible = service.observeMonthlySummary(month).first()
        assertEquals(2384L, visible?.expenseFen)
        assertEquals(1_700_000_000_000L, visible?.fetchedAt)

        service.clearCache()

        assertNull(service.observeMonthlySummary(month).first())
    }

    @Test
    fun `monthly cache read state distinguishes unbound clear missing and read error`() = runBlocking {
        val account = FakeAccountIdentity()
        val directory = temp.newFolder()
        val service = service(account, MemoryInput(), directory)
        val month = YearMonth.of(2026, 11)

        assertEquals(CardCacheRead.NoBinding, service.observeMonthlySummaryRead(month).first())

        account.bind(studentId = id)
        assertEquals(CardCacheRead.Ready<CardMonthlySummary?>(null), service.observeMonthlySummaryRead(month).first())

        val store = DirectCardBalanceStore(directory)
        store.beginClear()
        assertEquals(CardCacheRead.ClearPending, service.observeMonthlySummaryRead(month).first())
        store.clearAll()

        val blocked = File(directory, "card-monthly-summary-v1.json")
        assertTrue(blocked.mkdir())
        val original = File(blocked, "preserve-on-read-error").apply { writeText("keep") }
        assertEquals(CardCacheRead.ReadError, service.observeMonthlySummaryRead(month).first())
        assertTrue(original.exists())
    }

    @Test
    fun `expired monthly batch preserves prior disk summary and reports login required`() = runBlocking {
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val directory = temp.newFolder()
        val service = service(account, MemoryInput(), directory)
        val store = DirectCardBalanceStore(directory)
        val month = YearMonth.of(2026, 10)
        val binding = CardBalanceBinding(
            accountId = SchoolAccountId("acct_test_account_a"),
            studentId = id,
            credentialGeneration = AccountGeneration(1),
        )
        val previous = StoredCardMonthlySummary(month, 120, 40, 2, 1_700_000_000_000L)
        store.mergeMonthlySummaries(binding, mapOf(month to previous))
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val body = if (chain.request().url.encodedPath == "/berserker-base/user") {
                """{"code":200,"data":{"sno":"$id"}}"""
            } else {
                """{"code":401,"data":{}}"""
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val history = CardHistoryClient(account, CardHistoryAuthenticator { "fixture-token" }, http)
        history.login()

        val expectedBinding = service.bindingStatus().binding!!
        val expectedEpoch = service.revisionNow().businessEpoch
        val failure = runCatching {
            service.syncMonthlySummaries(history, listOf(month), expectedBinding, expectedEpoch)
        }.exceptionOrNull()

        assertTrue(failure is CardHistoryException)
        assertEquals(CardHistoryFailure.LOGIN_REQUIRED, (failure as CardHistoryException).reason)
        assertEquals(previous, store.loadMonthlySummaries(binding).getValue(month))
    }

    @Test
    fun `monthly sync rejects a clear that wins after the click epoch was captured`() = runBlocking {
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        lateinit var balanceService: CardBalanceService
        balanceService = service(
            account = account,
            input = MemoryInput(),
            beforeMonthlySyncLock = { runBlocking { balanceService.clearCache() } },
        )
        val expectedBinding = balanceService.bindingStatus().binding!!
        val expectedEpoch = balanceService.revisionNow().businessEpoch
        var authenticationCalls = 0
        val history = CardHistoryClient(
            account,
            CardHistoryAuthenticator {
                authenticationCalls++
                "fixture-token"
            },
        )

        val failure = runCatching {
            balanceService.syncMonthlySummaries(
                history,
                listOf(YearMonth.of(2026, 10)),
                expectedBinding,
                expectedEpoch,
            )
        }.exceptionOrNull()

        assertTrue(failure is com.upcpocket.app.platform.RefreshInvalidatedException)
        assertEquals(0, authenticationCalls)
    }

    @Test
    fun `prepare migrates and clears only the legacy draft when bound`() = runBlocking {
        val input = MemoryInput()
        val account = FakeAccountIdentity()
        val service = service(account, input)
        service.prepare()
        assertEquals(0, input.clears)

        account.bind(studentId = id)
        service.prepare()
        assertEquals(1, input.clears)
        assertNull(service.cached())
    }

    @Test
    fun `clear cache keeps account while account change cleanup clears draft`() = runBlocking {
        val input = MemoryInput()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, input)
        val value = service.refreshCurrent()
        assertEquals(id, value.studentId)
        assertEquals(1, input.clears)

        service.clearCache()
        assertNull(service.widgetStateNow().snapshot)
        assertEquals(1, input.clears)
        assertTrue(service.canRefreshNow())
        assertEquals(CardBindingAvailability.READY, service.bindingStatus().availability)

        service.clearForAccountChange()
        assertEquals(2, input.clears)
        // 失效器只清业务数据，不修改账号状态/密码。
        assertEquals(CardBindingAvailability.READY, service.bindingStatus().availability)
    }

    @Test
    fun `queued token-bound refresh keeps its original binding across account switch`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput(), request = { form ->
            if (requests.incrementAndGet() == 1) {
                started.complete(Unit)
                release.await()
            }
            val requestedStudentId = java.net.URLDecoder
                .decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
            """{"retcode":"0","card":[{"sno":"$requestedStudentId","db_balance":"100","unsettle_amount":"0"}]}"""
        })

        supervisorScope {
            val active = async(Dispatchers.Default) { service.refreshCurrent() }
            started.await()
            val tokenForA = service.bindingToken()
            val queued = async(start = CoroutineStart.UNDISPATCHED) {
                service.refreshCurrent(tokenForA)
            }
            account.bind(
                accountId = "acct_test_account_b",
                studentId = "2099000124",
                generation = 2,
            )
            release.complete(Unit)

            try {
                active.await()
                org.junit.Assert.fail("the in-flight A request must be invalidated after switching to B")
            } catch (_: RefreshInvalidatedException) {
            }
            try {
                queued.await()
                org.junit.Assert.fail("the queued A refresh must not switch its target to B")
            } catch (_: RefreshInvalidatedException) {
            }
        }

        assertEquals(1, requests.get())
    }

    @Test
    fun `wrong refresh token is rejected without a request while manual bound refresh remains usable`() = runBlocking {
        val requests = AtomicInteger()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput(), request = { form ->
            requests.incrementAndGet()
            val requestedStudentId = java.net.URLDecoder
                .decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
            """{"retcode":"0","card":[{"sno":"$requestedStudentId","db_balance":"100","unsettle_amount":"0"}]}"""
        })

        try {
            service.refreshCurrent("stale-binding-token")
            org.junit.Assert.fail("a stale widget token must be rejected")
        } catch (_: RefreshInvalidatedException) {
        }
        assertEquals(0, requests.get())

        val binding = service.bindingStatus().binding!!
        val epoch = service.revisionNow().businessEpoch
        service.refreshCurrent(binding, epoch)
        assertEquals(1, requests.get())

        account.unbind()
        try {
            service.refreshCurrent(expectedBindingToken = null)
            org.junit.Assert.fail("a null-token cold-start refresh still requires a current binding")
        } catch (_: RefreshInvalidatedException) {
        }
        assertEquals(1, requests.get())
    }

    @Test
    fun `active same-binding refresh satisfies page entry without queueing and manual refresh remains explicit`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput(), request = { form ->
            if (requests.incrementAndGet() == 1) {
                started.complete(Unit)
                release.await()
            }
            val requestedStudentId = java.net.URLDecoder
                .decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
            """{"retcode":"0","card":[{"sno":"$requestedStudentId","db_balance":"100","unsettle_amount":"0"}]}"""
        })

        supervisorScope {
            val automaticOrWorkerRefresh = async(Dispatchers.Default) { service.refreshCurrent() }
            started.await()
            val binding = service.bindingStatus().binding!!
            val epoch = service.revisionNow().businessEpoch
            assertFalse(service.awaitRefreshIdleFor(binding, epoch))
            assertNull(service.refreshCurrentIfIdle(binding, epoch))
            release.complete(Unit)
            automaticOrWorkerRefresh.await()

            // The explicit manual path still performs a new request after the shared gate opens.
            service.refreshCurrent(binding, epoch)
        }

        assertEquals(2, requests.get())
    }

    @Test
    fun `cache clear rejects a captured automatic epoch and current manual refresh can recover`() = runBlocking {
        val requests = AtomicInteger()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput(), request = { form ->
            requests.incrementAndGet()
            val requestedStudentId = java.net.URLDecoder
                .decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
            """{"retcode":"0","card":[{"sno":"$requestedStudentId","db_balance":"100","unsettle_amount":"0"}]}"""
        })
        val binding = service.bindingStatus().binding!!
        val beforeClearEpoch = service.revisionNow().businessEpoch

        service.clearCache()

        try {
            service.refreshCurrentIfIdle(binding, beforeClearEpoch)
            org.junit.Assert.fail("a refresh captured before clearing must be invalidated")
        } catch (_: RefreshInvalidatedException) {
        }
        assertEquals(0, requests.get())

        val currentEpoch = service.revisionNow().businessEpoch
        val fresh = service.refreshCurrent(binding, currentEpoch)
        assertEquals(1, requests.get())
        val staleClear = runCatching { service.clearCache(binding, beforeClearEpoch) }
        assertTrue(staleClear.exceptionOrNull() is RefreshInvalidatedException)
        assertEquals(fresh, service.widgetStateNow().snapshot)
    }

    @Test
    fun `widget read covers loading ready and first no-snapshot`() = runBlocking {
        val loading = service(
            FakeAccountIdentity(initialStatus = SchoolAccountStatus.LOADING),
            MemoryInput(),
        )
        val loadingRead = loading.readWidgetState()
        assertEquals(CardBindingAvailability.LOADING, loadingRead.state.status.availability)
        assertNull(loadingRead.state.snapshot)
        assertNull(loadingRead.revision.bindingToken)

        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val ready = service(account, MemoryInput())
        val readyRead = ready.readWidgetState()
        assertEquals(CardBindingAvailability.READY, readyRead.state.status.availability)
        assertNull(readyRead.state.snapshot)
        assertTrue(readyRead.revision.bindingToken!!.endsWith(":1"))
        assertEquals(readyRead.revision, ready.revisionNow())
    }

    @Test
    fun `first blocking read after process start returns cached snapshot`() = runBlocking {
        val directory: File = temp.newFolder()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        service(account, MemoryInput(), directory).refreshCurrent()

        // 新 service/repository：内存为空，必须从磁盘读取，且 publish 自身版本要一致。
        val reopened = service(account, MemoryInput(), directory)
        val read = reopened.readWidgetStateBlocking()
        assertEquals(CardBindingAvailability.READY, read.state.status.availability)
        assertEquals(100L, read.state.snapshot?.balanceCents)
        assertEquals(read.revision, reopened.revisionNow())
    }

    @Test
    fun `same account password update keeps history with a new revision`() = runBlocking {
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput())
        service.refreshCurrent()
        account.bind(accountId = "acct_test_account_a", studentId = id, generation = 2)

        val read = service.readWidgetState()
        assertEquals(CardBindingAvailability.READY, read.state.status.availability)
        assertEquals(2L, read.state.status.binding?.credentialGeneration?.value)
        assertEquals(1L, read.state.snapshot?.credentialGeneration)
        assertTrue(read.revision.bindingToken!!.endsWith(":2"))
    }

    @Test
    fun `failed cache clear leaves widget read ready empty and versioned`() = runBlocking {
        val directory: File = temp.newFolder()
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput(), directory)
        service.refreshCurrent()

        val v2 = File(directory, "card-balance-v2.json")
        assertTrue(v2.delete())
        assertTrue(v2.mkdirs())
        val blocker = File(v2, "blocker")
        blocker.writeText("x")
        try {
            try {
                service.clearCache()
                org.junit.Assert.fail("clear must fail")
            } catch (_: Exception) {
            }
            val read = service.readWidgetState()
            assertEquals(CardBindingAvailability.READY, read.state.status.availability)
            assertNull(read.state.snapshot)
            assertTrue(File(directory, "card-balance-clear-v2.json").exists())
            assertTrue(read.revision.businessEpoch > 0)
            assertTrue(blocker.delete())
            service.clearCache(checkNotNull(read.state.status.binding), read.revision.businessEpoch)
            assertFalse(service.isCacheClearPending())
        } finally {
            blocker.delete()
            v2.deleteRecursively()
        }
    }

    @Test
    fun `new account with no snapshot reads empty binding`() = runBlocking {
        val account = FakeAccountIdentity().also { it.bind(studentId = id) }
        val service = service(account, MemoryInput())
        service.refreshCurrent()
        account.bind(
            accountId = "acct_test_account_b",
            studentId = "2099000124",
            generation = 2,
        )

        val read = service.readWidgetState()
        assertEquals(CardBindingAvailability.READY, read.state.status.availability)
        assertEquals("2099000124", read.state.status.binding?.studentId)
        assertNull(read.state.snapshot)
        assertTrue(read.revision.bindingToken!!.startsWith("acct_test_account_b:"))
    }

    @Test
    fun `account-change invalidator never reads back the account lock surface`() = runBlocking {
        val reader = CountingReader(FakeAccountIdentity())
        val directory: File = temp.newFolder()
        val input = MemoryInput()
        val repository = DirectCardBalanceRepository(DirectCardBalanceStore(directory), reader)
        val service = CardBalanceService(
            repositoryProvider = { repository },
            account = reader,
            legacyInput = input,
            onSnapshotChanged = {},
        )
        // 构造仓库/组合流时会获取 state/studentIdentity；真正失效调用不应再读取。
        reader.reads = 0

        // 账号锁内调用失效器时不得反向读取 state/studentIdentity，避免锁顺序死锁。
        service.clearForAccountChange()
        assertEquals(0, reader.reads)
        assertEquals(1, input.clears)
    }
}
