package com.upcpocket.app.card

import com.upcpocket.app.data.cardhistory.CardHistoryClient
import com.upcpocket.app.data.cardhistory.awaitCardReadResponse
import com.upcpocket.app.data.ecard.CampusCardException
import com.upcpocket.app.data.ecard.DirectCardBalanceProtocol
import com.upcpocket.app.data.ecard.DirectCardBalanceFailureKind
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.platform.RefreshInvalidatedException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed interface CurrentCardBalanceResult {
    data object VerificationRequired : CurrentCardBalanceResult
    data class Balance(val balanceCents: Long, val transitionCents: Long, val fetchedAt: Long, val stale: Boolean = false) : CurrentCardBalanceResult
}

/** Accepts no identity parameter; uses the same current-account refresh as the home screen. */
fun interface CurrentCardBalanceReader {
    suspend fun read(): CurrentCardBalanceResult

    /** Same-account cache only; usable after the scheduler cancels a timed-out refresh. */
    suspend fun cachedRead(): CurrentCardBalanceResult.Balance? = null
}

internal class ServiceCurrentCardBalanceReader(private val service: CardHostAccess) : CurrentCardBalanceReader {
    override suspend fun cachedRead(): CurrentCardBalanceResult.Balance? {
        val token = service.bindingToken() ?: return null
        val snapshot = service.cached()
        if (service.bindingToken() != token) throw RefreshInvalidatedException()
        return snapshot?.let {
            CurrentCardBalanceResult.Balance(it.balanceCents, it.transitionCents, it.fetchedAt, stale = true)
        }
    }

    override suspend fun read(): CurrentCardBalanceResult {
        val token = service.bindingToken() ?: return CurrentCardBalanceResult.VerificationRequired
        fun requireCurrent() {
            if (service.bindingToken() != token) throw RefreshInvalidatedException()
        }
        fun result(value: DirectCardSnapshot, stale: Boolean) = CurrentCardBalanceResult.Balance(
            value.balanceCents, value.transitionCents, value.fetchedAt, stale,
        )
        return try {
            val snapshot = service.refreshCurrent(token)
            requireCurrent()
            result(snapshot, false)
        } catch (error: IOException) {
            // Schema/storage/cleanup failures must never be disguised as a network outage.
            if (error is CampusCardException && error.failureKind != DirectCardBalanceFailureKind.NETWORK) throw error
            requireCurrent()
            val cached = service.cached()
            requireCurrent()
            if (cached == null) throw error
            result(cached, true)
        }
    }
}

internal class VerifiedCurrentCardBalanceReader(
    private val history: CardHistoryClient?,
    private val request: suspend (String) -> String = { readBalance(it) },
) : CurrentCardBalanceReader {
    override suspend fun read(): CurrentCardBalanceResult = withContext(Dispatchers.IO) {
        val client = history ?: return@withContext CurrentCardBalanceResult.VerificationRequired
        val proof = client.recentVerification() ?: return@withContext CurrentCardBalanceResult.VerificationRequired
        val raw = request(DirectCardBalanceProtocol.form(proof.owner.studentId))
        val snapshot = DirectCardBalanceProtocol.parse(raw, proof.owner.studentId, System.currentTimeMillis())
        if (!client.isVerificationCurrent(proof)) return@withContext CurrentCardBalanceResult.VerificationRequired
        CurrentCardBalanceResult.Balance(snapshot.balanceCents, snapshot.transitionCents, snapshot.fetchedAt)
    }
}

private val balanceClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

internal suspend fun readBalance(
    @Suppress("UNUSED_PARAMETER") form: String,
    @Suppress("UNUSED_PARAMETER") client: OkHttpClient = balanceClient,
): String {
    throw CampusCardException(
        "接学校相关部门通知，因安全因素，校园卡余额校内接口已闭源并停止在本开源项目中提供。",
        failureKind = DirectCardBalanceFailureKind.HTTP,
    )
}
