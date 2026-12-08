package com.upcpocket.app.data.ecard

import com.upcpocket.app.account.api.StudentIdFormat
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object DirectCardBalanceProtocol {
    const val ENDPOINT = "https://closed-source.invalid"

    fun validStudentId(value: String) = StudentIdFormat.isValid(value)

    fun form(@Suppress("UNUSED_PARAMETER") studentId: String): String {
        throw CampusCardException(
            "接学校相关部门通知，因安全因素，校园卡余额校内接口已闭源并停止在本开源项目中提供。",
            failureKind = DirectCardBalanceFailureKind.HTTP,
        )
    }

    fun parse(
        @Suppress("UNUSED_PARAMETER") body: String,
        @Suppress("UNUSED_PARAMETER") expectedId: String,
        @Suppress("UNUSED_PARAMETER") fetchedAt: Long,
    ): DirectCardSnapshot {
        throw CampusCardException(
            "接学校相关部门通知，因安全因素，校园卡余额校内接口已闭源并停止在本开源项目中提供。",
            failureKind = DirectCardBalanceFailureKind.HTTP,
        )
    }
}

internal fun requestDirectCardBalance(
    @Suppress("UNUSED_PARAMETER") form: String,
    @Suppress("UNUSED_PARAMETER") endpoint: String = DirectCardBalanceProtocol.ENDPOINT,
): String {
    throw CampusCardException(
        "接学校相关部门通知，因安全因素，校园卡余额校内接口已闭源并停止在本开源项目中提供。",
        failureKind = DirectCardBalanceFailureKind.HTTP,
    )
}
