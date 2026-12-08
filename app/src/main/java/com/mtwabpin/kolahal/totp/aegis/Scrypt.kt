// LAST_UPDATED: [2026-12-09 Wed 02:37]
// REVIEWED: no
package com.mtwabpin.kolahal.totp.aegis

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * scrypt (RFC 7914), the key derivation Aegis uses for a vault's password, and the
 * PBKDF2-HMAC-SHA256 it is built on.
 *
 * Plain Kotlin on [Mac], so it runs the same on a phone and in JVM tests. The work arrays are
 * cleared after use. Aegis's own setting (N = 32768, r = 8, p = 1) takes 32 MiB and about a
 * second on a phone: call it off the main thread, with a check that lets it be cancelled
 * ([derive]).
 */
internal object Scrypt {
    /**
     * The most memory a request may take: 128 · r · N bytes, and 128 · r · p for its blocks. Twice
     * Aegis's own setting, and little enough for a phone's app heap, which home shares.
     */
    const val MAX_MEMORY: Long = 64L * 1024 * 1024

    /** The most work a request may ask for, as N · r · p: 4 times Aegis's own setting. */
    const val MAX_WORK: Long = 1L shl 20

    /** How many rounds of ROMix run between two calls of [derive]'s check. */
    private const val CHECK_EVERY = 256

    /**
     * Why scrypt refuses [n], [r] and [p], in the log's message form, or null when they are fine.
     * N must be a power of 2 above 1, r and p at least 1, and the memory and work within
     * [MAX_MEMORY] and [MAX_WORK], so a hostile file can't ask for gigabytes.
     */
    fun problem(n: Int, r: Int, p: Int): String? {
        if (n < 2 || n and (n - 1) != 0) return "The vault's scrypt N is $n\nIt must be a power of 2 above 1"
        if (r < 1 || p < 1) return "The vault's scrypt r and p are $r and $p\nBoth must be 1 or more"
        // RFC 7914: N < 2^(128 · r / 8), which only limits r = 1.
        if (r == 1 && n > 1 shl 15) return "The vault's scrypt N is $n\nWith r = 1 it must be below 65536"
        // In Double, so hostile values can't overflow into a pass.
        val memory = 128.0 * r * n
        val blocks = 128.0 * r * p
        if (memory > MAX_MEMORY || blocks > MAX_MEMORY) {
            val mib = (maxOf(memory, blocks) / (1024 * 1024)).toLong()
            return "The vault's password needs $mib MiB\nThe limit is ${MAX_MEMORY / (1024 * 1024)} MiB"
        }
        // Within the memory cap, n · r and r · p are at most 2^19, so this Long can't overflow.
        if (n.toLong() * r * p > MAX_WORK) {
            return "The vault's password is too slow to check\nIts scrypt N, r and p are $n, $r and $p"
        }
        return null
    }

    /**
     * Derives [length] bytes from [password] and [salt].
     * - Throws [IllegalArgumentException] with [problem]'s message when the parameters are refused.
     * - Calls [check] every few hundred rounds. To cancel, it throws (a coroutine's `ensureActive`),
     *   and that goes out of here with the work arrays cleared.
     */
    fun derive(password: ByteArray, salt: ByteArray, n: Int, r: Int, p: Int, length: Int, check: () -> Unit = {}): ByteArray {
        problem(n, r, p)?.let { throw IllegalArgumentException(it) }
        require(length >= 1) { "The key length must be 1 or more" }
        val blockBytes = 128 * r
        val words = 32 * r
        val b = pbkdf2Sha256(password, salt, 1, blockBytes * p)
        val x = IntArray(words)
        val y = IntArray(words)
        val v = IntArray(words * n)
        val t = IntArray(16)
        val scratch = IntArray(16)
        try {
            for (i in 0 until p) {
                val offset = i * blockBytes
                for (k in 0 until words) x[k] = readLe(b, offset + 4 * k)
                roMix(x, y, v, t, scratch, r, n, check)
                for (k in 0 until words) writeLe(b, offset + 4 * k, x[k])
            }
            return pbkdf2Sha256(password, b, 1, length)
        } finally {
            b.fill(0)
            x.fill(0)
            y.fill(0)
            v.fill(0)
            t.fill(0)
            scratch.fill(0)
        }
    }

    /**
     * PBKDF2 (RFC 8018) with HMAC-SHA256, on bytes: scrypt's salts are binary, so the
     * char-based PBEKeySpec doesn't fit.
     */
    fun pbkdf2Sha256(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        require(iterations >= 1) { "The iteration count must be 1 or more" }
        val mac = Mac.getInstance("HmacSHA256")
        // SecretKeySpec refuses an empty key. HMAC pads a key to 64 bytes with zeros, so an empty
        // key is the same as 64 zero bytes.
        val keyBytes = if (password.isEmpty()) ByteArray(64) else password
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val out = ByteArray(length)
        val u = ByteArray(32)
        val sum = ByteArray(32)
        val counter = ByteArray(4)
        try {
            var block = 1
            var position = 0
            while (position < length) {
                counter[0] = (block ushr 24).toByte()
                counter[1] = (block ushr 16).toByte()
                counter[2] = (block ushr 8).toByte()
                counter[3] = block.toByte()
                mac.update(salt)
                mac.update(counter)
                mac.doFinal(u, 0)
                u.copyInto(sum)
                for (i in 2..iterations) {
                    mac.update(u)
                    mac.doFinal(u, 0)
                    for (k in 0 until 32) sum[k] = (sum[k].toInt() xor u[k].toInt()).toByte()
                }
                val count = minOf(32, length - position)
                sum.copyInto(out, position, 0, count)
                position += count
                block++
            }
            return out
        } finally {
            u.fill(0)
            sum.fill(0)
        }
    }

