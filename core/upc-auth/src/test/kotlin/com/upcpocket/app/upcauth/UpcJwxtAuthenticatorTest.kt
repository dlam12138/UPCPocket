package com.upcpocket.app.upcauth

import com.upcpocket.app.account.RestrictedSchoolCredentialUse
import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.SchoolCredentialFailure
import com.upcpocket.app.account.SchoolCredentialUseResult
import com.upcpocket.app.account.SchoolLoginCredential
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.platform.diagnostics.DiagnosticEvent
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticSink
import com.upcpocket.app.platform.diagnostics.Diagnostics
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(RestrictedSchoolCredentialUse::class)
class UpcJwxtAuthenticatorTest {

    private val accountId = SchoolAccountId("acct_synthetic_jwxt")
    private val credential = SchoolLoginCredential(
        accountId = accountId,
        credentialGeneration = AccountGeneration(3),
        loginName = "2024000001",
        password = "synthetic-password".toCharArray(),
    )

    @After
    fun tearDown() {
        Diagnostics.install(null)
    }

    @Test
    fun normalHstsUpgradeFlowCompletesHandoffAndExportsOnlyJwxtCookies() = runTest {
        val events = mutableListOf<DiagnosticEvent>()
        Diagnostics.install(object : DiagnosticSink {
            override fun record(event: DiagnosticEvent) {
                events += event
            }
        })

        val casUrl =
            "https://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fjwxt.upc.edu.cn%2Fsso.jsp"
        var ssoVisits = 0
        val transport = FakeJwxtTransport { request ->
            assertTrue("所有传输必须走 HTTPS: ${request.url}", request.url.startsWith("https://"))
            when {
                request.method == "GET" && request.url == UpcJwxtAuthEndpoints.SSO_URL && ssoVisits == 0 -> {
                    ssoVisits++
                    response(
                        200,
                        mapOf(
                            "Strict-Transport-Security" to listOf("max-age=31536000; includeSubDomains"),
                            "Set-Cookie" to listOf("SERVERID=node1; Path=/; HttpOnly"),
                        ),
                        """<script>window.location.href="$casUrl";</script>""",
                    )
                }
                request.method == "GET" && request.url == casUrl ->
                    response(
                        200,
                        mapOf("Set-Cookie" to listOf("SESSION=cas-secret-cookie; Path=/; HttpOnly")),
                        casFormHtml(action = casUrl),
                    )
                request.method == "POST" && request.url == casUrl -> {
                    assertTrue(request.body.orEmpty().contains("password=synthetic-password"))
                    response(
                        302,
                        mapOf(
                            "Set-Cookie" to listOf("TGC=cas-tgc-secret; Path=/cas/; HttpOnly"),
                            "Location" to listOf("http://jwxt.upc.edu.cn/sso.jsp?ticket=ST-synthetic-jwxt-ticket"),
                        ),
                    )
                }
                request.method == "GET" &&
                    request.url == "https://jwxt.upc.edu.cn/sso.jsp?ticket=ST-synthetic-jwxt-ticket" -> {
                    assertFalse(request.headers["Cookie"].orEmpty().contains("cas-tgc-secret"))
                    response(
                        302,
                        mapOf("Location" to listOf("http://jwxt.upc.edu.cn/sso.jsp")),
                    )
                }
                request.method == "GET" && request.url == UpcJwxtAuthEndpoints.SSO_URL ->
                    response(
                        302,
                        mapOf(
                            "Location" to listOf(
                                "https://jwxt.upc.edu.cn/jsxsd/xk/LoginToXk?method=ssoLogin&ticket1=TK-SYNTHETIC",
                            ),
                        ),
                    )
                request.method == "GET" &&
                    request.url == "https://jwxt.upc.edu.cn/jsxsd/xk/LoginToXk?method=ssoLogin&ticket1=TK-SYNTHETIC" ->
                    response(
                        302,
                        mapOf(
                            "Set-Cookie" to listOf("JSESSIONID=jwxt-session-secret; Path=/jsxsd; HttpOnly"),
                            "Location" to listOf("https://jwxt.upc.edu.cn/jsxsd/framework/xsMainV.htmlx"),
                        ),
                    )
                request.method == "GET" && request.url == UpcJwxtAuthEndpoints.MAIN_URL -> {
                    assertTrue(request.headers["Cookie"].orEmpty().contains("JSESSIONID=jwxt-session-secret"))
                    assertTrue(request.headers["Cookie"].orEmpty().contains("SERVERID=node1"))
                    response(
                        200,
                        body = """<html><body><ul id="menu"><li id="NEW_XSD_1">成绩</li></ul></body></html>""",
                    )
                }
                else -> error("unexpected request: ${request.method} ${request.url}")
            }
        }

        val result = authenticator(transport).authenticate(accountId, 3)

        val success = result as UpcJwxtAuthResult.Success
        assertEquals(accountId, success.binding.accountId)
        assertEquals(3L, success.binding.credentialGeneration.value)
        assertEquals(2, success.cookies.size)
        assertTrue(success.cookies.all { it.domain == "jwxt.upc.edu.cn" })
        assertTrue(success.cookies.all { it.path in setOf("/", "/jsxsd") })
        assertTrue(success.cookies.none { it.name == "TGC" || it.name == "SESSION" })
        assertFalse(success.cookies.joinToString { it.toString() }.contains("jwxt-session-secret"))
        assertFalse(success.toString().contains("jwxt-session-secret"))
        assertEquals(1, transport.posts)
        assertTrue(events.isNotEmpty())
        assertTrue(events.all { it.module == DiagnosticModule.JWXT })
    }

