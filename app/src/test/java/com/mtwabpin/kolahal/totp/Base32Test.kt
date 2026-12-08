// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Secrets as sites write them: Base32 (RFC 4648), padded or not, in any case, grouped with spaces or dashes. */
class Base32Test {
    private fun text(base32: String) = Base32.decode(base32).toString(Charsets.US_ASCII)

    /** RFC 4648's own examples, section 10. */
    @Test
    fun rfc4648Examples() {
        assertEquals("", text(""))
        assertEquals("f", text("MY======"))
        assertEquals("fo", text("MZXQ===="))
        assertEquals("foo", text("MZXW6==="))
        assertEquals("foob", text("MZXW6YQ="))
        assertEquals("fooba", text("MZXW6YTB"))
        assertEquals("foobar", text("MZXW6YTBOI======"))
    }

    @Test
    fun paddingIsOptional() {
        assertEquals("f", text("MY"))
        assertEquals("foo", text("MZXW6"))
        assertEquals("foobar", text("MZXW6YTBOI"))
    }

    @Test
    fun caseSpacesAndDashesDontCount() {
        assertEquals("foobar", text("mzxw6ytboi"))
        assertEquals("foobar", text("mzxw 6ytb oi"))
        assertEquals("foobar", text("MZXW-6YTB-OI"))
        assertEquals("foobar", text("  MzXw 6yTb\toI==  "))
    }

    /** The secret most guides show: "Hello!" and DE AD BE EF. */
    @Test
    fun aCommonSecret() {
        val expected = "Hello!".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())
        assertArrayEquals(expected, Base32.decode("JBSWY3DPEHPK3PXP"))
        assertArrayEquals(expected, Base32.decode("jbsw y3dp ehpk 3pxp"))
    }

    @Test
    fun aCharacterOutsideBase32IsNamed() {
        val e = assertThrows(TotpException::class.java) { Base32.decode("JBSWY3DP1HPK3PXP") }
        assertEquals(
            "The secret can't have '1'\nA secret has the letters A to Z and the digits 2 to 7\nIt may be the letter I or L",
            e.message,
        )
        val other = assertThrows(TotpException::class.java) { Base32.decode("JBSW!Y3DP") }
        assertEquals("The secret can't have '!'\nA secret has the letters A to Z and the digits 2 to 7", other.message)
        assertTrue(assertThrows(TotpException::class.java) { Base32.decode("JBSW0") }.message!!.endsWith("It may be the letter O"))
    }

    @Test
    fun paddingOnlyAtTheEnd() {
        val e = assertThrows(TotpException::class.java) { Base32.decode("MZ==XW6") }
        assertEquals("The secret has = in the middle\nOnly its end may have =", e.message)
    }
}
