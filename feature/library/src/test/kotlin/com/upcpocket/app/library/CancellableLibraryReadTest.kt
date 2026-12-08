package com.upcpocket.app.library

import com.upcpocket.app.data.library.LibrarySeatException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class CancellableLibraryReadTest {
    @Test fun closedReadNeverInvokesInjectedClient() = runBlocking {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { calls++; error("must not send") }.build()
        val request = Request.Builder().url("https://example.invalid/read").build()
        assertTrue(runCatching { CancellableLibraryRead.execute(client, request) }.exceptionOrNull() is LibrarySeatException)
        assertTrue(runCatching { CancellableLibraryRead.seat(request) }.exceptionOrNull() is LibrarySeatException)
        assertTrue(runCatching { CancellableLibraryRead.chaoxing(request) }.exceptionOrNull() is LibrarySeatException)
        assertEquals(0, calls)
    }
}