    @Test
    fun missingOrZeroHstsRejectsHttpTicketCallbackWithoutPlaintextRequest() = runTest {
        val casUrl =
            "https://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fjwxt.upc.edu.cn%2Fsso.jsp"
        for (hstsHeaders in listOf(emptyList(), listOf("max-age=0"))) {
            val transport = FakeJwxtTransport { request ->
                when {
                    request.method == "GET" && request.url == UpcJwxtAuthEndpoints.SSO_URL ->
                        response(
                            200,
                            if (hstsHeaders.isEmpty()) emptyMap() else mapOf("Strict-Transport-Security" to hstsHeaders),
                            """<script>window.location.href="$casUrl";</script>""",
                        )
                    request.method == "GET" && request.url == casUrl ->
                        response(200, body = casFormHtml(action = casUrl))
                    request.method == "POST" && request.url == casUrl ->
                        response(
                            302,
                            mapOf("Location" to listOf("http://jwxt.upc.edu.cn/sso.jsp?ticket=ST-synthetic-ticket")),
                        )
                    else -> error("缺 HSTS 时不得跟随 HTTP 票据回调: ${request.url}")
                }
            }

            val result = authenticator(transport).authenticate(accountId, 3)

            assertEquals(
                UpcJwxtAuthFailure.PROTOCOL_ERROR,
                (result as UpcJwxtAuthResult.Failure).reason,
            )
            assertEquals(1, transport.posts)
            assertTrue(transport.requests.none { it.url.startsWith("http://") })
        }
    }

    @Test
    fun captchaAndSecondFactorStopBeforePasswordSubmission() = runTest {
        val casUrl =
            "https://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fjwxt.upc.edu.cn%2Fsso.jsp"
        for (challengeHtml in listOf(
            casFormHtml(action = casUrl, captcha = true),
            casFormHtml(action = casUrl, secondFactor = true),
        )) {
            val transport = FakeJwxtTransport { request ->
                when {
                    request.method == "GET" && request.url == UpcJwxtAuthEndpoints.SSO_URL ->
                        response(
                            200,
                            mapOf("Strict-Transport-Security" to listOf("max-age=3600")),
                            """<script>location.href="$casUrl";</script>""",
                        )
                    request.method == "GET" && request.url == casUrl ->
                        response(200, body = challengeHtml)
                    else -> error("挑战页面不得提交密码")
                }
            }

            val result = authenticator(transport).authenticate(accountId, 3) as UpcJwxtAuthResult.Failure

            assertEquals(UpcJwxtAuthFailure.INTERACTION_REQUIRED, result.reason)
            assertEquals(UpcJwxtAuthEndpoints.SSO_URL, result.interactionUrl)
            assertEquals(0, transport.posts)
        }
    }

