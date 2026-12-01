package com.upcpocket.app.jwxt.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import com.upcpocket.app.jwxt.data.JwxtEndpoint
import com.upcpocket.app.jwxt.data.JwxtRemoteDataSource
import com.upcpocket.app.jwxt.data.JwxtSectionKind
import com.upcpocket.app.jwxt.data.JwxtSession
import com.upcpocket.app.ui.theme.UpcPocketTheme
import com.upcpocket.app.upcauth.JwxtAuthenticator
import com.upcpocket.app.upcauth.UpcJwxtAuthResult
import com.upcpocket.app.upcauth.UpcJwxtCookie
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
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
    fun workbenchShowsUnconfiguredStateAndAllowsSwitchingToClassroomDisclaimer() {
        val account = StaticAccountReader(null)
        val service = JwxtService(
            account = account,
            authenticator = object : JwxtAuthenticator {
                override suspend fun authenticate(
                    expectedAccountId: SchoolAccountId,
                    expectedCredentialGeneration: Long,
                ): UpcJwxtAuthResult = error("未配置账号不得登录")

                override fun clearSession() = Unit
            },
            identityVerifier = SchoolAccountIdentityVerifier { _, _, _ -> SchoolAccountIdentityCheck.UNAVAILABLE },
            remote = object : JwxtRemoteDataSource {
                override suspend fun get(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    query: Map<String, String>,
                ): String = error("unused")

                override suspend fun postForm(
                    session: JwxtSession,
                    endpoint: JwxtEndpoint,
                    form: Map<String, String>,
                ): String = error("unused")
            },
        )

        var openAccountClicks = 0
        rule.setContent {
            UpcPocketTheme {
                JwxtScreen(
                    service = service,
                    onBack = {},
                    onOpenAccountSettings = { openAccountClicks++ },
                    onOpenOfficialPage = {},
                )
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
