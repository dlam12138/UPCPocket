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
