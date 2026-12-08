package com.upcpocket.app.data.cardrecharge

import com.upcpocket.app.platform.diagnostics.DiagnosticTransportSnapshot
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request

/** 校园卡充值准备读取策略已于 2026-12-08 闭源，公开版固定拦截。 */
internal object CardRechargePreparationReadPolicy {
    fun allows(@Suppress("UNUSED_PARAMETER") request: Request): Boolean = false
}

internal class CardRechargeReadFailure(
    val stage: String,
    val transport: DiagnosticTransportSnapshot?,
) : IOException(stage)

/** 保留调用契约；不执行请求、解析学校响应或调用传输回调。 */
@Suppress("UNUSED_PARAMETER")
internal class CardRechargeReadTransport(client: OkHttpClient) {
    suspend fun get(
        request: Request,
        onTransport: (DiagnosticTransportSnapshot?) -> Unit = {},
    ): RechargeResponse = throw CardRechargeReadFailure("CLOSED_SOURCE", null)
}
