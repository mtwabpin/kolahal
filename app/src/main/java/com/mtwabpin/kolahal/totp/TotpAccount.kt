// LAST_UPDATED: [2026-12-09 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * A 2FA account: what makes its codes, and the names it shows under. Making one checks it, so every
 * account is usable: a [TotpException] says what is wrong.
 * - [issuer] is the site or company (it may be empty), [name] the account there, often an email address.
 *   One of the two has a name in it.
 * - [secret] is at least 80 bits ([MIN_SECRET_BYTES]), as RFC 4226 asks, and at most
 *   [MAX_SECRET_BYTES], the most the store reads back ([TotpVault]).
 * - [digits] is 6, 7 or 8, and [period] (seconds) is over 0.
 *
 * [toString] leaves the secret out, so an account printed by mistake doesn't show it.
 */
class TotpAccount(
    val id: String,
    val issuer: String,
    val name: String,
    val secret: ByteArray,
    val algorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
    val digits: Int = Totp.DIGITS,
    val period: Int = Totp.PERIOD,
) {
    init {
        if (issuer.isBlank() && name.isBlank()) throw TotpException("The account has no name\nEnter a name, such as an email address")
        if (name.length > MAX_NAME) throw TotpException("The name is too long\nIt can have up to $MAX_NAME characters")
        if (issuer.length > MAX_NAME) throw TotpException("The issuer is too long\nIt can have up to $MAX_NAME characters")
        if (secret.isEmpty()) throw TotpException("The secret is empty\nEnter the key the site shows")
        if (secret.size < MIN_SECRET_BYTES) throw TotpException(
            "The secret is too short\nIt has ${secret.size * 8} bits, and a secret needs at least ${MIN_SECRET_BYTES * 8}\nCheck that it was copied whole"
        )
        if (secret.size > MAX_SECRET_BYTES) throw TotpException(
            "The secret is too long\nIt has ${secret.size * 8} bits, and a secret can have up to ${MAX_SECRET_BYTES * 8}\nCheck that it is the key the site shows"
        )
        if (digits !in MIN_DIGITS..MAX_DIGITS) throw TotpException("Digits must be 6, 7 or 8, not $digits")
        if (period <= 0) throw TotpException("The period can't be $period\nIt is in seconds, and must be over 0")
    }

    /** This account under other names. */
    fun renamed(issuer: String, name: String) =
        TotpAccount(id, issuer.trim(), name.trim(), secret, algorithm, digits, period)

    override fun equals(other: Any?) = other is TotpAccount && id == other.id && issuer == other.issuer &&
        name == other.name && secret.contentEquals(other.secret) && algorithm == other.algorithm &&
        digits == other.digits && period == other.period

    override fun hashCode() = id.hashCode()

    override fun toString() = "TotpAccount($id, $issuer, $name, $algorithm, $digits digits, ${period}s)"

    companion object {
        /** RFC 4226 asks for a secret of 128 bits and allows no fewer than 80. */
        const val MIN_SECRET_BYTES = 10

        /**
         * The longest secret: 8192 bits. Real ones are 10 to 64 bytes, and Aegis's a few hundred at
         * most. The store reads back no longer one, so none is made.
         */
        const val MAX_SECRET_BYTES = 1024
        const val MIN_DIGITS = 6
        const val MAX_DIGITS = 8
        const val MAX_NAME = 200

        fun newId(): String = UUID.randomUUID().toString()
    }
}

/**
 * Makes accounts from what a site gives: a link from its QR code (`otpauth://totp/…`), or the fields
 * typed in by hand. Each throws a [TotpException] that says what is wrong.
 */
object TotpInput {
    private const val SCHEME = "otpauth://"

