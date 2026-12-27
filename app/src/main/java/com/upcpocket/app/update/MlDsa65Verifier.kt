package com.upcpocket.app.update

import java.security.MessageDigest
import java.util.Base64

/**
 * Pure-Kotlin FIPS 204 ML-DSA-65 signature verifier.
 *
 * Used alongside ECDSA P-256 to provide hybrid post-quantum authenticity for
 * update-next.json manifests. Parameter set fixed to ML-DSA-65 (NIST Category 3)
 * with domain separation context "upcpocket-update-manifest-v1".
 */
class MlDsa65Verifier(publicKeyBase64: String) {
    private val publicKeyBytes: ByteArray = decodePublicKey(publicKeyBase64)
    private val rho: ByteArray = publicKeyBytes.copyOfRange(0, 32)
    private val tr: ByteArray = shake256(publicKeyBytes, 64)
    private val t1ShiftedNtt: Array<IntArray> = Array(K) { i ->
        val poly = unpackT1(publicKeyBytes, 32 + i * T1_POLY_BYTES)
        for (j in 0 until N) {
            poly[j] = poly[j] shl D
        }
        ntt(poly)
        poly
    }
    private val matrixANtt: Array<Array<IntArray>> = Array(K) { r ->
        Array(L) { s -> expandAPoly(rho, s, r) }
    }

    fun verify(
        payload: ByteArray,
        signature: ByteArray,
        context: ByteArray = DEFAULT_CONTEXT,
    ): Boolean {
        if (context.size > 255 || signature.size != SIGNATURE_BYTES) return false

        val cTilde = signature.copyOfRange(0, LAMBDA_BYTES)
        val zPolys = Array(L) { i ->
            unpackZ(signature, LAMBDA_BYTES + i * Z_POLY_BYTES)
        }
        for (poly in zPolys) {
            for (coeff in poly) {
                if (centeredNorm(coeff) >= GAMMA1_MINUS_BETA) return false
            }
        }
        val hints = unpackHints(signature, LAMBDA_BYTES + L * Z_POLY_BYTES) ?: return false

        val msgPrime = ByteArray(2 + context.size + payload.size)
        msgPrime[0] = 0
        msgPrime[1] = context.size.toByte()
        System.arraycopy(context, 0, msgPrime, 2, context.size)
        System.arraycopy(payload, 0, msgPrime, 2 + context.size, payload.size)

        val mu = shake256(tr, msgPrime, 64)
        val cPoly = sampleInBall(cTilde)
        ntt(cPoly)

        val zNtt = Array(L) { i ->
            val copy = zPolys[i].copyOf()
            ntt(copy)
            copy
        }

        val w1Packed = ByteArray(K * W1_POLY_BYTES)
        for (r in 0 until K) {
            val acc = IntArray(N)
            for (s in 0 until L) {
                val a = matrixANtt[r][s]
                val z = zNtt[s]
                for (j in 0 until N) {
                    acc[j] = addModQ(acc[j], mulModQ(a[j], z[j]))
                }
            }
            val t1 = t1ShiftedNtt[r]
            for (j in 0 until N) {
                acc[j] = subModQ(acc[j], mulModQ(cPoly[j], t1[j]))
            }
            intt(acc)
            val w1 = IntArray(N)
            val hintRow = hints[r]
            for (j in 0 until N) {
                w1[j] = useHint(hintRow[j], acc[j])
            }
            val base = r * W1_POLY_BYTES
            for (j in 0 until 128) {
                w1Packed[base + j] = (w1[2 * j] or (w1[2 * j + 1] shl 4)).toByte()
            }
        }

        val cTildePrime = shake256(mu, w1Packed, LAMBDA_BYTES)
        return MessageDigest.isEqual(cTilde, cTildePrime)
    }

