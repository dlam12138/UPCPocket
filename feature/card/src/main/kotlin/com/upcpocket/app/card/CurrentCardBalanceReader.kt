package com.upcpocket.app.card

import com.upcpocket.app.data.cardhistory.CardHistoryClient
import com.upcpocket.app.data.cardhistory.awaitCardReadResponse
import com.upcpocket.app.data.ecard.CampusCardException
import com.upcpocket.app.data.ecard.DirectCardBalanceProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed interface CurrentCardBalanceResult {
    data object VerificationRequired : CurrentCardBalanceResult
    data class Balance(val balanceCents: Long, val transitionCents: Long, val fetchedAt: Long) : CurrentCardBalanceResult
}

/** Accepts no identity parameter and never writes the home snapshot or sampling history. */
fun interface CurrentCardBalanceReader {
    suspend fun read(): CurrentCardBalanceResult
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

internal suspend fun readBalance(form: String, client: OkHttpClient = balanceClient): String {
    val request = Request.Builder().url(DirectCardBalanceProtocol.ENDPOINT)
        .header("Accept", "*/*").header("X-Requested-With", "XMLHttpRequest")
        .header("User-Agent", "UPC-Pocket/0.1.8").header("Cache-Control", "no-cache, no-store")
        .post(form.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType())).build()
    val response = client.newCall(request).awaitCardReadResponse(null, 256 * 1024)
    if (response.code != 200 || response.body == null) throw CampusCardException("校园卡服务暂时不可用，请稍后重试")
    return response.body
}
