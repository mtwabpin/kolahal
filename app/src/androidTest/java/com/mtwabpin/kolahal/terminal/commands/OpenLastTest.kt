// LAST_UPDATED: [2026-12-25 Fri 01:03]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Application
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.Suggestion
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Go back to the last app: `open -` opens the app opened before the last one, and is no command while it is off. */
@RunWith(AndroidJUnit4::class)
class OpenLastTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val apps = AppRepository.get(app)
    private val usage = Stores.APP_USAGE.open(app)
    private val before = usage.all.filterKeys { it.startsWith("launch:") }
    private val commands = CommandRunner(app)

    /** No app counts as opened, for the time of the test. */
    @Before
    fun setUp() {
        waitUntil("the app list") { apps.apps.value.any { it.pkg == SETTINGS } }
        usage.edit(commit = true) { before.keys.forEach(::remove) }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    @After
    fun tearDown() {
        shell("am force-stop $SETTINGS")
        usage.edit(commit = true) {
            usage.all.keys.filter { it.startsWith("launch:") }.forEach(::remove)
            before.forEach { (key, value) -> putString(key, value as String) }
        }
    }

    private fun turnOn() {
        config.set(Keys.LAB_ON, "on")
        config.set(Lab.Feature.OPEN_LAST.switch!!.key, "on")
    }

    private fun opened(key: String) {
        AppPrefs.get(app).recordLaunch(key)
        // The times must differ.
        Thread.sleep(5)
    }

    @Test
    fun itOpensTheAppBeforeTheLastOne() {
        turnOn()
        assertEquals(
            listOf("No app to go back to\n'open -' returns to the app you opened before the last one"),
            commands.run("open -"),
        )
        val personal = apps.apps.value.filter { it.profile.kind == ProfileKind.PERSONAL && !it.hidden }
        val settings = personal.first { it.pkg == SETTINGS }
        val other = personal.first { it.pkg != SETTINGS }
        opened(settings.key)
        opened(other.key)

        // The suggestion names it.
        val row = vms.terminal(app).suggestions("open -").filterIsInstance<Suggestion.App>().first()
        assertEquals(settings.key, row.app.key)
        assertEquals("open -", row.line)

        assertEquals(listOf("Launched ${settings.label}"), commands.run("open -"))
        // And back again.
        assertEquals(other.key, apps.previous()?.key)
    }

    @Test
    fun withTheSwitchOffItIsNoName() {
        assertEquals(listOf("Usage: open <app>[:shortcut] [-w|-p|-s]"), commands.run("open -"))
        assertTrue(vms.terminal(app).suggestions("open -").none { it is Suggestion.App && it.line == "open -" })
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
    }
}
