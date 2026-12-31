// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ScreenSession
import com.mtwabpin.kolahal.terminal.ScreenSaver.Next
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the idle screensaver opens: after `screen.saver-after` quiet minutes, with home idle and the phone willing. */
class ScreenSaverTest {
    private val minute = 60_000L
    private val idle = ScreenSaver.Home(inFront = true, logPage = true)
    private val willing = ScreenSaver.Phone(screenOn = true, batterySaver = false, animationsOff = false)

    private fun next(
        saver: String = "decode",
        after: Int = 5,
        quietSince: Long = 1_000L,
        now: Long,
        home: ScreenSaver.Home = idle,
        phone: ScreenSaver.Phone = willing,
    ) = ScreenSaver.next(saver, after, quietSince, now, home, phone)

    @Test
    fun itWaitsThenOpens() {
        assertEquals(Next.Wait(5 * minute), next(now = 1_000L))
        assertEquals(Next.Wait(minute), next(now = 1_000L + 4 * minute))
        assertEquals(Next.Open("decode"), next(now = 1_000L + 5 * minute))
        assertEquals(Next.Open("decode"), next(after = 1, now = 1_000L + minute))
    }

    /** A touch moves the start of the quiet: the wait is from the last touch. */
    @Test
    fun aTouchStartsTheWaitAgain() {
        val touched = 1_000L + 3 * minute
        assertEquals(Next.Wait(5 * minute), next(quietSince = touched, now = touched))
        assertEquals(Next.Wait(2 * minute), next(quietSince = touched, now = touched + 3 * minute))
    }

    @Test
    fun offNeverOpens() {
        assertEquals(Next.Never, next(saver = "off", now = 99 * minute))
    }

    /** Not over another app, the widgets page, a sheet, the keyboard, typed text or another screen. */
    @Test
    fun onlyOverAnIdleHome() {
        val late = 99 * minute
        for (busy in listOf(
            idle.copy(inFront = false),
            idle.copy(logPage = false),
            idle.copy(sheetOpen = true),
            idle.copy(typing = true),
            idle.copy(screenOpen = true),
        )) {
            assertFalse(busy.toString(), busy.ready)
            assertEquals(busy.toString(), Next.Never, next(now = late, home = busy))
        }
        assertTrue(idle.ready)
    }

    /** Never with the screen off, in battery saver, or with "Remove animations" on: nothing opens, and it asks again later. */
    @Test
    fun thePhoneCanSayNo() {
        val late = 99 * minute
        for (no in listOf(
            willing.copy(screenOn = false),
            willing.copy(batterySaver = true),
            willing.copy(animationsOff = true),
        )) {
            assertFalse(no.toString(), no.allows)
            assertEquals(no.toString(), Next.Wait(minute), next(now = late, phone = no))
        }
        // Before the time is up, it only waits, whatever the phone says.
        assertEquals(Next.Wait(5 * minute), next(now = 1_000L, phone = willing.copy(batterySaver = true)))
    }

    /** The setting's least, 0, is half a minute: 30 seconds. */
    @Test
    fun theLeastIsHalfAMinute() {
        assertEquals(30_000L, ScreenSaver.waitMs(0))
        assertEquals(60_000L, ScreenSaver.waitMs(1))
        assertEquals(Next.Wait(20_000L), ScreenSaver.next("decode", 0, 0L, 10_000L, idle, willing))
        assertEquals(Next.Open("decode"), ScreenSaver.next("decode", 0, 0L, 30_000L, idle, willing))
        assertEquals(0, com.mtwabpin.kolahal.data.Keys.SCREEN_SAVER_AFTER.range.first)
    }

    /** A test's short minute scales every wait. */
    @Test
    fun aShortMinute() {
        val n = ScreenSaver.next("decode", 2, 0L, 100L, idle, willing, minuteMs = 300L)
        assertEquals(Next.Wait(500L), n)
        assertEquals(Next.Open("decode"), ScreenSaver.next("decode", 2, 0L, 600L, idle, willing, minuteMs = 300L))
        assertEquals(Next.Wait(300L), ScreenSaver.next("decode", 2, 0L, 600L, idle, willing.copy(animationsOff = true), minuteMs = 300L))
    }

    /** A plugin was run and nothing was touched since: it isn't run again. A touch makes home ready again. */
    @Test
    fun aPluginIsRunOnce() {
        val tried = idle.copy(tried = true)
        assertTrue(tried.idle)
        assertFalse(tried.ready)
        assertEquals(Next.Never, next(saver = "tty-matrix", now = 99 * minute, home = tried))
        assertEquals(Next.Open("tty-matrix"), next(saver = "tty-matrix", now = 99 * minute))
    }

    /** The setting's own values are off and decode; each says what it is. */
    @Test
    fun theSettingsMatch() {
        assertEquals(listOf(ScreenSaver.OFF, ScreenSaver.DECODE), Keys.SCREEN_SAVER.choices)
        assertEquals(ScreenSaver.OFF, Keys.SCREEN_SAVER.default)
        assertTrue(ScreenSaver.DECODE in TtyScreens.names)
        for (value in Keys.SCREEN_SAVER.choices) {
            val note = Keys.SCREEN_SAVER.notes[value]
            assertTrue("$value has no note", !note.isNullOrBlank())
            assertTrue("$value: '$note' is long", note!!.length <= 70)
            assertFalse("$value: '$note' ends with a full stop", note.endsWith("."))
        }
        assertEquals(5, Keys.SCREEN_SAVER_AFTER.default)
        assertEquals(0..60, Keys.SCREEN_SAVER_AFTER.range)
        for (key in listOf(Keys.SCREEN_SAVER, Keys.SCREEN_SAVER_AFTER)) {
            assertEquals(key, Keys.byName(key.key))
            assertFalse(key.key, key in Keys.CONFIG_ONLY)
        }
    }

