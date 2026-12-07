package com.upcpocket.app.campusassistant

import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import org.junit.Assert.*
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LlmSafetyTest {
    @get:Rule val temp = TemporaryFolder()
    private val fakeCrypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(stored: ByteArray) = encrypt(stored)
    }
    @Test fun configIsBoundToHttpsOriginAndRemovedIndependently() {
        val file = File(temp.root, "campus/llm.enc")
        val store = CampusAssistantConfigStore(file, fakeCrypto)
        store.save("https://example.org/v1/chat/completions", "model", "secret", "custom_openai_compatible")
        assertFalse(file.readText().contains("secret"))
        assertEquals("https://example.org", store.load()!!.boundOrigin)
        store.remove()
        assertNull(store.load())
        assertThrows(IllegalArgumentException::class.java) { store.save("http://example.org/v1", "model", "secret", "custom_openai_compatible") }
    }
    @Test fun planRejectsUnknownToolAndFields() {
        val good = """{"choices":[{"message":{"tool_calls":[{"function":{"name":"plan_queries","arguments":"{\"intents\":[{\"toolId\":\"card.balance\",\"arguments\":{}}]}"}}]}}]}"""
        assertTrue(parsePlan(good, setOf("card.balance")) is PlanOutcome.Success)
        assertEquals(PlanOutcome.InvalidResponse, parsePlan(good, setOf("calendar.query")))
        val extra = """{"choices":[{"message":{"content":"{\"intents\":[],\"unexpected\":true}"}}]}"""
        assertEquals(PlanOutcome.InvalidResponse, parsePlan(extra, emptySet()))
    }
    @Test fun oneRequestContainsOnlyQuestionAndMenuAndNeverFollowsRedirect() = runTest {
        val store = CampusAssistantConfigStore(File(temp.root, "model.enc"), fakeCrypto)
        store.save("https://model.example/v1/chat/completions", "model", "secret", "custom_openai_compatible")
        val captured = mutableListOf<okhttp3.Request>()
        var bodyText = ""
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            captured.add(request)
            bodyText = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(302).message("redirect")
                .header("Location", "https://other.example/steal")
                .body("".toResponseBody("application/json".toMediaType())).build()
        }
        val provider = OpenAiPlanner(store, OkHttpClient.Builder().addInterceptor(interceptor))
        val result = provider.plan(PlannerRequest("查询余额", listOf(PlannerTool("card.balance", "本人余额", buildJsonObject {})), ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))))
        assertEquals(PlanOutcome.Unavailable, result)
        assertEquals(1, captured.size)
        assertEquals("model.example", captured.single().url.host)
        assertEquals("Bearer secret", captured.single().header("Authorization"))
        assertTrue(bodyText.contains("查询余额"))
        assertFalse(bodyText.contains("个人余额结果标记"))
        assertFalse(bodyText.contains("secret"))
    }
}
