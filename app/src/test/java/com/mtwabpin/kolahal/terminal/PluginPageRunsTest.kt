// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the main process does with a plugin's page ([PluginPageRuns]), in the parts that are pure. */
class PluginPageRunsTest {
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
