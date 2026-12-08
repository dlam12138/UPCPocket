package com.upcpocket.app.ui.ecard

import com.upcpocket.app.data.ecard.offlineBalanceRepository
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.card.CardBalanceService
import com.upcpocket.app.card.CardInputStore
import com.upcpocket.app.data.ecard.DirectCardBalanceRepository
import com.upcpocket.app.data.ecard.DirectCardBalanceStore
import com.upcpocket.app.data.ecard.FakeAccountIdentity
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.CustomCardBackground
import com.upcpocket.app.ui.theme.LocalCustomCardBackground
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class CardBalanceHeroStyleTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val temp = TemporaryFolder()

    private class MemoryInput : CardInputStore {
        override val studentId: Flow<String> = MutableStateFlow("")
        override suspend fun save(studentId: String) = Unit
        override suspend fun clear() = Unit
    }

    @Test
    fun upcStyleRendersEmblemWatermarkAndBadgeOnBalanceHeroCard() {
        val account = FakeAccountIdentity().also { it.bind(studentId = "2099000999") }
        val directory = temp.newFolder()
        val service = CardBalanceService(
            repositoryProvider = {
                offlineBalanceRepository(
                    store = DirectCardBalanceStore(directory),
                    account = account,
                    request = { """{"fixtureStatus":"0","fixtureItems":[]}""" },
                )
            },
            account = account,
            legacyInput = MemoryInput(),
            onSnapshotChanged = {},
        )
        var style by mutableStateOf(UiStyle.MATERIAL3)

        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides style) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT) {
                    CardBalanceDetailScreen(
                        service = service,
                        historyClient = null,
                        hasRecharge = false,
                        back = {},
                        accountSettings = {},
                        onOpenHistory = null,
                        onOpenHistoryMonth = null,
                        onOpenRecharge = null,
                    )
                }
            }
        }

        rule.waitForIdle()
        rule.onNodeWithTag("card_balance_upc_emblem").assertDoesNotExist()
        rule.onNodeWithTag("card_balance_upc_emblem_badge").assertDoesNotExist()

        rule.runOnIdle { style = UiStyle.UPC }
        rule.waitForIdle()
        rule.onNodeWithTag("card_balance_upc_emblem").assertIsDisplayed()
        rule.onNodeWithTag("card_balance_upc_emblem_badge").assertIsDisplayed()
    }

    @Test
    fun customCardBackgroundRendersImageOnBalanceHeroCard() {
        val account = FakeAccountIdentity().also { it.bind(studentId = "2099000999") }
        val directory = temp.newFolder()
        val service = CardBalanceService(
            repositoryProvider = {
                offlineBalanceRepository(
                    store = DirectCardBalanceStore(directory),
                    account = account,
                    request = { """{"fixtureStatus":"0","fixtureItems":[]}""" },
                )
            },
            account = account,
            legacyInput = MemoryInput(),
            onSnapshotChanged = {},
        )
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(19, 63, 98))
        }.asImageBitmap()
        var customBackground by mutableStateOf<CustomCardBackground?>(null)

        rule.setContent {
            CompositionLocalProvider(
                LocalUiStyle provides UiStyle.UPC,
                LocalCustomCardBackground provides customBackground,
            ) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT) {
                    CardBalanceDetailScreen(
                        service = service,
                        historyClient = null,
                        hasRecharge = false,
                        back = {},
                        accountSettings = {},
                        onOpenHistory = null,
                        onOpenHistoryMonth = null,
                        onOpenRecharge = null,
                    )
                }
            }
        }

        rule.waitForIdle()
        rule.onNodeWithTag("card_balance_custom_background").assertDoesNotExist()

        rule.runOnIdle { customBackground = CustomCardBackground(image = bitmap, opacity = 0.75f) }
        rule.waitForIdle()
        rule.onNodeWithTag("card_balance_custom_background").assertIsDisplayed()
        rule.onNodeWithTag("card_balance_upc_emblem").assertDoesNotExist()
    }
}
