// REVIEWED: no
package com.mtwabpin.kolahal.terminal.tty

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.terminal.tty.screens.BigClock
import com.mtwabpin.kolahal.terminal.tty.screens.ScreenEnv
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreen
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.random.Random

/** The full-screen screens, stepped frame by frame with a seeded chance and a set clock. */
class ScreensTest {
    private val noonDay = ZonedDateTime.of(2026, 11, 21, 12, 34, 56, 0, ZoneOffset.UTC)
    private val noon = noonDay.toInstant().toEpochMilli()

    private fun env(cols: Int, rows: Int) =
        ScreenEnv(cols, rows, Random(7), { noon }, clock24 = true, zone = ZoneOffset.UTC, locale = Locale.UK)

    /** The large clock ([BigClock]) at [time], on a grid of its own. */
    private fun clock(cols: Int, rows: Int, time: ZonedDateTime, clock24: Boolean = true): CellBuffer =
        CellBuffer(cols, rows).also { BigClock(cols, rows, Locale.UK, "EEEE d MMMM yyyy").draw(it, time, clock24) }

    /** Starts [screen] on a fresh grid and runs it for up to [ms] at 30 frames a second; returns the grid and whether it is still going. */
    private fun runFor(screen: TtyScreen, env: ScreenEnv, ms: Long): Pair<CellBuffer, Boolean> {
        val grid = CellBuffer(env.cols, env.rows)
        screen.start(env)
        var t = 0L
        var going = true
        while (t < ms && going) {
            t += 33
            going = screen.frame(grid, t, 33)
        }
        return grid to going
    }

    /** Each row of [grid] is exactly as wide as the grid. */
    private fun assertWhole(name: String, grid: CellBuffer) {
        val rows = grid.dump().split('\n')
        assertEquals(name, grid.rows, rows.size)
        rows.forEach { assertEquals("$name: '$it'", grid.cols, CellWidth.total(it)) }
    }

    /**
     * `tty <name>` opens every screen, and each screen is a command of its own too, in the tty home
     * style only ([TtyCommands]): in the gui style `top` is a plain word.
     */
    @Test
    fun theCommandsAndTheScreensAgree() {
        assertEquals(listOf("tty", "top", "decode"), CommandCatalog.HELP_SECTIONS["screens"])
        // shader draws over the screens and home but isn't a screen: it is in Look, with the theme, the font and the wallpaper.
        assertEquals(TtyScreens.names.toSet(), CommandCatalog.HELP_SECTIONS.getValue("screens").toSet() - setOf("tty"))
        assertTrue("shader" in CommandCatalog.HELP_SECTIONS.getValue("look"))
        assertEquals(TtyScreens.names.toSet(), TtyCommands.SCREENS)
        val commands = CommandCatalog.COMMANDS.map { it.name }.toSet()
        assertTrue("tty" in commands)
        assertFalse("screen" in commands)
        // Each waits for Enter: typing `to` on the way to an app never opens one, and a script can't.
        for (name in TtyScreens.names) {
            assertTrue(name, name in commands)
            assertTrue(name, name in CommandCatalog.SENSITIVE)
        }
        // The tty command's help names every screen.
        val help = CommandCatalog.COMMANDS.first { it.name == "tty" }.help
        for (name in TtyScreens.names) assertTrue(name, name in help)
        for (name in TtyScreens.names) assertEquals(name, TtyScreens.named(name)?.name)
        assertNull(TtyScreens.named("ls"))
    }

    /** Every screen runs at a tiny, a phone and a huge size without failing, and keeps to its grid. */
    @Test
    fun everyScreenRunsAtEverySize() {
        for (name in TtyScreens.names) for ((cols, rows) in listOf(1 to 1, 20 to 10, 45 to 38, 200 to 60)) {
            val (grid, _) = runFor(TtyScreens.named(name)!!, env(cols, rows), 10_000)
            assertWhole("$name at $cols×$rows", grid)
        }
    }

