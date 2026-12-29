// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Application
import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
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

/** Muting an app for a while: `mute <app> <time>` and `unmute`, and what is kept. */
@RunWith(AndroidJUnit4::class)
class MuteForTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val access = NotificationAccess()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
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

    private fun kept(): Set<String> = stored.getStringSet("muted_until", null).orEmpty().filterTo(HashSet()) { SETTINGS in it }

    @Test
    fun anAppIsMutedForAnHour() {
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

    /** Runs [block] with an app that only a private space has, which is locked when [locked]; then the real list is loaded again. */
    private fun withPrivateApp(locked: Boolean, block: () -> Unit) {
        val apps = AppRepository.get(app)
        val settings = apps.apps.value.first { it.pkg == SETTINGS }
        val space = Profile(settings.profile.user, SPACE, ProfileKind.PRIVATE, quiet = locked)
        val own = settings.copy(label = "Zzdiary", originalLabel = "Zzdiary", component = ComponentName(PRIVATE, "$PRIVATE.Main"), profile = space)
        try {
            apps.standInForTests(apps.apps.value + own, apps.profiles.value + space)
            block()
        } finally {
            apps.standInForTests(null)
            waitUntil("the real list") { apps.profiles.value.none { it.serial == SPACE } }
        }
    }

    /** An app that only the private space has isn't named while the space is locked; unlocked, its lines are marked with it. */
    @Test
    fun aPrivateAppIsNamedOnlyWhileItsSpaceIsUnlocked() {
        try {
            prefs.mute(PRIVATE)
            withPrivateApp(locked = true) {
                for (list in listOf("mute", "notifs muted")) {
                    val lines = commands.lines(list)
                    assertTrue(lines.toString(), lines.isNotEmpty())
                    assertTrue(lines.toString(), lines.none { PRIVATE in it.text || PRIVATE in it.ctx.command.orEmpty() || "Zzdiary" in it.text })
                }
            }
            withPrivateApp(locked = false) {
                val line = commands.lines("mute").single { it.text == "Zzdiary" }
                assertEquals("$SPACE", line.ctx.values[LogContext.USER])
                val unmuted = commands.lines("notifs unmute $PRIVATE").single()
                assertEquals("Unmuted Zzdiary\nIts notifications will appear in the log", unmuted.text)
                assertEquals("$SPACE", unmuted.ctx.values[LogContext.USER])
            }
            assertFalse(prefs.isMuted(PRIVATE))
        } finally {
            prefs.unmute(PRIVATE)
        }
    }

    private fun rows(text: String) =
        vms.terminal(app).suggestions(text).filterIsInstance<Suggestion.Completion>().map { it.replacement.trim() }

    @Test
    fun theSuggestionsOfferTheAppsAndTheTimes() {
        assertTrue("mute" in rows("mut"))
        assertTrue("mute Settings" in rows("mute sett"))
        assertEquals(listOf("30m", "1h", "2h", "8h", "tomorrow").map { "mute settings $it" }, rows("mute settings ").take(5))
        assertEquals("mute settings tomorrow", rows("mute settings to").first())
        assertFalse("unmute Settings" in rows("unmute "))
        commands.run("mute settings 1h")
        assertTrue("unmute Settings" in rows("unmute "))
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
        const val PRIVATE = "com.example.kolahal.diary"
        const val SPACE = 4243L
    }
}
