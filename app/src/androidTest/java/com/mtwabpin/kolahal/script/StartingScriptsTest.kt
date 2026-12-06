// LAST_UPDATED: [2026-12-05 Sat 18:53]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The library scripts a new install starts with: installed on the first start, and only then. */
@RunWith(AndroidJUnit4::class)
class StartingScriptsTest {
    @get:Rule(order = 0)
    val logKept = LogKept()

    @get:Rule(order = 1)
    val vms = TestViewModels()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val repo = ScriptRepository.get(app)
    private val library = ScriptLibrary(app)
    private val logs = LogRepository.get(app)
    private val name = "charge-reminder"

    /** Where home notes that its first start's tour was shown, and whether it was set before the test. */
    private val launcher = Stores.LAUNCHER.open(app)
    private val toured = launcher.contains("intro_shown")
    private val touredValue = launcher.getBoolean("intro_shown", false)

    /** Each test starts without the script, also when another test left one behind. */
    @Before
    fun setUp() = removeScript()

    @After
    fun tearDown() {
        removeScript()
        launcher.edit().apply {
            if (toured) putBoolean("intro_shown", touredValue) else remove("intro_shown")
        }.commit()
    }

    /** Deletes the script, with its schedule and the library's record of it. */
    private fun removeScript() {
        repo.byName(name)?.let { ScriptScheduler.cancel(app, it.id); repo.delete(it.id) }
        library.forget(name)
    }

    private fun entry() = library.entries.single { it.name == name }

    /**
     * The starting scripts are each the library's, switched on, with their text recorded and their notifications off:
     * nobody asked for them, though charge-reminder's header suggests them.
     */
    @Test
    fun itInstallsChargeReminderSwitchedOn() {
        assertEquals(listOf(name), library.installStartingScripts())
        val s = repo.byName(name)!!
        assertTrue(s.enabled)
        assertTrue(ScriptMeta.notifies(s.code))
        assertFalse(s.notify)
        assertEquals(library.code(entry()), s.code)
        assertEquals(library.code(entry()), library.recorded(name))
        assertEquals(ScriptLibrary.State.INSTALLED, library.state(entry(), repo.all()))
        // Nothing it may use was granted without asking: it declares nothing to grant.
        assertFalse(s.grants.allows(ScriptAccess.INTERNET))
        assertFalse(s.grants.allows(ScriptAccess.HEADER))
    }

    /** A second call installs nothing and changes nothing. */
    @Test
    fun aSecondCallInstallsNothing() {
        library.installStartingScripts()
        val first = repo.byName(name)!!
        assertEquals(emptyList<String>(), library.installStartingScripts())
        val now = repo.byName(name)!!
        assertEquals(first.id, now.id)
        assertEquals(first.changedAt, now.changedAt)
        assertEquals(first.access, now.access)
    }

    /** A script of that name that is already there stays as it is: its code, its switch, no library record. */
    @Test
    fun aScriptOfThatNameIsLeftAsItIs() {
        val own = repo.create(name, ScriptLang.LUA, "return 1", enabled = false)
        assertEquals(emptyList<String>(), library.installStartingScripts())
        val now = repo.byName(name)!!
        assertEquals(own.id, now.id)
        assertEquals("return 1", now.code)
        assertFalse(now.enabled)
        assertNull(library.recorded(name))
    }

    /** Home's first start (no tour shown, an empty log) ends with the script there, as the tour opens. */
    @Test
    fun aFirstStartInstallsIt() {
        launcher.edit().remove("intro_shown").commit()
        logs.clearAll()
        val vm = vms.terminal(app, firstStart = true)
        waitUntil("the tour") { vm.screen.value == Screen.ONBOARDING }
        waitUntil("$name installed, its text recorded") {
            library.recorded(name) != null && repo.byName(name) != null
        }
        assertTrue(repo.byName(name)!!.enabled)
        assertFalse(repo.byName(name)!!.notify)
    }

    /** A start that is not the first installs nothing. */
    @Test
    fun anotherStartInstallsNothing() {
        vms.terminal(app)
        stays("no $name") { repo.byName(name) == null }
    }
}
