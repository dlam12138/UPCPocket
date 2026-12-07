package com.upcpocket.app.library

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class LibraryReadResponse(val status: Int, val body: String)

/** Used only by the assistant read facade; reservation transports remain unchanged. */
internal object CancellableLibraryRead {
    private val seat = client(10)
    private val chaoxing = client(15)
    private fun client(connectSeconds: Long) = OkHttpClient.Builder().followRedirects(false)
        .followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(connectSeconds, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    suspend fun seat(request: Request): LibraryReadResponse = execute(seat, request)
    suspend fun chaoxing(request: Request): LibraryReadResponse = execute(chaoxing, request)

    internal suspend fun execute(client: OkHttpClient, request: Request): LibraryReadResponse =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            if (!continuation.isActive) return@suspendCancellableCoroutine
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }
                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            val output = ByteArrayOutputStream()
                            it.body?.byteStream()?.use { stream ->
                                val buffer = ByteArray(8192)
                                while (true) {
                                    val n = stream.read(buffer)
                                    if (n < 0) break
                                    if (output.size() + n > 2 * 1024 * 1024) throw IOException("学校响应过大")
                                    output.write(buffer, 0, n)
                                }
                            }
                            LibraryReadResponse(it.code, output.toString(Charsets.UTF_8.name()))
                        }
                    })
                }
            })
        }
}
