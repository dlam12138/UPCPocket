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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `disabled library fallback clears persisted library session and both sets of cookies`() = runTest {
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

        val cookieClearances = mutableListOf<String>()
        val failure = invalidateLibraryAccountData(
            schoolBrowsersStopped = true,
            signOutLibrary = null,
            signOutChaoxing = null,
            clearPersistedSession = { store.clear() },
            clearSchoolCookies = { cookieClearances.add("school") },
            clearChaoxingCookies = { cookieClearances.add("chaoxing") },
        )

        assertNull(failure)
        assertNull(store.loadLibrary(accountId, generation))
        assertEquals(listOf("school", "chaoxing"), cookieClearances)
    }

    @Test
    fun `disabled library fallback reports failure so account keeps retry state when cleanup fails`() = runTest {
        val persistedFailure = invalidateLibraryAccountData(
            schoolBrowsersStopped = true,
            signOutLibrary = null,
            signOutChaoxing = null,
            clearPersistedSession = { false },
            clearSchoolCookies = { true },
            clearChaoxingCookies = { true },
        )
        assertEquals(AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED, persistedFailure)

        val cookieTimeout = invalidateLibraryAccountData(
            schoolBrowsersStopped = true,
            signOutLibrary = null,
            signOutChaoxing = null,
            clearPersistedSession = { true },
            clearSchoolCookies = { false },
            clearChaoxingCookies = { true },
        )
        assertEquals(AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT, cookieTimeout)

        val throwingFailure = invalidateLibraryAccountData(
            schoolBrowsersStopped = true,
            signOutLibrary = null,
            signOutChaoxing = null,
            clearPersistedSession = { error("disk io error") },
            clearSchoolCookies = { true },
            clearChaoxingCookies = { true },
        )
        assertEquals(AccountInvalidationFailure.PERSONAL_DATA_CLEAR_FAILED, throwingFailure)
    }

    @Test
    fun `disabled Chaoxing cookie cleanup is awaited and can be retried independently`() = runTest {
        val cleanupStarted = CompletableDeferred<Unit>()
        val cleanupResult = CompletableDeferred<Boolean>()
        val firstCleanup = async {
            invalidateLibraryAccountData(
                schoolBrowsersStopped = true,
                signOutLibrary = { true },
                signOutChaoxing = null,
                clearPersistedSession = { throw AssertionError("active library owns its session cleanup") },
                clearSchoolCookies = { throw AssertionError("active library owns its cookie cleanup") },
                clearChaoxingCookies = {
                    cleanupStarted.complete(Unit)
                    cleanupResult.await()
                },
            )
        }
        cleanupStarted.await()
        assertFalse(firstCleanup.isCompleted)
        cleanupResult.complete(false)
        assertEquals(AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT, firstCleanup.await())

        val retry = invalidateLibraryAccountData(
            schoolBrowsersStopped = true,
            signOutLibrary = { true },
            signOutChaoxing = null,
            clearPersistedSession = { throw AssertionError("active library owns its session cleanup") },
            clearSchoolCookies = { throw AssertionError("active library owns its cookie cleanup") },
            clearChaoxingCookies = { true },
        )
        assertNull(retry)
    }

    @Test
    fun `shared cookie cleanup waits for school browsers while Chaoxing still clears independently`() = runTest {
        var clearedChaoxingCookies = false
        val failure = invalidateLibraryAccountData(
            schoolBrowsersStopped = false,
            signOutLibrary = null,
            signOutChaoxing = null,
            clearPersistedSession = { true },
            clearSchoolCookies = { throw AssertionError("shared school WebView is still active") },
            clearChaoxingCookies = {
                clearedChaoxingCookies = true
                true
            },
        )
        assertTrue(clearedChaoxingCookies)
        assertEquals(AccountInvalidationFailure.COOKIE_CLEAR_TIMEOUT, failure)
    }
}
