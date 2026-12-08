package com.upcpocket.app.shiguang

import java.math.BigDecimal
import java.net.URI
import java.net.URLDecoder


/** 校内在线实现已闭源；调用明确失败，不解析响应或发起网络请求。 */
@Suppress("UNUSED_PARAMETER")
internal object ShiguangProtocol {

    fun list(html: String, page: Int): ShiguangPage { throw ShiguangException(ShiguangFailure.ACCESS_DENIED) }

    fun detail(html: String): ShiguangDetail { throw ShiguangException(ShiguangFailure.ACCESS_DENIED) }

    fun summary(html: String): ShiguangSummary { throw ShiguangException(ShiguangFailure.ACCESS_DENIED) }

    internal fun isLogin(html: String): Boolean { throw ShiguangException(ShiguangFailure.ACCESS_DENIED) }
}
