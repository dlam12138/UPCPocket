package com.upcpocket.app.data.power

import java.net.URLEncoder
import java.util.Locale
import com.upcpocket.app.account.api.StudentIdFormat

object PowerCampusEntries {
    const val TANGDAOWAN_URL = "http://dfcz.upc.edu.cn/ShiYou/Default.aspx"
    const val GUZHENKOU_URL = "http://shny.upc.edu.cn/ydd/sydxPay/payMobile?openId="

    fun guzhenkouUrl(studentId: String): String? =
        studentId.takeIf { it.all { c -> c in '0'..'9' || c in 'a'..'z' || c in 'A'..'Z' } && StudentIdFormat.isValid(it.uppercase(Locale.ROOT)) }
            ?.let { GUZHENKOU_URL + URLEncoder.encode(it, "UTF-8") }
}
