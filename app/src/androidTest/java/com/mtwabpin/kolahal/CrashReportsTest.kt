// LAST_UPDATED: [2026-12-25 Fri 01:02]
// REVIEWED: no
package com.mtwabpin.kolahal

import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.RunMarks
import com.mtwabpin.kolahal.script.ScriptRun
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Start-up and every return to home both look for new reports: each is announced once. */
@RunWith(AndroidJUnit4::class)
class CrashReportsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val dir = File(context.filesDir, "crash")

    // The phone's own reports aside, and what was announced of them: put back after.
    @get:Rule
    val crashReports = CrashReportsAside()

    // The notices the test's reports get.
    @get:Rule
    val logLines = LogLinesSince()

    @Before
    fun setUp() {
        context.getSharedPreferences("crash", 0).edit(commit = true) { clear() }
        // The first look only notes where Android's own record of exits ends.
        CrashReports.announce(context)
    }

    private fun report(id: String, error: String) {
        dir.mkdirs()
        File(
            dir,
            "$id-crash.txt"
        ).writeText("Kolahal crash report\nKolahal\nAndroid\nWhen: x\nWhat: crash in test, thread main\n\n$error\n\tat a.b(c:1)\n")
    }

    /** The crash notices logged since [after], as their tap commands. */
    private fun notices(after: Long) = logs.recent(100)
        .filter { it.id > after && it.text.startsWith("Kolahal stopped") }
        .map { it.ctx.values[LogContext.RUN] }

    @Test
    fun eachReportIsAnnouncedOnce() {
        val start = logs.recent(1).lastOrNull()?.id ?: 0
        report("20260101-120000", "java.lang.IllegalStateException: one")
        CrashReports.announce(context)
        CrashReports.announce(context)
        assertEquals(listOf("crashes share 20260101-120000"), notices(start))

        val second = logs.recent(1).last().id
        report("20260102-120000", "java.lang.IllegalStateException: two")
        CrashReports.announce(context)
        CrashReports.announce(context)
        assertEquals(listOf("crashes share 20260102-120000"), notices(second))
    }

    /** An end that Android recorded finds the report saved just before it: of its own process, and not an older crash's. */
    @Test
    fun anEndFindsItsReport() {
        report("20260101-120000", "java.lang.IllegalStateException: old")
        report("20260102-120000", "java.lang.IllegalStateException: new")
        val now = 1_800_000_000_000L
        File(dir, "20260101-120000-crash.txt").setLastModified(now - 3_600_000)
        File(dir, "20260102-120000-crash.txt").setLastModified(now - 2_000)
        assertTrue(CrashReports.crashOf(context, "test", now)!!.contains(": new"))
        assertNull(CrashReports.crashOf(context, "test:script", now))
        assertNull(CrashReports.crashOf(context, "test", now + 3_600_000))
    }

    /** The plugins that ran in the process that stopped are in its notice. */
    @Test
    fun aNoticeNamesThePluginsThatRan() {
        dir.mkdirs()
        File(dir, "20260103-120000-crash.txt").writeText(
            CrashText.format("Kolahal", "Android", "x", "crash in test:script, pid 1", "Signal 6", running = "hn, weather")
        )
        CrashReports.announce(context)
        val text = logs.recent(100).last { it.ctx.values[LogContext.RUN] == "crashes share 20260103-120000" }.text
        assertTrue(text, "Signal 6 (plugin process)\nPlugins running: hn, weather\nTap to share the report" in text)
    }

    /** A plugin whose run ended with its process says so, once: not over a run that has its result since. */
    @Test
    fun aRunThatEndedWithItsProcessIsNoted() {
        val scripts = ScriptRepository.get(context)
        val s = scripts.create("crash-run", ScriptLang.LUA, "log('x')")
        try {
            // Of a process that isn't there: process ids end far below this one.
            val gone = RunMarks(File(context.noBackupFilesDir, "runs"), pid = 999_999_999) { false }
            val began = System.currentTimeMillis() - 5_000
            val mark = gone.begin(s.id, began)!!
            try {
                CrashReports.announce(context)
                assertEquals(began to RunMarks.STOPPED, scripts.byId(s.id)!!.let { it.lastRun to it.lastStatus })
                // The run came again and worked. The mark of the first is still there, and says nothing.
                scripts.recordRun(s.id, "ok in 1ms")
                CrashReports.announce(context)
                assertEquals("ok in 1ms", scripts.byId(s.id)!!.lastStatus)
            } finally {
                mark.delete()
            }
        } finally {
            scripts.delete(s.id)
        }
    }

    /** The next refresh that works takes the note away, though it ends as the refresh before the stopped one did. */
    @Test
    fun aRefreshThatWorksTakesTheNoteAway() {
        val scripts = ScriptRepository.get(context)
        val s = scripts.create("crash-refresh", ScriptLang.LUA, "local x = 1")
        try {
            scripts.recordStopped(s.id, System.currentTimeMillis() - 5_000, RunMarks.STOPPED)
            assertEquals(RunMarks.STOPPED, scripts.lastStatusOf(s.id))
            runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_SCHEDULED to true,
                        ScriptWorker.KEY_EVENT to Json.stringify(ScriptScheduler.refreshEvent(ScriptScheduler.REFRESH)),
                    )
                )
            }
            val status = scripts.lastStatusOf(s.id).orEmpty()
            assertTrue(status, status.startsWith("ok in "))
        } finally {
            scripts.delete(s.id)
        }
    }

    @Test
    fun listIsNewestFirstAndClearDeletesAll() {
        report("20260101-120000", "java.lang.IllegalStateException: old")
        report("20260102-120000", "java.lang.IllegalStateException: new")
        File(dir, "20260101-120000-crash.txt").setLastModified(1_000_000L)
        File(dir, "20260102-120000-crash.txt").setLastModified(2_000_000L)
        val list = CrashReports.list(context)
        assertEquals(listOf("20260102-120000", "20260101-120000"), list.map { it.id })
        assertEquals("IllegalStateException: new", list.first().summary)
        assertEquals(2, CrashReports.clear(context))
        assertEquals(emptyList<Any>(), CrashReports.list(context))
    }
}
