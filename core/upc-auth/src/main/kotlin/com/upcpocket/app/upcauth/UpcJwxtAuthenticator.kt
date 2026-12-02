package com.upcpocket.app.upcauth

import com.upcpocket.app.account.RestrictedSchoolCredentialUse
import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.SchoolCredentialFailure
import com.upcpocket.app.account.SchoolCredentialUseResult
import com.upcpocket.app.account.SchoolLoginCredential
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticBindingSource
import com.upcpocket.app.platform.diagnostics.DiagnosticCallbackState
import com.upcpocket.app.platform.diagnostics.DiagnosticChallengeEvidence
import com.upcpocket.app.platform.diagnostics.DiagnosticChallengeType
import com.upcpocket.app.platform.diagnostics.DiagnosticCredentialState
import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation
import com.upcpocket.app.platform.diagnostics.DiagnosticPhase
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.DiagnosticServiceParameter
import com.upcpocket.app.platform.diagnostics.Diagnostics
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 强智教务系统（https://jwxt.upc.edu.cn）CAS 认证适配器。
 *
 * 边界：
 *  - 先请求 `GET https://jwxt.upc.edu.cn/sso.jsp`，观测有效 `Strict-Transport-Security`（`max-age > 0`）
 *    并从脚本提取校方 CAS URL 与 `service` 参数；
 *  - 仅在 `cas.upc.edu.cn/cas/login` 提交一次密码，禁止自动重定向、禁止通用重试；
 *  - 仅在已观测有效 HSTS 时才将 CAS 返回及后续的 HTTP `Location` 强制升级为 HTTPS，否则拒接；
 *  - 逐跳完成 `/sso.jsp?ticket=...` -> `/sso.jsp` -> `/jsxsd/xk/LoginToXk` -> `/jsxsd/framework/xsMainV.htmlx`；
 *  - 遇验证码/二次验证立即停止并返回 `INTERACTION_REQUIRED`（`interactionUrl = "https://jwxt.upc.edu.cn/sso.jsp"`）；
 *  - 仅导出 `jwxt.upc.edu.cn` 域（`/` 与 `/jsxsd` 路径）的内存 Cookie，绝不泄漏 CAS Cookie。
 */
