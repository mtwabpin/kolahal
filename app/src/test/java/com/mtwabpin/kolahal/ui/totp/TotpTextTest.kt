// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.totp.TotpAlgorithm
import com.mtwabpin.kolahal.totp.TotpException
import com.mtwabpin.kolahal.totp.TotpVault
import com.mtwabpin.kolahal.totp.aegis.AegisEntry
import com.mtwabpin.kolahal.totp.aegis.AegisSkipped
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What the 2FA screen shows, worked out without Android ([TotpText]). */
class TotpTextTest {
    private val secret = ByteArray(20) { it.toByte() }

    private fun account(issuer: String, name: String, id: String = "$issuer/$name", period: Int = 30) =
        TotpAccount(id, issuer, name, secret, period = period)

    /** 6 digits read as 3 and 3, 7 as 3 and 4, 8 as 4 and 4. */
    @Test
    fun codesAreGrouped() {
        assertEquals("482 913", TotpText.spaced("482913"))
        assertEquals("482 9135", TotpText.spaced("4829135"))
        assertEquals("4829 1357", TotpText.spaced("48291357"))
        assertEquals(listOf(3, 3), TotpText.groupSizes(6))
        assertEquals(listOf(3, 4), TotpText.groupSizes(7))
        assertEquals(listOf(4, 4), TotpText.groupSizes(8))
        assertEquals(listOf("0012", "3456"), TotpText.groups("00123456"))
    }

    /** A hidden code is dots in the same groups. */
    @Test
    fun hiddenCodesAreDots() {
        assertEquals("••• •••", TotpText.dots(6))
        assertEquals("••• ••••", TotpText.dots(7))
        assertEquals("•••• ••••", TotpText.dots(8))
    }

    /** A search keeps the accounts with every word in their issuer or name, whatever its case. */
    @Test
    fun searchFiltersByIssuerAndName() {
        val all = listOf(account("GitHub", "me@example.com"), account("Mastodon", "@me"), account("", "Bank 1234"))
        assertEquals(all, TotpText.filter(all, ""))
        assertEquals(all, TotpText.filter(all, "   "))
        assertEquals(listOf(all[0]), TotpText.filter(all, "git"))
        assertEquals(listOf(all[0]), TotpText.filter(all, "GIT example"))
        assertEquals(listOf(all[2]), TotpText.filter(all, "1234"))
        assertEquals(listOf(all[0], all[1]), TotpText.filter(all, "me"))
        assertEquals(emptyList<TotpAccount>(), TotpText.filter(all, "proton"))
    }

    /** A tap shows a hidden code until its period ends, and not into the next one. */
    @Test
    fun aRevealLastsUntilThePeriodEnds() {
        val start = 1_700_000_010_000L // on a 30-second boundary
        assertEquals(0L, start % 30_000)
        assertEquals(start + 30_000, TotpText.revealUntil(start, 30))
        assertEquals(start + 30_000, TotpText.revealUntil(start + 29_999, 30))
        assertEquals(start + 60_000, TotpText.revealUntil(start + 30_000, 30))
        val until = TotpText.revealUntil(start + 12_000, 30)
        assertTrue(TotpText.revealed(until, start + 12_000))
        assertTrue(TotpText.revealed(until, start + 29_999))
        assertFalse(TotpText.revealed(until, start + 30_000))
        assertFalse(TotpText.revealed(null, start))
    }

    /** The last 5 seconds of a period are urgent; the fraction left goes from 1 down. */
    @Test
    fun theEndOfAPeriod() {
        val start = 1_700_000_010_000L
        assertFalse(TotpText.urgent(start, 30))
        assertFalse(TotpText.urgent(start + 24_000, 30))
        assertTrue(TotpText.urgent(start + 25_000, 30))
        assertTrue(TotpText.urgent(start + 29_999, 30))
        assertEquals(1f, TotpText.leftFraction(start, 30), 0f)
        assertEquals(0.5f, TotpText.leftFraction(start + 15_000, 30), 0.0001f)
    }

