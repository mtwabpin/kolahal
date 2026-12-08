// LAST_UPDATED: [2026-12-09 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import com.mtwabpin.kolahal.totp.aegis.AegisVault
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Accounts from `otpauth://` links and from typed fields, and what each refuses. */
class TotpInputTest {
    /** RFC 6238's SHA1 seed, "12345678901234567890", in Base32. */
    private val seed = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
    private val seedBytes = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    private fun refused(link: String) = assertThrows(TotpException::class.java) { TotpInput.fromLink(link) }.message!!

    @Test
    fun aLinkWithDefaults() {
        val a = TotpInput.fromLink("otpauth://totp/Example:alice@google.com?secret=$seed&issuer=Example")
        assertEquals("Example", a.issuer)
        assertEquals("alice@google.com", a.name)
        assertArrayEquals(seedBytes, a.secret)
        assertEquals(TotpAlgorithm.SHA1, a.algorithm)
        assertEquals(6, a.digits)
        assertEquals(30, a.period)
        assertTrue(a.id.isNotEmpty())
    }

    @Test
    fun everyParameter() {
        val a = TotpInput.fromLink("otpauth://totp/ACME%20Co:john.doe@email.com?secret=$seed&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60")
        assertEquals("ACME Co", a.issuer)
        assertEquals("john.doe@email.com", a.name)
        assertEquals(TotpAlgorithm.SHA256, a.algorithm)
        assertEquals(8, a.digits)
        assertEquals(60, a.period)
        assertEquals(7, TotpInput.fromLink("otpauth://totp/x?secret=$seed&digits=7").digits)
        assertEquals(TotpAlgorithm.SHA512, TotpInput.fromLink("otpauth://totp/x?secret=$seed&algorithm=sha512").algorithm)
    }

    @Test
    fun theIssuerFromTheLabel() {
        val a = TotpInput.fromLink("otpauth://totp/GitHub:octocat?secret=$seed")
        assertEquals("GitHub", a.issuer)
        assertEquals("octocat", a.name)
        // The spec allows a space after the colon, encoded or not.
        val b = TotpInput.fromLink("otpauth://totp/GitHub:%20octocat?secret=$seed")
        assertEquals("octocat", b.name)
    }

    @Test
    fun theIssuerParameterWins() {
        val a = TotpInput.fromLink("otpauth://totp/Old:bob?secret=$seed&issuer=New")
        assertEquals("New", a.issuer)
        assertEquals("bob", a.name)
    }

    @Test
    fun theIssuerOnlyInTheQuery() {
        val a = TotpInput.fromLink("otpauth://totp/bob?secret=$seed&issuer=Big+Corp")
        assertEquals("Big Corp", a.issuer)
        assertEquals("bob", a.name)
    }

    @Test
    fun noIssuer() {
        val a = TotpInput.fromLink("otpauth://totp/bob@example.com?secret=$seed")
        assertEquals("", a.issuer)
        assertEquals("bob@example.com", a.name)
    }

    @Test
    fun percentEncoding() {
        val a = TotpInput.fromLink("otpauth://totp/Example%3Aalice%40example.com?secret=$seed")
        assertEquals("Example", a.issuer)
        assertEquals("alice@example.com", a.name)
        assertEquals("Café", TotpInput.fromLink("otpauth://totp/Caf%C3%A9:z?secret=$seed").issuer)
        // In the label a + stays a +.
        assertEquals("me+2fa@example.com", TotpInput.fromLink("otpauth://totp/me+2fa@example.com?secret=$seed").name)
        // A % without two hex digits stays as it is.
        assertEquals("100%", TotpInput.fromLink("otpauth://totp/100%?secret=$seed").name)
        assertEquals("a%zz", TotpInput.percentDecode("a%zz", plusIsSpace = false))
        assertEquals("a%-5", TotpInput.percentDecode("a%-5", plusIsSpace = false))
    }

    @Test
    fun caseAndSpacesAroundTheLink() {
        val a = TotpInput.fromLink("  OTPAUTH://TOTP/x?SECRET=${seed.lowercase()}&Digits=8  ")
        assertArrayEquals(seedBytes, a.secret)
        assertEquals(8, a.digits)
        // A secret grouped with encoded spaces.
        assertArrayEquals(seedBytes, TotpInput.fromLink("otpauth://totp/x?secret=GEZD%20GNBV%20GY3TQOJQGEZDGNBVGY3TQOJQ").secret)
    }

    @Test
    fun counterLinksAreRefused() {
        assertEquals(
            "Counter codes (HOTP) aren't supported\nOnly time-based codes (TOTP) are",
            refused("otpauth://hotp/Example:alice?secret=$seed&counter=0"),
        )
    }

    @Test
    fun aMissingSecret() {
        assertEquals("The link has no secret\nType the account's secret key instead", refused("otpauth://totp/Example:alice?issuer=Example"))
        assertEquals("The link has no secret\nType the account's secret key instead", refused("otpauth://totp/Example:alice?secret="))
    }

    @Test
    fun badValues() {
        assertEquals("Unknown algorithm: MD5\nUse SHA1, SHA256 or SHA512", refused("otpauth://totp/x?secret=$seed&algorithm=MD5"))
        assertEquals("Digits must be 6, 7 or 8, not '10'", refused("otpauth://totp/x?secret=$seed&digits=10"))
        assertEquals("Digits must be 6, 7 or 8, not 'six'", refused("otpauth://totp/x?secret=$seed&digits=six"))
        assertEquals("The period can't be '0'\nIt is in seconds, and must be over 0", refused("otpauth://totp/x?secret=$seed&period=0"))
        assertEquals("The period can't be '-30'\nIt is in seconds, and must be over 0", refused("otpauth://totp/x?secret=$seed&period=-30"))
    }

