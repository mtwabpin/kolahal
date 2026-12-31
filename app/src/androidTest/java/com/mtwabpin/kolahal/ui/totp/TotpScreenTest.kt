// REVIEWED: no
package com.mtwabpin.kolahal.ui.totp

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.gone
import com.mtwabpin.kolahal.totp.Totp
import com.mtwabpin.kolahal.totp.TotpAccount
import com.mtwabpin.kolahal.totp.TotpListStyle
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.withAnimations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The 2FA screen ([TotpScreen]) drawn from made-up accounts and a fixed clock, without the Keystore:
 * the beta notice, the two styles, hidden codes in each, the search at the bottom, the settings
 * page's style choice and switch, the Add sheet's errors and the long-press menu. [Fake] stands in for the window.
 */
@RunWith(AndroidJUnit4::class)
class TotpScreenTest {
    @get:Rule
    val compose = createComposeRule()

    /** 3 seconds into a 30-second period: not in its last seconds. */
    private val now = 1_700_000_010_000L + 3_000
    private val clock = { now }
    private val ui = TotpUi()

    private val github = account("a", "GitHub", "me@example.com", 1)
    private val mastodon = account("b", "Mastodon", "@me", 2)
    private val bank = account("c", "", "Bank 1234", 3)

    private fun account(id: String, issuer: String, name: String, seed: Int) =
        TotpAccount(id, issuer, name, ByteArray(20) { (it * seed + seed).toByte() })

    private fun code(account: TotpAccount) = TotpText.spaced(Totp.code(account, now))

    /** The window, as far as a test watches it. */
    private inner class Fake : TotpActions {
        var closed = 0
        val copied = ArrayList<String>()
        val moves = ArrayList<Pair<String, Int>>()
        val removed = ArrayList<String>()
        val restored = ArrayList<Pair<String, Int>>()
        val renamed = ArrayList<String>()

        override fun close() {
            closed++
        }

        override fun acceptBeta() {
            ui.phase = TotpPhase.Locked()
        }

        override fun copy(account: TotpAccount, code: String): Boolean {
            copied += code
            return true
        }

        override fun setStyle(style: TotpListStyle) {
            ui.style = style
        }

        override fun setHideCodes(hide: Boolean) {
            ui.hideCodes = hide
        }

        override fun move(account: TotpAccount, by: Int) {
            moves += account.id to by
        }

        override fun rename(account: TotpAccount, issuer: String, name: String) {
            renamed += "$issuer/$name"
        }

        override fun remove(account: TotpAccount) {
            removed += account.id
            ui.accounts = ui.accounts?.filterNot { it.id == account.id }
        }

        override fun restore(account: TotpAccount, index: Int) {
            restored += account.id to index
            ui.accounts = ui.accounts.orEmpty().toMutableList().apply { add(index, account) }
        }
    }

    private val fake = Fake()

    private fun show(style: TotpListStyle, accounts: List<TotpAccount> = listOf(github, mastodon, bank), hide: Boolean = false) {
        ui.phase = TotpPhase.Open
        ui.style = style
        ui.hideCodes = hide
        ui.accounts = accounts
        compose.setContent { TotpScreen(ui, fake, clock) }
        compose.waitForText("GitHub")
    }

    private fun codeNode(account: TotpAccount) = compose.onNodeWithTag("totp-code-${account.id}", useUnmergedTree = true)

    private fun shown(tag: String) = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty()

    /** The beta notice shows before anything else; Close closes the window, and "I understand" takes it away. */
    @Test
    fun theBetaNoticeShowsUntilAccepted() {
        ui.phase = TotpPhase.Beta
        compose.setContent { TotpScreen(ui, fake, clock) }
        compose.waitForText(BETA_TITLE)
        compose.onNodeWithText(BETA_TEXT).assertExists()
        compose.onNodeWithText("Close").performClick()
        compose.runOnIdle { assertEquals(1, fake.closed) }
        compose.onNodeWithText("I understand").performClick()
        compose.waitFor("the notice goes") { compose.gone(BETA_TITLE) }
        compose.onNodeWithTag("totp-unlock").assertExists()
    }

    /** Rows: each code in its groups, with a countdown ring. A tap copies it and says so. */
    @Test
    fun rowsShowEachCode() {
        show(TotpListStyle.ROWS)
        for (a in listOf(github, mastodon, bank)) {
            codeNode(a).assertTextEquals(code(a))
            assertTrue(shown("totp-ring-${a.id}"))
        }
        compose.onNodeWithTag("totp-a").performClick()
        compose.waitForText("Copied GitHub code")
        compose.runOnIdle { assertEquals(listOf(Totp.code(github, now)), fake.copied) }
        // An account without an issuer goes by its name.
        compose.onNodeWithTag("totp-c").performClick()
        compose.waitForText("Copied Bank 1234 code")
    }

