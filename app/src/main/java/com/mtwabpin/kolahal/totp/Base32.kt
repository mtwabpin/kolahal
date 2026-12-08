// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp

/**
 * Base32 as RFC 4648 writes it (`A`–`Z`, `2`–`7`), the form sites give a 2FA secret in.
 * - Upper and lower case read the same.
 * - Spaces and `-` are skipped, as sites group the letters to make them easier to type.
 * - The `=` padding at the end is optional.
 */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** [text] as bytes. Bits left over at the end, fewer than 8, are dropped. */
    fun decode(text: String): ByteArray {
        val clean = text.filterNot { it.isWhitespace() || it == '-' }.trimEnd('=').uppercase()
        val out = java.io.ByteArrayOutputStream(clean.length * 5 / 8)
        var buffer = 0
        var bits = 0
        for (c in clean) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) throw TotpException(
                if (c == '=') "The secret has = in the middle\nOnly its end may have =" else badCharacter(c)
            )
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
            // Only the bits not yet written are kept, so the buffer never grows past 12 bits.
            buffer = buffer and ((1 shl bits) - 1)
        }
        return out.toByteArray()
    }

    /** The message for a character that isn't Base32. */
    private fun badCharacter(c: Char): String {
        val hint = when (c) {
            '0' -> "\nIt may be the letter O"
            '1' -> "\nIt may be the letter I or L"
            '8' -> "\nIt may be the letter B"
            else -> ""
        }
        return "The secret can't have '$c'\nA secret has the letters A to Z and the digits 2 to 7$hint"
    }
}
