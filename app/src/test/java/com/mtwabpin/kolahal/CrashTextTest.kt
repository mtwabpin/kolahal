// LAST_UPDATED: [2026-12-25 Fri 00:29]
// REVIEWED: no
package com.mtwabpin.kolahal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashTextTest {
    /** A crash of the plugins' process is not home's, whose name it starts with. */
    @Test
    fun aReportSaysWhichProcessCrashed() {
        fun of(what: String) = CrashText.format("Kolahal", "Android", "x", what, "java.lang.IllegalStateException: boom")
        val home = "com.mtwabpin.kolahal"
        assertTrue(CrashText.crashedIn(of("crash in $home, thread main"), home))
        assertFalse(CrashText.crashedIn(of("crash in $home:script, thread main"), home))
        assertTrue(CrashText.crashedIn(of("crash in $home:script, thread main"), "$home:script"))
        assertFalse(CrashText.crashedIn(of("not responding in $home, pid 7"), home))
    }

    private val report = CrashText.format(
        app = "Kolahal 0.3.1 (9, play)",
        device = "Android 16 (API 36) · samsung SM-S911B",
        time = "2026-10-21 19:55:02 +0530",
        what = "crash in com.mtwabpin.kolahal, thread main",
        body = "java.lang.IllegalStateException: boom\n\tat a.b.c(SourceFile:1)\n",
    )

    @Test
    fun reportHasHeaderThenBody() {
        val lines = report.lines()
        assertEquals("Kolahal crash report", lines[0])
        assertEquals("Kolahal 0.3.1 (9, play)", lines[1])
        assertEquals("What: crash in com.mtwabpin.kolahal, thread main", lines[4])
        assertEquals("", lines[5])
        assertEquals("java.lang.IllegalStateException: boom", lines[6])
    }

    /** A report of the plugin process names what ran there, above the error. Any other has no such line. */
    @Test
    fun aReportNamesThePluginsThatRan() {
        val named = CrashText.format("a", "d", "t", "native crash in x:script, pid 1", "Signal 6\nPlugins running: not this", running = "hn, weather")
        assertEquals("Plugins running: hn, weather", CrashText.running(named))
        assertEquals("Signal 6", CrashText.summary(named))
        assertNull(CrashText.running(report))
    }

    @Test
    fun summaryIsTheErrorsFirstLine() {
        assertEquals("java.lang.IllegalStateException: boom", CrashText.summary(report))
        assertEquals("(no details)", CrashText.summary("Kolahal crash report\nno body"))
    }

    @Test
    fun shortNameDropsThePackage() {
        assertEquals(
            "IllegalStateException: boom",
            CrashText.shortName("java.lang.IllegalStateException: boom")
        )
        assertEquals(
            "CrashedByAdbException: shell-induced crash",
            CrashText.shortName("android.app.RemoteServiceException\$CrashedByAdbException: shell-induced crash")
        )
        assertEquals("c", CrashText.shortName("a.b.c"))
        assertEquals(
            "Signal 11 (SIGSEGV): crash",
            CrashText.shortName("Signal 11 (SIGSEGV): crash")
        )
    }

    @Test
    fun mainThreadIsCutFromTheDump() {
        val dump = """
            ----- pid 4148 at 2026-10-21 19:55:02 -----
            Cmd line: com.mtwabpin.kolahal

            "Signal Catcher" daemon prio=10 tid=2 Runnable
              at x.y(Native method)

            "main" prio=5 tid=1 Sleeping
              | group="main" sCount=1
              at java.lang.Thread.sleep(Native method)
              at com.mtwabpin.kolahal.Foo.bar(SourceFile:12)

            "Binder:4148_1" prio=5 tid=9 Native
        """.trimIndent()
        assertEquals(
            "\"main\" prio=5 tid=1 Sleeping\n  | group=\"main\" sCount=1\n  at java.lang.Thread.sleep(Native method)\n  at com.mtwabpin.kolahal.Foo.bar(SourceFile:12)",
            CrashText.mainThread(dump.lineSequence()),
        )
        assertNull(CrashText.mainThread(sequenceOf("no threads here")))
    }
}
