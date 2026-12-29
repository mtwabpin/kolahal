// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.totp.Totp
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.totp.TotpAlgorithm
import com.mtwabpin.kolahal.totp.TotpException
import com.mtwabpin.kolahal.totp.TotpVault
import com.mtwabpin.kolahal.totp.aegis.AegisEntry
import com.mtwabpin.kolahal.totp.aegis.AegisSkipped
import java.time.LocalDate
import java.util.IdentityHashMap
import java.util.Locale

/**
 * What the 2FA screen shows, worked out without Android: how a code is grouped, which accounts a
 * search finds, how long a hidden code shows once tapped, the words after an import, and the
 * accounts to and from an Aegis file. None of it keeps a code or a secret.
 */
internal object TotpText {
    /** The seconds at the end of a code's period when it and its countdown turn the error color. */
    const val URGENT_SECONDS = 5


    /** The shortest password an encrypted export takes. */
    const val MIN_PASSWORD = 8

    /** What stands for each digit of a hidden code. */
    const val DOT = '•'

    /**
     * The sizes of [length]'s groups, as the code is read out: 6 is 3 and 3, 7 is 3 and 4, 8 is 4
     * and 4. Any other length is split in two halves, the longer one last.
     */
    fun groupSizes(length: Int): List<Int> = when {
        length <= 4 -> listOf(length)
        else -> listOf(length / 2, length - length / 2)
    }

    /** [code] in its groups ([groupSizes]): "482913" is ["482", "913"]. */
    fun groups(code: String): List<String> {
        var at = 0
        return groupSizes(code.length).map { size -> code.substring(at, at + size).also { at += size } }
    }

    /** [code] with a space between its groups: "482 913". */
    fun spaced(code: String): String = groups(code).joinToString(" ")

    /** A hidden code of [digits] digits: dots in the same groups, "••• •••". */
    fun dots(digits: Int): String = spaced(DOT.toString().repeat(digits))

    /** What an account is called on the screen: its issuer, or its name when it has none. */
    fun title(account: TotpAccount): String = account.issuer.ifBlank { account.name }

    /** The line under [title]: the name, when the issuer is the title; nothing otherwise. */
    fun subtitle(account: TotpAccount): String = if (account.issuer.isBlank()) "" else account.name

    /** The parts of the Add sheet a message can be about. */
    enum class AddField { LINK, ISSUER, NAME, SECRET, OPTIONS, OTHER }

    /**
     * The field [message] (a [TotpException]'s) shows under: the link's when it came from a link
     * ([fromLink]), else the field it names. One it doesn't name goes under the fields ([AddField.OTHER]).
     */
    fun fieldOf(message: String, fromLink: Boolean): AddField = when {
        fromLink -> AddField.LINK
        message.startsWith("The secret") -> AddField.SECRET
        message.startsWith("The account has no name") || message.startsWith("The name") -> AddField.NAME
        message.startsWith("The issuer") -> AddField.ISSUER
        message.startsWith("Digits") || message.startsWith("The period") || message.startsWith("Unknown algorithm") -> AddField.OPTIONS
        else -> AddField.OTHER
    }

    /** The snackbar after a copy. */
    fun copied(account: TotpAccount): String = "Copied ${title(account)} code"

    /** The accounts that have every word of [query] in their issuer or name, in their order. */
    fun filter(accounts: List<TotpAccount>, query: String): List<TotpAccount> {
        val words = SearchWords.of(query)
        if (words.isEmpty()) return accounts
        return accounts.filter { SearchWords.allIn(words, listOf(it.issuer, it.name)) }
    }

    /** Whether the code of a [period]-second account is in its last seconds at [now] ([URGENT_SECONDS]). */
    fun urgent(now: Long, period: Int): Boolean = Totp.secondsLeft(now, period) <= URGENT_SECONDS

    /** How much of the code's period is left at [now], 1 just after it changes, near 0 at its end. */
    fun leftFraction(now: Long, period: Int): Float {
        val periodMs = period * 1000L
        return (periodMs - Math.floorMod(now, periodMs)).toFloat() / periodMs
    }

    /**
     * A hidden code tapped at [now] shows until its period ends: the time it does, in milliseconds
     * since 1970. A tap just before the end shows it only until then; the next code stays hidden.
     */
    fun revealUntil(now: Long, period: Int): Long = (Totp.counter(now, period) + 1) * period * 1000L

    /** Whether a code revealed until [until] ([revealUntil]) still shows at [now]. */
    fun revealed(until: Long?, now: Long): Boolean = until != null && now < until

    /** The name an export is offered under: `kolahal-2fa-2026-12-09.json`. */
    fun exportName(date: LocalDate): String = "kolahal-2fa-$date.json"