    /** Cards: the codes, bigger, with a bar for the time left instead of a ring. */
    @Test
    fun cardsShowEachCode() {
        show(TotpListStyle.CARDS)
        for (a in listOf(github, mastodon, bank)) {
            codeNode(a).assertTextEquals(code(a))
            assertTrue(shown("totp-bar-${a.id}"))
            assertTrue(!shown("totp-ring-${a.id}"))
        }
    }

    /** Rows with codes hidden: dots until a tap, which shows that code (and copies it); the others stay dots. */
    @Test
    fun hiddenShowsDotsUntilATap() {
        show(TotpListStyle.ROWS, hide = true)
        for (a in listOf(github, mastodon, bank)) codeNode(a).assertTextEquals("••• •••")
        compose.onNodeWithTag("totp-b").performClick()
        compose.waitFor("Mastodon's code shows") {
            runCatching { codeNode(mastodon).assertTextEquals(code(mastodon)) }.isSuccess
        }
        codeNode(github).assertTextEquals("••• •••")
        codeNode(bank).assertTextEquals("••• •••")
        compose.waitForText("Copied Mastodon code")
    }

    /** Cards with codes hidden: the dots take the code's place, and a tap shows that card's code alone. */
    @Test
    fun hiddenCardsShowDotsUntilATap() {
        show(TotpListStyle.CARDS, hide = true)
        for (a in listOf(github, mastodon, bank)) {
            codeNode(a).assertTextEquals("••• •••")
            assertTrue(shown("totp-bar-${a.id}"))
        }
        compose.onNodeWithTag("totp-a").performClick()
        compose.waitFor("GitHub's code shows") {
            runCatching { codeNode(github).assertTextEquals(code(github)) }.isSuccess
        }
        codeNode(mastodon).assertTextEquals("••• •••")
        codeNode(bank).assertTextEquals("••• •••")
        compose.waitForText("Copied GitHub code")
        compose.runOnIdle { assertEquals(listOf(Totp.code(github, now)), fake.copied) }
    }

