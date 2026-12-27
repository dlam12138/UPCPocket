package com.upcpocket.app.update

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MlDsa65VerifierTest {

    private val vector: JSONObject by lazy {
        val raw = UpdateTestFixtures.readResource("mldsa65-vector.json").toString(Charsets.UTF_8)
        JSONObject(raw)
    }

    private val pubB64: String by lazy { vector.getString("publicKeyBase64") }
    private val payload: ByteArray by lazy { Base64.getDecoder().decode(vector.getString("payloadBase64")) }
    private val validSig: ByteArray by lazy { Base64.getDecoder().decode(vector.getString("signatureBase64")) }
    private val emptySig: ByteArray by lazy { Base64.getDecoder().decode(vector.getString("emptySignatureBase64")) }
    private val verifier: MlDsa65Verifier by lazy { MlDsa65Verifier(pubB64) }

    @Test
    fun verifiesGoStdlibMlDsa65Vectors() {
        assertTrue(verifier.verify(payload, validSig))
        assertTrue(verifier.verify(ByteArray(0), emptySig))
    }

    @Test
    fun rejectsWrongContextTamperedFieldsAndBadLengths() {
        assertFalse(verifier.verify(payload, validSig, "wrong-context".toByteArray(Charsets.UTF_8)))

        val badPayload = payload.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertFalse(verifier.verify(badPayload, validSig))

        // Flip cTilde byte
        val badC = validSig.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertFalse(verifier.verify(payload, badC))

        // Flip z byte
        val badZ = validSig.copyOf().also { it[100] = (it[100].toInt() xor 1).toByte() }
        assertFalse(verifier.verify(payload, badZ))

        // Flip public key byte
        val pkBytes = Base64.getDecoder().decode(pubB64).also { it[40] = (it[40].toInt() xor 1).toByte() }
        val wrongVerifier = MlDsa65Verifier(Base64.getEncoder().encodeToString(pkBytes))
        assertFalse(wrongVerifier.verify(payload, validSig))

        // Non-zero unused hint tail byte must be rejected
        val tailOffset = 48 + 5 * 640
        val badTail = validSig.copyOf().also { it[tailOffset + 54] = 1 }
        assertFalse(verifier.verify(payload, badTail))

        // Truncated / extended signatures
        assertFalse(verifier.verify(payload, validSig.copyOf(validSig.size - 1)))
        assertFalse(verifier.verify(payload, validSig + byteArrayOf(0)))
    }
}
