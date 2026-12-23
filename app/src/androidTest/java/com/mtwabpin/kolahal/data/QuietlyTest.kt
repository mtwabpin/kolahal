// LAST_UPDATED: [2026-12-23 Wed 20:21]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOutOfMemoryException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LauncherApp
import com.mtwabpin.kolahal.LogLinesSince
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Work that fails at start (setting reminders again, scheduling) says so in the log, once a day, and the work after it still runs. */
@RunWith(AndroidJUnit4::class)
class QuietlyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)

    @get:Rule
    val logLines = LogLinesSince()
    private val what = "Quietly test step"

    @After
    fun tearDown() = KvStore(context, "worker").set("failed:$what", null)

    @Test
    fun aFailureIsLoggedOnceADay() {
        val before = logs.maxId()
        var after = false
        Quietly.run(context, what) { error("no alarms left") }
        Quietly.run(context, what) { error("no alarms left") }
        Quietly.run(context, "$what (fine)") { after = true }
        assertTrue(after)
        val lines = logs.recent(50).filter { it.id > before && it.text.startsWith(what) }
        assertEquals(listOf("$what failed: no alarms left"), lines.map { it.text })
        assertEquals(LogKind.ERROR, lines.single().kind)
    }

    /** What the phone does to a database is a line in the log. A fault in the code stops Kolahal, one in its SQL too. */
    @Test
    fun aFullPhoneIsLoggedAndAFaultIsNot() {
        Quietly.storing(context, what) { throw SQLiteFullException("database or disk is full") }
        assertEquals(1, logs.recent(50, afterId = logLines.start).count { it.text == "$what failed: database or disk is full" })
        assertThrows(SQLiteException::class.java) { Quietly.storing(context, what) { throw SQLiteException("no such table: x") } }
        assertThrows(IllegalStateException::class.java) { Quietly.storing(context, what) { error("a fault") } }
    }

    /** WorkManager can't open its own database on a full phone. It tells the app, which goes on, and stops for anything else. */
    @Test
    fun homeGoesOnWithoutWorkManager() {
        val told = (context.applicationContext as LauncherApp).workManagerConfiguration.initializationExceptionHandler!!
        val step = "Starting background work"
        KvStore(context, "worker").set("failed:$step", null)
        told.accept(IllegalStateException("a bad state", SQLiteFullException("database or disk is full")))
        KvStore(context, "worker").set("failed:$step", null)
        assertEquals(1, logs.recent(50, afterId = logLines.start).count { it.text == "$step failed: database or disk is full" })
        assertThrows(IllegalStateException::class.java) { told.accept(IllegalStateException("a fault", SQLiteException("no such table: x"))) }
    }

    @Test
    fun whichErrorsAreThePhones() {
        val noRoom = listOf(
            SQLiteFullException("x"), SQLiteDiskIOException("x"), SQLiteCantOpenDatabaseException("x"), SQLiteReadOnlyDatabaseException("x"),
        )
        val others = listOf(SQLiteOutOfMemoryException("x"), SQLiteDatabaseLockedException("x"), SQLiteDatabaseCorruptException("x"))
        for (e in noRoom + others) {
            assertTrue("$e", Quietly.isPhones(e))
            assertEquals("$e", e in noRoom, Quietly.mayLackRoom(e))
        }
        for (e in listOf(SQLiteException("no such column: x"), SQLiteConstraintException("x"), IllegalStateException("x")))
            assertFalse("$e", Quietly.isPhones(e))
    }

    /** SQLite ends the transaction itself when there is no room. What Android then throws doesn't say so. */
    @Test
    fun aFullTransactionIsThePhonesToo() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE t (x)")
            db.maximumSize = 16 * db.pageSize
            val e = assertThrows(SQLiteException::class.java) {
                db.beginTransaction()
                try {
                    repeat(1_000) { db.execSQL("INSERT INTO t VALUES (randomblob(4000))") }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            assertTrue("$e", Quietly.mayLackRoom(e))
        }
    }
}