    /** A plugin's name is a value too, installed or not. What can't be a plugin's name isn't, nor is top. */
    @Test
    fun aPluginsNameIsAValue() {
        assertEquals("tty-matrix", Keys.SCREEN_SAVER.parse("tty-matrix"))
        assertEquals("tty-matrix", Keys.SCREEN_SAVER.parse("TTY-Matrix"))
        for (no in listOf("top", "two words", "", "ä")) assertNull(no, Keys.SCREEN_SAVER.parse(no))
    }

    private fun plugin(
        name: String,
        header: String = "-- @uses tty",
        enabled: Boolean = true,
        allowed: Boolean = true,
        status: String? = null,
    ) = Script(
        1, name, ScriptLang.LUA, "$header\ntty.screen{}\n", 0, enabled, notify = false, lastRun = null, lastStatus = status,
        access = if (allowed) mapOf("tty" to true) else emptyMap(),
    )

    /**
     * Both styles offer off and decode, which scrambles home's own log in the gui style. The tty style has the
     * installed screen plugins that are on as well, and the one that is set, whatever became of it.
     */
    @Test
    fun theChoicesFollowTheHomeStyle() {
        val scripts = listOf(plugin("dots"), plugin("still", enabled = false), plugin("weather", "-- @command"), plugin("top"), plugin("off"))
        assertEquals(listOf("off", "decode", "dots"), ScreenSaver.choices(tty = true, scripts))
        assertEquals(listOf("off", "decode"), ScreenSaver.choices(tty = false, scripts))
        assertEquals(listOf("off", "decode", "dots"), ScreenSaver.choices(tty = true, scripts, saver = "dots"))
        assertEquals(listOf("off", "decode", "dots", "tty-matrix"), ScreenSaver.choices(tty = true, scripts, saver = "tty-matrix"))
        assertEquals(listOf("off", "decode"), ScreenSaver.choices(tty = false, scripts, saver = "dots"))
        for (saver in listOf("off", "decode", "dots")) assertEquals(saver, ScreenSaver.inEffect(saver, tty = true))
        assertEquals("decode", ScreenSaver.inEffect("decode", tty = false))
        assertEquals("off", ScreenSaver.inEffect("dots", tty = false))
        assertNull(ScreenSaver.note("decode", tty = false))
        assertNull(ScreenSaver.note("off", tty = false))
        assertNull(ScreenSaver.note("dots", tty = true))
        assertEquals("off in the GUI style, which has decode only; dots runs with home.style tty", ScreenSaver.note("dots", tty = false))
    }

    /** Why a plugin doesn't run, with the command that helps. */
    @Test
    fun aPluginThatCantRunSaysWhy() {
        fun problem(vararg scripts: Script) = ScreenSaver.problem("tty-matrix", scripts.toList(), "1.25.0")
        assertNull(problem(plugin("tty-matrix")))
        assertEquals("tty-matrix isn't installed\n'plugin get tty-matrix' installs it", problem()?.text)
        assertEquals("plugin get tty-matrix", problem()?.command)
        assertEquals("plugin on tty-matrix", problem(plugin("tty-matrix", enabled = false))?.command)
        assertEquals("plugin allow tty-matrix tty", problem(plugin("tty-matrix", allowed = false))?.command)
        assertEquals("tty-matrix has no screen of its own", problem(plugin("tty-matrix", "-- @command"))?.text)
        assertEquals(
            "tty-matrix needs Kolahal 1.26.0 or newer",
            problem(plugin("tty-matrix", "-- @requires 1.26.0\n-- @uses tty"))?.text,
        )
        for (own in listOf("off", "decode")) assertNull(ScreenSaver.problem(own, emptyList(), "1.25.0"))
    }

    /** Its last run counts for what Settings and config say, but not for whether home tries it. */
    @Test
    fun aFailedRunIsSaid() {
        fun said(status: String?) = ScreenSaver.problemOrLastRun("dots", listOf(plugin("dots", status = status)), "1.25.0")?.text
        assertNull(said(null))
        assertNull(said("ok in 12ms"))
        assertEquals("dots ended with an error\n'dots' runs it and says more", said("error: x"))
        assertEquals("dots opened no screen\n'dots' runs it and says more", said(ScreenSession.NO_SCREEN))
        assertNull(ScreenSaver.problem("dots", listOf(plugin("dots", status = "error: x")), "1.25.0"))
    }

    /** The three screens that are plugins now, once: a plugin of yours by such a name, set later, stays. */
    @Test
    fun aSavedScreenIsThePluginItIsNow() {
        val saver = Keys.SCREEN_SAVER.key
        for ((old, now) in listOf("matrix" to "tty-matrix", "clock" to "tty-clock", "pipes" to "tty-pipes")) {
            val moved = Keys.migrate(mapOf(saver to old))
            assertEquals(mapOf(saver to now), moved)
            assertEquals(moved, Keys.migrate(moved))
            assertEquals(now, Keys.SCREEN_SAVER.parse(now))
            val own = mapOf(saver to old, Keys.SAVER_IS_PLUGIN to "on")
            assertEquals(own, Keys.migrate(own))
            assertEquals(mapOf(saver to old), Keys.migrate(mapOf(saver to old), saversArePlugins = true))
        }
        for (same in listOf("off", "decode", "dots")) assertEquals(mapOf(saver to same), Keys.migrate(mapOf(saver to same)))
    }
}
