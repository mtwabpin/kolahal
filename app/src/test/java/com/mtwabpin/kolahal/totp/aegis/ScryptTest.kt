// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp.aegis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** [Scrypt] against the test vectors of RFC 7914 (section 11 for PBKDF2, section 12 for scrypt). */
class ScryptTest {
    private fun hex(bytes: ByteArray) = AegisVault.hex(bytes)

    @Test
    fun pbkdf2MatchesRfc7914Section11() {
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc" +
                "49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            hex(Scrypt.pbkdf2Sha256("passwd".toByteArray(), "salt".toByteArray(), 1, 64)),
        )
        assertEquals(
            "4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56" +
                "a1d425a1225833549adb841b51c9b3176a272bdebba1d078478f62b397f33c8d",
            hex(Scrypt.pbkdf2Sha256("Password".toByteArray(), "NaCl".toByteArray(), 80000, 64)),
        )
    }

    @Test
    fun scryptMatchesRfc7914Section12EmptyPassword() {
        assertEquals(
            "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442" +
                "fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906",
            hex(Scrypt.derive(ByteArray(0), ByteArray(0), 16, 1, 1, 64)),
        )
    }

    @Test
    fun scryptMatchesRfc7914Section12Password() {
        assertEquals(
            "fdbabe1c9d3472007856e7190d01e9fe7c6ad7cbc8237830e77376634b373162" +
                "2eaf30d92e22a3886ff109279d9830dac727afb94a83ee6d8360cbdfa2cc0640",
            hex(Scrypt.derive("password".toByteArray(), "NaCl".toByteArray(), 1024, 8, 16, 64)),
        )
    }

    @Test
    fun scryptMatchesRfc7914Section12PleaseLetMeIn() {
        assertEquals(
            "7023bdcb3afd7348461c06cd81fd38ebfda8fbba904f8e3ea9b543f6545da1f2" +
                "d5432955613f0fcf62d49705242a9af9e61e85dc0d651e40dfcf017b45575887",
            hex(Scrypt.derive("pleaseletmein".toByteArray(), "SodiumChloride".toByteArray(), 16384, 8, 1, 64)),
        )
    }

    @Test
    fun theRfcsGigabyteVectorIsRefused() {
        // Section 12's fourth vector takes 1 GiB: over the cap, refused before any memory is taken.
        val error = assertThrows(IllegalArgumentException::class.java) {
            Scrypt.derive("pleaseletmein".toByteArray(), "SodiumChloride".toByteArray(), 1048576, 8, 1, 64)
        }
        assertEquals("The vault's password needs 1024 MiB\nThe limit is 256 MiB", error.message)
    }

    @Test
    fun parametersAreChecked() {
        assertNull(Scrypt.problem(32768, 8, 1))
        assertNull(Scrypt.problem(2, 1, 1))
        assertEquals("The vault's scrypt N is 1000\nIt must be a power of 2 above 1", Scrypt.problem(1000, 8, 1))
        assertEquals("The vault's scrypt N is 1\nIt must be a power of 2 above 1", Scrypt.problem(1, 8, 1))
        assertEquals("The vault's scrypt N is 0\nIt must be a power of 2 above 1", Scrypt.problem(0, 8, 1))
        assertEquals("The vault's scrypt r and p are 0 and 1\nBoth must be 1 or more", Scrypt.problem(1024, 0, 1))
        assertEquals("The vault's scrypt r and p are 8 and 0\nBoth must be 1 or more", Scrypt.problem(1024, 8, 0))
        assertEquals("The vault's scrypt N is 65536\nWith r = 1 it must be below 65536", Scrypt.problem(65536, 1, 1))
        // 256 MiB is allowed, one step more is not.
        assertNull(Scrypt.problem(262144, 8, 1))
        assertEquals("The vault's password needs 512 MiB\nThe limit is 256 MiB", Scrypt.problem(524288, 8, 1))
        // Huge values don't overflow into a pass.
        assertNotNull(Scrypt.problem(1 shl 30, Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(
            "The vault's password is too slow to check\nIts scrypt N, r and p are 32768, 8 and 128",
            Scrypt.problem(32768, 8, 128),
        )
    }
}