    @Test
    fun explicitWrongPasswordReturnsInvalidCredentialsAfterSinglePost() = runTest {
        val casUrl =
            "https://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fjwxt.upc.edu.cn%2Fsso.jsp"
        val transport = FakeJwxtTransport { request ->
            when {
                request.method == "GET" && request.url == UpcJwxtAuthEndpoints.SSO_URL ->
                    response(
                        200,
                        mapOf("Strict-Transport-Security" to listOf("max-age=3600")),
                        """<script>location.href="$casUrl";</script>""",
                    )
                request.method == "GET" && request.url == casUrl ->
                    response(200, body = casFormHtml(action = casUrl))
                request.method == "POST" && request.url == casUrl ->
                    response(
                        200,
                        body = casFormHtml(action = casUrl, errorText = "用户名或密码错误"),
                    )
                else -> error("错密后不得重试或继续请求")
            }
        }

        val result = authenticator(transport).authenticate(accountId, 3) as UpcJwxtAuthResult.Failure

        assertEquals(UpcJwxtAuthFailure.INVALID_CREDENTIALS, result.reason)
        assertEquals(1, transport.posts)
    }

    @Test
    fun credentialGenerationMismatchAndClearSessionReturnAccountChanged() = runTest {
        val transport = FakeJwxtTransport { error("代次不一致时不得发起网络请求") }
        val mismatch = authenticator(transport).authenticate(accountId, expectedCredentialGeneration = 99)
        assertEquals(UpcJwxtAuthFailure.ACCOUNT_CHANGED, (mismatch as UpcJwxtAuthResult.Failure).reason)

        val casUrl =
            "https://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fjwxt.upc.edu.cn%2Fsso.jsp"
        lateinit var auth: UpcJwxtAuthenticator
        val clearingTransport = FakeJwxtTransport { request ->
            if (request.url == UpcJwxtAuthEndpoints.SSO_URL) {
                auth.clearSession()
                response(
                    200,
                    mapOf("Strict-Transport-Security" to listOf("max-age=3600")),
                    """<script>location.href="$casUrl";</script>""",
                )
            } else {
                error("clearSession 后不得继续请求")
            }
        }
        auth = authenticator(clearingTransport)
        val invalidated = auth.authenticate(accountId, expectedCredentialGeneration = 3)
        assertEquals(UpcJwxtAuthFailure.ACCOUNT_CHANGED, (invalidated as UpcJwxtAuthResult.Failure).reason)
    }

    @Test
    fun casRedirectStubOnMainFrameIsRejectedAsProtocolError() = runTest {
        val casUrl =
            "https://cas.upc.edu.cn/cas/login?service=http%3A%2F%2Fjwxt.upc.edu.cn%2Fsso.jsp"
        val transport = FakeJwxtTransport { request ->
            when {
                request.method == "GET" && request.url == UpcJwxtAuthEndpoints.SSO_URL ->
                    response(
                        200,
                        mapOf("Strict-Transport-Security" to listOf("max-age=3600")),
                        """<script>location.href="$casUrl";</script>""",
                    )
                request.method == "GET" && request.url == casUrl ->
                    response(200, body = casFormHtml(action = casUrl))
                request.method == "POST" && request.url == casUrl ->
                    response(302, mapOf("Location" to listOf("http://jwxt.upc.edu.cn/sso.jsp?ticket=ST-synthetic-ok")))
                request.method == "GET" && request.url == "https://jwxt.upc.edu.cn/sso.jsp?ticket=ST-synthetic-ok" ->
                    response(302, mapOf("Location" to listOf("https://jwxt.upc.edu.cn/jsxsd/xk/LoginToXk?method=cas&ticket1=T1")))
                request.method == "GET" && request.url == "https://jwxt.upc.edu.cn/jsxsd/xk/LoginToXk?method=cas&ticket1=T1" ->
                    response(302, mapOf("Set-Cookie" to listOf("JSESSIONID=s1; Path=/jsxsd"), "Location" to listOf(UpcJwxtAuthEndpoints.MAIN_URL)))
                request.method == "GET" && request.url == UpcJwxtAuthEndpoints.MAIN_URL ->
                    response(200, body = """<script>location.href="https://cas.upc.edu.cn/cas/login";</script>""")
                else -> error("unexpected ${request.url}")
            }
        }

        val result = authenticator(transport).authenticate(accountId, 3) as UpcJwxtAuthResult.Failure
        assertEquals(UpcJwxtAuthFailure.PROTOCOL_ERROR, result.reason)
    }

