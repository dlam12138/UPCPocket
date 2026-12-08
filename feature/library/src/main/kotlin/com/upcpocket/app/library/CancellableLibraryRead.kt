package com.upcpocket.app.library

import com.upcpocket.app.data.library.LibrarySeatException
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class LibraryReadResponse(val status: Int, val body: String)

/** 在线读取已闭源；保留签名，不创建或发送任何请求。 */
@Suppress("UNUSED_PARAMETER")
internal object CancellableLibraryRead {
    private fun closed(): Nothing = throw LibrarySeatException("该接口已按安全要求闭源。")
    suspend fun seat(request: Request): LibraryReadResponse = closed()
    suspend fun chaoxing(request: Request): LibraryReadResponse = closed()
    internal suspend fun execute(client: OkHttpClient, request: Request): LibraryReadResponse = closed()
}
