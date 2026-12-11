// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the main process does with a plugin's page ([PluginPageRuns]), in the parts that are pure. */
class PluginPageRunsTest {
    private val navigation = Navigation(object : Navigation.Host {
        override fun clearNotice() = Unit
        override fun clearPeek() = Unit
        override fun refreshSetup() = Unit
        override fun refreshScripts() = Unit
        override fun loadSharedScripts() = Unit
        override fun hasSharedSources() = true
    })

    private fun loading(script: String) = PluginPageState(script, "", page = null, busy = true)

    /** [PageEnds.decide], where each fact has the value of the common case unless a test sets it. */
    private fun decide(
        page: Boolean = true,
        own: Boolean = false,
        loading: Boolean = false,
        pagesInFront: Boolean = false,
        onScreen: Boolean = true,
    ) = PageEnds.decide(page = page, own = own, loading = loading, pagesInFront = pagesInFront, onScreen = onScreen)

    /** A page takes the place of its plugin's page in front: the one loading, or one it changes. Also with Kolahal off screen. */
    @Test
    fun aPageTakesThePlaceOfItsOwnPageInFront() {
        assertEquals(PageEnds.Action.CHANGE, decide(own = true, loading = true, pagesInFront = true))
        assertEquals(PageEnds.Action.CHANGE, decide(own = true, pagesInFront = true))
        assertEquals(PageEnds.Action.CHANGE, decide(own = true, pagesInFront = true, onScreen = false))
    }

    /**
     * A page behind home is not showing: a Home press left it there. A page that ends then comes up
     * over home, as one from a widget's menu does, or a line says it is ready.
     */
    @Test
    fun aPageBehindHomeIsNotShowing() {
        assertEquals(PageEnds.Action.OPEN, decide(own = true))
        assertEquals(PageEnds.Action.OPEN, decide(own = true, loading = true))
        assertEquals(PageEnds.Action.LINE, decide(own = true, onScreen = false))
        assertEquals(PageEnds.Action.LINE, decide(onScreen = false))
    }

    /**
     * A page comes up by itself only over home or in its own page's place. Over another page of the
     * pages' window (Settings, another plugin's page) a line says it is ready instead.
     */
    @Test
    fun aPageDoesNotComeUpOverAnotherPage() {
        assertEquals(PageEnds.Action.OPEN, decide())
        assertEquals(PageEnds.Action.LINE, decide(pagesInFront = true))
        assertEquals(PageEnds.Action.LINE, decide(pagesInFront = true, onScreen = false))
    }

    /** A run that showed no page closes its plugin's loading page, in front or behind home; a page with content stays. */
    @Test
    fun aRunWithNoPageClosesItsLoadingPage() {
        assertEquals(PageEnds.Action.CLOSE, decide(page = false, own = true, loading = true, pagesInFront = true))
        assertEquals(PageEnds.Action.CLOSE, decide(page = false, own = true, loading = true))
        assertEquals(PageEnds.Action.STOP, decide(page = false, own = true, pagesInFront = true))
        assertEquals(PageEnds.Action.NOTHING, decide(page = false))
        assertEquals(PageEnds.Action.NOTHING, decide(page = false, pagesInFront = true))
    }

    /** A loading page behind home leaves the pages' stack, and what is in front (Arrange widgets) stays. */
    @Test
    fun aLoadingPageBehindHomeGoesAndWhatIsInFrontStays() {
        navigation.openPluginPage(loading("weather"))
        navigation.homeToLog()
        navigation.openScreen(Screen.WIDGETS)
        navigation.dropPluginPage()
        assertEquals(Screen.WIDGETS, navigation.screen.value)
        assertEquals(Navigation.Window.HOME, navigation.front.value)
        assertNull(navigation.page.value)
        assertEquals(Navigation.WindowAsk.CLOSE_PAGES, navigation.windowAsk.value)
    }

    /** A loading page in front closes as Back closes it; a page that isn't a plugin's stays. */
    @Test
    fun aLoadingPageInFrontClosesAsBackDoes() {
        navigation.openScreen(Screen.SETTINGS)
        navigation.dropPluginPage()
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        navigation.openPluginPage(loading("weather"))
        assertEquals(Screen.PLUGIN_PAGE, navigation.screen.value)
        navigation.dropPluginPage()
        assertEquals(Screen.SETTINGS, navigation.screen.value)
        assertEquals(ScreenMove.BACK, navigation.move)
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
}