    @Test
    fun cookieModelEnforcesHostAndAllowedPathsAndRedactsToString() {
        val valid = UpcJwxtCookie(name = "JSESSIONID", value = "secret-val", path = "/jsxsd")
        assertFalse(valid.toString().contains("secret-val"))
        assertThrows(IllegalArgumentException::class.java) {
            UpcJwxtCookie(name = "JSESSIONID", value = "v", domain = "cas.upc.edu.cn", path = "/")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpcJwxtCookie(name = "JSESSIONID", value = "v", path = "/cas/")
        }
    }

    private fun authenticator(
        transport: UpcAuthTransport,
        unavailable: Boolean = false,
    ): UpcJwxtAuthenticator {
        val access = object : SchoolCredentialAccess {
            override suspend fun <T> withLoginCredential(
                block: suspend (SchoolLoginCredential) -> T,
            ): SchoolCredentialUseResult<T> = if (unavailable) {
                SchoolCredentialUseResult.Failure(SchoolCredentialFailure.NOT_CONFIGURED)
            } else {
                SchoolCredentialUseResult.Success(block(credential))
            }
        }
        return UpcJwxtAuthenticator(access, transport)
    }

    private fun response(
        status: Int,
        headers: Map<String, List<String>> = emptyMap(),
        body: String = "",
    ): UpcAuthHttpResponse = UpcAuthHttpResponse(
        status = status,
        headers = headers.mapKeys { it.key.lowercase() },
        body = body.toByteArray(StandardCharsets.UTF_8),
    )

    private fun casFormHtml(
        action: String,
        captcha: Boolean = false,
        secondFactor: Boolean = false,
        errorText: String? = null,
    ): String {
        val captchaBlock = if (captcha) {
            """<div id="captchaDiv"><img id="captchaImg" src="/cas/captcha.jpg"/><input name="captcha" type="text"/></div>"""
        } else {
            ""
        }
        val typeValue = if (secondFactor) "username_smstoken" else "username_password"
        val errorBlock = errorText?.let { """<div id="errorDiv">$it</div>""" }.orEmpty()
        return """
            <html><body>
            $errorBlock
            <form action="$action" method="post">
              <input type="text" name="username"/>
              <input type="password" name="password"/>
              <input type="hidden" name="type" value="$typeValue"/>
              <input type="hidden" name="execution" value="e1s1"/>
              <input type="hidden" name="_eventId" value="submit"/>
              <input type="submit" name="submit" value="登录"/>
              $captchaBlock
            </form>
            </body></html>
        """.trimIndent()
    }

    private class FakeJwxtTransport(
        private val handler: (UpcAuthHttpRequest) -> UpcAuthHttpResponse,
    ) : UpcAuthTransport {
        val requests = mutableListOf<UpcAuthHttpRequest>()
        val posts: Int get() = requests.count { it.method == "POST" }

        override fun execute(request: UpcAuthHttpRequest): UpcAuthHttpResponse {
            requests += request
            return handler(request)
        }
    }
}
