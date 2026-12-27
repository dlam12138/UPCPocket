package com.upcpocket.app.campusassistant

import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LlmModelCatalogTest {
    @get:Rule val temp = TemporaryFolder()
    private val crypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray) = plain.copyOf()
        override fun decrypt(stored: ByteArray) = stored.copyOf()
    }

    @Test fun previewKeyAndSavedKeyStayOnTheirOriginAndRedirectIsRejected() = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            MockWebServer().use { other ->
                server.useHttps(serverCerts.sslSocketFactory(), false)
                other.useHttps(serverCerts.sslSocketFactory(), false)
                server.start(); other.start()
                val endpoint = server.url("/v1/chat/completions").toString()
                val store = CampusAssistantConfigStore(File(temp.root, "models.enc"), crypto, allowPrivateForTests = true)
                var transportFailure: String? = null
                val builder = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
                    .eventListener(object : EventListener() {
                        override fun callFailed(call: Call, ioe: IOException) { transportFailure = ioe.javaClass.simpleName }
                    })
                val catalog = LlmModelCatalog(store, builder, minIntervalMillis = 0, allowPrivateForTests = true)
                server.enqueue(MockResponse().setBody("""{"data":[{"id":"model-a","name":"Model A","context_window":131072},{"id":"preview-key"}]}"""))
                val result = catalog.fetch(endpoint, "preview-key")
                assertTrue("Model list TLS failed: $transportFailure; outcome=$result", result is ModelListOutcome.Success)
                val preview = result as ModelListOutcome.Success
                assertEquals(LlmModel("model-a", "Model A", 131072), preview.models.single())
                val request = server.takeRequest()
                assertEquals("/v1/models", request.path)
                assertEquals("Bearer preview-key", request.getHeader("Authorization"))
                assertEquals("GET", request.method)

                store.save(endpoint, "model-a", "saved-key", LlmPresets.CUSTOM.id)
                assertEquals(ModelListOutcome.MissingKey, catalog.fetch(other.url("/v1/chat/completions").toString(), null))
                assertEquals(0, other.requestCount)
                server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", other.url("/models")))
                assertEquals(ModelListOutcome.Unavailable, catalog.fetch(endpoint, null))
                assertEquals("Bearer saved-key", server.takeRequest().getHeader("Authorization"))
                assertEquals(0, other.requestCount)
                server.enqueue(MockResponse().setResponseCode(401))
                assertEquals(ModelListOutcome.AuthenticationFailed, catalog.fetch(endpoint, "preview-key"))
                server.enqueue(MockResponse().setResponseCode(429))
                assertEquals(ModelListOutcome.RateLimited, catalog.fetch(endpoint, "preview-key"))
                assertEquals(ModelListOutcome.InvalidEndpoint, catalog.fetch("http://localhost/v1/chat/completions", "preview-key"))
                val throttled = LlmModelCatalog(store, OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager), clockMillis = { 1234 }, allowPrivateForTests = true)
                server.enqueue(MockResponse().setBody("""{"data":[]}"""))
                assertTrue(throttled.fetch(endpoint, "preview-key") is ModelListOutcome.Success)
                assertEquals(ModelListOutcome.RateLimited, throttled.fetch(endpoint, "preview-key"))
            }
        }
    }

    @Test fun modelMetadataRejectsOversizedOrMalformedValues() {
        assertEquals(ModelListOutcome.InvalidResponse, parseModelList("not json"))
        val result = parseModelList("""{"data":[{"id":"x","context_window":-1},{"id":"x"}]}""") as ModelListOutcome.Success
        assertEquals(listOf(LlmModel("x", "x")), result.models)
        assertEquals(1_000_000, LlmPresets.findModel(LlmPresets.DEEPSEEK.id, "deepseek-flash")?.contextWindow)
        assertEquals("deepseek-flash", LlmPresets.DEEPSEEK.defaultModel)
        assertNull(LlmPresets.findModel(LlmPresets.CUSTOM.id, "unknown"))
    }
}
