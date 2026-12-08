// LAST_UPDATED: [2026-12-09 Wed 02:37]
// REVIEWED: no
package com.mtwabpin.kolahal.totp.aegis

import com.mtwabpin.kolahal.totp.TotpAccount
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.UUID

/**
 * [AegisVault] against fixtures written by an independent Python reference
 * (kept/arch-tools/aegis-fixtures.py, which also opens Aegis's own test vaults), and through its
 * own writer and back. The fixtures, in test resources totp/aegis/, hold made-up secrets:
 * - aegis-plain.json: four time-based entries, one with algo MD5, and eight items to skip.
 * - aegis-encrypted.json: two time-based entries, a hotp and a steam one, under scrypt N = 1024,
 *   with a biometric slot first and two password slots: "another-password" and "kolahal-test".
 */
class AegisVaultTest {
    private fun fixture(name: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/totp/aegis/$name")) { name }.use { it.readBytes() }

    private fun pw(text: String) = text.toCharArray()

    private fun unhex(text: String) = requireNotNull(AegisVault.hexOrNull(text))

    private val alice = AegisEntry("Example", "alice@example.com", unhex("48656c6c6f21deadbeef"), "SHA1", 6, 30)
    private val bob = AegisEntry("Kolahal Test", "bob", "12345678901234567890".toByteArray(), "SHA256", 8, 60)
    private val carol = AegisEntry("Padded", "carol", "kolahal-pad".toByteArray(), "SHA512", 7, 30)
    private val dave = AegisEntry("Old", "dave", "foobar".toByteArray(), "SHA1", 6, 30)

    private val counter = AegisSkipped("Counter", "erin", "Counter codes aren't supported")
    private val steam = AegisSkipped("Steam", "frank", "Steam codes aren't supported")

    // ---- reading the reference fixtures ---------------------------------------------------------

    @Test
    fun readsThePlainFixture() {
        val result = AegisVault.read(fixture("aegis-plain.json"))
        assertEquals(
            AegisReadResult.Success(
                // The MD5 entry reads as SHA1, as Aegis reads it for every type but mOTP.
                listOf(alice, bob, carol, dave),
                listOf(
                    counter,
                    steam,
                    AegisSkipped("MOTP", "grace", "mOTP codes aren't supported"),
                    AegisSkipped("Yandex", "heidi", "Yandex codes aren't supported"),
                    AegisSkipped("TooLong", "ivan", "10-digit codes aren't supported"),
                    AegisSkipped("Broken", "judy", "The secret isn't valid Base32"),
                    AegisSkipped("Empty", "mallory", "The secret is empty"),
                    AegisSkipped("Odd", "oscar", "Algorithm SHA224 isn't supported"),
                ),
            ),
            result,
        )
    }

    @Test
    fun aPlainVaultIgnoresAPassword() {
        assertTrue(AegisVault.read(fixture("aegis-plain.json"), pw("anything")) is AegisReadResult.Success)
    }

    @Test
    fun readsTheEncryptedFixtureWithEitherPassword() {
        val expected = AegisReadResult.Success(listOf(alice, bob), listOf(counter, steam))
        assertEquals(expected, AegisVault.read(fixture("aegis-encrypted.json"), pw("kolahal-test")))
        assertEquals(expected, AegisVault.read(fixture("aegis-encrypted.json"), pw("another-password")))
    }

    @Test
    fun anEncryptedVaultNeedsAPassword() {
        val result = AegisVault.read(fixture("aegis-encrypted.json"))
        assertEquals(AegisReadResult.NeedsPassword, result)
        assertEquals("This Aegis vault is encrypted\nEnter its password to import it", AegisReadResult.NeedsPassword.message)
    }

    @Test
    fun aWrongPasswordIsToldApart() {
        assertEquals(AegisReadResult.WrongPassword, AegisVault.read(fixture("aegis-encrypted.json"), pw("kolahal-tesT")))
        assertEquals(AegisReadResult.WrongPassword, AegisVault.read(fixture("aegis-encrypted.json"), pw("")))
    }

    @Test
    fun damagedContentIsNotAWrongPassword() {
        // The slots still open with the right password; the content's tag check fails.
        val root = JSONObject(String(fixture("aegis-encrypted.json"), Charsets.UTF_8))
        val db = root.getString("db")
        val flipped = (if (db[10] == 'A') 'B' else 'A') + ""
        root.put("db", db.substring(0, 10) + flipped + db.substring(11))
        assertEquals(
            AegisReadResult.Damaged("This Aegis vault is damaged\nIts content fails the integrity check"),
            AegisVault.read(root.toString().toByteArray(), pw("kolahal-test")),
        )
    }

    @Test
    fun aBrokenHeaderIsDamaged() {
        val root = JSONObject(String(fixture("aegis-encrypted.json"), Charsets.UTF_8))
        root.getJSONObject("header").getJSONObject("params").put("tag", "zz")
        assertEquals(
            AegisReadResult.Damaged("This Aegis vault is damaged\nIts encryption details are missing or wrong"),
            AegisVault.read(root.toString().toByteArray(), pw("kolahal-test")),
        )
    }

    @Test
    fun otherFilesAreNotAegisVaults() {
        val notAVault = AegisReadResult.Unsupported("This file isn't an Aegis vault\nChoose a .json file exported from Aegis")
        assertEquals(notAVault, AegisVault.read("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP".toByteArray()))
        assertEquals(notAVault, AegisVault.read("{}".toByteArray()))
        assertEquals(notAVault, AegisVault.read(ByteArray(0)))
        assertEquals(notAVault, AegisVault.read("""{"version": 1, "db": {}}""".toByteArray()))
    }

    @Test
    fun newerFormatsAreUnsupported() {
        val vault = JSONObject(String(fixture("aegis-plain.json"), Charsets.UTF_8)).put("version", 2)
        assertEquals(
            AegisReadResult.Unsupported("This Aegis vault is a newer format\nIts vault version is 2, Kolahal reads 1"),
            AegisVault.read(vault.toString().toByteArray()),
        )
        val content = JSONObject(String(fixture("aegis-plain.json"), Charsets.UTF_8))
        content.getJSONObject("db").put("version", 4)
        assertEquals(
            AegisReadResult.Unsupported("This Aegis vault is a newer format\nIts content version is 4, Kolahal reads up to 3"),
            AegisVault.read(content.toString().toByteArray()),
        )
    }

    @Test
    fun anOversizedScryptRequestIsRefused() {
        val root = JSONObject(String(fixture("aegis-encrypted.json"), Charsets.UTF_8))
        val slots = root.getJSONObject("header").getJSONArray("slots")
        for (i in 0 until slots.length()) slots.getJSONObject(i).put("n", 1048576)
        val expected = AegisReadResult.Unsupported("The vault's password needs 1024 MiB\nThe limit is 64 MiB")
        // Refused before any password is asked for, and with one.
        assertEquals(expected, AegisVault.read(root.toString().toByteArray()))
        assertEquals(expected, AegisVault.read(root.toString().toByteArray(), pw("kolahal-test")))
    }

    /**
     * At most [AegisVault.MAX_PASSWORD_SLOTS] password slots are tried, so a file full of slots
     * costs at most that many scrypt runs. Here the slot the password opens comes after 2 or 3
     * that it doesn't.
     */
    @Test
    fun onlyTheFirstThreePasswordSlotsAreTried() {
        fun withDecoys(decoys: Int): ByteArray {
            val root = JSONObject(String(AegisVault.writeEncrypted(written, pw("secret"), 1024, SecureRandom()), Charsets.UTF_8))
            val slots = root.getJSONObject("header").getJSONArray("slots")
            val real = slots.getJSONObject(0)
            val all = org.json.JSONArray()
            repeat(decoys) { all.put(JSONObject(real.toString()).put("salt", "00".repeat(32))) }
            all.put(real)
            root.getJSONObject("header").put("slots", all)
            return root.toString().toByteArray()
        }
        assertEquals(3, AegisVault.MAX_PASSWORD_SLOTS)
        var runs = 0
        assertEquals(AegisReadResult.Success(written, emptyList()), AegisVault.read(withDecoys(2), pw("secret")))
        assertEquals(AegisReadResult.WrongPassword, AegisVault.read(withDecoys(3), pw("secret")) { runs++ })
        // Each scrypt run at N = 1024 checks 8 times (every 256 rounds of its two loops): 3 runs.
        assertEquals(3 * 8, runs)
    }

    /** What the check throws ends the read, as a coroutine's cancel does. */
    @Test
    fun aReadCanBeCancelled() {
        val bytes = AegisVault.writeEncrypted(written, pw("secret"), 1024, SecureRandom())
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            AegisVault.read(bytes, pw("secret")) { throw java.util.concurrent.CancellationException() }
        }
    }