    /**
     * What is wrong with an export's [password] and its [confirmation], or null when nothing is.
     * While the confirmation is empty, only the password's length counts.
     */
    fun passwordProblem(password: CharSequence, confirmation: CharSequence): String? = when {
        password.length < MIN_PASSWORD -> "Use at least $MIN_PASSWORD characters"
        confirmation.isNotEmpty() && !password.contentEquals(confirmation) -> "The passwords don't match"
        else -> null
    }

    /** Whether an export can go with [password] and its [confirmation]. */
    fun passwordReady(password: CharSequence, confirmation: CharSequence): Boolean =
        passwordProblem(password, confirmation) == null && password.contentEquals(confirmation)

    /** An item of a file as the summary names it: "GitHub: me@example.com", or the one name it has. */
    fun who(issuer: String, name: String): String = when {
        issuer.isNotBlank() && name.isNotBlank() -> "$issuer: $name"
        issuer.isNotBlank() -> issuer
        name.isNotBlank() -> name
        else -> "An account with no name"
    }

    /**
     * The line after an import: how many accounts were added. Only the count: the accounts show in the
     * list behind it, and a list of names in a sentence was a wall of text.
     */
    fun addedLine(count: Int): String = when (count) {
        0 -> "No accounts were added"
        1 -> "Added 1 account"
        else -> "Added $count accounts"
    }

    /** What an import skipped, one row each: who, and why, starting with a capital. */
    fun skippedRows(skipped: List<AegisSkipped>): List<Pair<String, String>> =
        skipped.map { who(it.issuer, it.name) to it.reason.replaceFirstChar { c -> c.uppercaseChar() } }

    /** How many skipped accounts an import lists: a damaged file can hold hundreds of thousands. */
    const val SKIPPED_SHOWN = 100

    /** The line under the skipped accounts listed, of [count] in all: "and 12,345 more". Null when all are listed. */
    fun moreSkipped(count: Int): String? =
        if (count <= SKIPPED_SHOWN) null else "and ${"%,d".format(Locale.ROOT, count - SKIPPED_SHOWN)} more"

    /** The reason a duplicate is skipped. */
    const val ALREADY_ADDED = "already added"

    /** The outcome of [importEntries]: what was added, by [who], and what was skipped and why. */
    class Imported(val added: List<String>, val skipped: List<AegisSkipped>) {
        val headline: String get() = addedLine(added.size)
        val skippedRows: List<Pair<String, String>> get() = TotpText.skippedRows(skipped)
    }

    /**
     * Adds [entries] with [addAll] ([TotpVault.addAll]), in one write, and lists what was skipped:
     * [skipped] (what the file had that can't be used), then, in the file's order, each entry that
     * isn't a valid account and each [addAll] refused (an account already added: the same issuer,
     * name and secret; or one past the most there can be). An error of [addAll] is thrown.
     */
    fun importEntries(entries: List<AegisEntry>, skipped: List<AegisSkipped>, addAll: (List<TotpAccount>) -> TotpVault.Added): Imported {
        val made = entries.map { e ->
            try {
                account(e)
            } catch (x: TotpException) {
                AegisSkipped(e.issuer, e.name, x.message.orEmpty().substringBefore('\n'))
            }
        }
        val accounts = made.filterIsInstance<TotpAccount>()
        val refused = IdentityHashMap<TotpAccount, String>()
        if (accounts.isNotEmpty()) addAll(accounts).refused.forEach { refused[it.account] = it.message }
        val added = ArrayList<String>()
        val left = ArrayList(skipped)
        for ((e, m) in entries.zip(made)) {
            when (m) {
                is AegisSkipped -> left += m
                is TotpAccount -> {
                    val why = refused[m]
                    when {
                        why == null -> added += who(m.issuer, m.name)
                        why == TotpVault.ALREADY_ADDED -> left += AegisSkipped(e.issuer, e.name, ALREADY_ADDED)
                        else -> left += AegisSkipped(e.issuer, e.name, why.substringBefore('\n'))
                    }
                }
            }
        }
        return Imported(added, left)
    }

    /** [entry] as an account with a new id. Throws a [TotpException] for one Kolahal can't use. */
    fun account(entry: AegisEntry): TotpAccount = TotpAccount(
        id = TotpAccount.newId(),
        issuer = entry.issuer.trim(),
        name = entry.name.trim(),
        secret = entry.secret.copyOf(),
        algorithm = TotpAlgorithm.of(entry.algorithm) ?: throw TotpException("Algorithm ${entry.algorithm} isn't supported"),
        digits = entry.digits,
        period = entry.period,
    )

    /** [account] as an entry of an Aegis file. */
    fun entry(account: TotpAccount): AegisEntry =
        AegisEntry(account.issuer, account.name, account.secret.copyOf(), account.algorithm.name, account.digits, account.period)
}
