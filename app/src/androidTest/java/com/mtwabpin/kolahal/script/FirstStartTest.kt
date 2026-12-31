// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home's first start: the tour opens, no plugin is installed, and the clock has the phone's 12 or 24 hours. */
@RunWith(AndroidJUnit4::class)
class FirstStartTest {
    @get:Rule(order = 0)
    val logKept = LogKept()

    @get:Rule(order = 1)
    val vms = TestViewModels()

    @get:Rule(order = 2)
    val configReset = ConfigReset()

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

    /** A phone set to 24 hours has the 24-hour clock from the start, and one set to 12 hours the other. A later start changes nothing. */
    @Test
    fun theClockStartsAsThePhones() {
        val was = shell("settings get system time_12_24").trim()
        val config = Config.get(app)
        try {
            for ((hours, on) in listOf("24" to true, "12" to false)) {
                shell("settings put system time_12_24 $hours")
                config.reset(Keys.CLOCK_24H)
                launcher.edit().remove("intro_shown").commit()
                LogRepository.get(app).clearAll()
                val vm = vms.terminal(app, firstStart = true)
                waitUntil("the tour, on $hours hours") { vm.screen.value == Screen.ONBOARDING }
                assertEquals("$hours hours", on, config[Keys.CLOCK_24H])
            }
            shell("settings put system time_12_24 24")
            vms.terminal(app)
            stays("the clock as it was set") { !config[Keys.CLOCK_24H] }
        } finally {
            if (was == "null" || was.isEmpty()) shell("settings delete system time_12_24")
            else shell("settings put system time_12_24 $was")
        }
    }
}