    /**
     * With animations on, a code shown by a tap goes at once when its period ends, as the dots fade in:
     * in no frame does the next period's code show, and the one that ended goes with the dots' first frame.
     */
    @Test
    fun aShownCodeGoesAtOnceWhenItsPeriodEnds() = withAnimations {
        // 25 seconds into a 30-second period, then just past its end.
        var time = 1_700_000_010_000L + 25_000
        val next = 1_700_000_040_000L + 100
        val ended = TotpText.spaced(Totp.code(mastodon, time))
        val coming = TotpText.spaced(Totp.code(mastodon, next))
        val dots = "••• •••"
        ui.phase = TotpPhase.Open
        ui.style = TotpListStyle.ROWS
        ui.hideCodes = true
        ui.accounts = listOf(mastodon)
        compose.setContent { TotpScreen(ui, fake) { time } }
        compose.waitForText("Mastodon")
        compose.onNodeWithTag("totp-b").performClick()
        compose.waitFor("the code shows") { !compose.gone(ended) && compose.gone(dots) }

        compose.mainClock.autoAdvance = false
        try {
            time = next
            // The list reads the time once a second.
            var frames = 0
            while (compose.gone(dots)) {
                compose.mainClock.advanceTimeByFrame()
                assertTrue("the next period's code never shows", compose.gone(coming))
                assertTrue("the dots come back within two seconds", ++frames < 125)
            }
            assertTrue("the code that ended is gone", compose.gone(ended))
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /**
     * Search is a button in the bar at the bottom. It opens a field there, focused, which filters by
     * issuer and name as you type; its ✕ closes it and every account shows again.
     */
    @Test
    fun theSearchAtTheBottomFilters() {
        show(TotpListStyle.ROWS)
        compose.onNodeWithContentDescription("Search").performClick()
        val field = compose.onNodeWithTag("totp-search")
        field.assertIsFocused()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = field.fetchSemanticsNode().boundsInRoot
        assertTrue("the field is in the bottom half: $bounds in $root", bounds.top > root.height / 2)
        field.performTextInput("git")
        compose.waitFor("only GitHub is left") { compose.gone("Mastodon") && compose.gone("Bank 1234") }
        compose.onNodeWithText("GitHub").assertExists()
        field.performTextInput(" nothing")
        compose.waitForText("No account matches “git nothing”")
        compose.onNodeWithContentDescription("Close the search").performClick()
        compose.waitFor("every account is back") { !compose.gone("Mastodon") && !compose.gone("Bank 1234") }
        compose.waitFor("the field closes") { !shown("totp-search") }
        compose.onNodeWithContentDescription("Search").assertExists()
    }

    /** The settings page's Style changes how the list shows, rows then cards; its switch hides the codes. */
    @Test
    fun theStyleChoiceChangesTheList() {
        show(TotpListStyle.ROWS)
        assertTrue(shown("totp-ring-a"))
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForText("2FA settings")
        compose.onNodeWithText("Import from Aegis").assertExists()
        compose.onNodeWithTag("totp-style-cards").performClick()
        compose.runOnIdle { assertEquals(TotpListStyle.CARDS, ui.style) }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitFor("the cards show") { shown("totp-bar-a") }
        assertTrue(!shown("totp-ring-a"))
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForText("2FA settings")
        compose.onNodeWithText("Hide codes until tapped").performClick()
        compose.runOnIdle { assertEquals(true, ui.hideCodes) }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitFor("the dots show") { runCatching { codeNode(github).assertTextEquals("••• •••") }.isSuccess }
        assertTrue(shown("totp-bar-a"))
    }

    /** A secret that isn't Base32 is refused under its field, with the core's words, and nothing is added. */
    @Test
    fun theAddSheetShowsAnErrorForABadSecret() {
        show(TotpListStyle.ROWS)
        compose.onNode(hasTestTag("totp-add") and hasContentDescription("Add account")).performClick()
        compose.waitFor("the sheet opens") { shown("totp-add-secret") }
        compose.onNodeWithTag("totp-add-name").performTextInput("me@example.com")
        compose.onNodeWithTag("totp-add-secret").performTextInput("0000000000000000")
        compose.onNodeWithTag("totp-add-confirm").performClick()
        compose.waitForText("The secret can't have '0'", substring = true)
        compose.onNodeWithText("It may be the letter O", substring = true).assertExists()
        // The sheet stays, with what was typed.
        assertTrue(shown("totp-add-secret"))
        compose.runOnIdle { assertEquals(listOf(github, mastodon, bank), ui.accounts) }
    }

    /**
     * A lock, with animations on, takes the list, its codes and the Add sheet with a typed key away in
     * its first frames: only the locked page shows, fading in.
     */
    @Test
    fun aLockTakesTheCodesAndTheAddSheetAwayAtOnce() = withAnimations {
        show(TotpListStyle.ROWS)
        compose.onNodeWithTag("totp-add").performClick()
        compose.waitFor("the sheet opens") { shown("totp-add-secret") }
        compose.onNodeWithTag("totp-add-secret").performTextInput("JBSWY3DPEHPK3PXP")
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        try {
            ui.accounts = null
            ui.phase = TotpPhase.Locked()
            // A few frames in: the fade lasts far longer.
            compose.mainClock.advanceTimeBy(64)
            assertTrue("the locked page is there", shown("totp-unlock"))
            assertTrue("the list is gone", !shown("totp-list"))
            assertTrue("the Add sheet is gone", !shown("totp-add-secret"))
            for (a in listOf(github, mastodon, bank)) {
                assertTrue("${a.id}'s code is gone", !shown("totp-code-${a.id}") && compose.gone(code(a)))
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** The last account's menu has no Move down. */
    @Test
    fun theLastAccountsMenuHasNoMoveDown() {
        show(TotpListStyle.ROWS)
        compose.onNodeWithTag("totp-${bank.id}").performTouchInput { longClick() }
        compose.waitForText("Move up")
        compose.onNodeWithText("Move down").assertDoesNotExist()
        compose.onNodeWithText("Remove").assertExists()
    }

    /** Alone, an account has nowhere to go: its menu is Rename and Remove. */
    @Test
    fun aLoneAccountsMenuHasNoMoves() {
        show(TotpListStyle.CARDS, accounts = listOf(github))
        compose.onNodeWithTag("totp-${github.id}").performTouchInput { longClick() }
        compose.waitForText("Rename")
        compose.onNodeWithText("Remove").assertExists()
        compose.onNodeWithText("Move up").assertDoesNotExist()
        compose.onNodeWithText("Move down").assertDoesNotExist()
    }

    /** Long-press: Rename, Move up (not for the first), Move down, and Remove with Undo. */
    @Test
    fun theLongPressMenu() {
        show(TotpListStyle.ROWS)
        compose.onNodeWithTag("totp-a").performTouchInput { longClick() }
        compose.waitForText("Move down")
        compose.onNodeWithText("Rename").assertExists()
        compose.onNodeWithText("Remove").assertExists()
        compose.onNodeWithText("Move up").assertDoesNotExist()
        compose.onNodeWithText("Move down").performClick()
        compose.runOnIdle { assertEquals(listOf("a" to 1), fake.moves) }

        compose.onNodeWithTag("totp-b").performTouchInput { longClick() }
        compose.waitForText("Rename")
        compose.onNodeWithText("Rename").performClick()
        compose.waitFor("the dialog opens") { shown("totp-rename") }
        compose.onNodeWithTag("totp-rename-issuer").performTextReplacement("Mastodon social ")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(listOf("Mastodon social/@me"), fake.renamed) }

        compose.onNodeWithTag("totp-b").performTouchInput { longClick() }
        compose.waitForText("Remove")
        compose.onNodeWithText("Remove").performClick()
        compose.waitForText("Removed Mastodon")
        compose.runOnIdle { assertEquals(listOf("b"), fake.removed) }
        compose.waitFor("Mastodon leaves the list") { !shown("totp-b") }
        compose.onNodeWithText("Undo").performClick()
        compose.runOnIdle { assertEquals(listOf("b" to 1), fake.restored) }
        compose.waitFor("Mastodon is back") { shown("totp-b") }
    }

    /** No accounts: the empty page says how to add one, and Add is in the bar. */
    @Test
    fun anEmptyList() {
        ui.phase = TotpPhase.Open
        ui.accounts = emptyList()
        compose.setContent { TotpScreen(ui, fake, clock) }
        compose.waitForText("No accounts yet")
        compose.onNodeWithText("Use a link or the key from the site's 2FA setup").assertExists()
        compose.onNodeWithTag("totp-add").assertExists()
    }

    /**
     * After an import the dialog gives the count alone, never the names in one long line, and each
     * skipped account on rows of its own: who, then why.
     */
    @Test
    fun anImportSaysHowManyAndListsTheSkippedOneARow() {
        show(TotpListStyle.ROWS)
        compose.runOnIdle {
            ui.task = TotpTask.Done(
                "Imported from Aegis",
                TotpText.addedLine(12),
                listOf("Steam" to "Steam codes aren't supported", "GitHub: me" to "Already added"),
            )
        }
        compose.waitForText("Added 12 accounts")
        compose.onNodeWithText("Skipped 2").assertExists()
        assertEquals(2, compose.onAllNodes(androidx.compose.ui.test.hasTestTag("totp-skipped")).fetchSemanticsNodes().size)
        compose.onNodeWithText("Steam codes aren't supported").assertExists()
        compose.onNodeWithText("Already added").assertExists()
    }

    /** A file with thousands of entries that can't be read lists the first hundred, and says how many more there are. */
    @Test
    fun anImportThatSkipsThousandsListsTheFirst() {
        show(TotpListStyle.ROWS)
        compose.runOnIdle {
            ui.task = TotpTask.Done("Imported from Aegis", TotpText.addedLine(0), List(200_000) { "Entry $it" to "It can't be read" })
        }
        compose.waitForText("Skipped 200000")
        assertEquals(TotpText.SKIPPED_SHOWN, compose.onAllNodes(androidx.compose.ui.test.hasTestTag("totp-skipped")).fetchSemanticsNodes().size)
        compose.onNodeWithText("Entry 0").assertExists()
        compose.onNodeWithText("and 199,900 more").assertExists()
    }

    /**
     * The password step of an encrypted import is one dialog: asking, checking and a wrong password
     * change it in place, and the field doesn't move on the screen, so nothing jumps.
     */
    @Test
    fun aWrongImportPasswordChangesTheDialogInPlace() {
        show(TotpListStyle.ROWS)
        fun field() = compose.onNodeWithTag("totp-import-pw").fetchSemanticsNode()
        fun place() = field().let { it.positionOnScreen to it.size }
        compose.runOnIdle { ui.task = TotpTask.ImportPassword() }
        compose.waitForText(IMPORT_PASSWORD_TITLE)
        val asked = place()

        compose.runOnIdle { ui.task = TotpTask.ImportPassword(checking = true) }
        compose.waitForIdle()
        compose.onNodeWithTag("totp-import-checking", useUnmergedTree = true).assertExists()
        assertEquals(asked, place())

        compose.runOnIdle { ui.task = TotpTask.ImportPassword(error = WRONG_PASSWORD) }
        compose.waitForText(WRONG_PASSWORD)
        assertEquals(asked, place())
        assertTrue(compose.gone("Opening the file"))
    }
}
