package com.upcpocket.app.communityauth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Counts leading zero bits in [bytes].
 */
fun countLeadingZeroBits(bytes: ByteArray): Int {
    var total = 0
    for (b in bytes) {
        val v = b.toInt() and 0xFF
        if (v == 0) {
            total += 8
        } else {
            total += Integer.numberOfLeadingZeros(v) - 24
            break
        }
    }
    return total
}

/**
 * Verifies SHA-256("$token:$solution") leading zero bits, matching Go services/dining/internal/security/pow.go.
 */
fun verifyCommunityPoWWork(token: String, solution: String, difficulty: Int): Boolean {
    if (difficulty < 0 || difficulty > 256) return false
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(token.toByteArray(StandardCharsets.UTF_8))
    digest.update(':'.code.toByte())
    digest.update(solution.toByteArray(StandardCharsets.UTF_8))
    return countLeadingZeroBits(digest.digest()) >= difficulty
}

/**
 * Solves a short-lived PoW challenge on Dispatchers.Default and honors coroutine cancellation.
 */
suspend fun solveCommunityPoW(
    token: String,
    difficulty: Int,
    maxIterations: Long = 2_000_000L,
): String = withContext(Dispatchers.Default) {
    require(difficulty in 0..28) { "PoW difficulty out of supported range: $difficulty" }
    val prefix = "$token:".toByteArray(StandardCharsets.UTF_8)
    val digest = MessageDigest.getInstance("SHA-256")
    var i = 0L
    while (i < maxIterations) {
        if ((i and 0x7FFL) == 0L) {
            coroutineContext.ensureActive()
        }
        val sol = i.toString()
        digest.reset()
        digest.update(prefix)
        digest.update(sol.toByteArray(StandardCharsets.UTF_8))
        if (countLeadingZeroBits(digest.digest()) >= difficulty) {
            return@withContext sol
        }
        i++
    }
    error("Failed to solve PoW challenge within attempt bound")
}
