// LAST_UPDATED: [2026-12-22 Tue 13:52]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Intent
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.status.Status
import org.junit.Assert.assertEquals
import org.junit.Test

/** Taps on the header that run something: once in 2 seconds each, and none holds back another. */
class HeaderActionsTest {
    private val ran = mutableListOf<String>()
    private var clock = 10_000L

    private val host = object : HeaderActions.Host {
        override fun startActivity(intent: Intent) = Unit
        override fun tryStartActivity(intent: Intent) = true
        override fun openScreen(screen: Screen) = Unit
        override fun openWindow(window: GuiWindow) = Unit
        override fun runCommand(cmd: String) {
            ran += cmd
        }

        override fun runTyped(cmd: String) {
            ran += "typed $cmd"
        }

        override fun runScriptNamed(name: String) {
            ran += "plugin $name"
        }

        override fun expandNotifications() = Unit
        override fun logInfo(text: String, ctx: LogContext) = Unit
        override val status: Status get() = error("not read by a tap")
        override val profiles: List<Profile> get() = emptyList()
    }

    private val header = HeaderActions(TapGate(2_000, later = { _, _ -> }) { clock }, host)

    /** Two modules with a command of their own (`header.battery.tap`, `header.time.tap`): each has its own window. */
    @Test
    fun oneModulesCommandDoesntHoldBackAnothers() {
        header.onCommandTap("torch")
        header.onCommandTap("timer 5m")
        header.onCommandTap("torch")
        assertEquals(listOf("typed torch", "typed timer 5m"), ran)
        clock += 2_000
        header.onCommandTap("torch")
        assertEquals(listOf("typed torch", "typed timer 5m", "typed torch"), ran)
    }

    @Test
    fun aQuickSecondTapRunsNothing() {
        header.onHeaderTap(HeaderTarget.UNLOCKS)
        header.onHeaderTap(HeaderTarget.UNLOCKS)
        header.onHeaderTap(HeaderTarget.TODO)
        header.onPinTap("rain")
        header.onPinTap("rain")
        header.onPinTap("sun")
        assertEquals(listOf("unlocks 7", "todo", "plugin rain", "plugin sun"), ran)
    }
}
