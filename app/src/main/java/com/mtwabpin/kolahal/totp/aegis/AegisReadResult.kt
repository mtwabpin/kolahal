// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.totp.aegis

/**
 * What [AegisVault.read] made of a file. Every outcome but [Success] carries a [message] in the
 * log's form: a short first line, then hints, one to a line.
 */
sealed interface AegisReadResult {
    /** The vault is encrypted and no password was given. */
    data object NeedsPassword : AegisReadResult {
        val message: String get() = "This Aegis vault is encrypted\nEnter its password to import it"
    }

    /** No password slot opened with the password: the key check of every one of them failed. */
    data object WrongPassword : AegisReadResult {
        val message: String get() = "Wrong password for this Aegis vault\nUse the password it was exported with"
    }

    /** The file isn't an Aegis vault, or is one this reader can't open (a newer version, say). */
    data class Unsupported(val message: String) : AegisReadResult

    /** The file is an Aegis vault, but parts of it are missing or fail their integrity check. */
    data class Damaged(val message: String) : AegisReadResult

    /**
     * The vault was read. [entries] are the time-based codes, in the vault's order; [skipped] are
     * the items left out, each with its reason.
     */
    data class Success(val entries: List<AegisEntry>, val skipped: List<AegisSkipped>) : AegisReadResult
}
