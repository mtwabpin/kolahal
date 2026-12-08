// LAST_UPDATED: [2026-12-09 Wed 02:37]
// REVIEWED: no
package com.mtwabpin.kolahal.totp.aegis

import com.mtwabpin.kolahal.totp.TotpAccount
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.CharBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Reads and writes Aegis vault files (Aegis's docs/vault.md), plain or encrypted.
 *
 * A vault is `{"version": 1, "header": {"slots", "params"}, "db"}`. In a plain one the header's
 * slots and params are null and `db` is the content object. In an encrypted one `db` is the
 * content's JSON sealed with AES-256-GCM under a random master key; each password slot holds that
 * key sealed under scrypt(password, salt). Only time-based codes come in; other items are
 * listed as skipped. Reading or writing an encrypted vault runs scrypt: call it off the main
 * thread, with a check that lets it be cancelled.
 *
 * A hostile file costs little: scrypt's memory and work are capped ([Scrypt.MAX_MEMORY],
 * [Scrypt.MAX_WORK]), and at most [MAX_PASSWORD_SLOTS] password slots are tried.
 */
object AegisVault {
    /** The vault file version this reads and writes. */
    const val VAULT_VERSION = 1

    /** The newest content version this reads, and the one it writes. */
    const val CONTENT_VERSION = 3

    /** scrypt's N for a new password slot, as Aegis uses it; r is 8 and p is 1. */
    const val SCRYPT_N = 32768
    private const val SCRYPT_R = 8
    private const val SCRYPT_P = 1

    private const val SLOT_PASSWORD = 1

    /**
     * The most password slots a read tries, in the file's order. Aegis writes one, or two with a
     * backup password; each try runs scrypt once.
     */
    const val MAX_PASSWORD_SLOTS = 3
    private const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16

    private const val NOT_A_VAULT = "This file isn't an Aegis vault\nChoose a .json file exported from Aegis"
    private const val DAMAGED = "This Aegis vault is damaged"

