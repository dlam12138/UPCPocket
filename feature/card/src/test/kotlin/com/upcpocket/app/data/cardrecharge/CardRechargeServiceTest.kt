package com.upcpocket.app.data.cardrecharge

import com.upcpocket.app.account.api.*
import com.upcpocket.app.data.cardhistory.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class CardRechargeServiceTest {
    internal class Account : SchoolAccountStudentIdentityReader {
        override val state=MutableStateFlow(SchoolAccountState(SchoolAccountStatus.SAVED_UNVERIFIED,AccountGeneration(1)))
        override val studentIdentity=MutableStateFlow<SchoolStudentIdentity?>(SchoolStudentIdentity(SchoolAccountId("fixture_account"),"2099999999",AccountGeneration(1)))
        fun rotate() {
            state.value = state.value.copy(generation = AccountGeneration(2))
            studentIdentity.value=studentIdentity.value!!.copy(credentialGeneration=AccountGeneration(2))
        }
    }
    internal class Store : RechargePendingStore {
        var value:RechargePending?=null
        override fun read(owner:SchoolStudentIdentity)=value?.takeIf {it.owner.accountId==owner.accountId && it.owner.studentId==owner.studentId}
        override fun save(record:RechargePending){value=record}
        override fun remove(record:RechargePending){if(value?.attemptId==record.attemptId)value=null}
        override fun forget(owner:SchoolStudentIdentity){if(read(owner)!=null)value=null}
        override fun clearAll(){value=null}
    }

    internal class Fixture(pendingStore: RechargePendingStore? = null) {
        val account = Account()
        val store = Store()
        val history = CardHistoryClient(account, CardHistoryAuthenticator { error("closed authentication must not be invoked") })
        var requests = 0
        val createPosts: Int get() = 0
        val payPosts: Int get() = 0
        val transport = RechargeTransport { _, _, _ -> requests++; throw RechargeFailure("CLOSED_SOURCE") }
        val service = CardRechargeService(history, pendingStore ?: store, transport)
    }

    @Test fun closedPreparationNeverSendsAnOrderOrReadsSchoolConfiguration() = kotlinx.coroutines.runBlocking {
        val account = com.upcpocket.app.data.ecard.FakeAccountIdentity().also { it.bind() }
        var requests = 0
        val transport = RechargeTransport { _, _, _ -> requests++; error("must not send") }
        val owner = account.studentIdentity.value!!
        val session = com.upcpocket.app.data.cardhistory.CardRechargeSession(owner, "synthetic", { true })
        val error = runCatching { CardRechargeApi(transport) { true }.prepare(session) }.exceptionOrNull()
        assertEquals("CLOSED_SOURCE", (error as RechargeFailure).stage)
        assertEquals(0, requests)
    }
}
