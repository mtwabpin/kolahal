// LAST_UPDATED: [2026-12-25 Fri 02:18]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.productivity.ReminderReceiver
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The events of [EventTable] on the phone, each by what really causes it: Android tells Kolahal, and a real run in the
 * `:script` process gets the event. `screen-off` isn't here, as the lock screen would stay for the tests after it.
 *
 * Each plugin adds a word for each of its runs to its store ([ran]).
 */
@RunWith(AndroidJUnit4::class)
class PluginEventsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val pkg = context.packageName
    private val scripts = ScriptRepository.get(context)
    private val todos = TodoStore.get(context)
    private val reminders = ReminderStore.get(context)
    private val events = TriggerDispatcher.get(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val mark = "pe" + System.nanoTime() % 100_000_000

    /** What the test changed on the phone, to put back. */
    private val undo = mutableListOf<() -> Unit>()

    private fun after(block: () -> Unit) {
        undo.add(block)
    }

    @Before
    fun start() {
        removeScripts()
        // Home does it when it is idle; a second call does nothing.
        instrumentation.runOnMainSync { events.start() }
        waitUntil("nothing is listened for at the start: ${events.followed}") { events.followed.isEmpty() }
    }

    @After
    fun tearDown() {
        removeScripts()
        undo.asReversed().forEach { runCatching(it) }
        todos.all().filter { mark in it.text }.forEach { todos.remove(it.id) }
        reminders.all().filter { mark in it.text }.forEach {
            ReminderScheduler.cancel(context, it.id)
            reminders.remove(it.id)
        }
        reminders.past().filter { mark in it.text }.forEach { reminders.removePast(it.id) }
    }

    private fun removeScripts() = scripts.all().filter { it.name.startsWith(SCRIPTS) }.forEach {
        ScriptScheduler.cancel(context, it.id)
        scripts.delete(it.id)
    }

    /** A plugin on [on], switched on with all it declares, that notes [what] of each event's run and then does [then]. */
    private fun plugin(on: String, what: String, uses: String = "", then: String = "", suffix: String = "a"): Script = scripts.create(
        SCRIPTS + suffix, ScriptLang.LUA,
        "-- @on $on\n" + (if (uses.isEmpty()) "" else "-- @uses $uses\n") +
            "if not event then return end\n" +
            "store.set('ran', (store.get('ran') or '') .. tostring($what) .. ' ')\n" + then,
    )

    private fun ran(s: Script): String = KvStore(context, ScriptRepository.scopeOf(s.id)).get("ran").orEmpty().trim()

    private fun waitRan(s: Script, what: String) {
        // The message says what it ran for at the end of the wait.
        if (!runCatching { waitUntil("ran", 30_000) { ran(s) == what } }.isSuccess) assertEquals("what ${s.name} ran for", what, ran(s))
    }

    private fun waitFollowed(vararg names: String) = waitUntil("listens for ${events.followed}") { events.followed == names.toSet() }

    @Test
    fun itListensOnlyWhileAPluginUsesIt() {
        val s = plugin("ringer, theme, unlock", "event.name")
        waitFollowed("ringer", "theme")
        scripts.setAccess(s.id, "theme", false)
        waitFollowed("ringer")
        scripts.setEnabled(s.id, false)
        waitFollowed()
        scripts.setEnabled(s.id, true)
        waitFollowed("ringer")
        val other = plugin("ringer, airplane", "event.name", suffix = "b")
        waitFollowed("ringer", "airplane")
        scripts.delete(s.id)
        stays("the other still uses it") { "ringer" in events.followed }
        scripts.delete(other.id)
        waitFollowed()
    }

    @Test
    fun theRingerChanges() {
        val was = audio.ringerMode
        after { audio.ringerMode = was }
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        val s = plugin("ringer", "event.mode")
        waitFollowed("ringer")
        stays("how it is already runs nothing") { ran(s).isEmpty() }
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        waitRan(s, "vibrate")
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        waitRan(s, "vibrate normal")
    }

    @Test
    fun doNotDisturbGoesOnAndOff() {
        dndOff()
        val s = plugin("do-not-disturb", "event.on")
        waitFollowed("do-not-disturb")
        shell("cmd notification set_dnd priority")
        waitRan(s, "true")
        shell("cmd notification set_dnd off")
        waitRan(s, "true false")
    }

    /** One that switches Do Not Disturb off again in its own run isn't run by that. Another plugin is. */
    @Test
    fun aPluginDoesNotRunItselfByWhatItSets() {
        shell("cmd notification allow_dnd $pkg")
        after { shell("cmd notification disallow_dnd $pkg") }
        dndOff()
        val sets = plugin("do-not-disturb", "event.on", uses = "dnd", then = "store.set('set', tostring(device.setDnd(event.on and 'off' or 'on')))")
        val hears = plugin("do-not-disturb", "event.on", suffix = "b")
        waitFollowed("do-not-disturb")
        shell("cmd notification set_dnd priority")
        waitRan(sets, "true")
        // Kolahal may not end what the shell began on every Android: then nothing changed, and there is no loop to see.
        waitUntil("it set it") { KvStore(context, ScriptRepository.scopeOf(sets.id)).get("set") != null }
        if (EventTable.dndOn(context) == false) waitRan(hears, "true false")
        Thread.sleep(3_000)
        assertEquals("true", ran(sets))
    }

    private fun dndOff() {
        shell("cmd notification set_dnd off")
        after { shell("cmd notification set_dnd off") }
        waitUntil("Do Not Disturb is off") { EventTable.dndOn(context) == false }
    }

    @Test
    fun theDarkThemeGoesOnAndOff() {
        val night = shell("cmd uimode night").substringAfter(':').trim()
        after { shell("cmd uimode night $night") }
        shell("cmd uimode night no")
        waitUntil("the light theme") { EventTable.dark(context.resources.configuration.uiMode) == false }
        val s = plugin("theme", "event.dark")
        waitFollowed("theme")
        shell("cmd uimode night yes")
        waitRan(s, "true")
    }

    @Test
    fun theBatteryGetsLowAndPowerSavingGoesOn() {
        after {
            shell("cmd power set-mode 0")
            shell("cmd battery reset")
        }
        shell("cmd battery unplug")
        shell("cmd battery set level 80")
        shell("cmd power set-mode 0")
        Thread.sleep(1_000)
        val battery = plugin("battery", "tostring(event.low) .. event.level")
        val saver = plugin("power-saver", "event.on", suffix = "b")
        waitFollowed("battery", "power-saver")
        shell("cmd power set-mode 1")
        waitRan(saver, "true")
        shell("cmd battery set level 5")
        waitRan(battery, "true5")
        shell("cmd battery set level 80")
        waitRan(battery, "true5 false80")
    }

    @Test
    fun airplaneModeGoesOn() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 30)
        after { shell("cmd connectivity airplane-mode disable") }
        val s = plugin("airplane", "event.on")
        waitFollowed("airplane")
        shell("cmd connectivity airplane-mode enable")
        waitRan(s, "true")
    }

    @Test
    fun theNextAlarmChanges() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        assumeTrue("exact alarms are allowed", android.os.Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
        val s = plugin("alarm", "event.at")
        waitFollowed("alarm")
        // Sooner than any alarm of the emulator's own.
        val at = System.currentTimeMillis() + 20 * 60_000
        val nothing = PendingIntent.getBroadcast(context, 0, Intent("$pkg.$mark").setPackage(pkg), PendingIntent.FLAG_IMMUTABLE)
        after { alarms.cancel(nothing) }
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, nothing), nothing)
        waitRan(s, "${at / 1000}")
    }

    // ---- todos and reminders --------------------------------------------------------------------

    private fun todo(text: String): Long = todos.add("$mark$text")

    @Test
    fun aTodoIsDone() {
        val s = plugin("todo", "event.id .. (event.done and 'done' or '')", uses = "todos")
        val a = todo("a")
        val b = todo("b")
        todos.setDone(a, true)
        waitRan(s, "${a}done")
        // Done already, and opened again: no event. Each todo counts by itself.
        todos.setDone(a, true)
        todos.setDone(a, false)
        todos.mark(b, true)
        waitRan(s, "${a}done ${b}done")
    }

    /** Without its access allowed, no run. */
    @Test
    fun aTodoNeedsItsAccess() {
        val s = plugin("todo", "event.id", uses = "todos")
        val allowed = plugin("todo", "event.id", uses = "todos", suffix = "b")
        scripts.setAccess(s.id, "todos", false)
        val a = todo("a")
        todos.setDone(a, true)
        waitRan(allowed, "$a")
        assertEquals("", ran(s))
    }

    /**
     * A plugin finishes a todo in its run, in the `:script` process: the event reaches home, and runs the other plugin.
     * One that does it in its own event run isn't run by it; in a run you start, it is.
     */
    @Test
    fun aPluginFinishesATodo() {
        val a = todo("a")
        val b = todo("b")
        val c = todo("c")
        val chain = plugin("todo", "event.id", uses = "todos", then = "todos.setDone($b, true)")
        val hears = plugin("todo", "event.id", uses = "todos", suffix = "b")
        todos.setDone(a, true)
        waitRan(hears, "$a $b")
        Thread.sleep(3_000)
        assertEquals("$a", ran(chain))
        val typed = scripts.create(SCRIPTS + "c", ScriptLang.LUA, "-- @uses todos\ntodos.setDone($c, true)")
        ScriptScheduler.runNow(context, typed, emptyList())
        waitRan(hears, "$a $b $c")
        waitRan(chain, "$a $c")
    }

    @Test
    fun aReminderIsDue() {
        val s = plugin("reminder", "event.text .. event.at", uses = "reminders")
        val at = System.currentTimeMillis() - 1_000
        val r = reminders.add(at, "$mark-due", "day", "09:00")
        context.sendBroadcast(
            Intent(context, ReminderReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, r.id).setPackage(pkg)
        )
        // As it was when it was due, though it is set for tomorrow by now.
        waitRan(s, "$mark-due${at / 1000}")
    }

    /** A reminder that a plugin adds in its own `@on reminder` run doesn't run it when it is due. */
    @Test
    fun itsOwnReminderDoesNotRunIt() {
        val s = plugin("reminder", "event.id", uses = "reminders")
        val hears = plugin("reminder", "event.id", uses = "reminders", suffix = "b")
        val r = reminders.add(System.currentTimeMillis() - 1_000, "$mark-own")
        EventCauses.addedReminder(context, r.id, setOf(s.id))
        context.sendBroadcast(
            Intent(context, ReminderReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, r.id).setPackage(pkg)
        )
        waitRan(hears, "${r.id}")
        assertEquals("", ran(s))
    }

    private companion object {
        const val SCRIPTS = "evtest"
    }
}
