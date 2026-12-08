@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.data.classroom

import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import okhttp3.OkHttpClient

internal const val CLASSROOM_CLOSED_MESSAGE = "该接口已闭源，公开版不提供在线教室查询。"

/** 保留本机条件与结果契约，不创建网络请求。 */
class PublicFreeClassroomRepository internal constructor(
    private val http: OkHttpClient,
    private val endpoint: String,
) : FreeClassroomRepository, FreeClassroomDetailRepository {
    constructor() : this(OkHttpClient(), "https://closed-source.invalid")
    override suspend fun query(query: FreeClassroomQuery): FreeClassroomResult =
        throw IOException(CLASSROOM_CLOSED_MESSAGE)
    override suspend fun queryDetail(roomCode: String, date: LocalDate): FreeClassroomDaySchedule =
        throw IOException(CLASSROOM_CLOSED_MESSAGE)
}

internal object FreeClassroomProtocol {
    fun formBody(query: FreeClassroomQuery): String = throw IOException(CLASSROOM_CLOSED_MESSAGE)
    fun parse(body: String, query: FreeClassroomQuery, fetchedAt: Instant): FreeClassroomResult =
        throw IOException(CLASSROOM_CLOSED_MESSAGE)
}
