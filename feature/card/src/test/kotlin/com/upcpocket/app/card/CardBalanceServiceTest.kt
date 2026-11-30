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
import kotlinx.coroutines.runBlocking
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
    ): CardBalanceService {
        return CardBalanceService(
            repositoryProvider = {
                DirectCardBalanceRepository(
                    store = DirectCardBalanceStore(directory),
                    account = account,
                    beforeMonthlySyncLock = beforeMonthlySyncLock,
                    request = { form ->
                        val studentId = java.net.URLDecoder
                            .decode(form.substringAfter("sno=").substringBefore("&"), "UTF-8")
                        """{"retcode":"0","card":[{"sno":"$studentId","db_balance":"100","unsettle_amount":"0"}]}"""
                    },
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
