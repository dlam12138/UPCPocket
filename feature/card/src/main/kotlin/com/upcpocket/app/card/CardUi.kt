package com.upcpocket.app.card

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.remember
import com.upcpocket.app.account.api.SchoolStudentIdentity
import com.upcpocket.app.data.cardrecharge.CardRechargeService
import com.upcpocket.app.ui.ecard.CardRechargeScreen
import com.upcpocket.app.data.cardhistory.CardHistoryClient
import com.upcpocket.app.ui.ecard.CardHistoryScreen
import com.upcpocket.app.ui.ecard.CardBalanceDetailScreen
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginSection
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.ui.ecard.DirectCardBalanceSection
import java.time.YearMonth

/** Stable route used by the host's campus-card widget and overview tile. */
val CARD_BALANCE_ROUTE: PluginRouteId = PluginRouteId.parse("card.balance")

private val CARD_HISTORY_ROUTE: PluginRouteId = PluginRouteId.parse("card.history")

private data class InitialCardHistoryMonth(
    val month: YearMonth,
    val owner: SchoolStudentIdentity,
)

/**
 * A short-lived one-shot selection for opening history from a monthly aggregate.
 * It is bound to the current balance binding token and never enters a route or saved state.
 */
internal class CardHistoryMonthRequest(
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private data class Pending(
        val month: YearMonth,
        val bindingToken: String,
        val expiresAt: Long,
    )

    private var pending: Pending? = null
    private var expiryCallback: Runnable? = null

    @Synchronized
    fun request(month: YearMonth, bindingToken: String?) {
        clearLocked()
        if (bindingToken.isNullOrBlank()) return
        val request = Pending(month, bindingToken, clock() + REQUEST_LIFETIME_MILLIS)
        pending = request
        val callback = object : Runnable {
            override fun run() {
                synchronized(this@CardHistoryMonthRequest) {
                    if (pending === request) pending = null
                    if (expiryCallback === this) expiryCallback = null
                }
            }
        }
        expiryCallback = callback
        handler.postDelayed(callback, REQUEST_LIFETIME_MILLIS)
    }

    @Synchronized
    fun consume(bindingToken: String?): YearMonth? {
        val request = pending
        clearLocked()
        return request?.takeIf {
            !bindingToken.isNullOrBlank() &&
                it.bindingToken == bindingToken &&
                clock() < it.expiresAt
        }?.month
    }

    @Synchronized
    fun clear() = clearLocked()

    private fun clearLocked() {
        pending = null
        expiryCallback?.let(handler::removeCallbacks)
        expiryCallback = null
    }

    private companion object {
        const val REQUEST_LIFETIME_MILLIS = 30_000L
    }
}

/**
 * 余额插件在宿主首页贡献的内容。
 *
 * 宿主只决定区域位置、标题与“前往学校账号”的导航动作；查询目标、状态和清除
 * 余额缓存都留在插件内。
 */
internal class CardUi(
    private val service: CardBalanceService,
    private val history: CardHistoryClient? = null,
    private val recharge: CardRechargeService? = null,
) : PluginUiContributor {

    private val historyMonthRequest = CardHistoryMonthRequest()

    override val pluginId = CARD_PLUGIN_ID

    override fun contribute(registry: PluginUiRegistry) {
        val rechargeRoute = PluginRouteId.parse("card.recharge")
        recharge?.let { client ->
            registry.addPage(PluginPage(rechargeRoute, CARD_PLUGIN_ID) { host ->
                CardRechargeScreen(client, host::back, host::openSchoolAccountSettings, historyClient = history)
            })
            registry.addEntry(
                PluginEntry(
                    entryId = UiEntryId.parse("card.recharge"),
                    pluginId = CARD_PLUGIN_ID,
                    surface = UiSurface.SERVICE_DIRECTORY,
                    order = 10,
                    title = "校园卡充值",
                    subtitle = "微信充值",
                    icon = UiIcon.RECHARGE,
                    route = rechargeRoute,
                    category = UiCategory.LIFE,
                    keywords = "校园卡 充值 微信 饭卡 一卡通",
                ),
            )
        }
        history?.let { client ->
            registry.addPage(PluginPage(CARD_HISTORY_ROUTE, CARD_PLUGIN_ID) { host ->
                val initialSelection = remember(client) {
                    val expectedToken = service.bindingToken()
                    val expectedBinding = service.bindingStatus().binding
                    val month = historyMonthRequest.consume(expectedToken)
                    val owner = client.studentIdentity.value?.takeIf { candidate ->
                        expectedBinding?.let { binding ->
                            expectedToken != null && service.bindingToken() == expectedToken &&
                                binding.accountId.value == candidate.accountId.value &&
                                binding.studentId == candidate.studentId &&
                                binding.credentialGeneration.value == candidate.credentialGeneration.value
                        } == true
                    }
                    if (month != null && owner != null) InitialCardHistoryMonth(month, owner) else null
                }
                CardHistoryScreen(
                    client = client,
                    back = host::back,
                    accountSettings = host::openSchoolAccountSettings,
                    initialMonth = initialSelection?.month,
                    initialMonthOwner = initialSelection?.owner,
                )
            })
            registry.addEntry(
                PluginEntry(
                    entryId = UiEntryId.parse("card.history"),
                    pluginId = CARD_PLUGIN_ID,
                    surface = UiSurface.SERVICE_DIRECTORY,
                    order = 11,
                    title = "校园卡流水",
                    subtitle = "收支与账单",
                    icon = UiIcon.WALLET,
                    route = CARD_HISTORY_ROUTE,
                    category = UiCategory.LIFE,
                    keywords = "校园卡 流水 消费 记录 账单 收支",
                ),
            )
        }
        registry.addPage(PluginPage(CARD_BALANCE_ROUTE, CARD_PLUGIN_ID) { host ->
            CardBalanceDetailScreen(
                service = service,
                historyClient = history,
                hasRecharge = recharge != null,
                back = host::back,
                accountSettings = host::openSchoolAccountSettings,
                onOpenHistory = history?.let {
                    {
                        historyMonthRequest.clear()
                        host.open(CARD_HISTORY_ROUTE)
                    }
                },
                onOpenHistoryMonth = history?.let {
                    { month ->
                        historyMonthRequest.request(month, service.bindingToken())
                        host.open(CARD_HISTORY_ROUTE)
                    }
                },
                onOpenRecharge = recharge?.let { { host.open(rechargeRoute) } },
            )
        })
        registry.addSection(
            PluginSection(
                entryId = UiEntryId.parse("card.balance.section"),
                pluginId = CARD_PLUGIN_ID,
                surface = UiSurface.HOME_CARD,
                order = 0,
            ) { host ->
                DirectCardBalanceSection(
                    service = service,
                    onOpenAccountSettings = host::openSchoolAccountSettings,
                    onOpenHistory = history?.let {
                        {
                            historyMonthRequest.clear()
                            host.open(CARD_HISTORY_ROUTE)
                        }
                    },
                    onOpenRecharge = recharge?.let { { host.open(rechargeRoute) } },
                )
            },
        )
    }
}
