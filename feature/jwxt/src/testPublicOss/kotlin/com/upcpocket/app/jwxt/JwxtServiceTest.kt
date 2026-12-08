package com.upcpocket.app.jwxt

import com.upcpocket.app.account.api.*
import com.upcpocket.app.jwxt.data.*
import com.upcpocket.app.upcauth.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class JwxtServiceTest {
    @Test fun openingAndLoadingNeverAuthenticateOrQuerySchool() = runTest {
        val account = ClosedJwxtTestAccount()
        val service = JwxtService(
            account,
            object : JwxtAuthenticator {
                override suspend fun authenticate(expectedAccountId: SchoolAccountId, expectedCredentialGeneration: Long): UpcJwxtAuthResult = error("must not authenticate")
                override fun clearSession() = Unit
            },
            SchoolAccountIdentityVerifier { _, _, _ -> error("must not verify school identity") },
            object : JwxtRemoteDataSource {
                override suspend fun get(session: JwxtSession, endpoint: JwxtEndpoint, query: Map<String, String>): String = error("must not query")
                override suspend fun postForm(session: JwxtSession, endpoint: JwxtEndpoint, form: Map<String, String>): String = error("must not query")
            },
            scope = backgroundScope,
        )
        service.openSection(JwxtSectionKind.GRADES)
        service.authenticateAndVerify()
        service.loadGrades()
        service.loadProfile()
        service.loadClassroomMeta()
        assertEquals(JwxtFailure.ACCESS_DENIED, service.state.value.sessionFailure)
        assertFalse(service.state.value.identityVerified)
        assertNull(service.state.value.interactionUrl)
        account.accountReference.value = null
        account.state.value = SchoolAccountState(status = SchoolAccountStatus.NOT_CONFIGURED)
        runCurrent()
        assertNull(service.state.value.owner)
        assertEquals(JwxtLoadState.Idle, service.state.value.grades)
    }
}

internal class ClosedJwxtTestAccount : SchoolAccountReferenceReader {
    override val state = MutableStateFlow(SchoolAccountState(status = SchoolAccountStatus.SAVED_UNVERIFIED, generation = AccountGeneration(1), savedAtEpochMillis = 1))
    override val accountReference = MutableStateFlow<SchoolAccountReference?>(SchoolAccountReference(SchoolAccountId("acct_synthetic_1"), AccountGeneration(1)))
}