    @Test
    fun namesOnTheScreen() {
        assertEquals("GitHub", TotpText.title(account("GitHub", "me")))
        assertEquals("me", TotpText.subtitle(account("GitHub", "me")))
        assertEquals("Bank", TotpText.title(account("", "Bank")))
        assertEquals("", TotpText.subtitle(account("", "Bank")))
        assertEquals("Copied GitHub code", TotpText.copied(account("GitHub", "me")))
        assertEquals("Copied Bank code", TotpText.copied(account("", "Bank")))
    }

    @Test
    fun theExportsName() {
        assertEquals("kolahal-2fa-2026-12-09.json", TotpText.exportName(LocalDate.of(2026, 12, 9)))
    }

    /** At least 8 characters, the same twice. */
    @Test
    fun anExportsPassword() {
        assertEquals("Use at least 8 characters", TotpText.passwordProblem("short", ""))
        assertNull(TotpText.passwordProblem("long enough", ""))
        assertEquals("The passwords don't match", TotpText.passwordProblem("long enough", "long"))
        assertNull(TotpText.passwordProblem("long enough", "long enough"))
        assertFalse(TotpText.passwordReady("long enough", ""))
        assertFalse(TotpText.passwordReady("short", "short"))
        assertTrue(TotpText.passwordReady("long enough", "long enough"))
    }

