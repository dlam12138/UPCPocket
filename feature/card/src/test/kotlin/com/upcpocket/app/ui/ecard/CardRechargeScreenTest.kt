package com.upcpocket.app.ui.ecard

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.cardrecharge.CardRechargeServiceTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class CardRechargeScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @Test fun closedInterfaceIsShownWithoutPaymentAction() {
        val fixture = CardRechargeServiceTest.Fixture()
        rule.setContent { MaterialTheme { CardRechargeScreen(fixture.service, {}, {}) } }
        rule.waitUntil(5_000) { fixture.service.state.value.message?.contains("闭源") == true }
        rule.onNodeWithText("该接口已按安全要求闭源。").assertExists()
        rule.onNodeWithTag("recharge_submit").assertDoesNotExist()
        assertEquals(0, fixture.requests)
    }
}
