package com.upcpocket.app.data.cardrecharge

import com.upcpocket.app.data.card.CardDiagnostics
import com.upcpocket.app.data.cardhistory.CardRechargeSession
import com.upcpocket.app.platform.diagnostics.DiagnosticTransportSnapshot
import okhttp3.OkHttpClient

internal data class RechargeResponse(
    val status: Int,
    val body: String,
    val location: String? = null,
    val transportSnapshot: DiagnosticTransportSnapshot? = null,
)

internal fun interface RechargeTransport {
    fun request(url: String, fields: Map<String, String>?, token: String?): RechargeResponse

    suspend fun preparationGet(
        url: String,
        token: String?,
        onTransport: (DiagnosticTransportSnapshot?) -> Unit,
    ): RechargeResponse = request(url, null, token)
}

/** 公开版充值传输已闭源并固定拦截网络调用。 */
internal class RechargeHttpTransport(
    @Suppress("UNUSED_PARAMETER") private val client: OkHttpClient = OkHttpClient(),
) : RechargeTransport {
    override suspend fun preparationGet(
        @Suppress("UNUSED_PARAMETER") url: String,
        @Suppress("UNUSED_PARAMETER") token: String?,
        @Suppress("UNUSED_PARAMETER") onTransport: (DiagnosticTransportSnapshot?) -> Unit,
    ): RechargeResponse = throw RechargeFailure("CLOSED_SOURCE")

    override fun request(
        @Suppress("UNUSED_PARAMETER") url: String,
        @Suppress("UNUSED_PARAMETER") fields: Map<String, String>?,
        @Suppress("UNUSED_PARAMETER") token: String?,
    ): RechargeResponse = throw RechargeFailure("CLOSED_SOURCE")
}

/** 校园卡充值校内 API 已于 2026-12-08 按安全要求闭源；公开版固定 fail-closed。 */
internal class CardRechargeApi(
    @Suppress("UNUSED_PARAMETER") private val transport: RechargeTransport = RechargeHttpTransport(),
    private val current: () -> Boolean,
) {
    private fun checkCurrent() {
        if (!current()) throw RechargeFailure("P-ACCOUNT")
    }

    suspend fun prepare(
        session: CardRechargeSession,
        @Suppress("UNUSED_PARAMETER") diagnostic: CardDiagnostics? = null,
    ): RechargePrepared {
        session.checkCurrent()
        checkCurrent()
        throw RechargeFailure("CLOSED_SOURCE")
    }

    fun create(
        session: CardRechargeSession,
        @Suppress("UNUSED_PARAMETER") prepared: RechargePrepared,
        @Suppress("UNUSED_PARAMETER") yuan: String,
        @Suppress("UNUSED_PARAMETER") diagnostic: CardDiagnostics = CardDiagnostics.begin(
            com.upcpocket.app.platform.diagnostics.DiagnosticDetail.CARD_ORDER_CREATE,
            com.upcpocket.app.platform.diagnostics.DiagnosticPhase.RESPONSE,
            pending = false,
        ),
    ): String {
        session.checkCurrent()
        checkCurrent()
        throw RechargeFailure("CLOSED_SOURCE")
    }

    fun pay(
        session: CardRechargeSession,
        @Suppress("UNUSED_PARAMETER") prepared: RechargePrepared,
        @Suppress("UNUSED_PARAMETER") pending: RechargePending,
        @Suppress("UNUSED_PARAMETER") onMethod: (String) -> Unit,
    ): String {
        session.checkCurrent()
        checkCurrent()
        throw RechargeFailure("CLOSED_SOURCE")
    }

    fun status(
        session: CardRechargeSession,
        @Suppress("UNUSED_PARAMETER") pending: RechargePending,
        @Suppress("UNUSED_PARAMETER") diagnostic: CardDiagnostics? = null,
    ): RechargeStatus {
        session.checkCurrent()
        checkCurrent()
        throw RechargeFailure("CLOSED_SOURCE")
    }
}