    @Test
    fun aScreenGoesOnAfterAResize() {
        for (name in TtyScreens.names) {
            val screen = TtyScreens.named(name)!!
            val (grid, _) = runFor(screen, env(40, 20), 500)
            grid.resize(30, 50)
            screen.resize(30, 50)
            repeat(30) { screen.frame(grid, 500L + it * 33, 33) }
            assertWhole("$name after a resize", grid)
        }
    }

    // The clock the empty log shows ([BigClock]).

    @Test
    fun clockShowsTheTimeInBigDigitsAndTheDateUnder() {
        val rows = clock(40, 12, noonDay).dump().lines().map { it.trimEnd() }
        // 12:34, each pixel two cells wide, centered as drawn:
        // the 1 draws only its last column, so 5 cells are free on each side.
        assertEquals("", rows[0])
        assertEquals("", rows[1])
        assertEquals("     ██  ██████      ██████  ██  ██", rows[2])
        assertEquals("     ██      ██  ██      ██  ██  ██", rows[3])
        assertEquals("     ██  ██████      ██████  ██████", rows[4])
        assertEquals("     ██  ██      ██      ██      ██", rows[5])
        assertEquals("     ██  ██████      ██████      ██", rows[6])
        assertEquals("", rows[7])
        assertEquals("Saturday 21 November 2026", rows[8].trim())
    }

    @Test
    fun clockIn12HourTimeHasAmOrPm() {
        val oneFive = ZonedDateTime.of(2026, 11, 21, 13, 5, 0, 0, ZoneOffset.UTC)
        val rows = clock(40, 12, oneFive, clock24 = false).dump().lines().map { it.trimEnd() }
        assertTrue(rows[2], rows[2].endsWith("PM"))
        // 1:05 is centered as drawn, 9 cells free on each side, and PM hangs a cell after it.
        assertEquals(rows[2], 9, rows[2].indexOf('█'))
        assertEquals(rows[2], 30, rows[2].lastIndexOf('█'))
        assertEquals(rows[2], 32, rows[2].indexOf("PM"))
        assertEquals("Saturday 21 November 2026", rows[8].trim())
    }

    /** The digits have as many free cells on their left as on their right (one more on one side when the rest is odd), whatever the hour's width. */
    @Test
    fun clockIsCenteredAsDrawnForOneAndTwoDigitHours() {
        fun at(hour: Int, minute: Int) = ZonedDateTime.of(2026, 11, 21, hour, minute, 0, 0, ZoneOffset.UTC)
        // 6:25 PM, 10:47 PM, 12:05 AM and 1:05 PM in 12-hour time; 09:41, 12:34 and 21:00 in 24-hour time.
        val times = listOf(at(18, 25) to false, at(22, 47) to false, at(0, 5) to false, at(13, 5) to false) +
                listOf(at(9, 41) to true, at(12, 34) to true, at(21, 0) to true)
        // At 60 columns each pixel is still two cells wide.
        for (cols in listOf(40, 60)) for ((time, clock24) in times) {
            val rows = clock(cols, 12, time, clock24).dump().lines()
            val blocks = rows.flatMap { row -> row.indices.filter { row[it] == '█' } }
            val left = blocks.min()
            val right = cols - 1 - blocks.max()
            assertTrue("$cols columns, ${rows.first { '█' in it }}: $left free on the left, $right on the right", left - right in -1..1)
        }
        // 6:25 PM, as in the picture of the bug: the 6 starts 7 cells in, and PM hangs a cell after the 5.
        val top = clock(40, 12, at(18, 25), clock24 = false).dump().lines()[2]
        assertEquals(top, 7, top.indexOf('█'))
        assertEquals(top, 32, top.lastIndexOf('█'))
        assertEquals(top, 34, top.indexOf("PM"))
    }

    @Test
    fun aStillFrameShowsSomething() {
        val screen = TtyScreens.named("decode")!!
        val grid = CellBuffer(40, 20)
        screen.start(env(40, 20))
        screen.still(grid)
        assertTrue(grid.dump().isNotBlank())
    }
}
