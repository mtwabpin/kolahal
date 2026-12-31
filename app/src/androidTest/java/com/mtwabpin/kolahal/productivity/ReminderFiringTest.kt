// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.app.AlarmManager
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A reminder firing: a rule it can't read must not take the app down, at this start or the next.
 * One that fires once is kept in the history (Past), as is one whose rule can't be read; one that
 * repeats is not. Done and Snooze on the notification mark it handled. After a restore, one whose
 * time passed doesn't go off.
 */
@RunWith(AndroidJUnit4::class)
class ReminderFiringTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ReminderStore.get(context)
    private val logs = LogRepository.get(context)
    @get:Rule
    val logLines = LogLinesSince()

    @After
    fun tearDown() {
        store.all().filter { it.text.startsWith("firing-") }
            .forEach { ReminderScheduler.cancel(context, it.id); store.remove(it.id) }
        store.past().filter { it.text.startsWith("firing-") }.forEach { store.removePast(it.id) }
    }

    private fun localTime(at: Long) =
        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime()

    private fun fire(id: Long) = context.sendBroadcast(
        Intent(context, ReminderReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, id)
            .setPackage(context.packageName),
    )

    @Test
    fun aRuleItCantReadFiresOnceAndGoes() {
        val r = store.add(System.currentTimeMillis() - 1_000, "firing-bad", "biweekly")
        fire(r.id)
        waitUntil("gone") { store.byId(r.id) == null }
        // It fired once, in effect: it is kept, as one that fires once is.
        waitUntil("kept under Past") { store.past().any { it.reminder == r.id && it.text == "firing-bad" && !it.handled } }
        waitUntil("and it says so") {
            logs.recent(50)
                .any { it.id > logLines.start && it.kind == LogKind.ERROR && "firing-bad" in it.text && "won't repeat" in it.text }
        }
        // Logged after the notification is posted, a moment after the line above.
        waitUntil("it still reminds") {
            logs.recent(50).any { it.id > logLines.start && it.text == "Reminder: firing-bad" }
        }
    }

    @Test
    fun aRepeatingOneIsSetForItsNextTime() {
        val at = System.currentTimeMillis() - 1_000
        val r = store.add(at, "firing-good", "day")
        fire(r.id)
        waitUntil("moved on") { store.byId(r.id)?.at != at }
        assertNotNull(store.byId(r.id))
        assertEquals("day", store.byId(r.id)!!.repeat)
        assertNotEquals(at, store.byId(r.id)!!.at)
        // Set without its time (before 0.4.12): it keeps the time it fired at from now on.
        assertEquals(localTime(at).toString(), store.byId(r.id)!!.time)
        // Without its next alarm, a daily one would go off once.
        waitUntil("its next alarm is set") { reminderAlarmSet(context, r.id) }
    }

    /**
     * Android forgets every alarm at a restart and a force stop. The start that follows ([StartScheduling]) sets each
     * again, for the time it is stored with.
     */
    @Test
    fun aStartSetsTheAlarmsAgain() {
        val once = store.add(System.currentTimeMillis() + 3 * 60 * 60_000L, "firing-start")
        val nine = LocalDate.now().plusDays(1).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val daily = store.add(nine, "firing-start-daily", "day", "09:00")
        for (r in listOf(once, daily)) {
            ReminderScheduler.schedule(context, r)
            assertTrue("${r.text}: no alarm to start from", reminderAlarmSet(context, r.id))
            ReminderScheduler.cancel(context, r.id)
            assertFalse("${r.text}: its alarm is still set", reminderAlarmSet(context, r.id))
        }
        StartScheduling.again(context)
        for (r in listOf(once, daily)) {
            assertEquals(r, store.byId(r.id))
            assertTrue("${r.text}: its alarm isn't set again", reminderAlarmSet(context, r.id))
        }
    }

    /** Android starts Kolahal to set them again after a restart, after an update, and when exact alarms are allowed. */
    @Test
    fun aRestartAndAnUpdateReachKolahal() {
        val actions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
        for (action in actions) {
            val told = context.packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
                .map { it.activityInfo.name }
            assertTrue("$action: $told", ReminderBootReceiver::class.java.name in told)
        }
    }

    /** An alarm that comes while the reminder's time is still ahead (a second one, just after it fired): nothing fires, and no day is skipped. */
    @Test
    fun oneStillAheadDoesNotFire() {
        val daily = store.add(System.currentTimeMillis() + 24 * 60 * 60_000L, "firing-ahead", "day", "09:00")
        val once = store.add(System.currentTimeMillis() + 24 * 60 * 60_000L, "firing-ahead-once")
        fire(daily.id)
        fire(once.id)
        waitUntil("their alarms are set") { reminderAlarmSet(context, daily.id) && reminderAlarmSet(context, once.id) }
        stays("they stay as they are") { store.byId(daily.id) == daily && store.byId(once.id) == once }
        assertTrue(logs.recent(50).none { it.id > logLines.start && it.text.startsWith("Reminder: firing-ahead") })
    }

    /** One that fires once leaves the reminders and is kept in the history, not handled. */
    @Test
    fun oneThatFiresOnceIsKeptUnderPast() {
        val r = store.add(System.currentTimeMillis() - 1_000, "firing-once")
        fire(r.id)
        waitUntil("kept") { store.past().any { it.reminder == r.id } }
        assertNull(store.byId(r.id))
        val p = store.past().single { it.reminder == r.id }
        assertEquals("firing-once", p.text)
        assertFalse(p.handled)
    }

    /** One made from a line of the log: its own line opens what that line opened, and so does the one a snooze sets. */
    @Test
    fun itsLineOpensWhatItWasMadeFrom() {
        val link = LogContext.of(LogContext.URL to "https://example.com/firing")
        val r = store.add(System.currentTimeMillis() - 1_000, "firing-link", opens = link)
        val plain = store.add(System.currentTimeMillis() - 1_000, "firing-plain")
        fire(plain.id)
        fun line(text: String = "firing-link") = logs.recent(50).firstOrNull { it.id > logLines.start && it.text == "Reminder: $text" }
        waitUntil("it reminded") { line("firing-plain") != null }
        assertNull(line("firing-plain")!!.ctx.url)
        assertEquals("remind 10m firing-plain", line("firing-plain")!!.ctx.command)
        fire(r.id)
        waitUntil("it reminded") { line() != null }
        assertEquals("https://example.com/firing", line()!!.ctx.url)
        assertNull("a tap doesn't fill the prompt", line()!!.ctx.command)
        assertEquals(link, store.past().single { it.reminder == r.id }.opens)
        context.sendBroadcast(
            Intent(context, ReminderActionReceiver::class.java).setAction(ReminderActionReceiver.ACTION_SNOOZE)
                .putExtra(ReminderScheduler.EXTRA_ID, r.id).putExtra(ReminderActionReceiver.EXTRA_TEXT, r.text)
                .putExtra(ReminderActionReceiver.EXTRA_OPENS, link.toJson()).setPackage(context.packageName),
        )
        waitUntil("snoozed") { store.all().any { it.text == "firing-link" } }
        assertEquals(link, store.all().single { it.text == "firing-link" }.opens)
    }

    /** One made from somebody's message: its lines stay out of backups, and so do those of the one a snooze sets. */
    @Test
    fun theLinesOfOneFromAMessageAreMarked() {
        for (what in listOf(LogContext.of(LogContext.PKG to "com.example.chat"), LogContext.of(LogContext.URL to "https://example.com/m"), LogContext.EMPTY)) {
            val keeps = what + mapOf(LogContext.PERSONAL to "1")
            val text = "firing-people-${what.values.size}-${what.url != null}"
            val r = store.add(System.currentTimeMillis() - 1_000, text, opens = keeps)
            fun line(start: String) = logs.recent(50).firstOrNull { it.id > logLines.start && it.text.startsWith(start) && it.text.endsWith(text) }
            fire(r.id)
            waitUntil("it reminded") { line("Reminder: ") != null }
            assertEquals(text, "1", line("Reminder: ")!!.ctx.values[LogContext.PERSONAL])
            context.sendBroadcast(
                Intent(context, ReminderActionReceiver::class.java).setAction(ReminderActionReceiver.ACTION_SNOOZE)
                    .putExtra(ReminderScheduler.EXTRA_ID, r.id).putExtra(ReminderActionReceiver.EXTRA_TEXT, text)
                    .putExtra(ReminderActionReceiver.EXTRA_OPENS, keeps.toJson()).setPackage(context.packageName),
            )
            waitUntil("snoozed") { line("Snoozed for ") != null }
            assertEquals(text, "1", line("Snoozed for ")!!.ctx.values[LogContext.PERSONAL])
            assertEquals(keeps, store.all().single { it.text == text }.opens)
        }
    }

    /** One that repeats stays set for its next time and isn't kept in the history. */
    @Test
    fun aRepeatingOneIsNotKept() {
        val at = System.currentTimeMillis() - 1_000
        val r = store.add(at, "firing-repeat", "day", "09:00")
        fire(r.id)
        waitUntil("moved on") { store.byId(r.id)?.at != at }
        // The log line comes after the move; once it is there, the receiver is done.
        waitUntil("it reminded") { logs.recent(50).any { it.id > logLines.start && it.text == "Reminder: firing-repeat" } }
        assertTrue(store.past().none { it.reminder == r.id })
    }

    /** The notification's Done marks the one that went off handled; Snooze does too, and sets a new one. */
    @Test
    fun doneAndSnoozeMarkItHandled() {
        val done = store.moveToPast(store.add(1, "firing-done"))
        val snoozed = store.moveToPast(store.add(1, "firing-snooze"))
        fun press(action: String, p: PastReminder) = context.sendBroadcast(
            Intent(context, ReminderActionReceiver::class.java).setAction(action)
                .putExtra(ReminderScheduler.EXTRA_ID, p.reminder)
                .putExtra(ReminderActionReceiver.EXTRA_TEXT, p.text)
                .putExtra(ReminderActionReceiver.EXTRA_MINUTES, 10)
                .setPackage(context.packageName),
        )
        press(ReminderActionReceiver.ACTION_DONE, done)
        press(ReminderActionReceiver.ACTION_SNOOZE, snoozed)
        waitUntil("done is handled") { store.pastById(done.id)?.handled == true }
        waitUntil("snooze is handled") { store.pastById(snoozed.id)?.handled == true }
        waitUntil("snooze set a new one") { store.all().any { it.text == "firing-snooze" } }
    }

    /** A snooze that can't be stored (the phone's storage is full) doesn't stop home, and the one that went off isn't handled. */
    @Test
    fun aSnoozeThatCantBeStoredHandlesNothing() {
        val p = store.moveToPast(store.add(1, "firing-full"))
        storageFull(context, "reminders", "firing-full") {
            context.sendBroadcast(
                Intent(context, ReminderActionReceiver::class.java).setAction(ReminderActionReceiver.ACTION_SNOOZE)
                    .putExtra(ReminderScheduler.EXTRA_ID, p.reminder)
                    .putExtra(ReminderActionReceiver.EXTRA_TEXT, p.text)
                    .setPackage(context.packageName),
            )
            stays("not handled") { store.pastById(p.id)?.handled == false }
        }
        assertTrue(store.all().none { it.text == "firing-full" })
    }

    /** Its next time is at the time asked for, not the one it fired at (which a daylight-saving gap can move, 02:30 to 03:30). */
    @Test
    fun aRepeatingOneKeepsTheTimeAskedFor() {
        val r = store.add(System.currentTimeMillis() - 1_000, "firing-asked", "day", "02:30")
        fire(r.id)
        waitUntil("moved on") { store.byId(r.id)!!.at > System.currentTimeMillis() }
        assertEquals(LocalTime.of(2, 30), localTime(store.byId(r.id)!!.at))
    }

    /**
     * After a restore ([ReminderScheduler.passRestored]): one that fires once and whose time had
     * passed goes to Past at its own time, not handled, without going off; one that repeats moves to
     * its next time; one still ahead stays. The times are in 1970, so the phone's own are left alone.
     */
    @Test
    fun aRestoreFilesThePassedOnesWithoutSettingThemOff() {
        val now = 100_000_000L
        val once = store.add(5_000L, "firing-restored")
        val daily = store.add(5_000L, "firing-restored-daily", "day", "09:00")
        val ahead = store.add(now + 3_600_000L, "firing-restored-ahead")
        ReminderScheduler.passRestored(context, now)
        assertNull(store.byId(once.id))
        val p = store.past().single { it.reminder == once.id }
        assertEquals(5_000L, p.at)
        assertFalse(p.handled)
        val next = store.byId(daily.id)!!
        assertTrue("next at ${next.at}", next.at > now)
        assertEquals(LocalTime.of(9, 0), localTime(next.at))
        assertTrue(store.past().none { it.reminder == daily.id })
        assertEquals(ahead, store.byId(ahead.id))
        // Nothing went off: no notification's log line.
        assertTrue(logs.recent(50).none { it.id > logLines.start && it.text.startsWith("Reminder: firing-restored") })
    }

    /**
     * A backup from another time zone: a repeating reminder still ahead moves to the time asked for on
     * this phone. One at that time already stays, also when that isn't its very next time (a snooze
     * moved it on).
     */
    @Test
    fun aRestoreFromAnotherZoneMovesItToTheTimeAskedFor() {
        fun at(days: Long, time: LocalTime) =
            LocalDate.now().plusDays(days).atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val elsewhere = store.add(at(1, LocalTime.of(3, 30)), "firing-restored-zone", "day", "09:00")
        val snoozed = store.add(at(3, LocalTime.of(9, 0)), "firing-restored-snoozed", "day", "09:00")
        // In 1970, so no reminder of the phone's own has passed.
        ReminderScheduler.passRestored(context, 100_000_000L)
        val moved = store.byId(elsewhere.id)!!
        assertEquals(LocalTime.of(9, 0), localTime(moved.at))
        assertTrue("at ${moved.at}", moved.at > System.currentTimeMillis())
        assertEquals(snoozed, store.byId(snoozed.id))
    }

    /**
     * What a time-zone change runs (followZone): one whose time no longer reads as the time asked for
     * moves to it, as after a flight; one set without its time stays. The phone's zone itself isn't changed.
     */
    @Test
    fun aNewZoneMovesItToTheTimeAskedFor() {
        val elsewhere =
            LocalDate.now().plusDays(1).atTime(3, 30).atZone(ZoneId.systemDefault()).toInstant()
                .toEpochMilli()
        val asked = store.add(elsewhere, "firing-zone", "day", "09:00")
        val older = store.add(elsewhere, "firing-older", "day")
        ReminderScheduler.followZone(context)
        assertEquals(LocalTime.of(9, 0), localTime(store.byId(asked.id)!!.at))
        assertTrue("its alarm isn't set for the new time", reminderAlarmSet(context, asked.id))
        assertEquals(elsewhere, store.byId(older.id)!!.at)
    }

    private val prefs get() = com.mtwabpin.kolahal.data.Stores.REMINDERS.open(context)

    private fun note(r: Reminder, went: WentOff) = prefs.edit().putString("${ReminderScheduler.WENT}${r.id}", went.write()).commit()

    /**
     * The clock was a year ahead when one went off, and is right again: its next time isn't a year away. One that
     * starts later without having gone off stays. The phone's clock itself isn't changed: what the reminder kept of it is.
     */
    @Test
    fun aClockSetBackBringsItBackToItsNextDay() {
        val zone = ZoneId.systemDefault()
        fun at(day: LocalDate) = day.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val far = LocalDate.now().plusYears(1)
        val ahead = store.add(at(far), "firing-clock", "day", "09:00")
        val later = store.add(at(far), "firing-starts-later", "day", "09:00")
        val now = ReminderScheduler.clocks(context)
        // It went off for tomorrow's time, two hours ago: tomorrow it goes off all the same.
        note(ahead, WentOff(at(LocalDate.now().plusDays(1)), now.copy(clock = now.clock + 300L * 86_400_000, up = now.up - 2 * 3_600_000)))
        ReminderScheduler.followClock(context)
        val next = store.byId(ahead.id)!!.at
        assertTrue("next at $next", next > now.clock && next <= at(LocalDate.now().plusDays(1)))
        assertEquals(LocalTime.of(9, 0), localTime(next))
        assertTrue("its alarm isn't set for the new time", reminderAlarmSet(context, ahead.id))
        assertEquals(at(far), store.byId(later.id)!!.at)
        // The note goes with the reminder.
        store.remove(ahead.id)
        ReminderScheduler.followClock(context)
        assertNull(prefs.getString("${ReminderScheduler.WENT}${ahead.id}", null))
    }

    /** The clock went back a few minutes just after one went off: not again at once, but after a restart it does. */
    @Test
    fun aClockAFewMinutesBackDoesNotSetItOffAgainAtOnce() {
        val zone = ZoneId.systemDefault()
        val soon = Instant.now().plusSeconds(20 * 60).atZone(zone).withSecond(0).withNano(0)
        val at = soon.toInstant().toEpochMilli()
        val tomorrow = soon.plusDays(1).toInstant().toEpochMilli()
        val r = store.add(tomorrow, "firing-back", "day", soon.toLocalTime().toString())
        val now = ReminderScheduler.clocks(context)
        val went = WentOff(at, now.copy(clock = at))
        note(r, went)
        ReminderScheduler.followClock(context)
        assertEquals(tomorrow, store.byId(r.id)!!.at)
        note(r, went.copy(then = went.then.copy(boot = (now.boot ?: 1) - 1)))
        ReminderScheduler.followClock(context)
        assertEquals(at, store.byId(r.id)!!.at)
    }

    /** One that repeats notes the time it went off for, and what the phone's clock said. */
    @Test
    fun aRepeatingOneNotesTheTimeItWentOffFor() {
        val before = ReminderScheduler.clocks(context)
        val r = store.add(before.clock - 1_000, "firing-noted", "day")
        fire(r.id)
        waitUntil("noted") { prefs.getString("${ReminderScheduler.WENT}${r.id}", null) != null }
        val went = WentOff.read(prefs.getString("${ReminderScheduler.WENT}${r.id}", null))!!
        assertEquals(r.at, went.at)
        assertEquals(before.boot, went.then.boot)
        assertTrue("up ${went.then.up}", went.then.up >= before.up)
    }

    /**
     * A zone changed while Kolahal wasn't running: nothing heard about it, so the next start
     * (rescheduleAll) moves them, once. The phone's zone itself isn't changed: the one they
     * followed is set to another.
     */
    @Test
    fun aZoneChangedWhileKolahalWasntRunningMovesThemAtTheNextStart() {
        val prefs = com.mtwabpin.kolahal.data.Stores.REMINDERS.open(context)
        val was = prefs.getString(ReminderScheduler.KEY_ZONE, null)
        val other =
            if (ZoneId.systemDefault().id == "Asia/Tokyo") "Europe/London" else "Asia/Tokyo"
        try {
            val elsewhere =
                LocalDate.now().plusDays(1).atTime(3, 30).atZone(ZoneId.systemDefault()).toInstant()
                    .toEpochMilli()
            val asked = store.add(elsewhere, "firing-zone", "day", "09:00")
            // The same zone as before: nothing moves.
            prefs.edit().putString(ReminderScheduler.KEY_ZONE, ZoneId.systemDefault().id).commit()
            ReminderScheduler.rescheduleAll(context)
            assertEquals(elsewhere, store.byId(asked.id)!!.at)
            assertTrue("its alarm isn't set", reminderAlarmSet(context, asked.id))
            prefs.edit().putString(ReminderScheduler.KEY_ZONE, other).commit()
            ReminderScheduler.rescheduleAll(context)
            assertEquals(LocalTime.of(9, 0), localTime(store.byId(asked.id)!!.at))
            assertTrue("its alarm isn't set for the new time", reminderAlarmSet(context, asked.id))
            assertEquals(
                ZoneId.systemDefault().id,
                prefs.getString(ReminderScheduler.KEY_ZONE, null)
            )
        } finally {
            prefs.edit().putString(ReminderScheduler.KEY_ZONE, was).commit()
        }
    }
}