    // ---- writing and reading back ---------------------------------------------------------------

    private val written = listOf(alice, bob, carol, dave.copy(issuer = "", name = "nameless \"quoted\" / ü"))

    @Test
    fun anEncryptedVaultRoundTrips() {
        val bytes = AegisVault.writeEncrypted(written, pw("pässwörd ✓"), 1024, SecureRandom())
        assertEquals(AegisReadResult.Success(written, emptyList()), AegisVault.read(bytes, pw("pässwörd ✓")))
        assertEquals(AegisReadResult.WrongPassword, AegisVault.read(bytes, pw("passwörd ✓")))
        assertEquals(AegisReadResult.NeedsPassword, AegisVault.read(bytes))
    }

    @Test
    fun anEncryptedVaultHasAegissFields() {
        val root = JSONObject(String(AegisVault.writeEncrypted(written, pw("secret"), 1024, SecureRandom()), Charsets.UTF_8))
        assertEquals(1, root.getInt("version"))
        val header = root.getJSONObject("header")
        val slots = header.getJSONArray("slots")
        assertEquals(1, slots.length())
        val slot = slots.getJSONObject(0)
        assertEquals(1, slot.getInt("type"))
        assertEquals(4, UUID.fromString(slot.getString("uuid")).version())
        assertEquals(64, slot.getString("key").length)
        assertEquals(24, slot.getJSONObject("key_params").getString("nonce").length)
        assertEquals(32, slot.getJSONObject("key_params").getString("tag").length)
        assertEquals(1024, slot.getInt("n"))
        assertEquals(8, slot.getInt("r"))
        assertEquals(1, slot.getInt("p"))
        assertEquals(64, slot.getString("salt").length)
        assertTrue(slot.getBoolean("repaired"))
        assertFalse(slot.getBoolean("is_backup"))
        assertEquals(24, header.getJSONObject("params").getString("nonce").length)
        assertEquals(32, header.getJSONObject("params").getString("tag").length)
        assertTrue(root.get("db") is String)
        // Hex in lower case, as Aegis writes it.
        assertEquals(slot.getString("salt").lowercase(), slot.getString("salt"))
    }

