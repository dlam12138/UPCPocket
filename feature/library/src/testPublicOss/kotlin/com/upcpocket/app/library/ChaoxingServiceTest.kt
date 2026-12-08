package com.upcpocket.app.library

import org.junit.Assert.*
import org.junit.Test

class ChaoxingServiceTest {
    @Test fun closedAuthenticationCannotPublishSession() = kotlinx.coroutines.runBlocking {
        val account = object : com.upcpocket.app.account.api.SchoolAccountReferenceReader {
            override val state = kotlinx.coroutines.flow.MutableStateFlow(com.upcpocket.app.account.api.SchoolAccountState(com.upcpocket.app.account.api.SchoolAccountStatus.SAVED_UNVERIFIED, com.upcpocket.app.account.api.AccountGeneration(1)))
            override val accountReference = kotlinx.coroutines.flow.MutableStateFlow<com.upcpocket.app.account.api.SchoolAccountReference?>(com.upcpocket.app.account.api.SchoolAccountReference(com.upcpocket.app.account.api.SchoolAccountId("fixture_account"), com.upcpocket.app.account.api.AccountGeneration(1)))
        }
        val service = ChaoxingService(com.upcpocket.app.data.chaoxing.ChaoxingRepository(), account, account,
            com.upcpocket.app.account.api.SchoolAccountIdentityVerifier { _, _, _ -> error("must not verify") },
            ChaoxingAccountAuthenticator { _, _ -> ChaoxingAccountAuthResult.Failure(ChaoxingAuthFailure.ACCESS_DENIED) }, { true })
        val result = service.loginWithSavedAccount()
        assertEquals(ChaoxingLoginResult.Failure(ChaoxingAuthFailure.ACCESS_DENIED), result)
        assertNull(service.session.value)
    }
}
