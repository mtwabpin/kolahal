// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp.aegis

/**
 * One time-based (TOTP) account, as it goes in and out of an Aegis vault.
 *
 * [secret] is the raw key (Aegis stores it in Base32), [algorithm] is "SHA1", "SHA256" or
 * "SHA512", [digits] is 6 to 8 and [period] is in seconds. Two entries are equal when every field
 * is, the secret compared by content. [toString] leaves the secret out.
 */
data class AegisEntry(
    val issuer: String,
    val name: String,
    val secret: ByteArray,
    val algorithm: String,
    val digits: Int,
    val period: Int,
) {
    override fun equals(other: Any?): Boolean =
        other is AegisEntry &&
            issuer == other.issuer &&
            name == other.name &&
            secret.contentEquals(other.secret) &&
            algorithm == other.algorithm &&
            digits == other.digits &&
            period == other.period

    override fun hashCode(): Int {
        var h = issuer.hashCode()
        h = 31 * h + name.hashCode()
        h = 31 * h + secret.contentHashCode()
        h = 31 * h + algorithm.hashCode()
        h = 31 * h + digits
        h = 31 * h + period
        return h
    }

    override fun toString(): String =
        "AegisEntry(issuer=$issuer, name=$name, algorithm=$algorithm, digits=$digits, period=$period)"

    companion object {
        /** The algorithms Kolahal's codes support, in Aegis's spelling. */
        val ALGORITHMS: List<String> = listOf("SHA1", "SHA256", "SHA512")

        /** The code lengths Kolahal's codes support. */
        val DIGITS: IntRange = 6..8
    }
}

/**
 * An item of a vault that was left out of an import: its [issuer] and [name], never its secret,
 * and the [reason], a short sentence such as "Counter codes aren't supported".
 */
data class AegisSkipped(val issuer: String, val name: String, val reason: String)
