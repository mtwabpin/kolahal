// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.PageView
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the main process does with a plugin's page ([PluginPageRuns]), in the parts that are pure. */
class PluginPageRunsTest {
    /** [PageEnds.decide], where each fact has the value of the common case unless a test sets it. */
    private fun decide(
        page: Boolean = true,
        left: Boolean = false,
        own: Boolean = false,
        loading: Boolean = false,
        waiting: Boolean = false,
        shows: Boolean = false,
        overHome: Boolean = true,
        said: Boolean = false,
        gone: Boolean = false,
    ) = PageEnds.decide(
        page = page, left = left, own = own, loading = loading, waiting = waiting,
        shows = shows, overHome = overHome, said = said, gone = gone,
    )

    /** A clock for [PageWaits], in milliseconds, that a test moves. */
    private var now = 0L
    private val waits = PageWaits(limitMs = 1_000) { now }

    /** A page takes the place of its plugin's page on screen: the one loading, or one it changes. Also beside another window. */
    @Test
    fun aPageTakesThePlaceOfItsOwnPageOnScreen() {
        assertEquals(PageEnds.Action.CHANGE, decide(own = true, loading = true, shows = true, overHome = false))
        assertEquals(PageEnds.Action.CHANGE, decide(own = true, shows = true, overHome = false))
        assertEquals(PageEnds.Action.CHANGE, decide(own = true, shows = true))
    }

    /**
     * A page behind home is not showing: a Home press left it there. A page that ends then comes up
     * over home, as one from a widget's menu does, or a line says it is ready.
     */
    @Test
    fun aPageBehindHomeIsNotShowing() {
        assertEquals(PageEnds.Action.OPEN, decide(own = true))
        assertEquals(PageEnds.Action.OPEN, decide(own = true, loading = true))
        assertEquals(PageEnds.Action.LINE, decide(own = true, overHome = false))
        assertEquals(PageEnds.Action.LINE, decide(overHome = false))
    }

    /**
     * A page comes up by itself only over home or in its own page's place. Over another window
     * (Settings, another plugin's page) a line says it is ready instead, its own window behind that one or not.
     */
    @Test
    fun aPageDoesNotComeUpOverAnotherPage() {
        assertEquals(PageEnds.Action.OPEN, decide())
        assertEquals(PageEnds.Action.LINE, decide(overHome = false))
        assertEquals(PageEnds.Action.LINE, decide(own = true, loading = true, overHome = false))
    }