    /**
     * The account in [link]: `otpauth://totp/<label>?secret=…&issuer=…&algorithm=…&digits=…&period=…`.
     * - The label is `Issuer:account` or only the account, percent-encoded.
     * - The `issuer` parameter wins over the label's.
     * - Only `secret` is needed. The others default to SHA1, 6 digits and 30 seconds.
     * - Counter codes (`otpauth://hotp/`) are refused.
     */
    fun fromLink(link: String, id: String = TotpAccount.newId()): TotpAccount {
        val text = link.trim()
        if (!text.startsWith(SCHEME, ignoreCase = true)) throw TotpException("Not a 2FA link\nA 2FA link starts with otpauth://totp/")
        val rest = text.substring(SCHEME.length)
        val typeEnd = rest.indexOfFirst { it == '/' || it == '?' }.let { if (it < 0) rest.length else it }
        val type = rest.substring(0, typeEnd).lowercase()
        if (type == "hotp") throw TotpException(
            "Counter codes (HOTP) aren't supported\nOnly time-based codes (TOTP) are"
        )
        if (type != "totp") throw TotpException("Not a 2FA link\nA 2FA link starts with otpauth://totp/")
        val afterType = rest.substring(typeEnd).removePrefix("/")
        val label = percentDecode(afterType.substringBefore('?'), plusIsSpace = false)
        val params = query(afterType.substringAfter('?', ""))
        val secret = params["secret"]?.takeIf { it.isNotBlank() }
            ?: throw TotpException("The link has no secret\nType the account's secret key instead")
        val labelIssuer = if (':' in label) label.substringBefore(':').trim() else ""
        val name = label.substringAfter(':').trim()
        return TotpAccount(
            id = id,
            issuer = params["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: labelIssuer,
            name = name,
            secret = Base32.decode(secret),
            algorithm = algorithmOf(params["algorithm"]),
            digits = digitsOf(params["digits"]),
            period = periodOf(params["period"]),
        )
    }

    /**
     * The account typed in by hand: [name], [issuer], and [secret] in Base32. [algorithm], [digits]
     * and [period] are text as typed; left blank, each takes its usual value.
     */
    fun fromFields(
        name: String,
        secret: String,
        issuer: String = "",
        algorithm: String = "",
        digits: String = "",
        period: String = "",
        id: String = TotpAccount.newId(),
    ): TotpAccount {
        if (secret.isBlank()) throw TotpException("The secret is empty\nEnter the key the site shows")
        return TotpAccount(
            id = id,
            issuer = issuer.trim(),
            name = name.trim(),
            secret = Base32.decode(secret),
            algorithm = algorithmOf(algorithm),
            digits = digitsOf(digits),
            period = periodOf(period),
        )
    }

    private fun algorithmOf(text: String?): TotpAlgorithm =
        if (text.isNullOrBlank()) TotpAlgorithm.SHA1
        else TotpAlgorithm.of(text) ?: throw TotpException("Unknown algorithm: ${text.trim()}\nUse SHA1, SHA256 or SHA512")

    private fun digitsOf(text: String?): Int {
        if (text.isNullOrBlank()) return Totp.DIGITS
        val digits = text.trim().toIntOrNull()
        if (digits == null || digits !in TotpAccount.MIN_DIGITS..TotpAccount.MAX_DIGITS) {
            throw TotpException("Digits must be 6, 7 or 8, not '${text.trim()}'")
        }
        return digits
    }

    private fun periodOf(text: String?): Int {
        if (text.isNullOrBlank()) return Totp.PERIOD
        val period = text.trim().toIntOrNull()
        if (period == null || period <= 0) throw TotpException("The period can't be '${text.trim()}'\nIt is in seconds, and must be over 0")
        return period
    }

    /** The parameters of [query] (`a=1&b=2`), by lowercase name. The first of a name counts. */
    private fun query(query: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val key = percentDecode(part.substringBefore('='), plusIsSpace = true).trim().lowercase()
            val value = percentDecode(part.substringAfter('=', ""), plusIsSpace = true)
            if (key !in out) out[key] = value
        }
        return out
    }

    /**
     * [text] with its `%xx` codes turned back into what they stand for (UTF-8). A `%` without two hex
     * digits after it stays as it is. In a query a `+` is a space, as Android's own parser reads it; in
     * the label it stays a `+`, as in `me+2fa@example.com`.
     */
    internal fun percentDecode(text: String, plusIsSpace: Boolean): String {
        val bytes = ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val hex = if (c == '%' && i + 2 < text.length) hexByte(text[i + 1], text[i + 2]) else null
            when {
                hex != null -> {
                    bytes.write(hex)
                    i += 3
                }
                c == '+' && plusIsSpace -> {
                    bytes.write(' '.code)
                    i++
                }
                else -> {
                    // A whole character, a surrogate pair included, so an emoji stays whole.
                    val end = if (c.isHighSurrogate() && i + 1 < text.length) i + 2 else i + 1
                    bytes.write(text.substring(i, end).toByteArray(Charsets.UTF_8))
                    i = end
                }
            }
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    /** The byte two hex digits stand for, or null when either isn't a hex digit. */
    private fun hexByte(high: Char, low: Char): Int? {
        val h = Character.digit(high, 16)
        val l = Character.digit(low, 16)
        return if (h < 0 || l < 0) null else h * 16 + l
    }
}
