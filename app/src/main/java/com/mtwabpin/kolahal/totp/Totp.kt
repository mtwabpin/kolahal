// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The hash a code is made with. Sites nearly always use SHA1, the default. */
enum class TotpAlgorithm(val mac: String) {
    SHA1("HmacSHA1"),
    SHA256("HmacSHA256"),
    SHA512("HmacSHA512");

    companion object {
        /** The algorithm [name] names: `SHA1`, `sha256`, `SHA-512`. Null for any other. */
        fun of(name: String): TotpAlgorithm? =
            entries.firstOrNull { it.name == name.trim().uppercase().replace("-", "") }
    }
}

/** A refused secret, link or field. Its message follows the log's form: what is wrong, then hints, one to a line. */
class TotpException(message: String) : IllegalArgumentException(message)

/**
 * Time-based codes (TOTP, RFC 6238), made with HOTP (RFC 4226): the code for a counter, where the
 * counter is the number of [period][TotpAccount.period]s since 1970.
 */
object Totp {
    /** The codes' usual period, in seconds. */
    const val PERIOD = 30

    /** The codes' usual number of digits. */
    const val DIGITS = 6

    private val POWERS = IntArray(10).also { p -> p[0] = 1; for (i in 1 until p.size) p[i] = p[i - 1] * 10 }

    /** The HOTP code of [secret] for [counter]: [digits] digits, with leading zeros. */
    fun hotp(secret: ByteArray, counter: Long, digits: Int = DIGITS, algorithm: TotpAlgorithm = TotpAlgorithm.SHA1): String {
        require(digits in 1..9) { "digits must be 1 to 9" }
        val mac = Mac.getInstance(algorithm.mac)
        mac.init(SecretKeySpec(secret, algorithm.mac))
        val message = ByteArray(8) { i -> (counter ushr (56 - 8 * i)).toByte() }
        val hash = mac.doFinal(message)
        // Dynamic truncation: the low 4 bits of the last byte say where 4 bytes are read.
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        return (binary % POWERS[digits]).toString().padStart(digits, '0')
    }

    /** The counter at [epochMillis]: how many periods of [period] seconds have passed since 1970. */
    fun counter(epochMillis: Long, period: Int = PERIOD): Long {
        require(period > 0) { "period must be over 0" }
        return Math.floorDiv(epochMillis, period * 1000L)
    }

    /** The code of [secret] at [epochMillis]. */
    fun code(
        secret: ByteArray,
        epochMillis: Long,
        digits: Int = DIGITS,
        period: Int = PERIOD,
        algorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
    ): String = hotp(secret, counter(epochMillis, period), digits, algorithm)

    /** [account]'s code at [epochMillis]. */
    fun code(account: TotpAccount, epochMillis: Long): String =
        code(account.secret, epochMillis, account.digits, account.period, account.algorithm)

    /**
     * The seconds the code at [epochMillis] still holds, from [period] just after it changes down to 1
     * just before. A part of a second counts as a whole one.
     */
    fun secondsLeft(epochMillis: Long, period: Int = PERIOD): Int {
        require(period > 0) { "period must be over 0" }
        val periodMillis = period * 1000L
        val left = periodMillis - Math.floorMod(epochMillis, periodMillis)
        return ((left + 999) / 1000).toInt()
    }
}