class UpcJwxtAuthenticator internal constructor(
    private val credentials: SchoolCredentialAccess,
    private val transport: UpcAuthTransport,
) : JwxtAuthenticator {

    constructor(credentials: SchoolCredentialAccess) : this(credentials, OkHttpUpcAuthTransport())

    private val authenticationMutex = Mutex()
    private val epoch = AtomicLong(0)
    private val sessionLock = Any()

    @Volatile
    private var activeSession: UpcCasHttpSession? = null

    @OptIn(RestrictedSchoolCredentialUse::class)
    override suspend fun authenticate(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: Long,
    ): UpcJwxtAuthResult {
        val operation = Diagnostics.beginOperation()
        recordUpcAuthDiagnostic(
            operation,
            DiagnosticModule.JWXT,
            action = DiagnosticAction.AUTH_START,
            result = DiagnosticResult.PENDING,
            phase = DiagnosticPhase.CREDENTIAL_RESTORE,
            detail = DiagnosticDetail.AUTH_REQUIRED,
        )
        if (!authenticationMutex.tryLock()) {
            recordUpcAuthDiagnostic(
                operation,
                DiagnosticModule.JWXT,
                action = DiagnosticAction.AUTH_STOP,
                result = DiagnosticResult.BLOCKED,
                phase = DiagnosticPhase.AUTH,
                detail = DiagnosticDetail.AUTH_INTERACTION,
                reason = DiagnosticReason.POLICY,
            )
            return UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.BUSY)
        }

        val attemptEpoch = epoch.get()
        try {
            if (expectedCredentialGeneration <= 0 || !isCurrent(attemptEpoch)) {
                return UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.ACCOUNT_CHANGED)
            }

            val useResult = try {
                credentials.withLoginCredential { credential ->
                    if (credential.accountId != expectedAccountId ||
                        credential.credentialGeneration.value != expectedCredentialGeneration
                    ) {
                        recordUpcAuthDiagnostic(
                            operation,
                            DiagnosticModule.JWXT,
                            action = DiagnosticAction.AUTH_STOP,
                            result = DiagnosticResult.BLOCKED,
                            phase = DiagnosticPhase.CREDENTIAL_RESTORE,
                            detail = DiagnosticDetail.CREDENTIAL_GENERATION_CHANGED,
                            reason = DiagnosticReason.ACCOUNT,
                            credentialState = DiagnosticCredentialState.GENERATION_CHANGED,
                        )
                        UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.ACCOUNT_CHANGED)
                    } else {
                        recordUpcAuthDiagnostic(
                            operation,
                            DiagnosticModule.JWXT,
                            result = DiagnosticResult.OK,
                            phase = DiagnosticPhase.CREDENTIAL_RESTORE,
                            detail = DiagnosticDetail.CREDENTIAL_RECOVERED,
                            credentialState = DiagnosticCredentialState.AVAILABLE,
                        )
                        withContext(Dispatchers.IO) {
                            performLogin(credential, attemptEpoch, operation)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: JwxtAttemptInvalidated) {
                return UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.ACCOUNT_CHANGED)
            } catch (_: Exception) {
                recordUpcAuthDiagnostic(
                    operation,
                    DiagnosticModule.JWXT,
                    action = DiagnosticAction.AUTH_STOP,
                    result = DiagnosticResult.FAIL,
                    phase = DiagnosticPhase.CREDENTIAL_RESTORE,
                    detail = DiagnosticDetail.CREDENTIAL_UNAVAILABLE,
                    reason = DiagnosticReason.ACCOUNT,
                    credentialState = DiagnosticCredentialState.UNAVAILABLE,
                )
                return if (isCurrent(attemptEpoch)) {
                    UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.PROTOCOL_ERROR)
                } else {
                    UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.ACCOUNT_CHANGED)
                }
            }

            val finalResult = when (useResult) {
                is SchoolCredentialUseResult.Success -> useResult.value
                is SchoolCredentialUseResult.Failure -> {
                    val changed = useResult.reason == SchoolCredentialFailure.CHANGED_DURING_USE
                    val cleanup = useResult.reason == SchoolCredentialFailure.BLOCKED_BY_CLEANUP
                    recordUpcAuthDiagnostic(
                        operation,
                        DiagnosticModule.JWXT,
                        action = DiagnosticAction.AUTH_STOP,
                        result = DiagnosticResult.BLOCKED,
                        phase = DiagnosticPhase.CREDENTIAL_RESTORE,
                        detail = when {
                            changed -> DiagnosticDetail.CREDENTIAL_GENERATION_CHANGED
                            cleanup -> DiagnosticDetail.CREDENTIAL_CLEANUP_BLOCKED
                            else -> DiagnosticDetail.CREDENTIAL_UNAVAILABLE
                        },
                        reason = DiagnosticReason.ACCOUNT,
                        credentialState = when {
                            changed -> DiagnosticCredentialState.GENERATION_CHANGED
                            cleanup -> DiagnosticCredentialState.CLEANUP_BLOCKED
                            else -> DiagnosticCredentialState.UNAVAILABLE
                        },
                    )
                    UpcJwxtAuthResult.Failure(
                        if (changed) UpcJwxtAuthFailure.ACCOUNT_CHANGED
                        else UpcJwxtAuthFailure.ACCOUNT_UNAVAILABLE,
                    )
                }
            }

            return synchronized(sessionLock) {
                if (!isCurrent(attemptEpoch)) {
                    UpcJwxtAuthResult.Failure(UpcJwxtAuthFailure.ACCOUNT_CHANGED)
                } else {
                    finalResult
                }
            }
        } finally {
            synchronized(sessionLock) {
                activeSession?.clear()
                activeSession = null
            }
            authenticationMutex.unlock()
        }
    }

    override fun clearSession() {
        val operation = Diagnostics.beginOperation()
        synchronized(sessionLock) {
            epoch.incrementAndGet()
            activeSession?.clear()
            activeSession = null
        }
        recordUpcAuthDiagnostic(
            operation,
            DiagnosticModule.JWXT,
            action = DiagnosticAction.AUTH_STAGE,
            result = DiagnosticResult.OK,
            phase = DiagnosticPhase.SESSION_ADOPT,
            detail = DiagnosticDetail.SESSION_CLEARED,
            credentialState = DiagnosticCredentialState.CLEANUP_COMPLETE,
        )
    }

    @OptIn(RestrictedSchoolCredentialUse::class)
    private fun performLogin(
        credential: SchoolLoginCredential,
        attemptEpoch: Long,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult {
        val guardedTransport = JwxtGuardedTransport(transport) { isCurrent(attemptEpoch) }
        val session = UpcCasHttpSession(
            transport = guardedTransport,
            jar = UpcAuthCookieJar(setOf(UpcJwxtAuthEndpoints.CAS_HOST, UpcJwxtAuthEndpoints.HOST)),
        )
        synchronized(sessionLock) {
            if (!isCurrent(attemptEpoch)) throw JwxtAttemptInvalidated()
            activeSession = session
        }

        try {
            // 1. 请求教务 /sso.jsp，观测 HSTS 并提取校方 CAS 地址与原始 service 参数
            val entryResponse = try {
                session.request("GET", UpcJwxtAuthEndpoints.SSO_URL)
            } catch (invalidated: JwxtAttemptInvalidated) {
                throw invalidated
            } catch (failure: UpcAuthTransportException) {
                return transportFailure(failure, DiagnosticPhase.ENTRY_GET, 0, operation)
            }
            if (!isCurrent(attemptEpoch)) throw JwxtAttemptInvalidated()

            if (entryResponse.status == 401 || entryResponse.status == 403 || entryResponse.status == 429) {
                return fail(
                    UpcJwxtAuthFailure.ACCESS_DENIED,
                    DiagnosticPhase.ENTRY_GET,
                    if (entryResponse.status == 429) DiagnosticDetail.CAS_RATE_LIMITED else DiagnosticDetail.RESPONSE_HTTP,
                    entryResponse.status,
                    operation = operation,
                )
            }
            if (entryResponse.status != 200) {
                return fail(
                    UpcJwxtAuthFailure.UPSTREAM_ERROR,
                    DiagnosticPhase.ENTRY_GET,
                    DiagnosticDetail.RESPONSE_HTTP,
                    entryResponse.status,
                    operation = operation,
                )
            }

            var hstsObserved = hasValidHstsHeader(entryResponse)
            val casLoginUrl = extractValidatedCasLoginUrl(entryResponse.text())
                ?: return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.ENTRY_GET,
                    DiagnosticDetail.SERVICE_PARAMETER_MISMATCH,
                    entryResponse.status,
                    operation = operation,
                )
            val casServiceValue = casLoginUrl.queryParameter("service")!!
            val casService = UpcCasService(
                casHost = UpcJwxtAuthEndpoints.CAS_HOST,
                serviceUrl = casServiceValue,
                callbackHost = UpcJwxtAuthEndpoints.HOST,
                callbackPath = UpcJwxtAuthEndpoints.SSO_PATH,
                callbackParameterNames = setOf("ticket"),
            )

            recordUpcAuthDiagnostic(
                operation,
                DiagnosticModule.JWXT,
                action = DiagnosticAction.AUTH_STAGE,
                result = DiagnosticResult.OK,
                phase = DiagnosticPhase.ENTRY_GET,
                detail = DiagnosticDetail.AUTH_REQUIRED,
                httpStatus = entryResponse.status,
                serviceParameter = DiagnosticServiceParameter.MATCH,
            )

            // 2. 请求 CAS 登录表单
            val casPage = try {
                session.request("GET", casLoginUrl.toString())
            } catch (invalidated: JwxtAttemptInvalidated) {
                throw invalidated
            } catch (failure: UpcAuthTransportException) {
                return transportFailure(failure, DiagnosticPhase.CAS_GET, 0, operation)
            }
            if (!isCurrent(attemptEpoch)) throw JwxtAttemptInvalidated()

            if (casPage.status in 300..399) {
                return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.CAS_GET,
                    DiagnosticDetail.CAS_CALLBACK_REJECTED,
                    casPage.status,
                    operation = operation,
                )
            }
            if (casPage.status == 429) {
                return fail(
                    UpcJwxtAuthFailure.ACCESS_DENIED,
                    DiagnosticPhase.CAS_GET,
                    DiagnosticDetail.CAS_RATE_LIMITED,
                    casPage.status,
                    operation = operation,
                )
            }
            if (casPage.status !in setOf(200, 401, 403)) {
                return fail(
                    UpcJwxtAuthFailure.UPSTREAM_ERROR,
                    DiagnosticPhase.CAS_GET,
                    DiagnosticDetail.CAS_SERVER_ERROR,
                    casPage.status,
                    operation = operation,
                )
            }

            val form = runCatching { parseCasLoginForm(casPage.text()) }.getOrNull()
            if (form != null && (form.captchaRequired || form.hasSecondFactor)) {
                return interaction(
                    DiagnosticPhase.CAS_FORM,
                    casPage.status,
                    if (form.captchaRequired) DiagnosticChallengeType.CAPTCHA else DiagnosticChallengeType.SECOND_FACTOR,
                    passwordSubmitted = 0,
                    operation = operation,
                )
            }
            if (form != null && isExplicitCasCredentialRejection(form.errorText)) {
                return fail(
                    UpcJwxtAuthFailure.INVALID_CREDENTIALS,
                    DiagnosticPhase.CAS_FORM,
                    DiagnosticDetail.CAS_POST_EXPLICIT_REJECTION,
                    casPage.status,
                    operation = operation,
                )
            }
            val formRejection = casPasswordFormRejection(form, casLoginUrl.toString(), casService)
            if (formRejection != null) {
                return fail(
                    if (casPage.status == 401 || casPage.status == 403) UpcJwxtAuthFailure.ACCESS_DENIED
                    else UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.CAS_FORM,
                    formRejection,
                    casPage.status,
                    operation = operation,
                )
            }

            val validatedForm = requireNotNull(form)
            val actionUrl = resolveUrl(casLoginUrl.toString(), validatedForm.action ?: casLoginUrl.toString())
                ?.takeIf { casService.isCasLoginUrl(it) }
                ?: return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.CAS_FORM,
                    DiagnosticDetail.CAS_FORM_REJECTED,
                    casPage.status,
                    operation = operation,
                )

            recordUpcAuthDiagnostic(
                operation,
                DiagnosticModule.JWXT,
                action = DiagnosticAction.AUTH_STAGE,
                result = DiagnosticResult.OK,
                phase = DiagnosticPhase.CAS_FORM,
                detail = DiagnosticDetail.CAS_FORM_ACCEPTED,
                httpStatus = casPage.status,
                passwordSubmitted = 0,
                challengeType = DiagnosticChallengeType.PASSWORD_FORM,
                challengeEvidence = DiagnosticChallengeEvidence.ABSENT,
                serviceParameter = DiagnosticServiceParameter.MATCH,
            )

            // 3. 单次提交 CAS 账密
            val body = credential.usePassword { password ->
                buildCasFormBody(
                    username = credential.loginName,
                    password = String(password),
                    execution = validatedForm.execution.orEmpty(),
                    type = validatedForm.type,
                    eventId = validatedForm.eventId,
                    submit = validatedForm.submit,
                )
            }
            val submitted = try {
                session.request(
                    "POST",
                    actionUrl.toString(),
                    headers = mapOf(
                        "Content-Type" to "application/x-www-form-urlencoded",
                        "Origin" to "https://${UpcJwxtAuthEndpoints.CAS_HOST}",
                        "Referer" to casLoginUrl.toString(),
                    ),
                    body = body,
                )
            } catch (invalidated: JwxtAttemptInvalidated) {
                throw invalidated
            } catch (failure: UpcAuthTransportException) {
                return transportFailure(failure, DiagnosticPhase.CAS_POST, 1, operation)
            }
            if (!isCurrent(attemptEpoch)) throw JwxtAttemptInvalidated()

            val ticketCallbackUrl = when {
                submitted.status == 307 || submitted.status == 308 -> {
                    return fail(
                        UpcJwxtAuthFailure.PROTOCOL_ERROR,
                        DiagnosticPhase.CAS_POST,
                        DiagnosticDetail.CAS_CALLBACK_REJECTED,
                        submitted.status,
                        passwordSubmitted = 1,
                        operation = operation,
                    )
                }
                submitted.status in 300..399 -> {
                    val location = submitted.headers["location"]?.singleOrNull()
                        ?: return fail(
                            UpcJwxtAuthFailure.PROTOCOL_ERROR,
                            DiagnosticPhase.CAS_POST,
                            DiagnosticDetail.CAS_CALLBACK_REJECTED,
                            submitted.status,
                            passwordSubmitted = 1,
                            operation = operation,
                        )
                    val resolved = resolveUrl(actionUrl.toString(), location)
                        ?: return fail(
                            UpcJwxtAuthFailure.PROTOCOL_ERROR,
                            DiagnosticPhase.CAS_POST,
                            DiagnosticDetail.CAS_CALLBACK_REJECTED,
                            submitted.status,
                            passwordSubmitted = 1,
                            operation = operation,
                        )
                    if (casService.isCasLoginUrl(resolved)) {
                        return inspectCasReturn(session, resolved, operation)
                    }
                    validateAndNormalizeJwxtTicketCallback(location, resolved, hstsObserved)
                        ?: return fail(
                            UpcJwxtAuthFailure.PROTOCOL_ERROR,
                            DiagnosticPhase.CAS_RETURN,
                            DiagnosticDetail.CAS_CALLBACK_REJECTED,
                            submitted.status,
                            passwordSubmitted = 1,
                            callbackState = DiagnosticCallbackState.REJECTED,
                            operation = operation,
                        )
                }
                submitted.status == 429 -> {
                    return fail(
                        UpcJwxtAuthFailure.ACCESS_DENIED,
                        DiagnosticPhase.CAS_POST,
                        DiagnosticDetail.CAS_RATE_LIMITED,
                        submitted.status,
                        passwordSubmitted = 1,
                        operation = operation,
                    )
                }
                submitted.status !in setOf(200, 401, 403) -> {
                    return fail(
                        UpcJwxtAuthFailure.UPSTREAM_ERROR,
                        DiagnosticPhase.CAS_POST,
                        DiagnosticDetail.CAS_SERVER_ERROR,
                        submitted.status,
                        passwordSubmitted = 1,
                        operation = operation,
                    )
                }
                else -> {
                    return inspectCasPostPage(submitted, operation)
                }
            }

            recordUpcAuthDiagnostic(
                operation,
                DiagnosticModule.JWXT,
                action = DiagnosticAction.AUTH_STAGE,
                result = DiagnosticResult.OK,
                phase = DiagnosticPhase.CAS_RETURN,
                detail = DiagnosticDetail.CAS_CALLBACK_ACCEPTED,
                httpStatus = submitted.status,
                passwordSubmitted = 1,
                callbackState = DiagnosticCallbackState.ACCEPTED,
                bindingSource = DiagnosticBindingSource.PASSWORD,
            )

            // 4. 逐跳完成教务系统 HTTPS 交接
            val handoffFailure = followJwxtHandoff(
                session = session,
                startUrl = ticketCallbackUrl,
                initialHstsObserved = hstsObserved,
                attemptEpoch = attemptEpoch,
                operation = operation,
            )
            if (handoffFailure != null) return handoffFailure

            // 5. 仅导出 jwxt.upc.edu.cn 且 path in {"/", "/jsxsd"} 的内存 Cookie
            val exportedCookies = extractJwxtCookies(session)
            if (exportedCookies.isEmpty()) {
                return fail(
                    UpcJwxtAuthFailure.UPSTREAM_ERROR,
                    DiagnosticPhase.SESSION_ADOPT,
                    DiagnosticDetail.SESSION_REJECTED,
                    operation = operation,
                )
            }

            recordUpcAuthDiagnostic(
                operation,
                DiagnosticModule.JWXT,
                action = DiagnosticAction.AUTH_COMPLETE,
                result = DiagnosticResult.OK,
                phase = DiagnosticPhase.SESSION_ADOPT,
                detail = DiagnosticDetail.SESSION_ADOPTED,
                httpStatus = 200,
                itemCount = exportedCookies.size,
                bindingSource = DiagnosticBindingSource.PASSWORD,
                callbackState = DiagnosticCallbackState.CONSUMED,
            )

            return UpcJwxtAuthResult.Success(
                binding = SchoolAccountReference(
                    accountId = credential.accountId,
                    credentialGeneration = credential.credentialGeneration,
                ),
                cookies = exportedCookies,
            )
        } finally {
            session.clear()
        }
    }

    private fun inspectCasPostPage(
        response: UpcAuthHttpResponse,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult.Failure {
        val returned = runCatching { parseCasLoginForm(response.text()) }.getOrNull()
        if (returned != null && returned.captchaRequired) {
            return interaction(
                DiagnosticPhase.CAS_POST,
                response.status,
                DiagnosticChallengeType.CAPTCHA,
                passwordSubmitted = 1,
                operation = operation,
            )
        }
        if (returned != null && returned.hasSecondFactor) {
            return interaction(
                DiagnosticPhase.CAS_POST,
                response.status,
                DiagnosticChallengeType.SECOND_FACTOR,
                passwordSubmitted = 1,
                operation = operation,
            )
        }
        if (returned != null && isExplicitCasCredentialRejection(returned.errorText)) {
            return fail(
                UpcJwxtAuthFailure.INVALID_CREDENTIALS,
                DiagnosticPhase.CAS_POST,
                DiagnosticDetail.CAS_POST_EXPLICIT_REJECTION,
                response.status,
                passwordSubmitted = 1,
                operation = operation,
            )
        }
        return interaction(
            DiagnosticPhase.CAS_POST,
            response.status,
            if (returned?.hasPassword == true) DiagnosticChallengeType.PASSWORD_FORM else DiagnosticChallengeType.UNKNOWN,
            passwordSubmitted = 1,
            detail = DiagnosticDetail.CAS_POST_UNKNOWN_REJECTION,
            evidence = if (returned == null) DiagnosticChallengeEvidence.UNKNOWN else DiagnosticChallengeEvidence.ABSENT,
            operation = operation,
        )
    }

    private fun inspectCasReturn(
        session: UpcCasHttpSession,
        target: HttpUrl,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult.Failure {
        val response = try {
            session.request("GET", target.toString())
        } catch (invalidated: JwxtAttemptInvalidated) {
            throw invalidated
        } catch (failure: UpcAuthTransportException) {
            return transportFailure(failure, DiagnosticPhase.CAS_RETURN, 1, operation)
        }
        if (response.status == 429) {
            return fail(
                UpcJwxtAuthFailure.ACCESS_DENIED,
                DiagnosticPhase.CAS_RETURN,
                DiagnosticDetail.CAS_RATE_LIMITED,
                response.status,
                passwordSubmitted = 1,
                operation = operation,
            )
        }
        if (response.status in 500..599) {
            return fail(
                UpcJwxtAuthFailure.UPSTREAM_ERROR,
                DiagnosticPhase.CAS_RETURN,
                DiagnosticDetail.CAS_SERVER_ERROR,
                response.status,
                passwordSubmitted = 1,
                operation = operation,
            )
        }
        if (response.status !in setOf(200, 401, 403)) {
            return fail(
                UpcJwxtAuthFailure.UPSTREAM_ERROR,
                DiagnosticPhase.CAS_RETURN,
                DiagnosticDetail.CAS_SERVER_ERROR,
                response.status,
                passwordSubmitted = 1,
                operation = operation,
            )
        }
        return inspectCasPostPage(response, operation)
    }

    private fun followJwxtHandoff(
        session: UpcCasHttpSession,
        startUrl: HttpUrl,
        initialHstsObserved: Boolean,
        attemptEpoch: Long,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult.Failure? {
        var current = startUrl
        var hstsObserved = initialHstsObserved
        var sawLoginToXk = false

        for (hop in 0 until UpcJwxtAuthEndpoints.MAX_HANDOFF_HOPS) {
            if (!isCurrent(attemptEpoch)) throw JwxtAttemptInvalidated()
            if (current.scheme != "https" || current.host != UpcJwxtAuthEndpoints.HOST) {
                return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.BUSINESS_CALLBACK,
                    DiagnosticDetail.BUSINESS_CALLBACK_REJECTED,
                    operation = operation,
                )
            }
            val response = try {
                session.request("GET", current.toString())
            } catch (invalidated: JwxtAttemptInvalidated) {
                throw invalidated
            } catch (failure: UpcAuthTransportException) {
                return transportFailure(failure, DiagnosticPhase.BUSINESS_CALLBACK, 1, operation)
            }
            if (!isCurrent(attemptEpoch)) throw JwxtAttemptInvalidated()
            if (hasValidHstsHeader(response)) hstsObserved = true

            if (response.status in 300..399) {
                val rawLocation = response.headers["location"]?.singleOrNull()
                    ?: return fail(
                        UpcJwxtAuthFailure.PROTOCOL_ERROR,
                        DiagnosticPhase.BUSINESS_CALLBACK,
                        DiagnosticDetail.BUSINESS_CALLBACK_REJECTED,
                        response.status,
                        operation = operation,
                    )
                val next = validateAndNormalizeJwxtHandoffTarget(
                    base = current,
                    rawLocation = rawLocation,
                    hstsObserved = hstsObserved,
                ) ?: return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.BUSINESS_CALLBACK,
                    DiagnosticDetail.BUSINESS_CALLBACK_REJECTED,
                    response.status,
                    operation = operation,
                )
                if (next.encodedPath == UpcJwxtAuthEndpoints.LOGIN_TO_XK_PATH) {
                    sawLoginToXk = true
                }
                current = next
                continue
            }

            if (response.status == 401 || response.status == 403) {
                return fail(
                    UpcJwxtAuthFailure.ACCESS_DENIED,
                    DiagnosticPhase.BUSINESS_SESSION,
                    DiagnosticDetail.RESPONSE_HTTP,
                    response.status,
                    operation = operation,
                )
            }
            if (response.status != 200) {
                return fail(
                    UpcJwxtAuthFailure.UPSTREAM_ERROR,
                    DiagnosticPhase.BUSINESS_SESSION,
                    DiagnosticDetail.RESPONSE_HTTP,
                    response.status,
                    operation = operation,
                )
            }

            if (current.encodedPath != UpcJwxtAuthEndpoints.MAIN_PATH || !sawLoginToXk) {
                return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.BUSINESS_SESSION,
                    DiagnosticDetail.SESSION_REJECTED,
                    response.status,
                    operation = operation,
                )
            }

            val html = response.text()
            if (html.isBlank() || isCasNavigationStub(html)) {
                return fail(
                    UpcJwxtAuthFailure.PROTOCOL_ERROR,
                    DiagnosticPhase.BUSINESS_SESSION,
                    DiagnosticDetail.RESPONSE_LOGIN_PAGE,
                    response.status,
                    operation = operation,
                )
            }

            recordUpcAuthDiagnostic(
                operation,
                DiagnosticModule.JWXT,
                action = DiagnosticAction.AUTH_STAGE,
                result = DiagnosticResult.OK,
                phase = DiagnosticPhase.BUSINESS_SESSION,
                detail = DiagnosticDetail.BUSINESS_CALLBACK_ACCEPTED,
                httpStatus = response.status,
                bindingSource = DiagnosticBindingSource.PASSWORD,
                callbackState = DiagnosticCallbackState.CONSUMED,
            )
            return null
        }

        return fail(
            UpcJwxtAuthFailure.PROTOCOL_ERROR,
            DiagnosticPhase.BUSINESS_CALLBACK,
            DiagnosticDetail.BUSINESS_CALLBACK_REJECTED,
            operation = operation,
        )
    }

    private fun extractJwxtCookies(session: UpcCasHttpSession): List<UpcJwxtCookie> {
        val now = System.currentTimeMillis()
        return session.cookiesForHost(UpcJwxtAuthEndpoints.HOST)
            .asSequence()
            .filter { it.expiresAt > now }
            .filter { it.path in UpcJwxtCookie.ALLOWED_PATHS }
            .mapNotNull { cookie ->
                runCatching {
                    UpcJwxtCookie(
                        name = cookie.name,
                        value = cookie.value,
                        domain = UpcJwxtAuthEndpoints.HOST,
                        path = cookie.path,
                        secure = cookie.secure,
                        httpOnly = cookie.httpOnly,
                        expiresAtEpochSeconds = cookie.expiresAt
                            .takeIf { it > 0 && it != Long.MAX_VALUE }
                            ?.div(1000),
                        hostOnly = cookie.hostOnly,
                    )
                }.getOrNull()
            }
            .distinctBy { it.name to it.path }
            .toList()
    }

    private fun isCurrent(attemptEpoch: Long): Boolean = epoch.get() == attemptEpoch

    private fun interaction(
        phase: DiagnosticPhase,
        status: Int?,
        challenge: DiagnosticChallengeType,
        passwordSubmitted: Int,
        detail: DiagnosticDetail = DiagnosticDetail.CAS_CHALLENGE_CONFIRMED,
        evidence: DiagnosticChallengeEvidence = DiagnosticChallengeEvidence.CONFIRMED,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult.Failure = fail(
        reason = UpcJwxtAuthFailure.INTERACTION_REQUIRED,
        phase = phase,
        detail = detail,
        status = status,
        interactionUrl = UpcJwxtAuthEndpoints.INTERACTION_URL,
        passwordSubmitted = passwordSubmitted,
        challengeType = challenge,
        challengeEvidence = evidence,
        operation = operation,
    )

    private fun transportFailure(
        failure: UpcAuthTransportException,
        phase: DiagnosticPhase,
        passwordSubmitted: Int,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult.Failure {
        val reason = when (failure.failure) {
            UpcAuthTransportFailure.NETWORK,
            UpcAuthTransportFailure.TIMEOUT,
            -> UpcJwxtAuthFailure.NETWORK_UNAVAILABLE
            UpcAuthTransportFailure.TLS -> UpcJwxtAuthFailure.TLS_ERROR
            UpcAuthTransportFailure.TOO_LARGE,
            UpcAuthTransportFailure.PROTOCOL,
            -> UpcJwxtAuthFailure.UPSTREAM_ERROR
        }
        recordUpcAuthDiagnostic(
            operation,
            DiagnosticModule.JWXT,
            action = DiagnosticAction.AUTH_STOP,
            result = DiagnosticResult.FAIL,
            phase = phase,
            detail = when (reason) {
                UpcJwxtAuthFailure.NETWORK_UNAVAILABLE -> DiagnosticDetail.TRANSPORT_NETWORK
                UpcJwxtAuthFailure.TLS_ERROR -> DiagnosticDetail.TRANSPORT_TLS
                else -> DiagnosticDetail.RESPONSE_HTTP
            },
            reason = when (reason) {
                UpcJwxtAuthFailure.NETWORK_UNAVAILABLE -> DiagnosticReason.NETWORK
                UpcJwxtAuthFailure.TLS_ERROR -> DiagnosticReason.TLS
                else -> DiagnosticReason.HTTP
            },
            passwordSubmitted = passwordSubmitted,
        )
        return UpcJwxtAuthResult.Failure(reason)
    }

    private fun fail(
        reason: UpcJwxtAuthFailure,
        phase: DiagnosticPhase,
        detail: DiagnosticDetail,
        status: Int? = null,
        interactionUrl: String? = null,
        passwordSubmitted: Int = 0,
        challengeType: DiagnosticChallengeType? = null,
        challengeEvidence: DiagnosticChallengeEvidence? = null,
        callbackState: DiagnosticCallbackState? = null,
        operation: DiagnosticOperation,
    ): UpcJwxtAuthResult.Failure {
        val diagnosticReason = when (reason) {
            UpcJwxtAuthFailure.NETWORK_UNAVAILABLE -> DiagnosticReason.NETWORK
            UpcJwxtAuthFailure.TLS_ERROR -> DiagnosticReason.TLS
            UpcJwxtAuthFailure.INTERACTION_REQUIRED -> DiagnosticReason.INTERACTION
            UpcJwxtAuthFailure.ACCESS_DENIED -> DiagnosticReason.POLICY
            UpcJwxtAuthFailure.INVALID_CREDENTIALS -> DiagnosticReason.AUTH
            UpcJwxtAuthFailure.UPSTREAM_ERROR -> DiagnosticReason.HTTP
            UpcJwxtAuthFailure.ACCOUNT_UNAVAILABLE,
            UpcJwxtAuthFailure.ACCOUNT_CHANGED,
            -> DiagnosticReason.ACCOUNT
            UpcJwxtAuthFailure.PROTOCOL_ERROR -> DiagnosticReason.SCHEMA
            UpcJwxtAuthFailure.BUSY -> DiagnosticReason.POLICY
        }
        recordUpcAuthDiagnostic(
            operation,
            DiagnosticModule.JWXT,
            action = if (reason == UpcJwxtAuthFailure.INTERACTION_REQUIRED) {
                DiagnosticAction.AUTH_INTERACTION
            } else {
                DiagnosticAction.AUTH_STOP
            },
            result = if (reason == UpcJwxtAuthFailure.INTERACTION_REQUIRED) {
                DiagnosticResult.BLOCKED
            } else {
                DiagnosticResult.FAIL
            },
            phase = phase,
            detail = detail,
            reason = diagnosticReason,
            httpStatus = status,
            passwordSubmitted = passwordSubmitted,
            challengeType = challengeType,
            challengeEvidence = challengeEvidence,
            callbackState = callbackState,
        )
        return UpcJwxtAuthResult.Failure(reason, interactionUrl)
    }
}

private class JwxtAttemptInvalidated : Exception(null, null, false, false)

private class JwxtGuardedTransport(
    private val delegate: UpcAuthTransport,
    private val isCurrent: () -> Boolean,
) : UpcAuthTransport {
    override fun execute(request: UpcAuthHttpRequest): UpcAuthHttpResponse {
        if (!isCurrent()) throw JwxtAttemptInvalidated()
        val parsed = request.url.toHttpUrlOrNull()
            ?: throw UpcAuthTransportException(UpcAuthTransportFailure.PROTOCOL)
        if (parsed.scheme != "https" || parsed.host !in ALLOWED_HOSTS) {
            throw UpcAuthTransportException(UpcAuthTransportFailure.PROTOCOL)
        }
        val response = delegate.execute(request)
        if (!isCurrent()) throw JwxtAttemptInvalidated()
        return response
    }

    companion object {
        private val ALLOWED_HOSTS = setOf(UpcJwxtAuthEndpoints.CAS_HOST, UpcJwxtAuthEndpoints.HOST)
    }
}

internal fun hasValidHstsHeader(response: UpcAuthHttpResponse): Boolean {
    val values = response.headers["strict-transport-security"].orEmpty()
    return values.any { headerValue ->
        val directives = headerValue.split(';')
        directives.any { rawDirective ->
            val trimmed = rawDirective.trim()
            val eqIndex = trimmed.indexOf('=')
            if (eqIndex <= 0) return@any false
            val name = trimmed.substring(0, eqIndex).trim().lowercase(Locale.ROOT)
            if (name != "max-age") return@any false
            val rawValue = trimmed.substring(eqIndex + 1).trim().removeSurrounding("\"")
            val seconds = rawValue.toLongOrNull() ?: return@any false
            seconds > 0L
        }
    }
}

internal fun extractValidatedCasLoginUrl(ssoHtml: String): HttpUrl? {
    val match = CAS_LOGIN_URL_REGEX.find(ssoHtml) ?: return null
    val rawUrl = match.value.replace("&amp;", "&")
    if (hasAmbiguousPath(rawUrl)) return null
    val url = rawUrl.toHttpUrlOrNull() ?: return null
    if (url.scheme != "https" ||
        url.host != UpcJwxtAuthEndpoints.CAS_HOST ||
        url.port != 443 ||
        url.username.isNotEmpty() ||
        url.password.isNotEmpty() ||
        url.encodedPath != "/cas/login" ||
        url.fragment != null
    ) {
        return null
    }
    val names = url.queryParameterNames
    if ("service" !in names || names.any { it !in setOf("service", "from", "noAutoRedirect") }) {
        return null
    }
    if (names.any { url.queryParameterValues(it).size != 1 }) return null
    val decodedService = url.queryParameter("service") ?: return null
    if (!isValidJwxtServiceTarget(decodedService)) return null
    url.queryParameter("from")?.let { if (it != "wap") return null }
    url.queryParameter("noAutoRedirect")?.let { if (it != "1") return null }
    return url
}

private fun isValidJwxtServiceTarget(rawService: String): Boolean {
    if (hasAmbiguousPath(rawService)) return false
    val uri = runCatching { URI(rawService) }.getOrNull() ?: return false
    if (uri.rawUserInfo != null || uri.fragment != null || uri.rawQuery != null) return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    if (scheme != "http" && scheme != "https") return false
    if (uri.host?.lowercase(Locale.ROOT) != UpcJwxtAuthEndpoints.HOST) return false
    val allowedPort = if (scheme == "http") 80 else 443
    if (uri.port != -1 && uri.port != allowedPort) return false
    return uri.rawPath == UpcJwxtAuthEndpoints.SSO_PATH
}

internal fun validateAndNormalizeJwxtTicketCallback(
    rawLocation: String,
    resolved: HttpUrl,
    hstsObserved: Boolean,
): HttpUrl? {
    if (hasAmbiguousPath(rawLocation)) return null
    if (resolved.host != UpcJwxtAuthEndpoints.HOST ||
        resolved.username.isNotEmpty() ||
        resolved.password.isNotEmpty() ||
        resolved.encodedPath != UpcJwxtAuthEndpoints.SSO_PATH ||
        resolved.fragment != null
    ) {
        return null
    }
    when (resolved.scheme) {
        "https" -> if (resolved.port != 443) return null
        "http" -> {
            if (!hstsObserved || resolved.port != 80) return null
        }
        else -> return null
    }
    if (resolved.queryParameterNames != setOf("ticket") ||
        resolved.queryParameterValues("ticket").size != 1
    ) {
        return null
    }
    val ticket = resolved.queryParameter("ticket") ?: return null
    if (!ticket.startsWith("ST-") ||
        ticket.length !in 8..4096 ||
        ticket.any { it !in '\u0021'..'\u007e' }
    ) {
        return null
    }
    return resolved.newBuilder().scheme("https").port(443).build()
}

internal fun validateAndNormalizeJwxtHandoffTarget(
    base: HttpUrl,
    rawLocation: String,
    hstsObserved: Boolean,
): HttpUrl? {
    if (hasAmbiguousPath(rawLocation)) return null
    val resolved = resolveUrl(base.toString(), rawLocation) ?: return null
    if (resolved.host != UpcJwxtAuthEndpoints.HOST ||
        resolved.username.isNotEmpty() ||
        resolved.password.isNotEmpty() ||
        resolved.fragment != null
    ) {
        return null
    }
    when (resolved.scheme) {
        "https" -> if (resolved.port != 443) return null
        "http" -> {
            if (!hstsObserved || resolved.port != 80) return null
        }
        else -> return null
    }
    when (resolved.encodedPath) {
        UpcJwxtAuthEndpoints.SSO_PATH -> {
            if (resolved.querySize != 0) return null
        }
        UpcJwxtAuthEndpoints.LOGIN_TO_XK_PATH -> {
            val method = resolved.queryParameter("method")
            val ticket1 = resolved.queryParameter("ticket1")
            if (method.isNullOrBlank() || ticket1.isNullOrBlank()) return null
            if (resolved.queryParameterNames.any { it !in setOf("method", "ticket1") }) return null
            if (resolved.queryParameterNames.any { resolved.queryParameterValues(it).size != 1 }) return null
        }
        UpcJwxtAuthEndpoints.MAIN_PATH -> {
            if (resolved.querySize != 0) return null
        }
        else -> return null
    }
    return resolved.newBuilder().scheme("https").port(443).build()
}

private fun hasAmbiguousPath(raw: String): Boolean {
    if (raw.any { it <= ' ' || it == '\\' || it == '\u007f' }) return true
    val path = runCatching { URI(raw).rawPath }.getOrNull() ?: return true
    return path.split('/').any { it == "." || it == ".." } ||
        path.contains('%') ||
        path.contains("//")
}

private fun isCasNavigationStub(html: String): Boolean {
    val lowered = html.lowercase(Locale.ROOT)
    return "cas.upc.edu.cn/cas/login" in lowered ||
        ("cas.upc.edu.cn" in lowered && "location" in lowered)
}

private fun resolveUrl(base: String, raw: String): HttpUrl? {
    val baseUrl = base.toHttpUrlOrNull() ?: return null
    return try {
        baseUrl.resolve(raw)
    } catch (_: IllegalArgumentException) {
        null
    }
}

private val CAS_LOGIN_URL_REGEX = Regex(
    "https://cas\\.upc\\.edu\\.cn/cas/login\\?[^\"'\\s<>]+",
    RegexOption.IGNORE_CASE,
)
