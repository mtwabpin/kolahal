// LAST_UPDATED: [2026-12-25 Fri 00:31]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TableRows
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.FullBackup
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

/**
 * The todo store: Undo of a delete, and of a change, puts a todo back with its id, its state and its place; your own
 * order, pins and the sort; a todo's reminder following it, its alarm too; the update to version 13; a backup.
 */
@RunWith(AndroidJUnit4::class)
class TodoStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = TodoStore.get(context)
    private val reminders = ReminderStore.get(context)
    private val sortBefore = store.sort()
    private val tagBefore = store.tag()

    @After
    fun tearDown() {
        store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }
        reminders.all().filter { MARK in it.text }.forEach {
            ReminderScheduler.cancel(context, it.id)
            reminders.remove(it.id)
        }
        reminders.past().filter { MARK in it.text }.forEach {
            Notifier.cancelReminder(context, it.reminder)
            reminders.removePast(it.id)
        }
        store.setSort(sortBefore)
        store.setTag(tagBefore)
    }

    private fun mine() = store.all().filter { MARK in it.text }

    private fun reminderOf(text: String) = reminders.all().filter { it.text == text }

    @Test
    fun aTakenTodoComesBackInItsPlace() {
        val a = store.add("$MARK a")
        Thread.sleep(5)
        val b = store.add("$MARK b")
        Thread.sleep(5)
        val c = store.add("$MARK c")
        val before = mine()
        val writes = store.changes.value
        val kept = store.take(b)!!
        assertTrue(store.changes.value > writes)
        assertEquals(listOf(a, c), mine().map { it.id })
        store.restore(listOf(kept))
        assertEquals(before, mine())
        assertNull(store.take(-5))
    }

    @Test
    fun takeDoneTakesTheFinishedOnesAndRestorePutsThemBack() {
        // takeDone takes every finished todo: the phone's own are set aside meanwhile, and put back
        // whatever happens.
        val others = TableRows.take(Db.get(context).writableDatabase, "todos", "done = 1")
        others.rows.forEach { store.remove(it.getAsLong("id")) }
        try {
            val open = store.add("$MARK open")
            val first = store.add("$MARK first done")
            val second = store.add("$MARK second done")
            store.setDone(first, true)
            Thread.sleep(5)
            store.setDone(second, true)
            val before = mine()
            val taken = store.takeDone()
            assertEquals(setOf(first, second), taken.map { it.id }.toSet())
            assertTrue(taken.all { it.done && it.doneAt != null })
            assertEquals(listOf(open), mine().map { it.id })
            store.restore(taken)
            // The finished ones are back after the open one, the most recently finished first.
            assertEquals(before, mine())
            assertEquals(listOf(open, second, first), mine().map { it.id })
        } finally {
            others.putBack()
        }
    }

    /** With ids, only the finished todos among them go: the ones a list shows while a tag is picked. */
    @Test
    fun takeDoneAmongTheShownLeavesTheRest() {
        val open = store.add("$MARK open", tags = listOf("tdtesthome"))
        val home = store.add("$MARK home done", tags = listOf("tdtesthome"))
        val work = store.add("$MARK work done", tags = listOf("tdtestwork"))
        store.setDone(home, true)
        store.setDone(work, true)
        assertEquals(emptyList<TodoStore.Kept>(), store.takeDone(emptyList()))
        assertEquals(listOf(home), store.takeDone(listOf(open, home)).map { it.id })
        assertEquals(setOf(open, work), mine().map { it.id }.toSet())
    }

    /** A new todo goes last; Move up, Move down and a drag's new order move it among the open ones; a pin puts it first. */
    @Test
    fun yourOrderPinsAndMoves() {
        store.setSort(TodoSort.CUSTOM)
        val a = store.add("$MARK a")
        val b = store.add("$MARK b")
        val c = store.add("$MARK c")
        assertEquals(listOf(a, b, c), mine().map { it.id })
        assertTrue(store.move(c, -1))
        assertEquals(listOf(a, c, b), mine().map { it.id })
        // The last open todo can't go further down.
        assertFalse(store.move(b, 1))
        store.reorder(listOf(b, a, c))
        assertEquals(listOf(b, a, c), mine().map { it.id })
        assertTrue(store.setPinned(c, true))
        assertEquals(c, mine().first().id)
        assertTrue(mine().first().pinned)
        // Unpinned, it is back in its place in your order.
        store.setPinned(c, false)
        assertEquals(listOf(b, a, c), mine().map { it.id })
    }

    /** By due date: the dated ones first, the earliest first; the others after, in your order. The sort is remembered. */
    @Test
    fun theSortByDueDate() {
        store.setSort(TodoSort.CUSTOM)
        val today = LocalDate.now()
        val plain = store.add("$MARK plain")
        val later = store.add("$MARK later", dueDay = today.plusDays(3))
        val overdue = store.add("$MARK overdue", dueDay = today.minusDays(1))
        val soon = store.add("$MARK soon", dueDay = today, dueTime = LocalTime.of(23, 59))
        assertEquals(listOf(plain, later, overdue, soon), mine().map { it.id })
        store.setSort(TodoSort.DUE)
        assertEquals(TodoSort.DUE, store.sort())
        assertEquals(listOf(overdue, soon, later, plain), mine().map { it.id })
        store.setSort(TodoSort.CUSTOM)
        assertEquals(listOf(plain, later, overdue, soon), mine().map { it.id })
    }

    /**
     * Remind me makes a reminder at the due time, with the todo's text. A new time moves it; done,
     * deleted, no time or Remind me off cancels it; open again, or Undo of a delete, makes it again.
     */
    @Test
    fun aTodosReminderFollowsIt() {
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now().plusDays(2)
        val text = "$MARK call the bank"
        val id = store.add(text, dueDay = day, dueTime = LocalTime.of(10, 0), remind = true)
        assertEquals(
            LocalDateTime.of(day, LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli(),
            reminderOf(text).single().at,
        )
        val first = reminderOf(text).single()
        assertTrue("its alarm isn't set", reminderAlarmSet(context, first.id))

        // Its time moves the reminder; its text goes with it.
        store.update(id, TodoStore.Fields("$text, again", dueDay = day, dueTime = LocalTime.of(11, 30), remind = true))
        assertTrue(reminderOf(text).isEmpty())
        assertEquals(
            LocalDateTime.of(day, LocalTime.of(11, 30)).atZone(zone).toInstant().toEpochMilli(),
            reminderOf("$text, again").single().at,
        )
        // The new one has its alarm; the old one's is canceled.
        assertTrue("the new alarm isn't set", reminderAlarmSet(context, reminderOf("$text, again").single().id))
        assertFalse("the old alarm is still set", reminderAlarmSet(context, first.id))
        store.edit(id, text)
        assertEquals(1, reminderOf(text).size)
        assertTrue(reminderOf("$text, again").isEmpty())

        // Done cancels it; open again makes it again.
        val before = reminderOf(text).single()
        assertTrue(store.mark(id, true))
        assertTrue(reminderOf(text).isEmpty())
        assertFalse("the alarm is still set", reminderAlarmSet(context, before.id))
        store.setDone(id, false)
        assertEquals(1, reminderOf(text).size)
        assertTrue("its alarm isn't set", reminderAlarmSet(context, reminderOf(text).single().id))

        // A delete cancels it; Undo makes it again.
        val kept = store.take(id)!!
        assertTrue(reminderOf(text).isEmpty())
        store.restore(listOf(kept))
        assertEquals(1, reminderOf(text).size)
        assertTrue(mine().single().remind)

        // A day without a time has no reminder, and no Remind me.
        store.setDue(id, day, null)
        assertTrue(reminderOf(text).isEmpty())
        assertFalse(mine().single().remind)

        // A time already past makes none.
        store.update(id, TodoStore.Fields(text, dueDay = LocalDate.now().minusDays(1), dueTime = LocalTime.of(10, 0), remind = true))
        assertTrue(reminderOf(text).isEmpty())
    }

    /**
     * A reminder whose time has passed and whose alarm is still to come (Android delays one that isn't
     * exact) stays while the todo is changed, with the todo's text. Done cancels it.
     */
    @Test
    fun aLateReminderOutlastsAChangeToItsTodo() {
        val text = "$MARK take pills"
        val nine = LocalTime.of(9, 0)
        val id = store.add(text, dueDay = LocalDate.now().plusDays(1), dueTime = nine, remind = true)
        val r = reminderOf(text).single()
        // Both at one passed time. The alarm stays where it was: still to come.
        val yesterday = LocalDate.now().minusDays(1)
        val passed = TodoDue.at(yesterday, nine, ZoneId.systemDefault())
        reminders.setAt(r.id, passed)
        Db.get(context).writableDatabase.execSQL("UPDATE todos SET due_day = ? WHERE id = ?", arrayOf<Any>(yesterday.toString(), id))

        store.update(id, TodoStore.Fields(text, description = "2 of them", dueDay = yesterday, dueTime = nine, remind = true))
        assertEquals(r.copy(at = passed), reminders.byId(r.id))
        assertTrue("its alarm is gone", reminderAlarmSet(context, r.id))
        store.edit(id, "$text, both")
        assertEquals(r.copy(at = passed, text = "$text, both"), reminders.byId(r.id))
        assertTrue("its alarm is gone", reminderAlarmSet(context, r.id))

        store.setDone(id, true)
        assertNull(reminders.byId(r.id))
        assertFalse("its alarm is still set", reminderAlarmSet(context, r.id))
    }

    /**
     * A todo's reminder that went off keeps its notification while the todo is changed, and stays
     * the todo's: ticking the todo done takes the notification away.
     */
    @Test
    fun aReminderThatWentOffKeepsItsNotificationUntilDone() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // As the app asks for on first use, and as NotifierTest does.
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        Notifier.createChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        fun showing(id: Long) = nm.activeNotifications.any { it.tag == Notifier.CHANNEL_REMINDERS && it.id == id.toInt() }

        val text = "$MARK take pills"
        val id = store.add(text, dueDay = LocalDate.now().plusDays(1), dueTime = LocalTime.of(9, 0), remind = true)
        val r = reminderOf(text).single()
        // As it goes off: it moves to Past, and its notification shows.
        reminders.moveToPast(r)
        assumeTrue("notifications are off", Notifier.postReminder(context, r.id, text))
        waitUntil("it shows") { showing(r.id) }

        // A description, its time passed: no new reminder, and the notification stays.
        store.update(
            id,
            TodoStore.Fields(text, description = "2 of them", dueDay = LocalDate.now().minusDays(1), dueTime = LocalTime.of(9, 0), remind = true),
        )
        assertTrue(reminderOf(text).isEmpty())
        stays("the notification stays") { showing(r.id) }

        // Done takes it away.
        assertTrue(store.mark(id, true))
        waitUntil("the notification goes") { !showing(r.id) }
    }

    /**
     * A todo's reminder changed or deleted apart from the todo (the Reminders page, `remind rm`)
     * leaves its care ([TodoStore.release]): Remind me goes off, and the todo's next change neither
     * moves it back nor makes it again. Undo of the delete gives it back ([TodoStore.reclaim]).
     */
    @Test
    fun aReminderChangedApartFromItsTodoStaysAsItWasLeft() {
        val day = LocalDate.now().plusDays(2)
        val ten = LocalTime.of(10, 0)

        // Snoozed: it stays at its new time.
        val snoozed = "$MARK call the bank"
        val first = store.add(snoozed, dueDay = day, dueTime = ten, remind = true)
        val r = reminderOf(snoozed).single()
        val later = r.at + 10 * 60_000L
        reminders.edit(r.id, later, r.text, null, null)
        assertEquals(first, store.release(r.id))
        assertFalse(mine().single { it.id == first }.remind)
        store.update(first, TodoStore.Fields(snoozed, description = "Ask for the form", dueDay = day, dueTime = ten))
        assertEquals(later, reminders.byId(r.id)?.at)
        assertEquals(1, reminderOf(snoozed).size)

        // Deleted: the todo's next change doesn't make it again.
        val deleted = "$MARK renew the card"
        val second = store.add(deleted, dueDay = day, dueTime = ten, remind = true)
        val gone = reminderOf(deleted).single()
        reminders.remove(gone.id)
        assertEquals(second, store.release(gone.id))
        store.update(second, TodoStore.Fields("$deleted soon", dueDay = day, dueTime = ten))
        store.edit(second, deleted)
        assertTrue(reminderOf(deleted).isEmpty())

        // Undo of the delete: it is the todo's again, and a change keeps it, the same one.
        reminders.restore(gone)
        store.reclaim(second, gone.id)
        assertTrue(mine().single { it.id == second }.remind)
        store.edit(second, deleted)
        assertEquals(listOf(gone.id), reminderOf(deleted).map { it.id })

        // A reminder no todo has releases nothing.
        assertNull(store.release(-5))
    }

    /**
     * After a time-zone change a todo's reminder moves to the todo's due time in the new zone, as
     * its chip shows it ([TodoStore.resyncReminders], which followZone runs). The phone's zone
     * isn't changed: only this process's.
     */
    @Test
    fun aTodosReminderFollowsANewZone() {
        val day = LocalDate.now().plusDays(3)
        val text = "$MARK flight"
        store.add(text, dueDay = day, dueTime = LocalTime.of(18, 30), remind = true)
        val before = TimeZone.getDefault()
        val other = if (before.id == "Asia/Kolkata") "Europe/London" else "Asia/Kolkata"
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(other))
            store.resyncReminders()
            assertEquals(
                LocalDateTime.of(day, LocalTime.of(18, 30)).atZone(ZoneId.of(other)).toInstant().toEpochMilli(),
                reminderOf(text).single().at,
            )
        } finally {
            TimeZone.setDefault(before)
            store.resyncReminders()
        }
        assertEquals(
            LocalDateTime.of(day, LocalTime.of(18, 30)).atZone(before.toZoneId()).toInstant().toEpochMilli(),
            reminderOf(text).single().at,
        )
    }

    /** A backup from another time zone: a todo's reminder moves to the todo's due time on this phone. */
    @Test
    fun afterARestoreFromAnotherZoneATodosReminderIsAtItsTime() {
        val day = LocalDate.now().plusDays(3)
        val text = "$MARK train"
        store.add(text, dueDay = day, dueTime = LocalTime.of(18, 30), remind = true)
        val r = reminderOf(text).single()
        // As a phone some hours away set it.
        reminders.setAt(r.id, r.at - 5 * 60 * 60_000L)
        // In 1970, so no reminder of the phone's own has passed.
        ReminderScheduler.passRestored(context, 100_000_000L)
        assertEquals(TodoDue.at(day, LocalTime.of(18, 30), ZoneId.systemDefault()), reminderOf(text).single().at)
    }

    /**
     * Undo of a change: [TodoStore.peek] keeps a todo as it is without deleting it, and
     * [TodoStore.restore] writes it back over the changed one, in its place, with one reminder at
     * its old time: the one the change made is canceled, not left to fire.
     */
    @Test
    fun peekAndRestorePutAChangedTodoBack() {
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now().plusDays(2)
        val text = "$MARK renew the card"
        store.add("$MARK first")
        val id = store.add(text, description = "At the bank", dueDay = day, dueTime = LocalTime.of(10, 0), remind = true, pinned = true, tags = listOf("errands"))
        store.add("$MARK last")
        val before = mine()
        val kept = store.peek(id)!!
        assertEquals(before, mine())
        assertNull(store.peek(-5))

        // A save that takes the description, the tags and the reminder away, and moves the day.
        store.update(id, TodoStore.Fields(text, dueDay = day.plusDays(1), dueTime = LocalTime.of(12, 0), remind = true))
        assertEquals(1, reminderOf(text).size)
        store.restore(listOf(kept))
        assertEquals(before, mine())
        assertEquals(
            LocalDateTime.of(day, LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli(),
            reminderOf(text).single().at,
        )

        // A tick cancels the reminder; putting it back open makes it again, once.
        store.setDone(id, true)
        assertTrue(reminderOf(text).isEmpty())
        store.restore(listOf(kept))
        assertEquals(before, mine())
        assertEquals(1, reminderOf(text).size)

        // An untick put back keeps the time it was done at, so it keeps its place among the done ones.
        store.setDone(id, true)
        val done = store.peek(id)!!
        Thread.sleep(5)
        store.setDone(id, false)
        store.restore(listOf(done))
        assertEquals(done, store.peek(id))
    }

    /**
     * Updating from version 11 (or 12): the todo columns come, and each todo takes its place in the
     * order they were made, whatever their ids. Safe to run twice.
     */
    @Test
    fun theUpdateGivesEachTodoItsPlaceInTheOrderMade() {
        for (from in listOf(11, 12)) {
            val db = SQLiteDatabase.create(null)
            try {
                db.execSQL("CREATE TABLE todos (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL, done_at INTEGER)")
                db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, created INTEGER NOT NULL, updated INTEGER)")
                db.execSQL("INSERT INTO todos (id, text, created) VALUES (1, 'second', 2000), (2, 'first', 1000), (3, 'third', 3000)")
                Db.get(context).upgrade(db, from)
                Db.get(context).upgrade(db, from)
                db.rawQuery(
                    "SELECT text, position, due_day, due_time, remind, reminder, description, pinned FROM todos ORDER BY position",
                    null,
                ).use { c ->
                    val rows = buildList {
                        while (c.moveToNext()) {
                            assertTrue(c.isNull(2) && c.isNull(3) && c.isNull(5) && c.isNull(6))
                            assertEquals(0, c.getInt(4))
                            assertEquals(0, c.getInt(7))
                            add(c.getString(0) to c.getLong(1))
                        }
                    }
                    assertEquals("from $from", listOf("first" to 0L, "second" to 1L, "third" to 2L), rows)
                }
            } finally {
                db.close()
            }
        }
    }

    /** A backup keeps the todos' new fields; one made before them restores its todos in the order they were made. */
    @Test
    fun aBackupKeepsTheFieldsAndAnOlderOneGetsPlaces() {
        store.setSort(TodoSort.CUSTOM)
        val day = LocalDate.now().plusDays(4)
        val first = store.add("$MARK first")
        val second = store.add(
            "$MARK second",
            description = "Line one\nLine two",
            dueDay = day,
            dueTime = LocalTime.of(8, 15),
            pinned = true,
        )
        store.setPinned(second, false)
        store.reorder(listOf(second, first))
        store.setPinned(second, true)
        val before = mine()
        FullBackup.importRaw(context, FullBackup.export(context))
        assertEquals(before, mine())
        val back = mine().single { it.id == second }
        assertEquals("Line one\nLine two", back.description)
        assertEquals(day, back.dueDay)
        assertEquals(LocalTime.of(8, 15), back.dueTime)
        assertTrue(back.pinned)

        // As a backup made before 1.2 has them: no place, no pin, no day.
        @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
        @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
        @Suppress("UNCHECKED_CAST") val rows = tables["todos"] as List<Map<String, Any?>>
        val old = setOf("id", "text", "done", "created", "done_at")
        tables["todos"] = rows.map { row -> row.filterKeys { it in old } }
        data["tables"] = tables
        FullBackup.importRaw(context, data)
        val restored = mine()
        assertEquals(listOf(first, second), restored.map { it.id })
        assertTrue(restored.none { it.pinned || it.dueDay != null || it.description != null })
    }

    /**
     * Tags: given when added, set, kept by the edit sheet's fields, back with Undo of a delete and
     * through a backup; a backup made before 1.3 restores its todos without them. The tag the window
     * shows is remembered.
     */
    @Test
    fun tagsAreKeptEverywhereTheTodoGoes() {
        val id = store.add("$MARK milk", tags = listOf("errands", "home"))
        assertEquals(listOf("errands", "home"), mine().single().tags)
        assertTrue(store.setTags(id, listOf("work", "work", "errands")))
        assertEquals(listOf("work", "errands"), mine().single().tags)
        val kept = store.take(id)!!
        store.restore(listOf(kept))
        assertEquals(listOf("work", "errands"), mine().single().tags)
        store.update(id, TodoStore.Fields("$MARK milk", tags = listOf("home")))
        assertEquals(listOf("home"), mine().single().tags)

        store.setTag("Home")
        assertEquals("home", store.tag())
        store.setTag(null)
        assertNull(store.tag())

        val before = mine()
        FullBackup.importRaw(context, FullBackup.export(context))
        assertEquals(before, mine())
        @Suppress("UNCHECKED_CAST") val data = FullBackup.export(context).toMutableMap()
        @Suppress("UNCHECKED_CAST") val tables = (data["tables"] as Map<String, Any?>).toMutableMap()
        @Suppress("UNCHECKED_CAST") val rows = tables["todos"] as List<Map<String, Any?>>
        tables["todos"] = rows.map { row -> row - "tags" }
        data["tables"] = tables
        FullBackup.importRaw(context, data)
        assertEquals(emptyList<String>(), mine().single().tags)
        assertTrue(store.setTags(id, emptyList()))
    }

    /**
     * A backup's todo whose reminder went off holds an id that another reminder can get on a new
     * phone. After a restore ([ReminderScheduler.passRestored]) the todo has let it go, so its next
     * change leaves that other reminder alone. One whose reminder is still to come keeps it.
     */
    @Test
    fun afterARestoreATodoLeavesAnothersReminderAlone() {
        val nine = LocalTime.of(9, 0)
        val gone = store.add("$MARK call bank", dueDay = LocalDate.now().plusDays(1), dueTime = nine, remind = true)
        val old = reminderOf("$MARK call bank").single()
        // As it went off, on the old phone.
        reminders.moveToPast(old)
        val pending = store.add("$MARK pay rent", dueDay = LocalDate.now().plusDays(1), dueTime = nine, remind = true)
        val kept = reminderOf("$MARK pay rent").single()

        FullBackup.importRaw(context, FullBackup.export(context))
        // In 1970, so no reminder of the phone's own has passed.
        ReminderScheduler.passRestored(context, 100_000_000L)
        // The new phone gives the id to another reminder.
        val dentist = Reminder(old.id, System.currentTimeMillis() + 2 * 24 * 60 * 60_000L, "$MARK dentist")
        reminders.restore(dentist)
        store.edit(gone, "$MARK call the bank")
        store.setDone(gone, true)
        assertEquals(dentist, reminders.byId(old.id))

        // The other todo's reminder is still its own.
        store.setDone(pending, true)
        assertNull(reminders.byId(kept.id))
    }

    /** Updating from version 13: the `tags` column comes, empty for every todo. Safe to run twice. */
    @Test
    fun theUpdateFrom13AddsTags() {
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL(
                "CREATE TABLE todos (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0, " +
                    "created INTEGER NOT NULL, done_at INTEGER, " +
                    Db.TODO_COLUMNS.joinToString(", ") { (name, type) -> "$name $type" } + ")"
            )
            db.execSQL("INSERT INTO todos (id, text, created, position) VALUES (1, 'a', 1000, 0), (2, 'b', 2000, 1)")
            Db.get(context).upgrade(db, 13)
            Db.get(context).upgrade(db, 13)
            db.rawQuery("SELECT text, tags, position FROM todos ORDER BY position", null).use { c ->
                val rows = buildList {
                    while (c.moveToNext()) {
                        assertTrue(c.isNull(1))
                        add(c.getString(0) to c.getLong(2))
                    }
                }
                assertEquals(listOf("a" to 0L, "b" to 1L), rows)
            }
            db.execSQL("UPDATE todos SET tags = 'work' WHERE id = 1")
        } finally {
            db.close()
        }
    }

    companion object {
        const val MARK = "tstoretest"
    }
}