    /**
     * ROMix of RFC 7914 on [x] in place; [y] and [v] are work space. N is even, so X and Y swap in pairs.
     * [check] runs every [CHECK_EVERY] rounds of each loop.
     */
    private fun roMix(x: IntArray, y: IntArray, v: IntArray, t: IntArray, scratch: IntArray, r: Int, n: Int, check: () -> Unit) {
        val words = 32 * r
        val last = (2 * r - 1) * 16
        var i = 0
        while (i < n) {
            if (i % CHECK_EVERY == 0) check()
            x.copyInto(v, i * words)
            blockMix(x, y, t, scratch, r)
            y.copyInto(v, (i + 1) * words)
            blockMix(y, x, t, scratch, r)
            i += 2
        }
        i = 0
        while (i < n) {
            if (i % CHECK_EVERY == 0) check()
            var j = x[last] and (n - 1)
            for (k in 0 until words) x[k] = x[k] xor v[j * words + k]
            blockMix(x, y, t, scratch, r)
            j = y[last] and (n - 1)
            for (k in 0 until words) y[k] = y[k] xor v[j * words + k]
            blockMix(y, x, t, scratch, r)
            i += 2
        }
    }

    /** BlockMix of RFC 7914 with Salsa20/8: from [input] to [output], 2 · r blocks of 16 words. */
    private fun blockMix(input: IntArray, output: IntArray, t: IntArray, scratch: IntArray, r: Int) {
        input.copyInto(t, 0, (2 * r - 1) * 16, 2 * r * 16)
        for (i in 0 until 2 * r) {
            for (k in 0 until 16) t[k] = t[k] xor input[i * 16 + k]
            salsa208(t, scratch)
            val to = if (i % 2 == 0) (i / 2) * 16 else (r + i / 2) * 16
            t.copyInto(output, to)
        }
    }

    /** The Salsa20/8 core on [b] in place, as RFC 7914 section 3 writes it. */
    private fun salsa208(b: IntArray, x: IntArray) {
        b.copyInto(x)
        repeat(4) {
            x[4] = x[4] xor Integer.rotateLeft(x[0] + x[12], 7)
            x[8] = x[8] xor Integer.rotateLeft(x[4] + x[0], 9)
            x[12] = x[12] xor Integer.rotateLeft(x[8] + x[4], 13)
            x[0] = x[0] xor Integer.rotateLeft(x[12] + x[8], 18)
            x[9] = x[9] xor Integer.rotateLeft(x[5] + x[1], 7)
            x[13] = x[13] xor Integer.rotateLeft(x[9] + x[5], 9)
            x[1] = x[1] xor Integer.rotateLeft(x[13] + x[9], 13)
            x[5] = x[5] xor Integer.rotateLeft(x[1] + x[13], 18)
            x[14] = x[14] xor Integer.rotateLeft(x[10] + x[6], 7)
            x[2] = x[2] xor Integer.rotateLeft(x[14] + x[10], 9)
            x[6] = x[6] xor Integer.rotateLeft(x[2] + x[14], 13)
            x[10] = x[10] xor Integer.rotateLeft(x[6] + x[2], 18)
            x[3] = x[3] xor Integer.rotateLeft(x[15] + x[11], 7)
            x[7] = x[7] xor Integer.rotateLeft(x[3] + x[15], 9)
            x[11] = x[11] xor Integer.rotateLeft(x[7] + x[3], 13)
            x[15] = x[15] xor Integer.rotateLeft(x[11] + x[7], 18)
            x[1] = x[1] xor Integer.rotateLeft(x[0] + x[3], 7)
            x[2] = x[2] xor Integer.rotateLeft(x[1] + x[0], 9)
            x[3] = x[3] xor Integer.rotateLeft(x[2] + x[1], 13)
            x[0] = x[0] xor Integer.rotateLeft(x[3] + x[2], 18)
            x[6] = x[6] xor Integer.rotateLeft(x[5] + x[4], 7)
            x[7] = x[7] xor Integer.rotateLeft(x[6] + x[5], 9)
            x[4] = x[4] xor Integer.rotateLeft(x[7] + x[6], 13)
            x[5] = x[5] xor Integer.rotateLeft(x[4] + x[7], 18)
            x[11] = x[11] xor Integer.rotateLeft(x[10] + x[9], 7)
            x[8] = x[8] xor Integer.rotateLeft(x[11] + x[10], 9)
            x[9] = x[9] xor Integer.rotateLeft(x[8] + x[11], 13)
            x[10] = x[10] xor Integer.rotateLeft(x[9] + x[8], 18)
            x[12] = x[12] xor Integer.rotateLeft(x[15] + x[14], 7)
            x[13] = x[13] xor Integer.rotateLeft(x[12] + x[15], 9)
            x[14] = x[14] xor Integer.rotateLeft(x[13] + x[12], 13)
            x[15] = x[15] xor Integer.rotateLeft(x[14] + x[13], 18)
        }
        for (k in 0 until 16) b[k] += x[k]
    }

    private fun readLe(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xff) or
            ((bytes[at + 1].toInt() and 0xff) shl 8) or
            ((bytes[at + 2].toInt() and 0xff) shl 16) or
            ((bytes[at + 3].toInt() and 0xff) shl 24)

    private fun writeLe(bytes: ByteArray, at: Int, value: Int) {
        bytes[at] = value.toByte()
        bytes[at + 1] = (value ushr 8).toByte()
        bytes[at + 2] = (value ushr 16).toByte()
        bytes[at + 3] = (value ushr 24).toByte()
    }
}
