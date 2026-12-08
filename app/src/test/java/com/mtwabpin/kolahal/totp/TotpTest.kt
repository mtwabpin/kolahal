// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import org.junit.Assert.assertEquals
import org.junit.Test

/** Codes as the RFCs give them, and the seconds a code still holds. */
class TotpTest {
    /** The seeds of RFC 6238's Appendix B: ASCII digits, as long as each hash's output. */
    private val sha1Seed = "12345678901234567890".toByteArray(Charsets.US_ASCII)
    private val sha256Seed = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)
    private val sha512Seed = ("1234567890".repeat(6) + "1234").toByteArray(Charsets.US_ASCII)

    /** RFC 6238 Appendix B: time in seconds, then the SHA1, SHA256 and SHA512 codes of 8 digits. */
    private val rfc6238 = listOf(
        Triple(59L, "94287082", "46119246") to "90693936",
        Triple(1111111109L, "07081804", "68084774") to "25091201",
        Triple(1111111111L, "14050471", "67062674") to "99943326",
        Triple(1234567890L, "89005924", "91819424") to "93441116",
        Triple(2000000000L, "69279037", "90698825") to "38618901",
        Triple(20000000000L, "65353130", "77737706") to "47863826",
    )

    @Test
    fun rfc6238Sha1() {
        for ((row, _) in rfc6238) {
            assertEquals("at ${row.first}", row.second, Totp.code(sha1Seed, row.first * 1000, 8, 30, TotpAlgorithm.SHA1))
        }
    }

    @Test
    fun rfc6238Sha256() {
        for ((row, _) in rfc6238) {
            assertEquals("at ${row.first}", row.third, Totp.code(sha256Seed, row.first * 1000, 8, 30, TotpAlgorithm.SHA256))
        }
    }

    @Test
    fun rfc6238Sha512() {
        for ((row, sha512) in rfc6238) {
            assertEquals("at ${row.first}", sha512, Totp.code(sha512Seed, row.first * 1000, 8, 30, TotpAlgorithm.SHA512))
        }
    }

    /** RFC 4226 Appendix D: the HOTP codes of counters 0 to 9. */
    @Test
    fun rfc4226Hotp() {
        val codes = listOf(
            "755224", "287082", "359152", "969429", "338314",
            "254676", "287922", "162583", "399871", "520489",
        )
        codes.forEachIndexed { counter, code ->
            assertEquals("counter $counter", code, Totp.hotp(sha1Seed, counter.toLong()))
        }
    }

    /** Six digits are the last six of the eight: at 59 s the counter is 1, RFC 4226's 287082. */
    @Test
    fun sixDigitsByDefault() {
        assertEquals("287082", Totp.code(sha1Seed, 59_000))
        // Within one period the code stays; the next period has the next counter's.
        assertEquals("287082", Totp.code(sha1Seed, 30_000))
        assertEquals("359152", Totp.code(sha1Seed, 60_000))
    }

    @Test
    fun anAccountsCodeUsesItsSettings() {
        val account = TotpAccount("1", "Example", "alice", sha256Seed, TotpAlgorithm.SHA256, 8, 30)
        assertEquals("46119246", Totp.code(account, 59_000))
    }

    @Test
    fun otherPeriods() {
        assertEquals(0L, Totp.counter(59_999, 60))
        assertEquals(1L, Totp.counter(60_000, 60))
        assertEquals(Totp.hotp(sha1Seed, 1), Totp.code(sha1Seed, 60_000, period = 60))
        assertEquals(Totp.hotp(sha1Seed, 6), Totp.code(sha1Seed, 6_000, period = 1))
    }

    @Test
    fun secondsLeft() {
        assertEquals(30, Totp.secondsLeft(0))
        // A part of a second counts as a whole one.
        assertEquals(30, Totp.secondsLeft(1))
        assertEquals(15, Totp.secondsLeft(15_500))
        assertEquals(1, Totp.secondsLeft(29_000))
        assertEquals(1, Totp.secondsLeft(29_999))
        assertEquals(30, Totp.secondsLeft(30_000))
        assertEquals(1, Totp.secondsLeft(59_000))
        assertEquals(1, Totp.secondsLeft(59_000, 60))
        assertEquals(60, Totp.secondsLeft(60_000, 60))
        assertEquals(1, Totp.secondsLeft(1_111_111_109_000))
    }

    @Test
    fun algorithmNames() {
        assertEquals(TotpAlgorithm.SHA1, TotpAlgorithm.of("sha1"))
        assertEquals(TotpAlgorithm.SHA256, TotpAlgorithm.of(" SHA256 "))
        assertEquals(TotpAlgorithm.SHA512, TotpAlgorithm.of("SHA-512"))
        assertEquals(null, TotpAlgorithm.of("MD5"))
    }
}
