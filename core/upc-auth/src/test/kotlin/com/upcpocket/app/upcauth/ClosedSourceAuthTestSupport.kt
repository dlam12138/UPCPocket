package com.upcpocket.app.upcauth

import com.upcpocket.app.account.RestrictedSchoolCredentialUse
import com.upcpocket.app.account.SchoolCredentialAccess
import com.upcpocket.app.account.SchoolCredentialFailure
import com.upcpocket.app.account.SchoolCredentialUseResult
import com.upcpocket.app.account.SchoolLoginCredential
import com.upcpocket.app.account.api.SchoolAccountId

internal class RecordingCredentialAccess : SchoolCredentialAccess {
    var calls = 0

    @RestrictedSchoolCredentialUse
    override suspend fun <T> withLoginCredential(
        block: suspend (SchoolLoginCredential) -> T,
    ): SchoolCredentialUseResult<T> {
        calls++
        return SchoolCredentialUseResult.Failure(SchoolCredentialFailure.UNAVAILABLE)
    }

    companion object {
        val ACCOUNT_ID = SchoolAccountId("acct_synthetic_account")
    }
}