    companion object {
        const val PUBLIC_KEY_BYTES = 1952
        const val SIGNATURE_BYTES = 3309
        val DEFAULT_CONTEXT: ByteArray = "upcpocket-update-manifest-v1".toByteArray(Charsets.UTF_8)

        private const val Q = 8380417
        private const val Q_LONG = 8380417L
        private const val N = 256
        private const val D = 13
        private const val K = 6
        private const val L = 5
        private const val TAU = 49
        private const val LAMBDA_BYTES = 48
        private const val GAMMA1 = 524288 // 2^19
        private const val GAMMA2 = 261888 // (q - 1) / 32
        private const val ALPHA = 2 * GAMMA2 // 523776
        private const val BETA = 196 // tau * eta = 49 * 4
        private const val GAMMA1_MINUS_BETA = GAMMA1 - BETA // 524092
        private const val OMEGA = 55
        private const val T1_POLY_BYTES = 320
        private const val Z_POLY_BYTES = 640
        private const val W1_POLY_BYTES = 128
        private const val F_INV_N = 8347681 // 256^-1 mod q
        private const val ZETA = 1753

        private val ZETAS: IntArray = IntArray(N).apply {
            for (k in 0 until N) {
                this[k] = powModQ(ZETA, bitRev8(k))
            }
        }

        fun decodePublicKey(base64: String): ByteArray {
            require(base64.isNotBlank()) { "empty ML-DSA-65 public key" }
            val bytes = Base64.getDecoder().decode(base64.trim())
            require(bytes.size == PUBLIC_KEY_BYTES) {
                "ML-DSA-65 public key must be $PUBLIC_KEY_BYTES bytes, got ${bytes.size}"
            }
            return bytes
        }

        private fun addModQ(a: Int, b: Int): Int {
            val s = a + b
            return if (s >= Q) s - Q else s
        }

        private fun subModQ(a: Int, b: Int): Int {
            val s = a - b
            return if (s < 0) s + Q else s
        }

        private fun mulModQ(a: Int, b: Int): Int = ((a.toLong() * b.toLong()) % Q_LONG).toInt()

        private fun powModQ(base: Int, exp: Int): Int {
            var res = 1L
            var b = base.toLong() % Q_LONG
            var e = exp
            while (e > 0) {
                if ((e and 1) != 0) res = (res * b) % Q_LONG
                b = (b * b) % Q_LONG
                e = e ushr 1
            }
            return res.toInt()
        }

        private fun bitRev8(x: Int): Int {
            var v = x
            var r = 0
            repeat(8) {
                r = (r shl 1) or (v and 1)
                v = v ushr 1
            }
            return r
        }

        private fun centeredNorm(a: Int): Int {
            val v = if (a > Q / 2) a - Q else a
            return if (v < 0) -v else v
        }

        private fun ntt(w: IntArray) {
            var m = 0
            var len = 128
            while (len >= 1) {
                var start = 0
                while (start < N) {
                    m++
                    val z = ZETAS[m]
                    for (j in start until start + len) {
                        val t = mulModQ(z, w[j + len])
                        w[j + len] = subModQ(w[j], t)
                        w[j] = addModQ(w[j], t)
                    }
                    start += 2 * len
                }
                len = len ushr 1
            }
        }

        private fun intt(w: IntArray) {
            var m = 256
            var len = 1
            while (len < N) {
                var start = 0
                while (start < N) {
                    m--
                    val z = if (ZETAS[m] == 0) 0 else Q - ZETAS[m]
                    for (j in start until start + len) {
                        val t = w[j]
                        w[j] = addModQ(t, w[j + len])
                        w[j + len] = mulModQ(z, subModQ(t, w[j + len]))
                    }
                    start += 2 * len
                }
                len = len shl 1
            }
            for (j in 0 until N) {
                w[j] = mulModQ(F_INV_N, w[j])
            }
        }

        private fun unpackT1(src: ByteArray, offset: Int): IntArray {
            val out = IntArray(N)
            var p = offset
            var i = 0
            while (i < N) {
                val b0 = src[p++].toInt() and 0xFF
                val b1 = src[p++].toInt() and 0xFF
                val b2 = src[p++].toInt() and 0xFF
                val b3 = src[p++].toInt() and 0xFF
                val b4 = src[p++].toInt() and 0xFF
                out[i++] = b0 or ((b1 and 0x03) shl 8)
                out[i++] = (b1 ushr 2) or ((b2 and 0x0F) shl 6)
                out[i++] = (b2 ushr 4) or ((b3 and 0x3F) shl 4)
                out[i++] = (b3 ushr 6) or (b4 shl 2)
            }
            return out
        }

        private fun unpackZ(src: ByteArray, offset: Int): IntArray {
            val out = IntArray(N)
            var p = offset
            var i = 0
            while (i < N) {
                val b0 = src[p++].toInt() and 0xFF
                val b1 = src[p++].toInt() and 0xFF
                val b2 = src[p++].toInt() and 0xFF
                val b3 = src[p++].toInt() and 0xFF
                val b4 = src[p++].toInt() and 0xFF
                val v0 = b0 or (b1 shl 8) or ((b2 and 0x0F) shl 16)
                val v1 = (b2 ushr 4) or (b3 shl 4) or (b4 shl 12)
                out[i++] = subModQ(GAMMA1, v0)
                out[i++] = subModQ(GAMMA1, v1)
            }
            return out
        }

        private fun unpackHints(src: ByteArray, offset: Int): Array<IntArray>? {
            val h = Array(K) { IntArray(N) }
            var index = 0
            for (i in 0 until K) {
                val end = src[offset + OMEGA + i].toInt() and 0xFF
                if (end < index || end > OMEGA) return null
                val first = index
                while (index < end) {
                    val pos = src[offset + index].toInt() and 0xFF
                    if (index > first) {
                        val prev = src[offset + index - 1].toInt() and 0xFF
                        if (pos <= prev) return null
                    }
                    h[i][pos] = 1
                    index++
                }
            }
            for (j in index until OMEGA) {
                if (src[offset + j] != 0.toByte()) return null
            }
            return h
        }

        private fun expandAPoly(rho: ByteArray, s: Int, r: Int): IntArray {
            val xof = KeccakShake(168)
            xof.absorb(rho)
            xof.absorb(byteArrayOf(s.toByte(), r.toByte()))
            xof.finalizePad()
            val poly = IntArray(N)
            val buf = ByteArray(3)
            var i = 0
            while (i < N) {
                xof.squeeze(buf)
                val v = (buf[0].toInt() and 0xFF) or
                    ((buf[1].toInt() and 0xFF) shl 8) or
                    ((buf[2].toInt() and 0x7F) shl 16)
                if (v < Q) {
                    poly[i++] = v
                }
            }
            return poly
        }

        private fun sampleInBall(cTilde: ByteArray): IntArray {
            val xof = KeccakShake(136)
            xof.absorb(cTilde)
            xof.finalizePad()
            val signBytes = ByteArray(8)
            xof.squeeze(signBytes)
            var signs = 0L
            for (i in 0 until 8) {
                signs = signs or ((signBytes[i].toLong() and 0xFFL) shl (8 * i))
            }
            val c = IntArray(N)
            val oneByte = ByteArray(1)
            for (i in (N - TAU) until N) {
                var j: Int
                do {
                    xof.squeeze(oneByte)
                    j = oneByte[0].toInt() and 0xFF
                } while (j > i)
                c[i] = c[j]
                c[j] = if ((signs and 1L) == 1L) Q - 1 else 1
                signs = signs ushr 1
            }
            return c
        }

        private fun useHint(hint: Int, r: Int): Int {
            var r0 = r % ALPHA
            if (r0 > GAMMA2) r0 -= ALPHA
            val r1: Int
            if (r - r0 == Q - 1) {
                r1 = 0
                r0 -= 1
            } else {
                r1 = (r - r0) / ALPHA
            }
            if (hint == 0) return r1
            return if (r0 > 0) (r1 + 1) and 0x0F else (r1 - 1) and 0x0F
        }

        private fun shake256(a: ByteArray, outLen: Int): ByteArray {
            val xof = KeccakShake(136)
            xof.absorb(a)
            xof.finalizePad()
            return ByteArray(outLen).also(xof::squeeze)
        }

        private fun shake256(a: ByteArray, b: ByteArray, outLen: Int): ByteArray {
            val xof = KeccakShake(136)
            xof.absorb(a)
            xof.absorb(b)
            xof.finalizePad()
            return ByteArray(outLen).also(xof::squeeze)
        }
    }
}