    @Test
    fun anEncryptedVaultUsesAegissScryptByDefault() {
        val root = JSONObject(String(AegisVault.writeEncrypted(listOf(alice), pw("secret")), Charsets.UTF_8))
        val slot = root.getJSONObject("header").getJSONArray("slots").getJSONObject(0)
        assertEquals(32768, slot.getInt("n"))
    }

    @Test
    fun twoExportsShareNoNonceOrSalt() {
        fun slotOf(bytes: ByteArray) = JSONObject(String(bytes, Charsets.UTF_8)).getJSONObject("header")
        val a = slotOf(AegisVault.writeEncrypted(written, pw("secret"), 1024, SecureRandom()))
        val b = slotOf(AegisVault.writeEncrypted(written, pw("secret"), 1024, SecureRandom()))
        assertNotEquals(a.getJSONObject("params").getString("nonce"), b.getJSONObject("params").getString("nonce"))
        assertNotEquals(
            a.getJSONArray("slots").getJSONObject(0).getString("salt"),
            b.getJSONArray("slots").getJSONObject(0).getString("salt"),
        )
    }

    @Test
    fun aPlainVaultRoundTrips() {
        val bytes = AegisVault.writePlain(written)
        assertEquals(AegisReadResult.Success(written, emptyList()), AegisVault.read(bytes))
    }

