package com.upcpocket.app.core

import android.app.Application
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.AccountInvalidationFailure
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.data.library.LibraryUser
import com.upcpocket.app.data.prefs.SchoolSessionStore
import com.upcpocket.app.platform.crypto.SessionCrypto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class LibraryDisabledInvalidationTest {

    private val testCrypto = object : SessionCrypto {
        override fun encrypt(plain: String): String =
            Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun decrypt(stored: String): String =
            String(Base64.decode(stored, Base64.NO_WRAP), Charsets.UTF_8)
    }

    @Test
    fun `disabled library fallback clears persisted library session when cookies succeed`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val accountId = SchoolAccountId("synthetic_account_a")
        val generation = AccountGeneration(1L)
        val store = SchoolSessionStore(context, testCrypto)
        assertTrue(
            store.saveLibrary(
                token = "synthetic-lib-token",
                user = LibraryUser("u1", "synthetic_user", "测试同学"),
                accountId = accountId,
                credentialGeneration = generation,
            ),
        )
        assertNotNull(store.loadLibrary(accountId, generation))

        val failure = invalidateDisabledLibraryAccountData(
            clearPersistedSession = { store.clear() },
            clearWebCookies = { true },
        )

        assertNull(failure)
        assertNull(store.loadLibrary(accountId, generation))
    }

    @Test
    fun `disabled library fallback reports failure so account keeps retry state when cleanup fails`() = runTest {
        val persistedFailure = invalidateDisabledLibraryAccountData(
            clearPersistedSession = { false },
            clearWebCookies = { true },
        )
        assertEquals(AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED, persistedFailure)

        val cookieTimeout = invalidateDisabledLibraryAccountData(
            clearPersistedSession = { true },
            clearWebCookies = { false },
        )
        assertEquals(AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT, cookieTimeout)

        val throwingFailure = invalidateDisabledLibraryAccountData(
            clearPersistedSession = { error("disk io error") },
            clearWebCookies = { true },
        )
        assertEquals(AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED, throwingFailure)
    }
}
