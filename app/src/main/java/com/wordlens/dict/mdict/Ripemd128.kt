package com.wordlens.dict.mdict

/**
 * Pure-Kotlin RIPEMD-128 implementation and MDict block decryption helpers.
 */
object Ripemd128 {

    private val R = intArrayOf(
        0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,
        7, 4, 13, 1, 10, 6, 15, 3, 12, 0, 9, 5, 2, 14, 11, 8,
        3, 10, 14, 4, 9, 15, 8, 1, 2, 7, 0, 6, 13, 11, 5, 12,
        1, 9, 11, 10, 0, 8, 12, 4, 13, 3, 7, 15, 14, 5, 6, 2
    )

    private val RP = intArrayOf(
        5, 14, 7, 0, 9, 2, 11, 4, 13, 6, 15, 8, 1, 10, 3, 12,
        6, 11, 3, 7, 0, 13, 5, 10, 14, 15, 8, 12, 4, 9, 1, 2,
        15, 5, 1, 3, 7, 14, 6, 9, 11, 8, 12, 2, 10, 0, 4, 13,
        8, 6, 4, 1, 3, 11, 15, 0, 5, 12, 2, 13, 9, 7, 10, 14
    )

    private val S = intArrayOf(
        11, 14, 15, 12, 5, 8, 7, 9, 11, 13, 14, 15, 6, 7, 9, 8,
        7, 6, 8, 13, 11, 9, 7, 15, 7, 12, 15, 9, 11, 7, 13, 12,
        11, 13, 6, 7, 14, 9, 13, 15, 14, 8, 13, 6, 5, 12, 7, 5,
        11, 12, 14, 15, 14, 15, 9, 8, 9, 14, 5, 6, 8, 6, 5, 12
    )

    private val SP = intArrayOf(
        8, 9, 9, 11, 13, 15, 15, 5, 7, 7, 8, 11, 14, 14, 12, 6,
        9, 13, 15, 7, 12, 8, 9, 11, 7, 7, 12, 7, 6, 15, 13, 11,
        9, 7, 15, 11, 8, 6, 6, 14, 12, 13, 5, 14, 13, 13, 7, 5,
        15, 5, 8, 11, 14, 14, 6, 14, 6, 9, 12, 9, 12, 5, 15, 8
    )

    private val K = intArrayOf(0x00000000, 0x5A827999, 0x6ED9EBA1, 0x8F1BBCDC.toInt())
    private val KP = intArrayOf(0x50A28BE6, 0x5C4DD124, 0x6D703EF3, 0x00000000)

    private fun f(j: Int, x: Int, y: Int, z: Int): Int = when (j) {
        0 -> x xor y xor z
        1 -> (x and y) or (x.inv() and z)
        2 -> (x or y.inv()) xor z
        else -> (x and z) or (y and z.inv())
    }

    private fun rotl(x: Int, n: Int): Int = (x shl n) or (x ushr (32 - n))

    fun hash(input: ByteArray): ByteArray {
        val bitLen = input.size.toLong() * 8L
        val padLen = ((56 - (input.size + 1) % 64) + 64) % 64
        val padded = ByteArray(input.size + 1 + padLen + 8)
        System.arraycopy(input, 0, padded, 0, input.size)
        padded[input.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[padded.size - 8 + i] = ((bitLen ushr (8 * i)) and 0xFF).toByte()
        }

        var h0 = 0x67452301
        var h1 = 0xEFCDAB89.toInt()
        var h2 = 0x98BADCFE.toInt()
        var h3 = 0x10325476

        val x = IntArray(16)
        var offset = 0
        while (offset < padded.size) {
            for (i in 0 until 16) {
                val base = offset + i * 4
                x[i] = (padded[base].toInt() and 0xFF) or
                    ((padded[base + 1].toInt() and 0xFF) shl 8) or
                    ((padded[base + 2].toInt() and 0xFF) shl 16) or
                    ((padded[base + 3].toInt() and 0xFF) shl 24)
            }

            var al = h0
            var bl = h1
            var cl = h2
            var dl = h3
            var ar = h0
            var br = h1
            var cr = h2
            var dr = h3

            for (j in 0 until 64) {
                val round = j / 16
                var t = al + f(round, bl, cl, dl) + x[R[j]] + K[round]
                t = rotl(t, S[j])
                al = dl
                dl = cl
                cl = bl
                bl = t

                val rRound = 3 - round
                var tp = ar + f(rRound, br, cr, dr) + x[RP[j]] + KP[round]
                tp = rotl(tp, SP[j])
                ar = dr
                dr = cr
                cr = br
                br = tp
            }

            val t = h1 + cl + dr
            h1 = h2 + dl + ar
            h2 = h3 + al + br
            h3 = h0 + bl + cr
            h0 = t

            offset += 64
        }

        val out = ByteArray(16)
        val hs = intArrayOf(h0, h1, h2, h3)
        for (i in 0 until 4) {
            val v = hs[i]
            out[i * 4] = (v and 0xFF).toByte()
            out[i * 4 + 1] = ((v ushr 8) and 0xFF).toByte()
            out[i * 4 + 2] = ((v ushr 16) and 0xFF).toByte()
            out[i * 4 + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        return out
    }

    /**
     * MDict fast XOR/nibble-swap block decryption.
     */
    fun fastDecrypt(data: ByteArray, key: ByteArray): ByteArray {
        val out = data.copyOf()
        var previous = 0x36
        for (i in out.indices) {
            val orig = out[i].toInt() and 0xFF
            var t = ((orig ushr 4) or (orig shl 4)) and 0xFF
            t = t xor previous xor (i and 0xFF) xor (key[i % key.size].toInt() and 0xFF)
            previous = orig
            out[i] = t.toByte()
        }
        return out
    }

    /**
     * Decrypts the payload (from byte offset 8 onward) of an encrypted MDict block.
     */
    fun mdxDecrypt(compBlock: ByteArray): ByteArray {
        val keySeed = ByteArray(8)
        System.arraycopy(compBlock, 4, keySeed, 0, 4)
        keySeed[4] = 0x95.toByte()
        keySeed[5] = 0x36
        keySeed[6] = 0x00
        keySeed[7] = 0x00
        val key = hash(keySeed)
        val payload = compBlock.copyOfRange(8, compBlock.size)
        return fastDecrypt(payload, key)
    }
}