    @Test
    fun aPlainVaultHasAegissFields() {
        val root = JSONObject(String(AegisVault.writePlain(listOf(carol)), Charsets.UTF_8))
        assertEquals(1, root.getInt("version"))
        assertTrue(root.getJSONObject("header").isNull("slots"))
        assertTrue(root.getJSONObject("header").isNull("params"))
        val db = root.getJSONObject("db")
        assertEquals(3, db.getInt("version"))
        assertEquals(0, db.getJSONArray("groups").length())
        assertTrue(db.getBoolean("icons_optimized"))
        val entry = db.getJSONArray("entries").getJSONObject(0)
        assertEquals("totp", entry.getString("type"))
        assertEquals(4, UUID.fromString(entry.getString("uuid")).version())
        assertEquals("carol", entry.getString("name"))
        assertEquals("Padded", entry.getString("issuer"))
        assertEquals("", entry.getString("note"))
        assertFalse(entry.getBoolean("favorite"))
        assertTrue(entry.has("icon") && entry.isNull("icon"))
        assertEquals(0, entry.getJSONArray("groups").length())
        val info = entry.getJSONObject("info")
        // Upper case, without padding, as Aegis writes secrets.
        assertEquals("NNXWYYLIMFWC24DBMQ", info.getString("secret"))
        assertEquals("SHA512", info.getString("algo"))
        assertEquals(7, info.getInt("digits"))
        assertEquals(30, info.getInt("period"))
    }

    // ---- the parts ------------------------------------------------------------------------------

    @Test
    fun base32ReadsAnyCaseSpacesAndPadding() {
        val expected = "foobar".toByteArray()
        for (text in listOf("MZXW6YTBOI", "mzxw6ytboi", "MZXW 6YTB OI", "MZXW6YTBOI======", "mZxW6yTbOi==")) {
            assertTrue(text, expected.contentEquals(AegisVault.base32OrNull(text)))
        }
        assertNull(AegisVault.base32OrNull("MZXW6YTBO1"))
        assertNull(AegisVault.base32OrNull("MZX"))
        assertNull(AegisVault.base32OrNull("MZ=XW"))
    }

    @Test
    fun base32WritesRfc4648() {
        // RFC 4648 section 10, without the padding.
        val vectors = mapOf("" to "", "f" to "MY", "fo" to "MZXQ", "foo" to "MZXW6", "foob" to "MZXW6YQ",
            "fooba" to "MZXW6YTB", "foobar" to "MZXW6YTBOI")
        for ((plain, encoded) in vectors) {
            assertEquals(encoded, AegisVault.base32(plain.toByteArray()))
            assertTrue(plain, plain.toByteArray().contentEquals(AegisVault.base32OrNull(encoded)))
        }
    }

    /** An entry whose secret the store couldn't read back is skipped; the longest it can is read. */
    @Test
    fun aSecretOverTheLimitIsSkipped() {
        val longest = AegisEntry("Long", "ok", ByteArray(TotpAccount.MAX_SECRET_BYTES) { it.toByte() }, "SHA1", 6, 30)
        val tooLong = longest.copy(name = "too", secret = ByteArray(TotpAccount.MAX_SECRET_BYTES + 1) { it.toByte() })
        assertEquals(
            AegisReadResult.Success(listOf(longest), listOf(AegisSkipped("Long", "too", "The secret is too long"))),
            AegisVault.read(AegisVault.writePlain(listOf(longest, tooLong))),
        )
        val encrypted = AegisVault.writeEncrypted(listOf(longest, tooLong), pw("secret"), 1024, SecureRandom())
        assertEquals(
            AegisReadResult.Success(listOf(longest), listOf(AegisSkipped("Long", "too", "The secret is too long"))),
            AegisVault.read(encrypted, pw("secret")),
        )
    }

    @Test
    fun entriesAreEqualByContentAndNeverPrintTheirSecret() {
        val a = AegisEntry("Example", "alice", "TOPSECRETKEY".toByteArray(), "SHA1", 6, 30)
        val b = AegisEntry("Example", "alice", "TOPSECRETKEY".toByteArray(), "SHA1", 6, 30)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, a.copy(secret = "OTHERKEY".toByteArray()))
        val printed = AegisReadResult.Success(listOf(a), emptyList()).toString()
        for (form in listOf("TOPSECRETKEY", AegisVault.base32(a.secret), AegisVault.hex(a.secret), "[B@")) {
            assertFalse(printed, printed.contains(form))
        }
        assertEquals("AegisEntry(issuer=Example, name=alice, algorithm=SHA1, digits=6, period=30)", a.toString())
    }
}
