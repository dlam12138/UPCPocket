package com.upcpocket.app.ui.ecard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.SchoolAccountStudentIdentityReader
import com.upcpocket.app.account.api.SchoolStudentIdentity
import com.upcpocket.app.card.CardBalanceService
import com.upcpocket.app.card.CardInputStore
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.DirectCardBalanceRepository
import com.upcpocket.app.data.ecard.DirectCardBalanceStore
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.data.ecard.StoredCardMonthlySummary
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import java.io.File
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Debug-only README screenshot preview for [CardBalanceDetailScreen].
 * Uses exclusively synthetic in-cache data; never touches real accounts or network.
 */
class CardBalancePreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", false)
        val uiStyle = intent.getStringExtra("style")
            ?.let { name -> UiStyle.entries.firstOrNull { it.name == name } }
            ?: UiStyle.UPC
        val preset = intent.getStringExtra("preset")
            ?.let { name -> ThemePreset.entries.firstOrNull { it.name == name } }
            ?: ThemePreset.UPC_BLUE

        val previewDir = File(cacheDir, "readme-card-preview").apply {
            deleteRecursively()
            mkdirs()
        }
        val accountId = SchoolAccountId("preview_readme_card")
        val studentId = "2099000999"
        val generation = AccountGeneration(1L)
        val binding = CardBalanceBinding(accountId, studentId, generation)
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L

        val store = DirectCardBalanceStore(previewDir)
        val sampleCents = listOf(18640L, 17390L, 16520L, 15280L, 14410L, 13630L, 12850L)
        sampleCents.forEachIndexed { index, cents ->
            val ts = now - (sampleCents.lastIndex - index) * dayMs
            store.appendBalanceSample(
                DirectCardSnapshot(
                    accountId = accountId.value,
                    studentId = studentId,
                    credentialGeneration = generation.value,
                    balanceCents = cents,
                    transitionCents = 0L,
                    fetchedAt = ts,
                ),
            )
        }
        store.saveCurrent(
            DirectCardSnapshot(
                accountId = accountId.value,
                studentId = studentId,
                credentialGeneration = generation.value,
                balanceCents = 12850L,
                transitionCents = 0L,
                fetchedAt = now,
            ),
        )
        val thisMonth = YearMonth.now(ZoneId.of("Asia/Shanghai"))
        val summaries = mapOf(
            thisMonth.minusMonths(2) to StoredCardMonthlySummary(thisMonth.minusMonths(2), 41250L, 50000L, 28, now),
            thisMonth.minusMonths(1) to StoredCardMonthlySummary(thisMonth.minusMonths(1), 45800L, 50000L, 31, now),
            thisMonth to StoredCardMonthlySummary(thisMonth, 38640L, 50000L, 24, now),
        )
        store.mergeMonthlySummaries(binding, summaries)

        val account = PreviewCardAccount(accountId, studentId, generation)
        val service = CardBalanceService(
            repositoryProvider = {
                DirectCardBalanceRepository(
                    store = store,
                    account = account,
                    typedSnapshotReader = { current, ts ->
                        DirectCardSnapshot(
                            accountId = current.accountId.value,
                            studentId = current.studentId,
                            credentialGeneration = current.credentialGeneration.value,
                            balanceCents = 12850L,
                            transitionCents = 0L,
                            fetchedAt = ts,
                        )
                    },
                    request = { error("Preview never performs network requests") },
                )
            },
            account = account,
            legacyInput = object : CardInputStore {
                override val studentId: Flow<String> = MutableStateFlow("")
                override suspend fun save(studentId: String) = Unit
                override suspend fun clear() = Unit
            },
            onSnapshotChanged = {},
        )

        setContent {
            CompositionLocalProvider(LocalUiStyle provides uiStyle) {
                UpcPocketTheme(
                    darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT,
                    preset = preset,
                    uiStyle = uiStyle,
                ) {
                    val lightBars = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                    LaunchedEffect(lightBars) {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = lightBars
                            isAppearanceLightNavigationBars = lightBars
                        }
                    }
                    GlassEnvironment {
                        CardBalanceDetailScreen(
                            service = service,
                            historyClient = null,
                            hasRecharge = true,
                            back = ::finish,
                            accountSettings = {},
                            onOpenHistory = {},
                            onOpenHistoryMonth = {},
                            onOpenRecharge = {},
                        )
                    }
                }
            }
        }
    }
}

private class PreviewCardAccount(
    accountId: SchoolAccountId,
    studentId: String,
    generation: AccountGeneration,
) : SchoolAccountStudentIdentityReader {
    override val state: StateFlow<SchoolAccountState> = MutableStateFlow(
        SchoolAccountState(
            status = SchoolAccountStatus.SAVED_UNVERIFIED,
            generation = generation,
            maskedAccount = "20••••99",
            maskedStudentId = "20••••99",
            studentIdAvailable = true,
            savedAtEpochMillis = 1_760_000_000_000L,
        ),
    )
    override val studentIdentity: StateFlow<SchoolStudentIdentity?> = MutableStateFlow(
        SchoolStudentIdentity(accountId, studentId, generation),
    )
}