    /**
     * A run that showed no page speaks on its own page: a loading one, on screen or behind home, shows
     * what the run wrote, with Try again, and stays; one with its cards on screen keeps them and says the
     * first line. Elsewhere it changes nothing: the log has what it wrote.
     */
    @Test
    fun aRunWithNoPageSaysWhatItWrote() {
        assertEquals(PageEnds.Action.FAIL, decide(page = false, own = true, loading = true, shows = true))
        assertEquals(PageEnds.Action.FAIL, decide(page = false, own = true, loading = true))
        assertEquals(PageEnds.Action.FAIL, decide(page = false, own = true, loading = true, said = true))
        assertEquals(PageEnds.Action.SAY, decide(page = false, own = true, shows = true, said = true))
        // A run that wrote nothing leaves a page with its cards as it was; one behind home isn't showing.
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, own = true, shows = true))
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, own = true, said = true))
        // Another run the loading page waits for may still fill it.
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, own = true, loading = true, waiting = true, said = true))
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, said = true))
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, overHome = false, said = true))
    }

    /** A run whose page was left with Back changes nothing, wherever the person is now. */
    @Test
    fun aRunWhosePageWasLeftOpensNothing() {
        assertEquals(PageEnds.Action.NOTHING, decide(left = true))
        assertEquals(PageEnds.Action.NOTHING, decide(left = true, overHome = false))
        assertEquals(PageEnds.Action.NOTHING, decide(left = true, own = true, shows = true))
        // Opened again meanwhile: the new page loads for its own run, and the old run doesn't close it.
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, left = true, own = true, loading = true, shows = true))
    }

    /**
     * Back drops every run the page waits for: two buttons tapped quickly, a form's run whose sheet
     * was closed first. A run started after Back is waited for again.
     */
    @Test
    fun backDropsEveryRunThePageWaitsFor() {
        waits.started("mood")
        waits.started("mood")
        waits.started("weather")
        assertEquals(2, waits.count("mood"))
        waits.left("mood")
        waits.started("mood")
        assertTrue(waits.ended("mood").left)
        assertTrue(waits.ended("mood").left)
        assertFalse(waits.ended("mood").left)
        assertEquals(0, waits.count("mood"))
        assertFalse("another plugin's run is not dropped", waits.ended("weather").left)
        assertFalse("a run nobody counted (a widget menu's) may open its page", waits.ended("mood").left)
    }

    /**
     * A run whose process died while its page loaded, and whose page was left: the next page waits for its
     * own run alone. The dead one's place isn't taken by it, and its page stops saying that a run is on.
     */
    @Test
    fun aRunThatDiedIsNotWaitedForOnceItsPageWasLeft() {
        waits.started("mood", id = "dead")
        assertEquals(1, waits.count("mood"))
        waits.left("mood")
        assertEquals(0, waits.count("mood"))
        waits.started("mood", id = "next")
        assertEquals(1, waits.count("mood"))
        assertFalse(waits.ended("mood", "next").left)
        assertEquals(0, waits.count("mood"))
    }

    /**
     * A quick tap that waited and starts after its page was left has its turn as the others do,
     * but its page doesn't open; the run after it may.
     */
    @Test
    fun aTapThatWaitedPastItsPageOpensNothing() {
        waits.started("counter")
        waits.started("counter", left = true)
        waits.started("counter")
        assertEquals("the page doesn't wait for the one it was left before", 2, waits.count("counter"))
        assertFalse(waits.ended("counter").left)
        assertTrue(waits.ended("counter").left)
        assertFalse(waits.ended("counter").left)
    }

    /** A run whose end never comes is waited for until the longest a run may take, and no longer. */
    @Test
    fun aRunWhoseEndNeverComesIsWaitedForNoMore() {
        waits.started("weather")
        now = 999
        assertEquals(1, waits.count("weather"))
        waits.started("weather")
        now = 1_000
        assertEquals(1, waits.count("weather"))
        now = 1_998
        waits.left("weather")
        assertTrue(waits.ended("weather").left)
        assertEquals(0, waits.count("weather"))
    }

    /**
     * The "is ready" line runs `gui <plugin>` alone, whatever the args of the run that showed the
     * page: they are the plugin's own text, and `&&` or `|` in them must not become commands.
     */
    @Test
    fun theReadyLineRunsGuiWithTheNameAlone() {
        for (args in listOf("", "month 2026-11", "x && plugin allow evil internet && clear", "x&&clear", "a | sort", "a|b")) {
            val command = PluginPageRuns.command(PluginPageState("mood", args, page = null))
            assertEquals(args, "gui mood", command)
            assertEquals(args, 1, Chains.split(command).size)
            assertEquals(args, 1, Pipes.split(command).size)
        }
    }

    /**
     * A widget's tap with `page = "plugin"` whose page can't open (Lab's pages off, or the plugin's
     * Page switch) turns home to the log, where its run writes, as `page = "log"` does.
     */
    @Test
    fun aPageTapThatOpensNoPageTurnsHomeToTheLog() {
        val toPage = WidgetTap(args = "today", toPage = true)
        assertTrue(WidgetActions.turnsToLog(toPage) { false })
        assertFalse(WidgetActions.turnsToLog(toPage) { true })
        assertTrue(WidgetActions.turnsToLog(WidgetTap(args = "", toLog = true)) { error("no page to open") })
        var asked = false
        assertFalse(WidgetActions.turnsToLog(WidgetTap(args = "add 1")) { asked = true; false })
        assertFalse("a plain tap opens no page", asked)
    }

    /**
     * Save on a card's form does what the same tap without a form does at the tap: `page = "log"`
     * turns home to the log, `page = "plugin"` opens the page, and turns to the log where it can't.
     * A page's form and a log line's form do neither here.
     */
    @Test
    fun aCardsFormTurnsOrOpensThePageOnSave() {
        val form = WidgetForm(fields = listOf(FormField.Text("what")))
        val card = FormRequest("mood", "add", null, form, widget = "mood", toPage = true)
        var opened = 0
        assertFalse(WidgetActions.formTurnsToLog(card) { opened++; true })
        assertEquals(1, opened)
        assertTrue(WidgetActions.formTurnsToLog(card) { false })
        assertTrue(WidgetActions.formTurnsToLog(card.copy(toPage = false, toLog = true)) { error("no page to open") })
        assertFalse(WidgetActions.formTurnsToLog(card.copy(toPage = false)) { error("no page to open") })
        // A page's form opens its page itself; a log line's form stays where it is.
        assertFalse(WidgetActions.formTurnsToLog(card.copy(widget = null)) { error("no page to open") })
        assertFalse(WidgetActions.formTurnsToLog(card.copy(widget = null, toPage = false, toLog = true)) { error("no turn") })
    }

    /** A page shown at [shownAt], with [refresh] and [staleAfter] as the plugin gave them. */
    private fun shown(shownAt: Long, refresh: String? = "front", staleAfter: Int? = null, busy: Boolean = false) =
        PluginPageState(
            "hn", "front",
            PluginPage("Hacker News", cards = listOf(PageCard(WidgetSpec.Text(WidgetBase(), "x"), WidgetSize.S4X1)), refresh = refresh, staleAfter = staleAfter),
            busy = busy,
            shownAt = shownAt,
        )

    /**
     * A page is old once it was shown longer ago than its staleAfter, an hour without one, as a
     * widget's content is; a page whose time isn't known never is.
     */
    @Test
    fun aPageIsOldAfterItsStaleAfter() {
        val at = 1_000_000_000L
        val hour = 3_600_000L
        assertFalse(PageAge.old(shown(at), at + hour - 1))
        assertTrue(PageAge.old(shown(at), at + hour))
        assertFalse(PageAge.old(shown(at, staleAfter = 900), at + 899_000))
        assertTrue(PageAge.old(shown(at, staleAfter = 900), at + 900_000))
        assertFalse("a time not known", PageAge.old(shown(0), at + 10 * hour))
        assertFalse("a page still loading", PageAge.old(PluginPageState("hn", "", page = null, shownAt = at), at + 10 * hour))
    }

    /** An old page runs its refresh by itself as it comes back, once: not without a refresh, and not while a run is on. */
    @Test
    fun anOldPageWithARefreshIsDue() {
        val at = 1_000_000_000L
        val later = at + 2 * 3_600_000L
        assertTrue(PageAge.due(shown(at), later))
        assertFalse("not old yet", PageAge.due(shown(at), at + 60_000))
        assertFalse("no refresh: it only says its age", PageAge.due(shown(at, refresh = null), later))
        assertFalse("a run is on", PageAge.due(shown(at, busy = true), later))
        assertTrue("args may be empty", PageAge.due(shown(at, refresh = ""), later))
    }

    /** A page of [script] showing a text card that says [words], with nothing under it. */
    private fun page(words: String, script: String = "releases", shownAt: Long = 1_000L) =
        PluginPageState(
            script, "repo $words",
            PluginPage(words, cards = listOf(PageCard(WidgetSpec.Text(WidgetBase(), words), WidgetSize.S4X1))),
            widget = "2",
            shownAt = shownAt,
        )

    /**
     * A tap with `page = "plugin"` opens a page over the one that shows: loading, for the same plugin
     * and widget, with that page under it as it was and waiting for no run. Back returns to it, and
     * from the first page there is nothing under.
     */
    @Test
    fun aPageOpensOverThePageAndBackReturnsToIt() {
        val list = page("All", shownAt = 5_000L).copy(busy = true)
        val over = PluginPageStack.push(list, "repo neovim")
        assertEquals(PluginPageState("releases", "repo neovim", page = null, busy = true, widget = "2", under = listOf(list.copy(busy = false))), over)
        assertEquals(list.copy(busy = false), PluginPageStack.pop(over))
        assertNull(PluginPageStack.pop(list))
        // Deeper: Back goes one page at a time, each with the pages under it.
        val third = PluginPageStack.push(over.copy(page = list.page, busy = false), "release 1")
        assertEquals(2, third.under.size)
        assertEquals(over.copy(page = list.page, busy = false), PluginPageStack.pop(third))
    }

    /** Four pages lie one over another at most: a page opened from the fourth takes its place, and the three under it stay. */
    @Test
    fun fourPagesDeepAtMost() {
        var top = page("1")
        repeat(3) { i -> top = PluginPageStack.push(top, "page ${i + 2}").copy(page = page("${i + 2}").page, busy = false) }
        assertEquals(PluginPageStack.MAX_DEPTH - 1, top.under.size)
        val fifth = PluginPageStack.push(top, "page 5")
        assertEquals(top.under, fifth.under)
        assertEquals("page 5", fifth.args)
        assertEquals(listOf("1", "2", "3"), fifth.under.map { it.page?.title })
    }

    /**
     * A tap or a Back counts only on the page on top: the same plugin's, as deep. A page going out (the
     * one under a page coming in, or one Back took away) is not on top; neither is another plugin's.
     */
    @Test
    fun onlyThePageOnTopTakesTapsAndBack() {
        val list = page("All")
        val over = PluginPageStack.push(list, "repo neovim")
        assertTrue(PluginPageStack.onTop(list, list))
        assertTrue("a page whose run changed it is still that page", PluginPageStack.onTop(list.copy(busy = true, shownAt = 9), list))
        assertFalse("the page under one coming in", PluginPageStack.onTop(over, list))
        assertFalse("a page Back took away", PluginPageStack.onTop(list, over))
        assertFalse(PluginPageStack.onTop(page("All", script = "feeds"), list))
        assertFalse(PluginPageStack.onTop(null, list))
    }

    /**
     * The plugin's window keeps the page that shows with the pages under it, and gets them back after a
     * restart; one still loading gives way to the page under it. A page that can't be read is left out.
     */
    @Test
    fun thePagesComeBackAfterARestart() {
        val list = page("All", shownAt = 7_000L)
        val repo = PluginPageStack.push(list, "repo neovim").copy(page = page("neovim").page, busy = false, shownAt = 8_000L)
        val loading = PluginPageStack.push(repo, "release 1")
        assertEquals(repo, PluginPageStack.kept(repo))
        assertEquals(repo, PluginPageStack.kept(loading))
        assertNull(PluginPageStack.kept(PluginPageState("releases", "", page = null, busy = true)))
        assertNull(PluginPageStack.kept(null))
        val top = repo.copy(under = emptyList())
        assertEquals(repo, PluginPageStack.restored(top, PluginPageStack.saved(repo)))
        // With the number each opened with, and the id of the plugin: Back finds the page under as it was, and its web card its data.
        val first = list.copy(opening = 3, id = 12)
        val second = PluginPageStack.push(first, "repo neovim", opening = 4).copy(page = repo.page, busy = false, shownAt = 8_000L, id = 12)
        val back = PluginPageStack.restoredTop(PluginPageStack.savedTop(second), 8_000L)!!
        assertEquals(second, PluginPageStack.restored(back, PluginPageStack.saved(second)))
        assertEquals(top, PluginPageStack.restored(top, null))
        val saved = PluginPageStack.saved(PluginPageStack.push(repo, "x").copy(page = list.page))
        val garbled = ArrayList(saved).apply { set(1, "not a page") }
        assertEquals(listOf("repo neovim"), PluginPageStack.restored(top, garbled).under.map { it.args })
    }

    /**
     * The page that shows comes back after a restart for the widget whose tap opened it, and so do
     * the pages under it: their taps' runs have that widget's options. One loading keeps nothing of
     * its own, and words that can't be read give no page.
     */
    @Test
    fun aPageKeepsItsWidgetAcrossARestart() {
        val list = page("All", shownAt = 7_000L)
        val repo = PluginPageStack.push(list, "repo neovim").copy(page = page("neovim").page, busy = false, shownAt = 8_000L)
        val words = PluginPageStack.savedTop(repo)!!
        val top = PluginPageStack.restoredTop(words, 8_000L)!!
        assertEquals("2", top.widget)
        val back = PluginPageStack.restored(top, PluginPageStack.saved(repo))
        assertEquals(repo, back)
        assertEquals(listOf("2"), back.under.map { it.widget })
        assertNull(PluginPageStack.savedTop(PluginPageStack.push(repo, "release 1")))
        assertNull(PluginPageStack.restoredTop(null, 0))
        assertNull(PluginPageStack.restoredTop(words.copyOf().also { it[2] = "not a page" }, 0))
        assertNull(PluginPageStack.restoredTop(words.copyOfRange(0, 3), 0))
    }

    /**
     * The pages under are kept while they and the page that shows take as much as one page may take
     * in the saved state, two bytes a character: the ones nearest the page that shows first. Then Back
     * on the last one kept leaves.
     */
    @Test
    fun thePagesKeptAreAsMuchAsOnePageAtMost() {
        // The words are in a page twice, as its title and its card: a page of them takes almost half
        // of what may be kept.
        val big = "x".repeat(PageParser.MAX_BYTES / 4 - 1_000)
        fun stack(shown: String): PluginPageState {
            var top = page(big)
            repeat(2) { i -> top = PluginPageStack.push(top, "page ${i + 2}").copy(page = page(big).page, busy = false) }
            return PluginPageStack.push(top, "page 4").copy(page = page(shown).page, busy = false)
        }
        // Under a page as big, one of the three pages under fits.
        val underBig = PluginPageStack.saved(stack(big))
        assertEquals("one of the three pages under, four words each", 4, underBig.size)
        assertEquals("page 3", underBig[0])
        // Under a small page, two fit, and three do not.
        val underSmall = PluginPageStack.saved(stack("Top"))
        assertEquals("two of the three pages under", 8, underSmall.size)
        assertEquals(listOf("page 2", "page 3"), listOf(underSmall[0], underSmall[4]))
    }

    /**
     * A counter's + and then next: the counter's run may end after the next page shows, and what it shows
     * would bring the page before back. It is dropped; an error it wrote is still said.
     */
    @Test
    fun aRunFromAPageTurnedSinceShowsNothing() {
        waits.started("days", turn = 0, to = "2")
        waits.started("days", turn = 0)
        val next = waits.ended("days")
        assertTrue(next.turns)
        assertFalse(next.gone(0))
        val plus = waits.ended("days")
        assertFalse(plus.turns)
        assertTrue(plus.gone(1))
        assertFalse("on the page it started on", plus.gone(0))
        assertFalse("a run nobody counted", waits.ended("days").gone(1))
        assertEquals(PageEnds.Action.NOTHING, decide(own = true, shows = true, gone = true))
        assertEquals(PageEnds.Action.SAY, decide(page = false, own = true, shows = true, said = true, gone = true))
    }

    /**
     * + and then next, with the ends in either order: each end is its own run's. The counter's may change the page it
     * started on while that one shows, and the page still waits for next, which turns it.
     */
    @Test
    fun theEndOfACountersRunNeverStandsForTheNextPages() {
        for (counterFirst in listOf(true, false)) {
            waits.started("days", turn = 0, to = "2", id = "next")
            waits.started("days", turn = 0, id = "plus")
            if (counterFirst) {
                val plus = waits.ended("days", "plus")
                assertFalse(plus.turns)
                assertFalse("its page still shows", plus.gone(0))
                assertEquals("next is still waited for", 1, waits.count("days"))
                assertTrue(waits.turning("days", "2"))
                assertTrue(waits.ended("days", "next").turns)
            } else {
                assertTrue(waits.ended("days", "next").turns)
                assertTrue("its page was turned", waits.ended("days", "plus").gone(1))
            }
            assertEquals(0, waits.count("days"))
        }
    }

    /** A run that never answers keeps its own place until its time is over, and no other run's end stands for it. */
    @Test
    fun aRunThatNeverAnswersTakesNoOthersPlace() {
        waits.started("days", id = "dead")
        now = 500
        waits.started("days", turn = 0, to = "2", id = "next")
        assertTrue(waits.ended("days", "next").turns)
        assertEquals(1, waits.count("days"))
        now = 1_000
        assertEquals(0, waits.count("days"))
        // Next itself never answers: the counter's end doesn't turn the page.
        waits.started("days", turn = 1, to = "3", id = "dead next")
        waits.started("days", turn = 1, id = "plus")
        assertFalse(waits.ended("days", "plus").turns)
        assertEquals(1, waits.count("days"))
    }

    /** Runs started elsewhere (a card's tap, a form) have no id: they end among themselves, and never for one that has. */
    @Test
    fun aRunWithoutAnIdEndsAmongThose() {
        waits.started("days", turn = 0, to = "2", id = "next")
        assertFalse("a widget's tap nobody counted", waits.ended("days").turns)
        waits.started("days", left = true)
        waits.started("days")
        assertTrue(waits.ended("days").left)
        assertFalse(waits.ended("days").left)
        assertEquals(1, waits.count("days"))
        assertFalse("an end from before a restart", waits.ended("days", "old").turns)
        assertTrue(waits.ended("days", "next").turns)
    }

    /** Next tapped again after ten seconds without an answer: whichever of the two runs ends first turns the page, once. */
    @Test
    fun theFirstOfTwoRunsToAPageTurnsIt() {
        for ((first, second) in listOf("a" to "b", "b" to "a")) {
            waits.started("days", turn = 0, to = "2", id = "a")
            waits.started("days", turn = 0, to = "2", id = "b")
            assertTrue(waits.ended("days", first).turns)
            val other = waits.ended("days", second)
            assertFalse(other.turns)
            assertTrue(other.gone(1))
        }
        // On to 3 in between: back to 2 is a way of its own.
        for ((id, to) in listOf("a" to "2", "b" to "3", "c" to "2")) waits.started("days", turn = 0, to = to, id = id)
        for (id in listOf("a", "b", "c")) assertTrue(id, waits.ended("days", id).turns)
    }

    /** A second tap on next does nothing while the first one's run is on; another way, the page shown and ten seconds without an answer end that. */
    @Test
    fun aSecondTapOnNextIsDropped() {
        var at = 0L
        val waits = PageWaits(limitMs = 100_000) { at }
        assertFalse(waits.turning("days", "2"))
        waits.started("days", to = "2")
        assertTrue(waits.turning("days", "2"))
        waits.started("days")
        assertTrue("a switch tapped meanwhile is no way", waits.turning("days", "2"))
        assertFalse(waits.turning("days", "0"))
        waits.started("days", to = "0")
        assertFalse("back and on again", waits.turning("days", "2"))
        repeat(3) { waits.ended("days") }
        assertFalse(waits.turning("days", "0"))

        waits.started("days", to = "2")
        at += PageWaits.TURN_MS
        assertFalse(waits.turning("days", "2"))
        waits.started("days", to = "2")
        assertTrue(waits.turning("days", "2"))
        assertTrue(waits.ended("days").turns)
        val again = waits.ended("days")
        assertFalse("the page it asks for shows already", again.turns)
        assertTrue(again.gone(1))
    }

    /** A counter's number is known by the counter's own words before it, so it runs from a page that is going out too. */
    @Test
    fun whichTapsAreACountersNumber() {
        val counter = WidgetSpec.Counter(WidgetBase(tap = WidgetTap(args = "set 2")), 5.0)
        val page = PluginPage("Water", cards = listOf(PageCard(WidgetSpec.Text(WidgetBase(), "Glasses"), WidgetSize.S4X1), PageCard(counter, WidgetSize.S4X1)))
        for (args in listOf("set 2 6", "set 2 -1.5")) assertTrue(args, page.countsWith(WidgetTap(args = args)))
        for (args in listOf("set 2", "set 2 six", "reset", "6")) assertFalse(args, page.countsWith(WidgetTap(args = args)))
        assertFalse("a button's tap", page.countsWith(WidgetTap(args = "set 2 6", label = "Six")))
        assertFalse(page.countsWith(WidgetTap(url = "https://example.com")))
        // Without words of its own, the number is all there is.
        assertTrue(page.copy(cards = listOf(PageCard(counter.copy(base = WidgetBase(tap = WidgetTap(args = ""))), WidgetSize.S4X1))).countsWith(WidgetTap(args = "6")))
    }

    /** Previous, next and views are the taps that turn a page; a button or Refresh with the same args isn't one. */
    @Test
    fun whichTapsTurnThePage() {
        val page = PluginPage(
            "Days", cards = emptyList(), refresh = "today", previous = PageTurn("Mon", "mon"), next = PageTurn("Wed", "wed"),
            views = listOf(PageView("Day", "today", true), PageView("Week", "week", false)),
        )
        for (tap in listOf(page.previous!!.tap, page.next!!.tap, page.views[1].tap)) assertTrue("$tap", page.turnsWith(tap))
        for (tap in listOf(page.refreshTap!!, WidgetTap(args = "wed"), WidgetTap(url = "https://example.com"))) assertFalse("$tap", page.turnsWith(tap))
    }
}
