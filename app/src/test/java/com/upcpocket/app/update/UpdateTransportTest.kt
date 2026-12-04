package com.upcpocket.app.update

import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateTransportTest {
    @Test
    fun cancellingFetchDuringBodyReadClosesConnection() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 10_000
            val executor = Executors.newSingleThreadExecutor()
            val responseStarted = CountDownLatch(1)
            val connectionClosed = executor.submit<Boolean> {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val input = socket.getInputStream()
                    // Consume the HTTP request headers before sending a deliberately incomplete body.
                    var headerEnd = 0
                    while (headerEnd < 4) {
                        val byte = input.read()
                        check(byte >= 0)
                        headerEnd = when {
                            headerEnd == 0 && byte == 13 -> 1
                            headerEnd == 1 && byte == 10 -> 2
                            headerEnd == 2 && byte == 13 -> 3
                            headerEnd == 3 && byte == 10 -> 4
                            byte == 13 -> 1
                            else -> 0
                        }
                    }
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nx".toByteArray(Charsets.US_ASCII))
                        flush()
                    }
                    responseStarted.countDown()
                    try {
                        input.read() == -1
                    } catch (_: SocketException) {
                        true
                    }
                }
            }
            try {
                val source = UpdateSource(
                    id = "loopback",
                    label = "loopback",
                    baseUrl = "http://127.0.0.1:${server.localPort}",
                    publicKeyBase64 = "unused",
                    cleartextAllowed = true,
                    allowedRedirectHosts = setOf("127.0.0.1"),
                )
                val request = async { HttpUpdateTransport().fetch(source.metadataUrl(), source, 1024) }
                assertTrue(withContext(Dispatchers.IO) { responseStarted.await(5, TimeUnit.SECONDS) })
                withTimeout(2_000) { request.cancelAndJoin() }
                assertTrue(request.isCancelled)
                assertTrue(withContext(Dispatchers.IO) { connectionClosed.get(5, TimeUnit.SECONDS) })
            } finally {
                executor.shutdownNow()
            }
        }
    }
}
