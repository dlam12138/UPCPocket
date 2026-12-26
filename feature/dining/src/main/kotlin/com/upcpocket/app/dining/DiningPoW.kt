package com.upcpocket.app.dining

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Verifies SHA-256("$token:$solution") leading zero bits, matching Go services/dining/internal/security/pow.go.
 */
fun verifyDiningPoWWork(token: String, solution: String, difficulty: Int): Boolean {
    if (difficulty < 0 || difficulty > 256) return false
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(token.toByteArray(StandardCharsets.UTF_8))
    digest.update(':'.code.toByte())
    digest.update(solution.toByteArray(StandardCharsets.UTF_8))
    return hasLeadingZeroBits(digest.digest(), difficulty)
}

internal fun hasLeadingZeroBits(bytes: ByteArray, bits: Int): Boolean {
    val fullBytes = bits / 8
    val remBits = bits % 8
    if (fullBytes > bytes.size) return false
    for (i in 0 until fullBytes) {
        if (bytes[i] != 0.toByte()) return false
    }
    if (remBits > 0) {
        if (fullBytes >= bytes.size) return false
        val mask = (0xFF shl (8 - remBits)) and 0xFF
        if ((bytes[fullBytes].toInt() and mask) != 0) return false
    }
    return true
}

/**
 * Solves a short-lived PoW challenge on Dispatchers.Default and honors coroutine cancellation.
 */
suspend fun solveDiningPoW(token: String, difficulty: Int, maxAttempts: Int = 100_000_000): String =
    withContext(Dispatchers.Default) {
        require(difficulty in 0..28) { "PoW difficulty out of supported range: $difficulty" }
        val prefix = "$token:".toByteArray(StandardCharsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256")
        for (i in 0 until maxAttempts) {
            if ((i and 0x7FF) == 0) {
                coroutineContext.ensureActive()
            }
            val sol = i.toString()
            digest.reset()
            digest.update(prefix)
            digest.update(sol.toByteArray(StandardCharsets.UTF_8))
            if (hasLeadingZeroBits(digest.digest(), difficulty)) {
                return@withContext sol
            }
        }
        error("Failed to solve PoW challenge within attempt bound")
    }
