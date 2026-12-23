// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home's first start: the tour opens, and no plugin is installed. */
@RunWith(AndroidJUnit4::class)
class FirstStartTest {
    @get:Rule(order = 0)
    val logKept = LogKept()

    @get:Rule(order = 1)
    val vms = TestViewModels()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val repo = ScriptRepository.get(app)

    /** Where home notes that its first start's tour was shown, and whether it was set before the test. */
    private val launcher = Stores.LAUNCHER.open(app)
    private val toured = launcher.contains("intro_shown")
    private val touredValue = launcher.getBoolean("intro_shown", false)

    @After
    fun tearDown() = launcher.edit().apply {
        if (toured) putBoolean("intro_shown", touredValue) else remove("intro_shown")
    }.apply()

    @Test
    fun itOpensTheTourAndInstallsNoPlugin() {
        val before = repo.all().map { it.name }
        launcher.edit().remove("intro_shown").commit()
        LogRepository.get(app).clearAll()
        val vm = vms.terminal(app, firstStart = true)
        waitUntil("the tour") { vm.screen.value == Screen.ONBOARDING }
        stays("no plugin installed") { repo.all().map { it.name } == before }
    }
}
