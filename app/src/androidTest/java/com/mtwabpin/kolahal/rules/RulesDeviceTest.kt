// REVIEWED: no
package com.mtwabpin.kolahal.rules

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.ReminderReceiver
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.script.TriggerDispatcher
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The rules of `when`, from an event to what the log shows, with a window of Kolahal and without; and the command itself. */
@RunWith(AndroidJUnit4::class)
class RulesDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val logs = LogRepository.get(context)
    private val rules = RuleStore.get(context)
    private val reminders = ReminderStore.get(context)
    private val events = TriggerDispatcher.get(context)
    private val mark = "rule" + System.nanoTime() % 100_000_000

    /** The rules from before the test: they are put back as they were. */
    private var before = emptyList<Rule>()

    /** The Undo bars the command offered. */
    private val offered = mutableListOf<Pair<String, () -> Unit>>()
    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun offerUndo(text: String, undo: () -> Unit) {
            offered += text to undo
        }
    })

    @get:org.junit.Rule
    val logLines = LogLinesSince()

    @Before
    fun start() {
        before = rules.all()
        before.forEach { rules.delete(it.id) }
    }

    @After
    fun tearDown() {
        rules.all().forEach { rules.delete(it.id) }
        before.forEach(rules::add)
        reminders.all().filter { mark in it.text }.forEach {
            ReminderScheduler.cancel(context, it.id)
            reminders.remove(it.id)
        }
        reminders.past().filter { mark in it.text }.forEach { reminders.removePast(it.id) }
    }

    private fun rule(run: String, on: RuleEvent = RuleEvent(RuleKind.VPN_ON)): Rule = rules.add(Rule(on = on, run = run))!!

    /** An event as Android's comes in; nothing on the phone changes. */
    private fun vpn(on: Boolean = true) = events.fire("vpn", mapOf("on" to on))

    private fun lines(what: String): List<LogEntry> = logs.recent(200).filter { what in it.text }

    private fun window() = instrumentation.let { i ->
        var there = false
        i.runOnMainSync { there = SharedTerminal.current != null }
        there
    }

    /** What a rule with `echo` logs: its line, and the output as that line's. */
    private fun assertRan(happened: String, run: String, output: String) {
        waitUntil("the output of $run") { lines(output).any { it.kind == LogKind.OUTPUT } }
        val line = lines("Rule: $run").single()
        assertEquals("$happened\nRule: $run", line.text)
        assertEquals(LogKind.INFO, line.kind)
        val out = lines(output).single { it.kind == LogKind.OUTPUT }
        assertEquals(line.id.toString(), out.ctx.values[LogContext.FROM])
        assertTrue("it is no typed line", lines(run).none { it.kind == LogKind.COMMAND })
    }

    @Test
    fun anEventRunsARuleWithNoWindow() {
        waitUntil("no window is left from another test") { !window() }
        val r = rule("echo ${mark}a && echo ${mark}b")
        vpn(on = false)
        vpn()
        waitUntil("the second command") { lines("${mark}b").any { it.kind == LogKind.OUTPUT } }
        assertRan("VPN went on", r.run, "${mark}a")
        assertNotNull("when it ran", rules.byId(r.id)?.ranAt)
    }

    @Test
    fun anEventRunsARuleWhileHomeShows() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitUntil("home") { window() }
            val r = rule("echo ${mark}home")
            vpn()
            assertRan("VPN went on", r.run, "${mark}home")
        }
    }

    /** What needs a page says so, and ends the line. */
    @Test
    fun withNoWindowAPageCannotOpen() {
        waitUntil("no window is left from another test") { !window() }
        rule("gui todo && echo ${mark}after")
        vpn()
        waitUntil("it says so") { lines("Open Kolahal to").any { it.kind == LogKind.ERROR } }
        stays("the rest didn't run") { lines("${mark}after").none { it.kind == LogKind.OUTPUT } }
    }

    @Test
    fun aRuleRunsAtMostOnceInThirtySeconds() {
        val r = rule("echo ${mark}once")
        vpn()
        vpn()
        assertRan("VPN went on", r.run, "${mark}once")
        vpn()
        stays("only one run") { lines("Rule: ${r.run}").size == 1 }
        // Yours runs whenever you say so, also while it is off.
        rules.setEnabled(r.id, false)
        events.runNow(rules.byId(r.id)!!)
        waitUntil("run now") { lines("Rule: ${r.run}").any { it.text.startsWith("Rule run now\n") } }
    }

    /** The app changes a notification that shows already: the rule runs when the words come, and once. */
    @Test
    fun wordsThatComeWithAQuietChangeRunARule() {
        val r = rule("echo ${mark}here", RuleEvent(RuleKind.NOTIFICATION, RuleApp("com.example.rides", "Rides"), "arriving"))
        fun told(text: String) = mapOf("app" to "Rides", "pkg" to "com.example.rides", "title" to "Your ride", "text" to text, "time" to 0L)
        events.notificationChanged(told("Looking for a driver"), told("Your driver is on the way"))
        stays("not without the words") { lines("Rule: ${r.run}").isEmpty() }
        events.notificationChanged(told("Your driver is on the way"), told("Your driver is arriving"))
        assertRan("Notification from Rides", r.run, "${mark}here")
        events.notificationChanged(told("Your driver is arriving"), told("Still arriving"))
        stays("once") { lines("Rule: ${r.run}").size == 1 }
    }

    /** The two sides of one thing: the rule for what is true has the last word. */
    @Test
    fun ofTwoSidesTheTrueOneRunsLast() {
        val on = rule("echo ${mark}on")
        val off = rule("echo ${mark}off", RuleEvent(RuleKind.VPN_OFF))
        vpn(true)
        vpn(false)
        assertRan("VPN went off", off.run, "${mark}off")
        vpn(true)
        assertEquals("not yet", 1, lines("Rule: ${on.run}").size)
        waitUntil("when the 30 seconds are up", 45_000) { lines("Rule: ${on.run}").size == 2 }
    }

    @Test
    fun aRuleItCannotRunIsTurnedOff() {
        // Not through the command, which refuses it: as from a file, or by an alias that changed.
        val r = rule("echo ${mark}no && todo clear")
        vpn()
        waitUntil("it is off") { rules.byId(r.id)?.enabled == false }
        waitUntil("the log says why") { lines("Rule turned off: when vpn on").any { it.kind == LogKind.ERROR && "todo clear" in it.text } }
        assertTrue("nothing of it ran", lines("${mark}no").none { it.kind == LogKind.OUTPUT })
        assertNull(rules.byId(r.id)?.ranAt)
    }

    /** Android starts Kolahal for a reminder: the receiver waits until the rule has run. The reminder's text isn't in the rule's line. */
    @Test
    fun aReminderRunsARule() {
        val r = rule("echo ${mark}due", RuleEvent(RuleKind.REMINDER, words = "$mark tea"))
        val reminder = reminders.add(System.currentTimeMillis() - 1_000, "$mark tea")
        context.sendBroadcast(
            Intent(context, ReminderReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, reminder.id).setPackage(context.packageName)
        )
        assertRan("Reminder due", r.run, "${mark}due")
    }

    // ---- the command ----------------------------------------------------------------------------

    @Test
    fun theCommandAddsListsAndChangesThem() {
        assertEquals("No rules", commands.run("when").single().lineSequence().first())
        val added = commands.run("when Headset: echo hi && echo there")
        assertEquals("Added rule: a headset connects\n'gui when' shows your rules", added.first())
        assertEquals("all after the colon", "echo hi && echo there", rules.all().single().run)
        assertTrue(commands.run("when headset: echo hi && echo there").single().startsWith("You have this rule"))
        commands.run("when wifi: echo x | count")
        assertEquals("echo x | count", rules.all()[1].run)

        commands.run("when off 2")
        assertFalse(rules.all()[1].enabled)
        val listed = commands.run("when")
        assertEquals(" 1. A headset connects\n    echo hi && echo there", listed[0])
        assertEquals(" 2. The phone connects to Wi-Fi · off\n    echo x | count", listed[1])
        commands.run("when ON 2")
        assertTrue(rules.all()[1].enabled)

        commands.run("when rm 1 2")
        assertEquals(emptyList<Rule>(), rules.all())
        assertEquals("Deleted 2 rules", offered.single().first)
        offered.single().second()
        assertEquals(listOf("echo hi && echo there", "echo x | count"), rules.all().map { it.run })
    }

    @Test
    fun whatIsWrongIsSaidAndNothingIsAdded() {
        for ((line, said) in mapOf(
            "when headset" to "A rule needs a colon",
            "when headset: clear" to "A rule can't run 'clear'",
            "when headset: zqxwvk now" to "Command not found: zqxwvk",
            "when rm 7" to "No rule '7'",
            "when off" to "Usage: when off",
        )) assertTrue(line, commands.run(line).single().startsWith(said))
        assertEquals(emptyList<Rule>(), rules.all())
    }

    @Test
    fun runRunsOneNow() {
        val r = rule("echo ${mark}now", RuleEvent(RuleKind.HEADSET))
        commands.run("when run 1")
        assertRan("Rule run now", r.run, "${mark}now")
    }
}