    @Test
    fun aShortSecret() {
        // 8 letters are 40 bits.
        assertEquals(
            "The secret is too short\nIt has 40 bits, and a secret needs at least 80\nCheck that it was copied whole",
            refused("otpauth://totp/x?secret=MZXW6YTB"),
        )
        // 16 letters are 80 bits: enough.
        assertEquals(10, TotpInput.fromLink("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP").secret.size)
    }

    @Test
    fun notA2faLink() {
        assertEquals("Not a 2FA link\nA 2FA link starts with otpauth://totp/", refused("https://example.com/?secret=$seed"))
        assertEquals("Not a 2FA link\nA 2FA link starts with otpauth://totp/", refused("otpauth://yubi/x?secret=$seed"))
        assertEquals("The account has no name\nEnter a name, such as an email address", refused("otpauth://totp/?secret=$seed"))
    }

    @Test
    fun typedFields() {
        val a = TotpInput.fromFields(name = "  alice ", secret = "jbsw y3dp ehpk 3pxp", issuer = " Example ")
        assertEquals("alice", a.name)
        assertEquals("Example", a.issuer)
        assertEquals(10, a.secret.size)
        assertEquals(TotpAlgorithm.SHA1, a.algorithm)
        assertEquals(6, a.digits)
        assertEquals(30, a.period)

        val b = TotpInput.fromFields(name = "bob", secret = seed, algorithm = "sha512", digits = "8", period = "60")
        assertEquals(TotpAlgorithm.SHA512, b.algorithm)
        assertEquals(8, b.digits)
        assertEquals(60, b.period)
    }

    @Test
    fun typedFieldsRefused() {
        fun refusedFields(name: String = "bob", secret: String = seed, digits: String = "", period: String = "", algorithm: String = "") =
            assertThrows(TotpException::class.java) {
                TotpInput.fromFields(name = name, secret = secret, algorithm = algorithm, digits = digits, period = period)
            }.message!!
        assertEquals("The secret is empty\nEnter the key the site shows", refusedFields(secret = "  "))
        assertEquals("The account has no name\nEnter a name, such as an email address", refusedFields(name = " "))
        assertEquals("Digits must be 6, 7 or 8, not '5'", refusedFields(digits = "5"))
        assertEquals("The period can't be 'x'\nIt is in seconds, and must be over 0", refusedFields(period = "x"))
        assertEquals("Unknown algorithm: SHA3\nUse SHA1, SHA256 or SHA512", refusedFields(algorithm = "SHA3"))
        assertEquals("The name is too long\nIt can have up to 200 characters", refusedFields(name = "a".repeat(201)))
        assertTrue(refusedFields(secret = "ABC1").startsWith("The secret can't have '1'"))
    }

    /** Each message follows the log's form: a short first line, hints under it, no middle dot. */
    @Test
    fun messagesFollowTheLogsForm() {
        val messages = listOf(
            refused("otpauth://hotp/x?secret=$seed"),
            refused("otpauth://totp/x"),
            refused("otpauth://totp/x?secret=$seed&algorithm=MD5"),
            refused("otpauth://totp/x?secret=$seed&digits=9"),
            refused("otpauth://totp/x?secret=$seed&period=0"),
            refused("otpauth://totp/x?secret=MZXW6YTB"),
            refused("otpauth://totp/x?secret=MZXW1YTB"),
            refused("otpauth://totp/x?secret=MZ=XW6YTB"),
            refused("otpauth://totp/?secret=$seed"),
            refused("mailto:x"),
        )
        for (m in messages) {
            assertTrue(m, m.lines().first().length <= 43)
            assertFalse(m, " · " in m)
            assertTrue(m, m.lines().size <= 4)
        }
    }

    /** A secret is at most [TotpAccount.MAX_SECRET_BYTES], typed, linked or made directly. */
    @Test
    fun aSecretOverTheLimitIsRefused() {
        val longest = ByteArray(TotpAccount.MAX_SECRET_BYTES) { (it * 7).toByte() }
        val tooLong = ByteArray(TotpAccount.MAX_SECRET_BYTES + 1) { (it * 7).toByte() }
        val message = "The secret is too long\nIt has 8200 bits, and a secret can have up to 8192\nCheck that it is the key the site shows"

        assertArrayEquals(longest, TotpAccount("1", "Site", "me", longest).secret)
        assertArrayEquals(longest, TotpInput.fromFields("me", AegisVault.base32(longest)).secret)
        assertArrayEquals(longest, TotpInput.fromLink("otpauth://totp/me?secret=${AegisVault.base32(longest)}").secret)

        assertEquals(message, assertThrows(TotpException::class.java) { TotpAccount("1", "Site", "me", tooLong) }.message)
        assertEquals(message, assertThrows(TotpException::class.java) { TotpInput.fromFields("me", AegisVault.base32(tooLong)) }.message)
        assertEquals(message, refused("otpauth://totp/me?secret=${AegisVault.base32(tooLong)}"))
    }

    @Test
    fun anAccountNeverPrintsItsSecret() {
        val a = TotpInput.fromLink("otpauth://totp/Example:alice?secret=$seed")
        val text = a.toString()
        assertFalse(text, seed in text)
        assertFalse(text, "12345678901234567890" in text)
        assertFalse(text, "[B@" in text)
        assertTrue(text, "alice" in text)
    }
}
