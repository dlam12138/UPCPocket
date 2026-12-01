package com.upcpocket.app.jwxt

import com.upcpocket.app.account.api.AccountDataScope
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountIdentityCheck
import com.upcpocket.app.account.api.SchoolAccountIdentityVerifier
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.jwxt.data.JwxtEndpoint
import com.upcpocket.app.jwxt.data.JwxtException
import com.upcpocket.app.jwxt.data.JwxtFailure
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtRemoteDataSource
import com.upcpocket.app.jwxt.data.JwxtSectionKind
import com.upcpocket.app.jwxt.data.JwxtSession
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.upcauth.JwxtAuthenticator
import com.upcpocket.app.upcauth.UpcJwxtAuthFailure
import com.upcpocket.app.upcauth.UpcJwxtAuthResult
import com.upcpocket.app.upcauth.UpcJwxtCookie
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JwxtServiceTest {

    private val accountA = SchoolAccountReference(
        accountId = SchoolAccountId("acct_synthetic_a"),
        credentialGeneration = AccountGeneration(1),
    )
    private val accountB = SchoolAccountReference(
        accountId = SchoolAccountId("acct_synthetic_b"),
        credentialGeneration = AccountGeneration(2),
    )

    @Test
    fun openingGradesVerifiesIdentityOnceAndDoesNotPrefetchOtherSections() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(dispatcher)
        val account = FakeAccountReader(accountA)
        val remote = FakeRemoteDataSource()
        var authCalls = 0
        val auth = FakeAuthenticator { id, gen ->
            authCalls++
            UpcJwxtAuthResult.Success(
                SchoolAccountReference(id, AccountGeneration(gen)),
                listOf(UpcJwxtCookie("JSESSIONID", "synthetic-sess", path = "/jsxsd")),
            )
        }
        val verifier = SchoolAccountIdentityVerifier { _, _, candidate ->
            assertEquals("2024000001", candidate)
            SchoolAccountIdentityCheck.MATCH
        }

        val service = JwxtService(account, auth, verifier, remote, scope = testScope)
        advanceUntilIdle()
        // 创建服务时不得自动登录或发起任何查询
        assertEquals(0, authCalls)
        assertTrue(remote.visitedEndpoints.isEmpty())

        service.openSection(JwxtSectionKind.GRADES)
        advanceUntilIdle()

        val state = service.state.value
        assertEquals(1, authCalls)
        assertTrue(state.identityVerified)
        assertEquals(JwxtSessionStatus.VERIFIED, state.sessionStatus)
        assertTrue(state.grades is JwxtLoadState.Loaded)
        // 按需只查询了学籍校验 + 成绩筛选 + 成绩列表，未并发刷考试/课表/选课/通知
        assertEquals(
            listOf(JwxtEndpoint.PROFILE, JwxtEndpoint.GRADES_QUERY, JwxtEndpoint.GRADES_LIST),
            remote.visitedEndpoints,
        )
        assertTrue(state.exams.arrangements is JwxtLoadState.Idle)
        assertTrue(state.schedule.timetable is JwxtLoadState.Idle)
        assertTrue(state.notices.announcements is JwxtLoadState.Idle)
    }

    @Test
    fun identityMismatchRejectsSessionAndBlocksPublishingGrades() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(dispatcher)
        val account = FakeAccountReader(accountA)
        val remote = FakeRemoteDataSource()
        val auth = FakeAuthenticator { id, gen ->
            UpcJwxtAuthResult.Success(
                SchoolAccountReference(id, AccountGeneration(gen)),
                listOf(UpcJwxtCookie("JSESSIONID", "synthetic-sess", path = "/jsxsd")),
            )
        }
        val verifier = SchoolAccountIdentityVerifier { _, _, _ ->
            SchoolAccountIdentityCheck.MISMATCH
        }

        val service = JwxtService(account, auth, verifier, remote, scope = testScope)
        service.openSection(JwxtSectionKind.GRADES)
        advanceUntilIdle()

        val state = service.state.value
        assertFalse(state.identityVerified)
        assertEquals(JwxtSessionStatus.FAILED, state.sessionStatus)
        assertEquals(JwxtFailure.IDENTITY_MISMATCH, state.sessionFailure)
        val gradesState = state.grades as JwxtLoadState.Failed
        assertEquals(JwxtFailure.IDENTITY_MISMATCH, gradesState.failure)
        assertFalse(remote.visitedEndpoints.contains(JwxtEndpoint.GRADES_LIST))
    }

    @Test
    fun invalidationOnAccountSwitchClearsStateAndDiscardsLateResponses() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(dispatcher)
        val account = FakeAccountReader(accountA)
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemoteDataSource(gradesDelay = gate)
        var clearedAuthCalls = 0
        val auth = object : JwxtAuthenticator {
            override suspend fun authenticate(
                expectedAccountId: SchoolAccountId,
                expectedCredentialGeneration: Long,
            ): UpcJwxtAuthResult = UpcJwxtAuthResult.Success(
                SchoolAccountReference(expectedAccountId, AccountGeneration(expectedCredentialGeneration)),
                listOf(UpcJwxtCookie("JSESSIONID", "synthetic-sess", path = "/jsxsd")),
            )

            override fun clearSession() {
                clearedAuthCalls++
            }
        }
        val verifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.MATCH }

        val service = JwxtService(account, auth, verifier, remote, scope = testScope)
        service.openSection(JwxtSectionKind.GRADES)
        // 运行到挂起在成绩列表请求上
        testScheduler.runCurrent()

        // 模拟换号清理
        account.switchTo(accountB)
        assertTrue(service.invalidateForAccount(AccountDataScope.PERSONAL_DATA))
        assertEquals(1, clearedAuthCalls)

        // 释放旧账号的迟到响应
        gate.complete(Unit)
        advanceUntilIdle()

        val finalState = service.state.value
        assertFalse(finalState.identityVerified)
        assertEquals(JwxtSessionStatus.IDLE, finalState.sessionStatus)
        assertTrue(finalState.grades is JwxtLoadState.Idle)
        assertNull(finalState.activeSection)
    }

    @Test
    fun singleSessionExpirationRecoversOnceWithoutLooping() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(dispatcher)
        val account = FakeAccountReader(accountA)
        var authCount = 0
        val auth = FakeAuthenticator { id, gen ->
            authCount++
            UpcJwxtAuthResult.Success(
                SchoolAccountReference(id, AccountGeneration(gen)),
                listOf(UpcJwxtCookie("JSESSIONID", "synthetic-sess-$authCount", path = "/jsxsd")),
            )
        }
        val verifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.MATCH }

        var levelHits = 0
        val remote = object : FakeRemoteDataSource() {
            override suspend fun get(
                session: JwxtSession,
                endpoint: JwxtEndpoint,
                query: Map<String, String>,
            ): String {
                if (endpoint == JwxtEndpoint.EXAMS_LEVEL_LIST) {
                    levelHits++
                    if (levelHits == 1) {
                        // 返回 200 CAS 跳板，模拟教务会话自然失效
                        return """<html><script>window.location.href="https://cas.upc.edu.cn/cas/login";</script></html>"""
                    }
                    return """<table id="dataList"><tr><th>序号</th><th>考级课程（等级）</th><th>分数类成绩</th><th>等级类成绩</th><th>开始时间</th><th>结束时间</th><th>审核状态</th><th>笔试</th><th>机试</th><th>总成绩</th><th>非百分制成绩</th></tr><tr><td>1</td><td>四级</td><td>550</td><td></td><td>2025-06-14</td><td>2025-06-14</td><td>通过</td><td>550</td><td></td><td>550</td><td></td></tr></table>"""
                }
                return super.get(session, endpoint, query)
            }
        }

        val service = JwxtService(account, auth, verifier, remote, scope = testScope)
        service.loadLevelExams()
        advanceUntilIdle()

        assertEquals(2, authCount)
        assertEquals(2, levelHits)
        val loaded = service.state.value.exams.levelExams as JwxtLoadState.Loaded
        assertEquals("四级", loaded.data.items.single().examCourse)
    }

    @Test
    fun authInteractionRequiredExposesInteractionUrlAndStops() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(dispatcher)
        val account = FakeAccountReader(accountA)
        val remote = FakeRemoteDataSource()
        val auth = FakeAuthenticator { _, _ ->
            UpcJwxtAuthResult.Failure(
                UpcJwxtAuthFailure.INTERACTION_REQUIRED,
                interactionUrl = "https://jwxt.upc.edu.cn/sso.jsp",
            )
        }
        val verifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.MATCH }

        val service = JwxtService(account, auth, verifier, remote, scope = testScope)
        service.openSection(JwxtSectionKind.PLAN)
        advanceUntilIdle()

        val state = service.state.value
        assertEquals(JwxtFailure.INTERACTION_REQUIRED, state.sessionFailure)
        assertEquals("https://jwxt.upc.edu.cn/sso.jsp", state.interactionUrl)
        assertTrue(state.plan.completion is JwxtLoadState.Failed)
    }

    private class FakeAccountReader(initial: SchoolAccountReference?) : SchoolAccountReferenceReader {
        private val _state = MutableStateFlow(stateFor(initial))
        private val _ref = MutableStateFlow(initial)
        override val state: StateFlow<SchoolAccountState> = _state
        override val accountReference: StateFlow<SchoolAccountReference?> = _ref

        fun switchTo(next: SchoolAccountReference?) {
            _ref.value = next
            _state.value = stateFor(next)
        }

        private fun stateFor(ref: SchoolAccountReference?): SchoolAccountState = if (ref == null) {
            SchoolAccountState(status = SchoolAccountStatus.NOT_CONFIGURED)
        } else {
            SchoolAccountState(
                status = SchoolAccountStatus.SAVED_UNVERIFIED,
                generation = ref.credentialGeneration,
                maskedAccount = "2024****01",
            )
        }
    }

    private class FakeAuthenticator(
        private val block: suspend (SchoolAccountId, Long) -> UpcJwxtAuthResult,
    ) : JwxtAuthenticator {
        override suspend fun authenticate(
            expectedAccountId: SchoolAccountId,
            expectedCredentialGeneration: Long,
        ): UpcJwxtAuthResult = block(expectedAccountId, expectedCredentialGeneration)

        override fun clearSession() = Unit
    }

    private open class FakeRemoteDataSource(
        private val gradesDelay: CompletableDeferred<Unit>? = null,
    ) : JwxtRemoteDataSource {
        val visitedEndpoints = mutableListOf<JwxtEndpoint>()

        override suspend fun get(
            session: JwxtSession,
            endpoint: JwxtEndpoint,
            query: Map<String, String>,
        ): String {
            visitedEndpoints += endpoint
            return when (endpoint) {
                JwxtEndpoint.PROFILE -> """
                    <table id="xjkpTable">
                      <tr><td>学号：</td><td>2024000001</td><td>院系：</td><td>计算机学院</td></tr>
                    </table>
                """.trimIndent()
                JwxtEndpoint.GRADES_QUERY -> """
                    <select name="kksj"><option value="2025-2026-1" selected>2025-2026-1</option></select>
                    <select name="xsfs"><option value="all" selected>显示全部成绩</option></select>
                """.trimIndent()
                else -> error("unexpected GET $endpoint")
            }
        }

        override suspend fun postForm(
            session: JwxtSession,
            endpoint: JwxtEndpoint,
            form: Map<String, String>,
        ): String {
            visitedEndpoints += endpoint
            if (endpoint == JwxtEndpoint.GRADES_LIST) {
                gradesDelay?.await()
                return """
                    <div>平均学分绩点：3.80 &nbsp; 学分绩：87.0</div>
                    <table id="dataList">
                      <tr><th>序号</th><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>成绩</th><th>成绩标识</th><th>学分</th><th>总学时</th><th>课程绩点</th><th>补重学期</th><th>考核方式</th><th>考试性质</th><th>课程属性</th><th>课程性质</th><th>通选课类别</th><th>计划内课程</th><th>操作</th></tr>
                      <tr><td>1</td><td>2025-2026-1</td><td>CS101</td><td>合成算法</td><td>90</td><td></td><td>3.0</td><td>48</td><td>4.0</td><td></td><td>考试</td><td>正常考试</td><td>必修</td><td>学科基础</td><td></td><td>是</td><td></td></tr>
                    </table>
                """.trimIndent()
            }
            error("unexpected POST $endpoint")
        }
    }
}