private class KeccakShake(private val rate: Int) {
    private val state = LongArray(25)
    private var pos = 0

    fun absorb(data: ByteArray) {
        var i = 0
        while (i < data.size) {
            val laneIdx = pos ushr 3
            val shift = (pos and 7) shl 3
            state[laneIdx] = state[laneIdx] xor ((data[i].toLong() and 0xFFL) shl shift)
            pos++
            i++
            if (pos == rate) {
                keccakF1600(state)
                pos = 0
            }
        }
    }

    fun finalizePad() {
        state[pos ushr 3] = state[pos ushr 3] xor (0x1FL shl ((pos and 7) shl 3))
        val last = rate - 1
        state[last ushr 3] = state[last ushr 3] xor (0x80L shl ((last and 7) shl 3))
        keccakF1600(state)
        pos = 0
    }

    fun squeeze(out: ByteArray) {
        var i = 0
        while (i < out.size) {
            if (pos == rate) {
                keccakF1600(state)
                pos = 0
            }
            out[i] = ((state[pos ushr 3] ushr ((pos and 7) shl 3)) and 0xFFL).toByte()
            pos++
            i++
        }
    }

    private companion object {
        val RC = longArrayOf(
            0x0000000000000001uL.toLong(),
            0x0000000000008082uL.toLong(),
            0x800000000000808auL.toLong(),
            0x8000000080008000uL.toLong(),
            0x000000000000808buL.toLong(),
            0x0000000080000001uL.toLong(),
            0x8000000080008081uL.toLong(),
            0x8000000000008009uL.toLong(),
            0x000000000000008auL.toLong(),
            0x0000000000000088uL.toLong(),
            0x0000000080008009uL.toLong(),
            0x000000008000000auL.toLong(),
            0x000000008000808buL.toLong(),
            0x800000000000008buL.toLong(),
            0x8000000000008089uL.toLong(),
            0x8000000000008003uL.toLong(),
            0x8000000000008002uL.toLong(),
            0x8000000000000080uL.toLong(),
            0x000000000000800auL.toLong(),
            0x800000008000000auL.toLong(),
            0x8000000080008081uL.toLong(),
            0x8000000000008080uL.toLong(),
            0x0000000080000001uL.toLong(),
            0x8000000080008008uL.toLong(),
        )
        val ROTC = intArrayOf(1, 3, 6, 10, 15, 21, 28, 36, 45, 55, 2, 14, 27, 41, 56, 8, 25, 43, 62, 18, 39, 61, 20, 44)
        val PILN = intArrayOf(10, 7, 11, 17, 18, 3, 5, 16, 8, 21, 24, 4, 15, 23, 19, 13, 12, 2, 20, 14, 22, 9, 6, 1)

        fun rotl(x: Long, n: Int): Long = (x shl n) or (x ushr (64 - n))

        fun keccakF1600(st: LongArray) {
            val bc = LongArray(5)
            for (round in 0 until 24) {
                // Theta
                for (i in 0 until 5) {
                    bc[i] = st[i] xor st[i + 5] xor st[i + 10] xor st[i + 15] xor st[i + 20]
                }
                for (i in 0 until 5) {
                    val t = bc[(i + 4) % 5] xor rotl(bc[(i + 1) % 5], 1)
                    var j = 0
                    while (j < 25) {
                        st[j + i] = st[j + i] xor t
                        j += 5
                    }
                }
                // Rho Pi
                var t = st[1]
                for (i in 0 until 24) {
                    val j = PILN[i]
                    val tmp = st[j]
                    st[j] = rotl(t, ROTC[i])
                    t = tmp
                }
                // Chi
                var j = 0
                while (j < 25) {
                    for (i in 0 until 5) bc[i] = st[j + i]
                    for (i in 0 until 5) {
                        st[j + i] = st[j + i] xor (bc[(i + 1) % 5].inv() and bc[(i + 2) % 5])
                    }
                    j += 5
                }
                // Iota
                st[0] = st[0] xor RC[round]
            }
        }
    }
}