    /** Each message of the core goes under the field it is about. */
    @Test
    fun anErrorGoesUnderItsField() {
        fun field(fields: () -> Unit): TotpText.AddField {
            val message = try {
                fields()
                error("no error")
            } catch (e: TotpException) {
                e.message.orEmpty()
            }
            return TotpText.fieldOf(message, fromLink = false)
        }
        val ok = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP"
        assertEquals(TotpText.AddField.SECRET, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", "") })
        assertEquals(TotpText.AddField.SECRET, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", "0000 0000 0000 0000") })
        assertEquals(TotpText.AddField.SECRET, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", "JBSW") })
        assertEquals(TotpText.AddField.NAME, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("", ok) })
        assertEquals(TotpText.AddField.NAME, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("x".repeat(201), ok) })
        assertEquals(TotpText.AddField.ISSUER, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", ok, issuer = "x".repeat(201)) })
        assertEquals(TotpText.AddField.OPTIONS, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", ok, digits = "9") })
        assertEquals(TotpText.AddField.OPTIONS, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", ok, period = "0") })
        assertEquals(TotpText.AddField.OPTIONS, field { com.mtwabpin.kolahal.totp.TotpInput.fromFields("me", ok, algorithm = "MD5") })
        assertEquals(TotpText.AddField.LINK, TotpText.fieldOf("The secret is empty", fromLink = true))
        assertEquals(TotpText.AddField.OTHER, TotpText.fieldOf("This account is already added", fromLink = false))
    }

    /** An import adds what it can and names the rest, with the file's own skipped items first. */
    @Test
    fun anImportAddsAndSkips() {
        val added = ArrayList<TotpAccount>()
        val github = AegisEntry("GitHub", "me", secret, "SHA1", 6, 30)
        val again = AegisEntry("GitHub", "me", secret, "SHA1", 6, 30)
        val short = AegisEntry("Tiny", "", ByteArray(4), "SHA256", 8, 60)
        val bank = AegisEntry("", "Bank", secret, "SHA512", 8, 60)
        val imported = TotpText.importEntries(
            listOf(github, again, short, bank),
            listOf(AegisSkipped("Steam", "", "Steam codes aren't supported")),
        ) { accounts ->
            // Called once, with every valid account: the vault adds them in one write.
            assertTrue(added.isEmpty())
            val refused = ArrayList<TotpVault.Refused>()
            for (account in accounts) {
                if (added.any { it.issuer == account.issuer && it.name == account.name }) refused += TotpVault.Refused(account, TotpVault.ALREADY_ADDED)
                else added += account
            }
            TotpVault.Added(added.toList(), refused)
        }
        assertEquals(listOf("GitHub: me", "Bank"), imported.added)
        assertEquals(
            listOf(
                AegisSkipped("Steam", "", "Steam codes aren't supported"),
                AegisSkipped("GitHub", "me", TotpText.ALREADY_ADDED),
                AegisSkipped("Tiny", "", "The secret is too short"),
            ),
            imported.skipped,
        )
        assertEquals(TotpAlgorithm.SHA512, added[1].algorithm)
        assertEquals(8, added[1].digits)
        assertEquals(60, added[1].period)
        assertEquals("Added 2 accounts", imported.headline)
        assertEquals(
            listOf(
                "Steam" to "Steam codes aren't supported",
                "GitHub: me" to "Already added",
                "Tiny" to "The secret is too short",
            ),
            imported.skippedRows,
        )
    }

    /** An entry with a secret too long to keep is skipped, and the longest one is added. */
    @Test
    fun anImportSkipsASecretTooLong() {
        val added = ArrayList<TotpAccount>()
        val longest = AegisEntry("Long", "ok", ByteArray(TotpAccount.MAX_SECRET_BYTES) { 1 }, "SHA1", 6, 30)
        val tooLong = AegisEntry("Long", "too", ByteArray(TotpAccount.MAX_SECRET_BYTES + 1) { 1 }, "SHA1", 6, 30)
        val imported = TotpText.importEntries(listOf(longest, tooLong), emptyList()) {
            added += it
            TotpVault.Added(it, emptyList())
        }
        assertEquals(listOf("Long: ok"), imported.added)
        assertEquals(listOf(AegisSkipped("Long", "too", "The secret is too long")), imported.skipped)
        assertEquals(TotpAccount.MAX_SECRET_BYTES, added.single().secret.size)
    }

    /** An account the vault has no room for is skipped with the first line of the vault's reason. */
    @Test
    fun anImportPastTheCapSaysSo() {
        val a = AegisEntry("A", "me", secret, "SHA1", 6, 30)
        val b = AegisEntry("B", "me", secret, "SHA1", 6, 30)
        val imported = TotpText.importEntries(listOf(a, b), emptyList()) { accounts ->
            TotpVault.Added(accounts.take(1), listOf(TotpVault.Refused(accounts[1], TotpVault.FULL)))
        }
        assertEquals(listOf("A: me"), imported.added)
        assertEquals(listOf(AegisSkipped("B", "me", "There are 100000 accounts already")), imported.skipped)
    }

    /** After an import: the count alone, never the names in a sentence; then one row per skipped account. */
    @Test
    fun theSummaryOfAnImport() {
        assertEquals("Added 4 accounts", TotpText.addedLine(4))
        assertEquals("Added 1 account", TotpText.addedLine(1))
        assertEquals("No accounts were added", TotpText.addedLine(0))
        assertEquals(
            listOf("Steam" to "Steam codes aren't supported", "GitHub: me" to "Already added"),
            TotpText.skippedRows(listOf(AegisSkipped("Steam", "", "Steam codes aren't supported"), AegisSkipped("GitHub", "me", TotpText.ALREADY_ADDED))),
        )
    }

    /** The dialog lists the first hundred skipped, and counts the others. */
    @Test
    fun theSkippedPastAHundredAreCounted() {
        assertEquals(null, TotpText.moreSkipped(100))
        assertEquals("and 1 more", TotpText.moreSkipped(101))
        assertEquals("and 12,345 more", TotpText.moreSkipped(12_445))
    }

    /** An account goes out to Aegis and comes back the same, with a new id. */
    @Test
    fun accountsToAndFromAegis() {
        val a = TotpAccount("id", "GitHub", "me", secret, TotpAlgorithm.SHA256, 7, 45)
        val entry = TotpText.entry(a)
        assertEquals(AegisEntry("GitHub", "me", secret, "SHA256", 7, 45), entry)
        val back = TotpText.account(entry)
        assertEquals(listOf("GitHub", "me"), listOf(back.issuer, back.name))
        assertArrayEquals(secret, back.secret)
        assertEquals(TotpAlgorithm.SHA256, back.algorithm)
        assertEquals(7, back.digits)
        assertEquals(45, back.period)
        assertFalse(back.id == "id")
    }

    /** The 2FA screen writes nothing to Android's log or Kolahal's: no account, code or secret leaves it that way. */
    @Test
    fun theScreenLogsNothing() {
        val found = sourceFile("src/main/java/com/mtwabpin/kolahal/ui/totp").walkTopDown()
            .filter { it.extension == "kt" }
            .filter { f ->
                f.readText().let {
                    "android.util.Log" in it || "Log." in it || "println(" in it || "printStackTrace" in it ||
                        "LogRepository" in it || "Notices" in it
                }
            }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
