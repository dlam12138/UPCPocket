package com.upcpocket.app.jwxt.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.*
import com.upcpocket.app.jwxt.ClosedJwxtTestAccount
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.upcauth.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class JwxtScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @Test fun closedInterfaceIsExplicitAndDoesNotAuthenticate() {
        val service = JwxtService(
            ClosedJwxtTestAccount(),
            object : JwxtAuthenticator {
                override suspend fun authenticate(expectedAccountId: SchoolAccountId, expectedCredentialGeneration: Long): UpcJwxtAuthResult = error("must not authenticate")
                override fun clearSession() = Unit
            },
            SchoolAccountIdentityVerifier { _, _, _ -> error("must not verify") },
        )
        rule.setContent { MaterialTheme { JwxtScreen(service, {}, {}, {}) } }
        rule.onNodeWithText("该接口已闭源，公开版不提供在线查询").assertExists()
    }
}
