package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.SchoolAccountRepository
import com.upcpocket.app.account.api.SchoolAccountInvalidator
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.SchoolAccountWriteResult
import com.upcpocket.app.campusassistant.CampusAssistantConfigStore
import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Uses real host invalidation and repository deletion; synthetic crypto is limited to this test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CampusAssistantAccountIsolationTest {
    @Test fun deletingSchoolAccountPreservesModelConfiguration() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            AppGraph.init(context)
            AppGraph.startPlugins()
            val crypto = object : ByteCrypto {
                override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
                override fun decrypt(stored: ByteArray) = encrypt(stored)
            }
            val config = CampusAssistantConfigStore(File(context.noBackupFilesDir, "campus-assistant/llm-config-v1.enc"), crypto)
            config.save("https://example.org/v1/chat/completions", "test-model", "synthetic-key", "custom_openai_compatible")
            val repository = SchoolAccountRepository(
                directory = File(context.noBackupFilesDir, "account-isolation-test"),
                crypto = crypto,
                invalidators = listOf(SchoolAccountInvalidator { AppGraph.invalidateSchoolAccountData(it) }),
            )
            assertEquals(SchoolAccountWriteResult.Success, repository.save("synthetic-user", "synthetic-password".toCharArray()))
            assertEquals(SchoolAccountWriteResult.Success, repository.delete())
            assertEquals(SchoolAccountStatus.NOT_CONFIGURED, repository.state.value.status)
            assertEquals("synthetic-key", config.load()?.apiKey)
            assertEquals("https://example.org", config.load()?.boundOrigin)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