    /**
     * Reads a vault from [bytes]. [password] is needed only for an encrypted vault; without one,
     * an encrypted vault gives [AegisReadResult.NeedsPassword]. The caller clears [password].
     * scrypt calls [check] as it works ([Scrypt.derive]): what it throws to cancel goes out of here.
     */
    fun read(bytes: ByteArray, password: CharArray? = null, check: () -> Unit = {}): AegisReadResult {
        val root = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: JSONException) {
            return AegisReadResult.Unsupported(NOT_A_VAULT)
        }
        val version = integer(root, "version")
        val header = root.optJSONObject("header")
        if (version == null || header == null || !root.has("db")) return AegisReadResult.Unsupported(NOT_A_VAULT)
        if (version > VAULT_VERSION) {
            return AegisReadResult.Unsupported(
                "This Aegis vault is a newer format\nIts vault version is $version, Kolahal reads $VAULT_VERSION",
            )
        }
        if (header.isNull("slots") && header.isNull("params")) {
            val db = root.optJSONObject("db") ?: return damaged("Its header says plain, but its content is not")
            return readContent(db)
        }
        return readEncrypted(root, header, password, check)
    }

    /**
     * Writes [entries] as an encrypted vault, which only [password] opens: a new master key and
     * one password slot with scrypt N = [SCRYPT_N], r = 8, p = 1, as Aegis writes them. scrypt
     * calls [check] as it works, as in [read].
     */
    fun writeEncrypted(
        entries: List<AegisEntry>,
        password: CharArray,
        random: SecureRandom = SecureRandom(),
        check: () -> Unit = {},
    ): ByteArray = writeEncrypted(entries, password, SCRYPT_N, random, check)

    /** [writeEncrypted] with another scrypt [n], so tests can use a cheap one. */
    internal fun writeEncrypted(
        entries: List<AegisEntry>,
        password: CharArray,
        n: Int,
        random: SecureRandom,
        check: () -> Unit = {},
    ): ByteArray {
        require(password.isNotEmpty()) { "A password is required" }
        val master = randomBytes(random, KEY_BYTES)
        val salt = randomBytes(random, KEY_BYTES)
        val passwordBytes = utf8(password)
        var kek: ByteArray? = null
        var content: ByteArray? = null
        try {
            kek = Scrypt.derive(passwordBytes, salt, n, SCRYPT_R, SCRYPT_P, KEY_BYTES, check)
            val wrapped = seal(kek, master, random)
            val slot = JSONObject()
                .put("type", SLOT_PASSWORD)
                .put("uuid", UUID.randomUUID().toString())
                .put("key", hex(wrapped.ciphertext))
                .put("key_params", wrapped.params())
                .put("n", n)
                .put("r", SCRYPT_R)
                .put("p", SCRYPT_P)
                .put("salt", hex(salt))
                .put("repaired", true)
                .put("is_backup", false)
            content = contentJson(entries).toString(4).toByteArray(Charsets.UTF_8)
            val sealed = seal(master, content, random)
            val header = JSONObject()
                .put("slots", JSONArray().put(slot))
                .put("params", sealed.params())
            return vaultJson(header, Base64.getEncoder().encodeToString(sealed.ciphertext))
        } finally {
            master.fill(0)
            passwordBytes.fill(0)
            kek?.fill(0)
            content?.fill(0)
        }
    }

    /** Writes [entries] as a plain vault: anyone with the file can read the secrets. */
    fun writePlain(entries: List<AegisEntry>): ByteArray {
        val header = JSONObject().put("slots", JSONObject.NULL).put("params", JSONObject.NULL)
        return vaultJson(header, contentJson(entries))
    }

    // ---- reading ------------------------------------------------------------------------------

    private class PasswordSlot(
        val key: ByteArray,
        val nonce: ByteArray,
        val tag: ByteArray,
        val n: Int,
        val r: Int,
        val p: Int,
        val salt: ByteArray,
    )

    private fun readEncrypted(root: JSONObject, header: JSONObject, password: CharArray?, check: () -> Unit): AegisReadResult {
        val slots = header.optJSONArray("slots") ?: return damaged("Its header has no slots")
        val params = header.optJSONObject("params") ?: return damaged("Its header has no encryption details")
        val nonce = hexOrNull(string(params, "nonce"))
        val tag = hexOrNull(string(params, "tag"))
        if (nonce == null || nonce.isEmpty() || tag == null || tag.size != TAG_BYTES) {
            return damaged("Its encryption details are missing or wrong")
        }
        val ciphertext = string(root, "db")?.let { base64OrNull(it) } ?: return damaged("Its content is not Base64")

        val passwordSlots = mutableListOf<PasswordSlot>()
        for (i in 0 until slots.length()) {
            val slot = slots.optJSONObject(i) ?: return damaged("Slot ${i + 1} is not an object")
            // Biometric slots (type 2) need a key in the KeyStore of the phone that made them.
            if (integer(slot, "type") != SLOT_PASSWORD) continue
            val keyParams = slot.optJSONObject("key_params")
            val parsed = PasswordSlot(
                key = hexOrNull(string(slot, "key")) ?: return damaged("Slot ${i + 1} has no key"),
                nonce = keyParams?.let { hexOrNull(string(it, "nonce")) } ?: return damaged("Slot ${i + 1} has no nonce"),
                tag = keyParams?.let { hexOrNull(string(it, "tag")) } ?: return damaged("Slot ${i + 1} has no tag"),
                n = integer(slot, "n") ?: return damaged("Slot ${i + 1} has no scrypt N"),
                r = integer(slot, "r") ?: return damaged("Slot ${i + 1} has no scrypt r"),
                p = integer(slot, "p") ?: return damaged("Slot ${i + 1} has no scrypt p"),
                salt = hexOrNull(string(slot, "salt")) ?: return damaged("Slot ${i + 1} has no salt"),
            )
            if (parsed.nonce.isEmpty() || parsed.tag.size != TAG_BYTES) {
                return damaged("Slot ${i + 1} has a wrong nonce or tag")
            }
            passwordSlots += parsed
        }
        if (passwordSlots.isEmpty()) {
            return AegisReadResult.Unsupported("This Aegis vault has no password slot\nExport it from Aegis again, with a password")
        }
        val usable = passwordSlots.filter { Scrypt.problem(it.n, it.r, it.p) == null }.take(MAX_PASSWORD_SLOTS)
        if (usable.isEmpty()) {
            val first = passwordSlots.first()
            return AegisReadResult.Unsupported(Scrypt.problem(first.n, first.r, first.p)!!)
        }
        if (password == null) return AegisReadResult.NeedsPassword

        val passwordBytes = utf8(password)
        var master: ByteArray? = null
        try {
            for (slot in usable) {
                val kek = try {
                    Scrypt.derive(passwordBytes, slot.salt, slot.n, slot.r, slot.p, KEY_BYTES, check)
                } catch (_: OutOfMemoryError) {
                    // Within the cap, but more than this phone gives an app.
                    return AegisReadResult.Unsupported(
                        "The vault's password needs too much memory\nIts scrypt N, r and p are ${slot.n}, ${slot.r} and ${slot.p}",
                    )
                }
                try {
                    master = open(kek, slot.key, slot.nonce, slot.tag)
                    break
                } catch (_: BadPaddingException) {
                    // The tag check failed: another password's slot, or the wrong password.
                } catch (_: GeneralSecurityException) {
                    return damaged("A password slot can't be decrypted")
                } finally {
                    kek.fill(0)
                }
            }
        } finally {
            passwordBytes.fill(0)
        }
        val key = master ?: return AegisReadResult.WrongPassword
        var content: ByteArray? = null
        try {
            if (key.size != KEY_BYTES) return damaged("Its master key is ${key.size} bytes, not $KEY_BYTES")
            content = try {
                open(key, ciphertext, nonce, tag)
            } catch (_: BadPaddingException) {
                return damaged("Its content fails the integrity check")
            } catch (_: GeneralSecurityException) {
                return damaged("Its content can't be decrypted")
            }
            val db = try {
                JSONObject(String(content, Charsets.UTF_8))
            } catch (_: JSONException) {
                return damaged("Its decrypted content is not JSON")
            }
            return readContent(db)
        } finally {
            key.fill(0)
            content?.fill(0)
        }
    }

    private fun readContent(db: JSONObject): AegisReadResult {
        val version = integer(db, "version") ?: return damaged("Its content has no version")
        if (version > CONTENT_VERSION) {
            return AegisReadResult.Unsupported(
                "This Aegis vault is a newer format\nIts content version is $version, Kolahal reads up to $CONTENT_VERSION",
            )
        }
        val array = db.optJSONArray("entries") ?: return damaged("Its content has no list of entries")
        val entries = mutableListOf<AegisEntry>()
        val skipped = mutableListOf<AegisSkipped>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                skipped += AegisSkipped("", "", "Entry ${i + 1} is damaged")
                continue
            }
            when (val result = readEntry(obj)) {
                is AegisEntry -> entries += result
                is AegisSkipped -> skipped += result
            }
        }
        return AegisReadResult.Success(entries, skipped)
    }

    /** An [AegisEntry] for a time-based entry Kolahal can show, else an [AegisSkipped] saying why not. */
    private fun readEntry(obj: JSONObject): Any {
        val issuer = string(obj, "issuer") ?: ""
        val name = string(obj, "name") ?: ""
        fun skip(reason: String) = AegisSkipped(issuer, name, reason)

        when (val type = string(obj, "type")) {
            "totp" -> Unit
            "hotp" -> return skip("Counter codes aren't supported")
            "steam" -> return skip("Steam codes aren't supported")
            "motp" -> return skip("mOTP codes aren't supported")
            "yandex" -> return skip("Yandex codes aren't supported")
            null -> return skip("The entry has no type")
            else -> return skip("Code type '$type' isn't supported")
        }
        val info = obj.optJSONObject("info") ?: return skip("The entry has no code details")
        val algo = string(info, "algo") ?: return skip("The entry has no algorithm")
        // Aegis's own reading: an "Hmac" prefix is dropped, and MD5 on any type but mOTP means SHA1.
        var algorithm = algo.removePrefix("Hmac").uppercase(Locale.ROOT)
        if (algorithm == "MD5") algorithm = "SHA1"
        if (algorithm !in AegisEntry.ALGORITHMS) return skip("Algorithm $algo isn't supported")
        val digits = integer(info, "digits") ?: return skip("The entry has no number of digits")
        if (digits !in AegisEntry.DIGITS) return skip("$digits-digit codes aren't supported")
        val period = integer(info, "period") ?: return skip("The entry has no period")
        if (period < 1 || period > Int.MAX_VALUE / 1000) return skip("A period of $period seconds isn't supported")
        val encoded = string(info, "secret") ?: return skip("The entry has no secret")
        val secret = base32OrNull(encoded) ?: return skip("The secret isn't valid Base32")
        if (secret.isEmpty()) return skip("The secret is empty")
        if (secret.size > TotpAccount.MAX_SECRET_BYTES) return skip("The secret is too long")
        return AegisEntry(issuer, name, secret, algorithm, digits, period)
    }

    private fun damaged(detail: String) = AegisReadResult.Damaged("$DAMAGED\n$detail")

    /** A string value; null when it's missing, null or not a string. */
    private fun string(obj: JSONObject, key: String): String? = obj.opt(key) as? String

    /** A whole number, also from a string as Aegis's getInt allows; null when there is none. */
    private fun integer(obj: JSONObject, key: String): Int? = when (val value = obj.opt(key)) {
        is Int -> value
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
        is Number -> value.toDouble().let { d ->
            if (d == Math.floor(d) && d >= Int.MIN_VALUE && d <= Int.MAX_VALUE) d.toInt() else null
        }
        is String -> value.trim().toIntOrNull()
        else -> null
    }

    // ---- writing ------------------------------------------------------------------------------

    private fun contentJson(entries: List<AegisEntry>): JSONObject {
        val array = JSONArray()
        for (entry in entries) {
            val info = JSONObject()
                .put("secret", base32(entry.secret))
                .put("algo", entry.algorithm)
                .put("digits", entry.digits)
                .put("period", entry.period)
            array.put(
                JSONObject()
                    .put("type", "totp")
                    .put("uuid", UUID.randomUUID().toString())
                    .put("name", entry.name)
                    .put("issuer", entry.issuer)
                    .put("note", "")
                    .put("favorite", false)
                    .put("icon", JSONObject.NULL)
                    .put("info", info)
                    .put("groups", JSONArray()),
            )
        }
        return JSONObject()
            .put("version", CONTENT_VERSION)
            .put("entries", array)
            .put("groups", JSONArray())
            .put("icons_optimized", true)
    }

    /** The whole file, indented by 4 as Aegis writes it. */
    private fun vaultJson(header: JSONObject, db: Any): ByteArray =
        JSONObject()
            .put("version", VAULT_VERSION)
            .put("header", header)
            .put("db", db)
            .toString(4)
            .toByteArray(Charsets.UTF_8)

    // ---- AES-GCM, as Aegis uses it: the 16-byte tag is kept apart from the ciphertext ----------

    private class Sealed(val ciphertext: ByteArray, val nonce: ByteArray, val tag: ByteArray) {
        fun params(): JSONObject = JSONObject().put("nonce", hex(nonce)).put("tag", hex(tag))
    }

    private fun seal(key: ByteArray, plaintext: ByteArray, random: SecureRandom): Sealed {
        val nonce = randomBytes(random, NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
        val out = cipher.doFinal(plaintext)
        val split = out.size - TAG_BYTES
        val sealed = Sealed(out.copyOfRange(0, split), nonce, out.copyOfRange(split, out.size))
        out.fill(0)
        return sealed
    }

    /** Opens [ciphertext] with its [tag]; a failed tag check throws a [BadPaddingException]. */
    private fun open(key: ByteArray, ciphertext: ByteArray, nonce: ByteArray, tag: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
        return cipher.doFinal(ciphertext + tag)
    }

    private fun randomBytes(random: SecureRandom, size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    /** The password as UTF-8, as Aegis turns it into bytes; the encoder's buffer is cleared. */
    private fun utf8(chars: CharArray): ByteArray {
        val buffer = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
        val out = ByteArray(buffer.remaining())
        buffer.get(out)
        if (buffer.hasArray()) buffer.array().fill(0)
        return out
    }

    // ---- text encodings -----------------------------------------------------------------------

    private const val HEX_DIGITS = "0123456789abcdef"
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** Lower-case hex, as Aegis writes it. */
    internal fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            out.append(HEX_DIGITS[(b.toInt() ushr 4) and 0xf])
            out.append(HEX_DIGITS[b.toInt() and 0xf])
        }
        return out.toString()
    }

    /** Hex of either case; null for anything else, or an odd length. */
    internal fun hexOrNull(text: String?): ByteArray? {
        if (text == null || text.length % 2 != 0) return null
        val out = ByteArray(text.length / 2)
        for (i in out.indices) {
            val high = Character.digit(text[2 * i], 16)
            val low = Character.digit(text[2 * i + 1], 16)
            if (high < 0 || low < 0) return null
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private fun base64OrNull(text: String): ByteArray? = try {
        Base64.getDecoder().decode(text.filterNot { it.isWhitespace() })
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Base32 (RFC 4648) in upper case without padding, as Aegis writes secrets. */
    internal fun base32(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(BASE32_ALPHABET[(buffer ushr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) out.append(BASE32_ALPHABET[(buffer shl (5 - bits)) and 31])
        return out.toString()
    }

    /**
     * Base32 (RFC 4648) of either case, with or without "=" padding at the end, spaces ignored.
     * Null for any other character, or a length no byte count gives (1, 3 or 6 letters over a
     * multiple of 8).
     */
    internal fun base32OrNull(text: String): ByteArray? {
        val letters = text.filterNot { it == ' ' }.trimEnd('=')
        if (letters.length % 8 in setOf(1, 3, 6)) return null
        val out = ByteArray(letters.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var at = 0
        for (c in letters) {
            val value = BASE32_ALPHABET.indexOf(c.uppercaseChar())
            if (value < 0) return null
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                out[at++] = (buffer ushr (bits - 8)).toByte()
                bits -= 8
            }
        }
        return out
    }
}
