// LAST_UPDATED: [2026-12-25 Fri 00:53]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.notifications.NotifPrefs
import com.mtwabpin.kolahal.terminal.Suggestion
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Mute an app for a while: `mute <app> <time>` and `unmute`, what is kept, and `notifs mute` as before while it is off. */
@RunWith(AndroidJUnit4::class)
class MuteForTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val access = NotificationAccess()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val prefs = NotifPrefs.get(app)
    private val stored = Stores.NOTIF_PREFS.open(app)
    private val commands = CommandRunner(app)
    private val mutedBefore = prefs.muted.value

    @Before
    fun setUp() {
        access.set(true)
        val apps = AppRepository.get(app)
        waitUntil("the app list") { apps.apps.value.any { it.pkg == SETTINGS } }
        prefs.unmute(SETTINGS)
    }

    @After
    fun tearDown() = if (SETTINGS in mutedBefore) prefs.mute(SETTINGS) else prefs.unmute(SETTINGS)

    private fun turnOn() {
        config.set(Keys.LAB_ON, "on")
        config.set(Lab.Feature.MUTE_FOR.switch!!.key, "on")
    }

    private fun kept(): Set<String> = stored.getStringSet("muted_until", null).orEmpty().filterTo(HashSet()) { SETTINGS in it }

    @Test
    fun anAppIsMutedForAnHour() {
        turnOn()
        val from = System.currentTimeMillis()
        val said = commands.run("mute settings 1h").single()
        assertTrue(said, Regex("Muted Settings until .*\nIts notifications won't appear in the log until then").matches(said))
        val until = prefs.mutedUntil().getValue(SETTINGS)
        assertTrue(until - from in 3_600_000L..3_660_000L)
        assertTrue(prefs.isMuted(SETTINGS))
        assertFalse(prefs.shouldLog(SETTINGS))
        // Over a restart: it is in the file, and the time alone ends it.
        assertEquals(setOf("$until $SETTINGS"), kept())
        assertTrue(SETTINGS in prefs.mutedUntil(until - 1))
        assertFalse(SETTINGS in prefs.mutedUntil(until))

        // The lists say until when; a tap offers the line that ends it.
        for (list in listOf("mute", "notifs muted")) {
            val line = commands.lines(list).single { it.text == "Settings" }
            assertTrue(line.ctx.values[LogContext.DESC].orEmpty().startsWith("until "))
            assertEquals("notifs unmute $SETTINGS", line.ctx.command)
        }
        assertEquals("Unmuted Settings\nIts notifications will appear in the log", commands.run("unmute settings").single())
        assertFalse(prefs.isMuted(SETTINGS))
        assertEquals(emptySet<String>(), kept())
    }

    @Test
    fun aMuteForGoodAndOneForAWhileReplaceEachOther() {
        turnOn()
        assertEquals("Muted Settings\nIts notifications won't appear in the log", commands.run("mute settings").single())
        assertTrue(SETTINGS in prefs.muted.value)
        commands.run("notifs mute settings tomorrow")
        assertFalse(SETTINGS in prefs.muted.value)
        assertTrue(SETTINGS in prefs.mutedUntil())
        commands.run("mute settings")
        assertTrue(SETTINGS in prefs.muted.value)
        assertEquals(emptySet<String>(), kept())
        // One that has ended is no mute.
        prefs.muteUntil(SETTINGS, System.currentTimeMillis() - 1)
        assertTrue(prefs.shouldLog(SETTINGS) || !prefs.logToTerminal)
    }

    private fun rows(text: String) =
        vms.terminal(app).suggestions(text).filterIsInstance<Suggestion.Completion>().map { it.replacement.trim() }

    @Test
    fun theSuggestionsOfferTheAppsAndTheTimes() {
        turnOn()
        assertTrue("mute" in rows("mut"))
        assertTrue("mute Settings" in rows("mute sett"))
        assertEquals(listOf("30m", "1h", "2h", "8h", "tomorrow").map { "mute settings $it" }, rows("mute settings ").take(5))
        assertEquals("mute settings tomorrow", rows("mute settings to").first())
        assertFalse("unmute Settings" in rows("unmute "))
        commands.run("mute settings 1h")
        assertTrue("unmute Settings" in rows("unmute "))
    }

    /** Off, the words are no commands, a time is a part of the app's name, and nothing new is kept. */
    @Test
    fun withTheSwitchOffMutingIsAsBefore() {
        config.set(Lab.Feature.MUTE_FOR.switch!!.key, "on")
        assertFalse("mute" in rows("mut"))
        assertEquals("No app matches 'settings 1h'", commands.run("notifs mute settings 1h").single())
        assertEquals("Muted Settings\nIts notifications won't appear in the log", commands.run("notifs mute settings").single())
        assertEquals(emptySet<String>(), kept())
        assertTrue(commands.lines("notifs muted").single { it.text == "Settings" }.ctx.values[LogContext.DESC] == null)

        // One left from when it was on doesn't count while it is off.
        prefs.muteUntil(SETTINGS, System.currentTimeMillis() + 60_000)
        assertFalse(prefs.isMuted(SETTINGS))
        turnOn()
        assertTrue(prefs.isMuted(SETTINGS))
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
    }
}
