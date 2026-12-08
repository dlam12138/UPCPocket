package com.upcpocket.app.data.classroom

import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FreeClassroomCancellationTest {
    @Test fun queryAndDetailNeverStartHttpCalls() = runTest {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { calls++; error("must not reach HTTP") }.build()
        val repository = PublicFreeClassroomRepository(client, "https://closed-source.invalid")
        val date = LocalDate.of(2026, 12, 8)
        try { repository.query(FreeClassroomQuery(FreeClassroomCampus.TANGDAOWAN, date)); fail("must deny query") }
        catch (failure: IOException) { assertTrue(failure.message.orEmpty().contains("已闭源")) }
        try { repository.queryDetail("synthetic-room", date); fail("must deny detail") }
        catch (failure: IOException) { assertTrue(failure.message.orEmpty().contains("已闭源")) }
        assertEquals(0, calls)
    }
}
