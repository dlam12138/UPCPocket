package com.upcpocket.app.data.power

import java.io.IOException
import java.math.BigDecimal

/** 唐岛湾宿舍电量校内协议已于 2026-12-08 按安全要求闭源；公开版仅保留数据模型与 fail-closed 契约。 */
object ElectricityProtocol {

    const val HOST = "https://closed-source.invalid"
    const val PAGE_PATH = ""
    const val NEUTRAL_CODE = "0"

    data class Form(
        val viewState: String,
        val viewStateGenerator: String,
        val eventValidation: String,
        val buildings: List<String>,
    )

    data class Candidate(
        val systemNo: String,
        val building: String,
        val room: String,
    )

    data class Reading(
        val building: String,
        val room: String,
        val systemNo: String,
        val kwh: BigDecimal,
    )

    sealed interface Outcome {
        data class Success(val reading: Reading) : Outcome
        data class Ambiguous(val candidates: List<Candidate>) : Outcome
    }

    class PageException(message: String, val kind: Kind) : IOException(message) {
        enum class Kind {
            AUTH_REQUIRED,
            FORMAT_CHANGED,
            ROOM_NOT_FOUND,
        }
    }

    fun parseForm(@Suppress("UNUSED_PARAMETER") html: String): Form =
        throw PageException("接学校相关部门通知，因安全因素，宿舍电量校内接口已闭源并停止在本开源项目中提供。", PageException.Kind.FORMAT_CHANGED)

    fun parseResult(
        @Suppress("UNUSED_PARAMETER") html: String,
        @Suppress("UNUSED_PARAMETER") requestedRoom: String,
    ): Outcome =
        throw PageException("接学校相关部门通知，因安全因素，宿舍电量校内接口已闭源并停止在本开源项目中提供。", PageException.Kind.FORMAT_CHANGED)

    fun parseCandidates(@Suppress("UNUSED_PARAMETER") html: String): List<Candidate> = throw PageException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。", PageException.Kind.FORMAT_CHANGED)

    fun parseKwh(@Suppress("UNUSED_PARAMETER") raw: String): BigDecimal =
        throw PageException("接学校相关部门通知，因安全因素，宿舍电量校内接口已闭源并停止在本开源项目中提供。", PageException.Kind.FORMAT_CHANGED)

    fun formBody(
        @Suppress("UNUSED_PARAMETER") form: Form,
        @Suppress("UNUSED_PARAMETER") building: String,
        @Suppress("UNUSED_PARAMETER") room: String,
    ): String =
        throw PageException("接学校相关部门通知，因安全因素，宿舍电量校内接口已闭源并停止在本开源项目中提供。", PageException.Kind.FORMAT_CHANGED)
}
