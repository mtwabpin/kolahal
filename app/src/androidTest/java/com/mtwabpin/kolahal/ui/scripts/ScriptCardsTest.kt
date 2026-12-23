// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptLibrary
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.SentEvents
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The script manager's cards: their access pills switch what a script may do; a pill offers Update, Reset or
 * Add key, Reset asks first and offers Undo; the filter sheet finds the library copies you edited, and Compare
 * shows how. A script with the internet together with private data is marked, and found by its filter.
 */
@RunWith(AndroidJUnit4::class)
class ScriptCardsTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()
    @get:Rule
    val logLines = com.mtwabpin.kolahal.LogLinesSince()
    @get:Rule
    val configReset = com.mtwabpin.kolahal.ConfigReset()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val library = ScriptLibrary(app)

    @After
    fun tearDown() {
        listOf("scpills", "scplain", "countdown", "a0needskey").forEach { n ->
            scripts.byName(n)?.let { scripts.delete(it.id) }
        }
        library.forget("countdown")
    }

    /** [text] in a dialog: the card's pill may have the same text. */
    private fun inDialog(text: String) =
        compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    /** The pill on [name]'s card. */
    private fun pill(name: String) =
        hasTestTag("script-pill") and hasAnyAncestor(hasTestTag("script-card") and hasText(name))

    /** What the page asked the activity for: Export sends the script to save. */
    private val sent = SentEvents()

    /** The top bar's button that opens every card's details, not a card's own. */
    private val expandAll =
        hasContentDescription("Show details") and !hasAnyAncestor(hasTestTag("script-card"))

    /**
     * The Scripts tab, once it has read every script there is: in a full run, scripts that earlier
     * classes left make the list non-empty before this test's own script is in it. With [details],
     * every card's details are open.
     */
    private fun show(details: Boolean = true): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent {
            sent.Collect(vm)
            ScriptsScreen(vm)
        }
        compose.waitUntil(5_000) {
            vm.scriptList.value.map { it.id }.toSet().containsAll(scripts.all().map { it.id })
        }
        if (details) compose.onNode(expandAll).performClick()
        return vm
    }

    @Test
    fun aPillSwitchesWhatTheScriptMayDo() {
        val s = scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @uses internet, clipboard\nif false then notify(\"a\", http.get(\"https://example.com\").body) end"
        )
        scripts.setAccess(s.id, "clipboard", true)
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Internet"))
        compose.onNodeWithText("Internet").performClick()
        compose.waitFor("internet off") { !scripts.byId(s.id)!!.grants.allows("internet") }
        compose.onNodeWithText("Clipboard").performClick()
        compose.waitFor("clipboard off") { !scripts.byId(s.id)!!.grants.allows("clipboard") }
        compose.onNodeWithText("Internet").performClick()
        compose.waitFor("internet on again") { scripts.byId(s.id)!!.grants.allows("internet") }
        compose.onNodeWithText("Notifies").performClick()
        compose.waitFor("notifies on") { scripts.byId(s.id)!!.notify }
    }

    /**
     * Only what it declares and what its code has: no internet, pinning or notifications for one that doesn't declare
     * it, set a line or notify. The events it runs on are on the line about when it runs, above its access.
     */
    @Test
    fun aCardShowsOnlyWhatTheScriptUses() {
        val s = scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @uses clipboard\n-- @on unlock\nclipboard.set(\"x\")"
        )
        scripts.setAccess(s.id, "clipboard", true)
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Unlock"))
        compose.onNodeWithText("Clipboard").assertExists()
        listOf("Internet", "Pinned", "Notifies").forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
        val access = compose.onNodeWithText("Clipboard").getUnclippedBoundsInRoot()
        val unlock = compose.onNodeWithText("Unlock").getUnclippedBoundsInRoot()
        assertTrue(
            "the event's pill above the access pills: $unlock, $access",
            unlock.bottom <= access.top
        )
        // No labels: the lines have icons.
        listOf("Access", "Events").forEach {
            compose.onNodeWithText(it, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    /**
     * A script with the internet together with private data has a mark after its file, which says what
     * it means to a screen reader, and its open card has the line; one with the internet alone has
     * neither. Switching the private item off on the card takes both away.
     */
    @Test
    fun aCardMarksTheInternetWithPrivateData() {
        val s = scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @uses internet, notifications\nif false then log(http.get(\"https://example.com\").body) end"
        )
        scripts.create("scplain", ScriptLang.LUA, "-- @uses internet\nif false then log(http.get(\"https://example.com\").body) end")
        show(details = false)
        val mark = hasContentDescription("Can read private data and use the internet")
        fun card(name: String) = hasTestTag("script-card") and hasText(name)
        compose.waitForNode(card("scpills.lua") and mark)
        compose.onNode(card("scplain.lua")).assertExists()
        compose.onNode(card("scplain.lua") and mark).assertDoesNotExist()

        compose.onNode(expandAll).performClick()
        val line =
            "This plugin can read your notifications and use the internet. Only allow both for a plugin you trust."
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(card("scpills.lua") and hasText(line))
        val pill = hasText("Notifications") and hasAnyAncestor(card("scpills.lua"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(pill)
        compose.onNode(pill).performClick()
        compose.waitFor("notifications off") { !scripts.byId(s.id)!!.grants.allows("notifications") }
        compose.waitFor("the mark and the line are gone") {
            compose.onAllNodes(card("scpills.lua") and mark).fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodes(card("scpills.lua") and hasText(line)).fetchSemanticsNodes().isEmpty()
        }
    }

    /** The Access filter, Internet and private data, keeps only the scripts that have both. */
    @Test
    fun theAccessFilterFindsThem() {
        scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @uses internet, clipboard\nif false then log(http.get(\"https://example.com\").body) end"
        )
        scripts.create("scplain", ScriptLang.LUA, "-- @uses internet\nif false then log(http.get(\"https://example.com\").body) end")
        show(details = false)
        compose.onNodeWithContentDescription("Filters").performClick()
        compose.onNodeWithTag("filter:private-online").performScrollTo().performClick()
        compose.onNode(hasText("Show ", substring = true) and hasClickAction()).performClick()
        compose.waitForNode(hasTestTag("chosen-filters") and hasAnyDescendant(hasText("Internet and private data")))
        compose.onNodeWithText("scpills.lua").assertExists()
        compose.onNodeWithText("scplain.lua").assertDoesNotExist()
    }

    /**
     * The page keeps what it read of each script while it's away (the editor takes its place): a
     * script changed meanwhile shows what its code says now when the page is back.
     */
    @Test
    fun aScriptChangedWhileThePageWasAwayShowsItsNewCode() {
        val s = scripts.create("scpills", ScriptLang.LUA, "-- @on unlock\nreturn 1")
        val vm = vms.terminal(app)
        var shown by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent { if (shown) ScriptsScreen(vm) }
        fun details(event: String) {
            compose.waitUntil(5_000) { vm.scriptList.value.any { it.name == "scpills" && event.lowercase() in it.code } }
            compose.onNode(expandAll).performClick()
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(event))
        }
        details("Unlock")
        compose.runOnIdle { shown = false }
        scripts.saveCode(s.id, "-- @on charger\nreturn 1", byUser = true)
        // A line logged: home reads the scripts again, as after a save.
        val line = com.mtwabpin.kolahal.data.LogRepository.get(app)
            .add(com.mtwabpin.kolahal.data.LogKind.INFO, "scpills saved")
        try {
            compose.runOnIdle { shown = true }
            details("Charger")
            compose.onNodeWithText("Charger").assertExists()
            compose.onNodeWithText("Unlock").assertDoesNotExist()
        } finally {
            com.mtwabpin.kolahal.data.LogRepository.get(app).delete(line)
        }
    }

    /** The filter sheet's Edited keeps a library copy you edited, not a script of your own. */
    @Test
    fun theSheetFindsTheLibraryCopiesYouEdited() {
        val entry = library.entries.single { it.name == "countdown" }
        val s = library.install(entry)
        scripts.saveCode(s.id, library.code(entry) + "\n-- mine", byUser = true)
        scripts.create("scpills", ScriptLang.LUA, "log(\"hi\")")
        show()
        compose.onNodeWithContentDescription("Filters").performClick()
        compose.onNodeWithTag("filter:edited").performScrollTo().performClick()
        compose.onNode(hasText("Show ", substring = true) and hasClickAction()).performClick()
        compose.waitForNode(hasTestTag("chosen-filters") and hasAnyDescendant(hasText("Edited")))
        compose.onNodeWithText("countdown.lua").assertExists()
        compose.onNodeWithText("scpills.lua").assertDoesNotExist()
    }

    @Test
    fun resetBringsTheLibrarysCopyBackAfterAsking() {
        val entry = library.entries.single { it.name == "countdown" }
        val s = library.install(entry)
        scripts.saveCode(s.id, library.code(entry) + "\n-- mine", byUser = true)
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Reset to library version"))
        compose.onNodeWithText("Edited by you").assertExists()
        compose.onNodeWithText("Reset to library version").performClick()
        // Edits would be lost: it asks first.
        compose.onNodeWithText("Reset countdown.lua?").assertExists()
        assertFalse(scripts.byId(s.id)!!.code == library.code(entry))
        inDialog("Reset").performClick()
        compose.waitFor("the library version") { scripts.byId(s.id)!!.code == library.code(entry) }
        assertEquals(ScriptLibrary.State.INSTALLED, library.state(entry, scripts.all()))
    }

    /** Compare shows the line only in your copy, counted, and resets from there after asking. */
    @Test
    fun compareShowsYourLinesAndResetsFromThere() {
        val entry = library.entries.single { it.name == "countdown" }
        val s = library.install(entry)
        scripts.saveCode(s.id, library.code(entry) + "-- mine\n", byUser = true)
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Compare"))
        compose.onNodeWithText("Compare").performClick()
        // The counts can come a frame after the lines: wait for them.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("+ 1 line only in yours").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("-- mine").assertExists()
        compose.onNodeWithText("- 0 lines only in the library version").assertExists()
        compose.onNode(hasText("Reset to library version") and hasAnyAncestor(hasTestTag("compare")))
            .performClick()
        compose.onNodeWithText("Reset countdown.lua?").assertExists()
        compose.onNodeWithText("-- mine").assertDoesNotExist()
        inDialog("Reset").performClick()
        compose.waitFor("the library version") { scripts.byId(s.id)!!.code == library.code(entry) }
    }

    /**
     * An edited copy's card says so with "Edited · Reset". Reset asks first: code only, with Compare
     * and Export there, and both leave the question open. After it, Undo puts your edits back.
     */
    @Test
    fun thePillResetsAfterAskingAndUndoPutsTheEditsBack() {
        val entry = library.entries.single { it.name == "countdown" }
        val s = library.install(entry)
        val mine = library.code(entry) + "\n-- mine"
        scripts.saveCode(s.id, mine, byUser = true)
        show(details = false)
        val pill = pill("countdown.lua")
        compose.waitForNode(pill and hasText("Edited") and hasText("Reset"))
        compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("script-card") and hasText("countdown.lua"))
        compose.onNode(pill).performClick()
        compose.onNodeWithText("Reset countdown.lua?").assertExists()
        compose.onNodeWithText("Only the code changes. Its timers, options, access and pinning are kept.")
            .assertExists()
        // Compare opens over the question, and closing it comes back to it.
        inDialog("Compare first").performClick()
        compose.waitForNode(hasTestTag("compare"))
        compose.onNode(hasContentDescription("Close") and hasAnyAncestor(hasTestTag("compare")))
            .performClick()
        compose.waitFor("Compare closed") {
            compose.onAllNodes(hasTestTag("compare")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Reset countdown.lua?").assertExists()
        // Export hands the copy on, and the question stays.
        inDialog("Export your copy first").performClick()
        compose.waitFor("the copy handed to the export") { sent.all.any { it is UiEvent.ExportScript && it.script.id == s.id } }
        compose.onNodeWithText("Reset countdown.lua?").assertExists()
        assertEquals(mine, scripts.byId(s.id)!!.code)

        inDialog("Reset").performClick()
        compose.waitFor("the library version") { scripts.byId(s.id)!!.code == library.code(entry) }
        compose.waitForText("countdown.lua is back to the library version")
        compose.waitFor("the pill gone") {
            compose.onAllNodes(pill).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("your edits back") { scripts.byId(s.id)!!.code == mine }
        assertEquals(ScriptLibrary.State.MODIFIED, library.state(entry, scripts.all()))
        compose.waitForNode(pill and hasText("Reset"))
    }

    /** An older copy you never edited says "New version · Update", and updates at once: Undo is enough, there is nothing of yours to lose. */
    @Test
    fun aNewVersionUpdatesAtOnce() {
        val entry = library.entries.single { it.name == "countdown" }
        val old = "-- @command\n-- @title Countdowns\nprint('older countdown')\n"
        val s = scripts.create("countdown", entry.lang, old)
        library.record("countdown", old)
        show(details = false)
        val pill = pill("countdown.lua")
        compose.waitForNode(pill and hasText("New version") and hasText("Update"))
        compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("script-card") and hasText("countdown.lua"))
        compose.onNode(pill).performClick()
        compose.waitFor("the library version") { scripts.byId(s.id)!!.code == library.code(entry) }
        assertTrue(
            "no question asked",
            compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()
        )
        compose.waitForText("countdown.lua is updated")
        compose.onNodeWithText("Undo").performClick()
        // Undo puts the code back, then the original it was installed from: its notice comes after both.
        compose.waitForText("countdown.lua is as it was")
        assertEquals(old, scripts.byId(s.id)!!.code)
        assertEquals(ScriptLibrary.State.UPDATE_AVAILABLE, library.state(entry, scripts.all()))
    }

    /** A script that needs a key says "Add key"; it opens the key's box, and once set the pill goes. Its file line says it is yours. */
    @Test
    fun addKeySetsTheMissingKey() {
        scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @secret SCP_KEY example.com A key for the test\nlocal k = secrets.get(\"SCP_KEY\")"
        )
        try {
            show(details = false)
            val card = hasTestTag("script-card") and hasText("scpills.lua")
            compose.waitForNode(card and hasText(" · Yours"))
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(card)
            compose.onNode(pill("scpills.lua") and hasText("Add key")).performClick()
            compose.onNodeWithText("SCP_KEY for scpills").assertExists()
            compose.onNodeWithTag("secret-value").performTextInput("abcd1234")
            inDialog("Save").performClick()
            compose.waitFor("the key set") {
                com.mtwabpin.kolahal.script.SecretStore(app)
                    .get("scpills", "SCP_KEY")?.value == "abcd1234"
            }
            compose.waitFor("the pill gone") {
                compose.onAllNodes(pill("scpills.lua")).fetchSemanticsNodes().isEmpty()
            }
        } finally {
            com.mtwabpin.kolahal.script.SecretStore(app).clear("scpills")
        }
    }

    /**
     * The secrets are read off the main thread, and the card waits for them: the frame it first
     * shows in already says the key is missing, so the page doesn't move after it opens. Its name
     * puts it first, so it is on the screen.
     */
    @Test
    fun aCardThatNeedsAKeySaysSoInItsFirstFrame() {
        val card = hasTestTag("script-card") and hasText("a0needskey.lua")
        scripts.create(
            "a0needskey",
            ScriptLang.LUA,
            "-- @secret SCP_KEY example.com A key for the test\nlocal k = secrets.get(\"SCP_KEY\")"
        )
        val vm = vms.terminal(app)
        compose.mainClock.autoAdvance = false
        try {
            compose.setContent { ScriptsScreen(vm) }
            val until = System.currentTimeMillis() + 10_000
            while (compose.onAllNodes(card).fetchSemanticsNodes().isEmpty()) {
                assertTrue("the card shows", System.currentTimeMillis() < until)
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
            compose.onNode(card and hasText("Needs SCP_KEY", substring = true)).assertExists()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** [scpills]'s card. */
    private val scCard = hasTestTag("script-card") and hasText("scpills.lua")

    /** The texts of [scpills]'s card, in order, without those of its buttons and pills. */
    private fun cardTexts() = compose.onNode(scCard).fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.Text].map { it.text }

    /** The text of [scpills]'s summary line: the one after its file. */
    private fun summary() = cardTexts().let { it[it.indexOf(" · Yours") + 1] }

    /** Opens [scpills]'s details from the closed list, and scrolls to [text]. */
    private fun openDetails(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(scCard)
        compose.onNode(hasContentDescription("Show details") and hasAnyAncestor(scCard))
            .performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
    }

    /**
     * Open, a card says a failed run and a missing key once each, in a line of its own: the summary leaves
     * them out and the pill is hidden. The key's line has Add key, and it works.
     */
    @Test
    fun anOpenCardSaysEachProblemOnceWithItsButton() {
        val s = scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @secret SCP_KEY example.com A key for the test\nlocal k = secrets.get(\"SCP_KEY\")"
        )
        scripts.recordRun(s.id, "error: HTTP 401: invalid key")
        try {
            show(details = false)
            compose.waitForNode(scCard and hasText(" · Yours"))
            // Closed: the summary has both, with the pill.
            assertTrue(summary(), summary().startsWith("Manual · Failed "))
            assertTrue(summary(), summary().endsWith(" · Needs SCP_KEY"))
            compose.onNode(pill("scpills.lua") and hasText("Add key")).assertExists()

            openDetails("SCP_KEY is not set")
            assertEquals("Manual", summary())
            compose.onNode(pill("scpills.lua")).assertDoesNotExist()
            // "Failed" once in the card: only in its line, with the error.
            val failed = cardTexts().filter { "Failed" in it }
            assertEquals(cardTexts().toString(), 1, failed.size)
            assertTrue(
                failed.single(),
                Regex("Failed .+ · HTTP 401: invalid key").matches(failed.single())
            )
            assertTrue(cardTexts().toString(), "SCP_KEY is not set" in cardTexts())
            assertTrue(
                "the line about runs",
                "Manual" in cardTexts().drop(cardTexts().indexOf(failed.single()))
            )

            compose.onNode(hasText("Add key") and hasClickAction() and hasAnyAncestor(scCard))
                .performClick()
            compose.onNodeWithText("SCP_KEY for scpills").assertExists()
            compose.onNodeWithTag("secret-value").performTextInput("abcd1234")
            inDialog("Save").performClick()
            compose.waitFor("the key set") {
                com.mtwabpin.kolahal.script.SecretStore(app)
                    .get("scpills", "SCP_KEY")?.value == "abcd1234"
            }
            // Its line goes. A key that is set doesn't show.
            compose.waitFor("its line gone") { cardTexts().none { "SCP_KEY" in it } }
            compose.onNode(hasText("Add key") and hasAnyAncestor(scCard)).assertDoesNotExist()
        } finally {
            com.mtwabpin.kolahal.script.SecretStore(app).clear("scpills")
        }
    }

    /** A script with a screen of its own, and the Scripts tab with home in [style]. */
    private fun showAScreenScript(style: String) {
        scripts.create("scpills", ScriptLang.LUA, "-- @uses tty\ntty.screen{ frame = function() end }")
        Config.get(app).set(Keys.HOME_STYLE, style)
        show(details = false)
        compose.waitForNode(scCard)
    }

    /**
     * A script with a screen of its own is for the tty style. In the gui style its card says so, has no Run,
     * and its switch can't be changed there.
     */
    @Test
    fun aScreenScriptSaysItIsForTheTtyStyle() {
        showAScreenScript("gui")
        assertEquals("Command · TTY style only · Never run", summary())
        compose.onNode(hasText("Run") and hasAnyAncestor(scCard)).assertDoesNotExist()
        compose.onNode(isToggleable() and hasAnyAncestor(scCard)).assertIsNotEnabled()
    }

    /** In the tty style it is a command as any other: Run, and a switch that works. */
    @Test
    fun aScreenScriptIsACommandInTheTtyStyle() {
        showAScreenScript("tty")
        assertEquals("Command · Never run", summary())
        compose.onNode(hasText("Run") and hasAnyAncestor(scCard)).assertExists()
        compose.onNode(isToggleable() and hasAnyAncestor(scCard)).assertIsEnabled()
    }

    /** A screen reader hears whose switch it is: the plugin's title. */
    @Test
    fun theSwitchIsNamedAfterItsPlugin() {
        scripts.create("scpills", ScriptLang.LUA, "-- @title Pill box\nlog(\"hi\")")
        show(details = false)
        compose.waitForNode(scCard)
        compose.onNode(isToggleable() and hasAnyAncestor(scCard) and hasContentDescription("Pill box")).assertExists()
    }

    /** Each part of the summary starts with a capital, and so does each part of the line about when it runs. */
    @Test
    fun theSummaryPartsStartWithACapital() {
        val s = scripts.create("scpills", ScriptLang.LUA, "-- @command\nlog(\"hi\")")
        scripts.setInterval(s.id, 60)
        show(details = false)
        compose.waitForNode(scCard)
        assertEquals("Command · Every 1h · Never run", summary())
        openDetails("Next ")
        assertTrue(
            cardTexts().toString(),
            cardTexts().any { Regex("Every 1h · Next about .+ · Never run").matches(it) })
    }

    /** The usage line shows for a command, and not for a script that isn't one. */
    @Test
    fun onlyACommandHasAUsageLine() {
        scripts.create(
            "scpills",
            ScriptLang.LUA,
            "-- @command\n-- @usage scpills [a|b <n>]\nlog(\"hi\")"
        )
        scripts.create("scplain", ScriptLang.LUA, "-- @usage scplain [a|b <n>]\nlog(\"hi\")")
        show(details = false)
        compose.waitForNode(scCard)
        openDetails("scpills [a|")
        // It breaks only after "|": one part per choice.
        assertTrue(cardTexts().toString(), cardTexts().containsAll(listOf("scpills [a|", "b <n>]")))
        val plain = hasTestTag("script-card") and hasText("scplain.lua")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(plain)
        compose.onNode(hasContentDescription("Show details") and hasAnyAncestor(plain))
            .performClick()
        // Open: the line about when it runs shows, and no usage.
        compose.waitForNode(hasContentDescription("Hide details") and hasAnyAncestor(plain))
        compose.onNode(plain and hasText("[a|", substring = true)).assertDoesNotExist()
    }

    /** An older copy you never edited: its open card says "Newer version in the library" with Update only, and Update works at once. */
    @Test
    fun anOpenCardUpdatesANewVersion() {
        val entry = library.entries.single { it.name == "countdown" }
        val old = "-- @command\n-- @title Countdowns\nprint('older countdown')\n"
        val s = scripts.create("countdown", entry.lang, old)
        library.record("countdown", old)
        show(details = false)
        val card = hasTestTag("script-card") and hasText("countdown.lua")
        compose.waitForNode(card)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(card)
        compose.onNode(hasContentDescription("Show details") and hasAnyAncestor(card))
            .performClick()
        compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Newer version in the library"))
        compose.onNode(hasText("Updating replaces your edits")).assertDoesNotExist()
        compose.onNode(hasText("Compare") and hasAnyAncestor(card)).assertDoesNotExist()
        compose.onNode(hasText("Update") and hasClickAction() and hasAnyAncestor(card))
            .performClick()
        compose.waitFor("the library version") { scripts.byId(s.id)!!.code == library.code(entry) }
        compose.waitForText("countdown.lua is updated")
    }
}
