package com.upcpocket.app.jwxt.ui

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountIdentityCheck
import com.upcpocket.app.account.api.SchoolAccountIdentityVerifier
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtEndpoint
import com.upcpocket.app.jwxt.data.JwxtRemoteDataSource
import com.upcpocket.app.jwxt.data.JwxtSectionKind
import com.upcpocket.app.jwxt.data.JwxtSession
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.theme.UpcPocketTheme
import com.upcpocket.app.upcauth.JwxtAuthenticator
import com.upcpocket.app.upcauth.UpcJwxtAuthResult
import com.upcpocket.app.upcauth.UpcJwxtCookie
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "w360dp-h800dp", application = Application::class)
class JwxtScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(sdk = [34])
    fun workbenchShowsUnconfiguredStateAndAllowsSwitchingToClassroomDisclaimer() {
        var requests = 0
        val account = StaticAccountReader(null)
        val service = JwxtService(
            account = account,
            authenticator = object : JwxtAuthenticator {
                override suspend fun authenticate(
                    expectedAccountId: SchoolAccountId,
                    expectedCredentialGeneration: Long,
                ): UpcJwxtAuthResult {
                    requests++
                    error("未配置账号不得登录")
                }

                override fun clearSession() = Unit
            },
            identityVerifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.UNAVAILABLE },
            remote = object : JwxtRemoteDataSource {
                override suspend fun get(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    query: Map<String, String>,
                ): String {
                    requests++
                    error("unused")
                }

                override suspend fun postForm(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    form: Map<String, String>,
                ): String {
                    requests++
                    error("unused")
                }
            },
        )

        var openAccountClicks = 0
        val pageActive = mutableStateOf(true)
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalPluginPageActive provides pageActive.value) {
                JwxtScreen(
                    service = service,
                    onBack = {},
                    onOpenAccountSettings = { openAccountClicks++ },
                    onOpenOfficialPage = {},
                )
                }
            }
        }

        rule.onNodeWithText("未配置账号").assertIsDisplayed()
        rule.onNodeWithText("去配置学校账号").assertIsDisplayed().performClick()
        assertEquals(1, openAccountClicks)

        JwxtSectionKind.entries.forEach { kind ->
            rule.onNodeWithText(kind.title).performScrollTo().assertIsDisplayed()
        }

        rule.onNodeWithText(JwxtSectionKind.CLASSROOM.title).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("非空闲教室提示").assertIsDisplayed()

        val event = BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackStarted(event) }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackProgressed(event) }
        rule.waitForIdle()
        assertEquals(JwxtSectionKind.CLASSROOM, service.state.value.activeSection)
        assertEquals(0, requests)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        rule.waitForIdle()
        assertEquals(JwxtSectionKind.CLASSROOM, service.state.value.activeSection)
        assertEquals(0, requests)

        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackStarted(event) }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackProgressed(event) }
        rule.waitForIdle()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(null, service.state.value.activeSection)
        assertEquals(0, requests)
        rule.onNodeWithText(JwxtSectionKind.CLASSROOM.title).assertIsDisplayed().assertIsFocused()

        rule.runOnIdle {
            pageActive.value = false
            service.openSection(JwxtSectionKind.EXAMS)
        }
        rule.waitForIdle()
        assertTrue(service.state.value.exams.arrangements is JwxtLoadState.Idle)
        assertEquals(0, requests)
        rule.runOnIdle { pageActive.value = true }
        rule.waitForIdle()
        assertTrue(service.state.value.exams.arrangements is JwxtLoadState.Failed)
        assertEquals(0, requests)
    }

    @Test
    fun clickingGradesLoadsOfficialSummaryAndCourseListOnDemand() {
        val ref = SchoolAccountReference(
            SchoolAccountId("acct_synthetic_ui"),
            AccountGeneration(1),
        )
        val service = JwxtService(
            account = StaticAccountReader(ref),
            authenticator = object : JwxtAuthenticator {
                override suspend fun authenticate(
                    expectedAccountId: SchoolAccountId,
                    expectedCredentialGeneration: Long,
                ): UpcJwxtAuthResult = UpcJwxtAuthResult.Success(
                    ref,
                    listOf(UpcJwxtCookie("JSESSIONID", "synthetic-ui-cookie", path = "/jsxsd")),
                )

                override fun clearSession() = Unit
            },
            identityVerifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.MATCH },
            remote = object : JwxtRemoteDataSource {
                override suspend fun get(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    query: Map<String, String>,
                ): String = when (endpoint) {
                    JwxtEndpoint.PROFILE -> """<table id="xjkpTable"><tr><td>学号：</td><td>2024000001</td></tr></table>"""
                    JwxtEndpoint.GRADES_QUERY -> """<select name="kksj"><option value="2025-2026-1" selected>2025-2026-1</option></select><select name="xsfs"><option value="all" selected>显示全部成绩</option></select>"""
                    else -> error("unexpected GET $endpoint")
                }

                override suspend fun postForm(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    form: Map<String, String>,
                ): String = when (endpoint) {
                    JwxtEndpoint.GRADES_LIST -> """
                        <div>平均学分绩点：3.91 &nbsp; 学分绩：89.2</div>
                        <table id="dataList">
                          <tr><th>序号</th><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>成绩</th><th>成绩标识</th><th>学分</th><th>总学时</th><th>课程绩点</th><th>补重学期</th><th>考核方式</th><th>考试性质</th><th>课程属性</th><th>课程性质</th><th>通选课类别</th><th>计划内课程</th><th>操作</th></tr>
                          <tr><td>1</td><td>2025-2026-1</td><td>CS108</td><td>合成离散数学</td><td>94</td><td></td><td>4.0</td><td>64</td><td>4.4</td><td></td><td>考试</td><td>正常考试</td><td>必修</td><td>学科基础</td><td></td><td>是</td><td></td></tr>
                        </table>
                    """.trimIndent()
                    else -> error("unexpected POST $endpoint")
                }
            },
        )

        rule.setContent {
            UpcPocketTheme {
                JwxtScreen(
                    service = service,
                    onBack = {},
                    onOpenAccountSettings = {},
                    onOpenOfficialPage = {},
                )
            }
        }

        rule.onNodeWithText(JwxtSectionKind.GRADES.title).performClick()
        rule.waitForIdle()

        rule.onNodeWithText("3.91").assertIsDisplayed()
        rule.onNodeWithText("89.2").assertIsDisplayed()
        rule.onNodeWithText("合成离散数学").assertIsDisplayed()
    }

    @Test
    fun sectionUsesTitleDropdownInsteadOfHorizontalStripAndRendersFullTabsAndSanitizedFilters() {
        val ref = SchoolAccountReference(
            SchoolAccountId("acct_synthetic_ui2"),
            AccountGeneration(1),
        )
        val service = JwxtService(
            account = StaticAccountReader(ref),
            authenticator = object : JwxtAuthenticator {
                override suspend fun authenticate(
                    expectedAccountId: SchoolAccountId,
                    expectedCredentialGeneration: Long,
                ): UpcJwxtAuthResult = UpcJwxtAuthResult.Success(
                    ref,
                    listOf(UpcJwxtCookie("JSESSIONID", "synthetic-ui-cookie", path = "/jsxsd")),
                )

                override fun clearSession() = Unit
            },
            identityVerifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.MATCH },
            remote = object : JwxtRemoteDataSource {
                override suspend fun get(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    query: Map<String, String>,
                ): String = when (endpoint) {
                    JwxtEndpoint.PROFILE -> """<table id="xjkpTable"><tr><td>学号：</td><td>2024000001</td></tr></table>"""
                    JwxtEndpoint.EXAMS_ARRANGEMENT_QUERY -> """
                        <select name="xnxqid">
                          <option value="2027-2028-2">2027-2028-2</option>
                          <option value="2027-2028-1">2027-2028-1</option>
                          <option value="2026-2027-2">2026-2027-2</option>
                          <option value="2026-2027-1" selected>2026-2027-1</option>
                          <option value="2025-2026-2">2025-2026-2</option>
                        </select>
                        <select name="xqlb">
                          <option value="" selected>---请选择---</option>
                          <option value="1">期初</option>
                          <option value="2">期中</option>
                          <option value="3">期末</option>
                        </select>
                    """.trimIndent()
                    else -> error("unexpected GET $endpoint")
                }

                override suspend fun postForm(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    form: Map<String, String>,
                ): String = when (endpoint) {
                    JwxtEndpoint.EXAMS_ARRANGEMENT_LIST -> """
                        <table id="dataList">
                          <tr><th>序号</th><th>校区</th><th>考试校区</th><th>场次</th><th>课程编号</th><th>课程名称</th><th>授课教师</th><th>考试时间</th><th>考场</th><th>座位号</th><th>准考证号</th><th>备注</th></tr>
                          <tr><td colspan="12">未查询到数据</td></tr>
                        </table>
                    """.trimIndent()
                    else -> error("unexpected POST $endpoint")
                }
            },
        )

        rule.setContent {
            UpcPocketTheme {
                JwxtScreen(
                    service = service,
                    onBack = {},
                    onOpenAccountSettings = {},
                    onOpenOfficialPage = {},
                )
            }
        }

        rule.onNodeWithText(JwxtSectionKind.EXAMS.title).performScrollTo().performClick()
        rule.waitForIdle()

        // 顶部冗余 8 模块短标题横滑条已移除
        rule.onNodeWithText(JwxtSectionKind.GRADES.shortTitle).assertDoesNotExist()
        rule.onNodeWithText(JwxtSectionKind.PLAN.shortTitle).assertDoesNotExist()

        // 二级子标签完整显示，不被截断为省略号
        rule.onNodeWithText("考试安排").assertIsDisplayed()
        rule.onNodeWithText("随堂考试").assertIsDisplayed()
        rule.onNodeWithText("等级考试").assertIsDisplayed()

        // 原生 `---请选择---` 清洗为“全部类别”，且全部短类别芯片在 FlowRow 完整可见
        rule.onNodeWithText("---请选择---").assertDoesNotExist()
        rule.onNodeWithText("全部类别").assertIsDisplayed()
        rule.onNodeWithText("期初").assertIsDisplayed()
        rule.onNodeWithText("期中").assertIsDisplayed()
        rule.onNodeWithText("期末").assertIsDisplayed()

        // 多于 4 项的学年学期使用紧凑下拉选择器显示当前项，点击可展开并切换
        rule.onNodeWithText("2026-2027-1").assertIsDisplayed().performClick()
        rule.onNodeWithText("2027-2028-2").assertIsDisplayed()
        rule.onNodeWithText("2025-2026-2").assertIsDisplayed()

        // 收起学期下拉并点击顶栏标题可切换其他教务子模块
        rule.onAllNodesWithText("2026-2027-1").onLast().performClick()
        rule.onNodeWithText(JwxtSectionKind.EXAMS.title).performClick()
        rule.onNodeWithText(JwxtSectionKind.CLASSROOM.title).assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("非空闲教室提示").assertIsDisplayed()

        // 返回应恢复最初点击的考试卡片，而非下拉切换后的教室卡片。
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithText(JwxtSectionKind.EXAMS.title).assertIsDisplayed().assertIsFocused()
    }

    private class StaticAccountReader(ref: SchoolAccountReference?) : SchoolAccountReferenceReader {
        override val state: StateFlow<SchoolAccountState> = MutableStateFlow(
            if (ref == null) {
                SchoolAccountState(status = SchoolAccountStatus.NOT_CONFIGURED)
            } else {
                SchoolAccountState(
                    status = SchoolAccountStatus.SAVED_UNVERIFIED,
                    generation = ref.credentialGeneration,
                    maskedAccount = "2024****01",
                )
            },
        )
        override val accountReference: StateFlow<SchoolAccountReference?> = MutableStateFlow(ref)
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "w360dp-h800dp", application = Application::class)
class JwxtReducedMotionFocusTest {
    private val scaleValue = mutableFloatStateOf(0f)
    private val scale = object : MotionDurationScale {
        override val scaleFactor: Float get() = scaleValue.floatValue
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>(effectContext = scale)

    @Test
    fun titleAndSourceReceiveFocusAfterReducedFadeWithoutRequests() {
        var requests = 0
        val account = object : SchoolAccountReferenceReader {
            override val state: StateFlow<SchoolAccountState> = MutableStateFlow(
                SchoolAccountState(status = SchoolAccountStatus.NOT_CONFIGURED),
            )
            override val accountReference: StateFlow<SchoolAccountReference?> = MutableStateFlow(null)
        }
        val service = JwxtService(
            account = account,
            authenticator = object : JwxtAuthenticator {
                override suspend fun authenticate(
                    expectedAccountId: SchoolAccountId,
                    expectedCredentialGeneration: Long,
                ): UpcJwxtAuthResult {
                    requests++
                    error("未配置账号不得登录")
                }
                override fun clearSession() = Unit
            },
            identityVerifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.UNAVAILABLE },
            remote = object : JwxtRemoteDataSource {
                override suspend fun get(session: JwxtSession, endpoint: JwxtEndpoint, query: Map<String, String>): String {
                    requests++
                    error("unexpected request")
                }
                override suspend fun postForm(session: JwxtSession, endpoint: JwxtEndpoint, form: Map<String, String>): String {
                    requests++
                    error("unexpected request")
                }
            },
        )
        val pageActive = mutableStateOf(true)
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalPluginPageActive provides pageActive.value) {
                    JwxtScreen(service, onBack = {}, onOpenAccountSettings = { pageActive.value = false }, onOpenOfficialPage = {})
                }
            }
        }

        rule.onNodeWithText(JwxtSectionKind.CLASSROOM.title).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("非空闲教室提示").assertIsDisplayed()
        rule.onNodeWithText(JwxtSectionKind.CLASSROOM.title).assertIsFocused()
        rule.runOnIdle { service.loadClassroomMeta() }
        rule.waitForIdle()
        rule.onNodeWithText("学校账号").performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle { scaleValue.floatValue = 1f; pageActive.value = true }
        rule.waitForIdle()
        rule.onNodeWithText("学校账号").assertIsFocused()
        assertEquals(0, requests)
        rule.runOnIdle { scaleValue.floatValue = 0f }
        rule.waitForIdle()

        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(null, service.state.value.activeSection)
        rule.onNodeWithText(JwxtSectionKind.CLASSROOM.title).assertIsDisplayed().assertIsFocused()
        assertEquals(0, requests)
    }
}
