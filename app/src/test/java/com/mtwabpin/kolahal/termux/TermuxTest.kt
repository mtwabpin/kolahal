// LAST_UPDATED: [2026-12-21 Mon 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.termux

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Kolahal sends Termux for a line, and how it reads Termux's answer ([Termux]), and what it says ([TermuxMessages]). */
class TermuxTest {
    @Test
    fun aLineRunsInBashInTheBackground() {
        val extras = Termux.extras(Termux.request("ls -la | head 3"))
        assertEquals("/data/data/com.termux/files/usr/bin/bash", extras[Termux.EXTRA_PATH])
        assertArrayEquals(arrayOf("-lc", "ls -la | head 3"), extras[Termux.EXTRA_ARGUMENTS] as Array<*>)
        assertEquals("/data/data/com.termux/files/home", extras[Termux.EXTRA_WORKDIR])
        assertEquals(true, extras[Termux.EXTRA_BACKGROUND])
        // In the background there is no session to switch to.
        assertNull(extras[Termux.EXTRA_SESSION_ACTION])
        assertEquals("Kolahal: ls -la | head 3", extras[Termux.EXTRA_COMMAND_LABEL])
    }

    @Test
    fun openRunsItInASessionThatOpens() {
        val extras = Termux.extras(Termux.request("htop", open = true))
        assertEquals(false, extras[Termux.EXTRA_BACKGROUND])
        assertEquals(Termux.SESSION_SWITCH_AND_OPEN, extras[Termux.EXTRA_SESSION_ACTION])
        assertArrayEquals(arrayOf("-lc", "htop"), extras[Termux.EXTRA_ARGUMENTS] as Array<*>)
    }

    /** The names are Termux's own, letter for letter (TermuxConstants in termux-app). */
    @Test
    fun theNamesAreTermuxs() {
        assertEquals("com.termux.RUN_COMMAND", Termux.ACTION)
        assertEquals("com.termux.app.RunCommandService", Termux.SERVICE)
        assertEquals("com.termux.permission.RUN_COMMAND", Termux.PERMISSION)
        assertEquals("com.termux.RUN_COMMAND_PENDING_INTENT", Termux.EXTRA_PENDING_INTENT)
        assertEquals(
            listOf("stdout", "stderr", "exitCode", "err", "errmsg", "stdout_original_length", "stderr_original_length"),
            listOf(Termux.STDOUT, Termux.STDERR, Termux.EXIT_CODE, Termux.ERR, Termux.ERRMSG, Termux.STDOUT_ORIGINAL_LENGTH, Termux.STDERR_ORIGINAL_LENGTH),
        )
    }

    @Test
    fun aResultIsItsOutputAndExitCode() {
        val done = Termux.outcome(
            mapOf("stdout" to "a\nb\n", "stderr" to "warn\n", "exitCode" to 2, "err" to -1, "errmsg" to null),
        )
        assertEquals(Termux.Outcome.Done("a\nb\n", "warn\n", 2), done)
        assertFalse((done as Termux.Outcome.Done).cut)
        // No exit code: null, not 0.
        assertNull((Termux.outcome(mapOf("stdout" to "x", "err" to -1)) as Termux.Outcome.Done).code)
    }

    /** Termux sends the original lengths as text when it cut a stream. */
    @Test
    fun aCutStreamIsSaid() {
        val done = Termux.outcome(mapOf("stdout" to "end", "stdout_original_length" to "200000", "err" to -1)) as Termux.Outcome.Done
        assertEquals(200000, done.stdoutLength)
        assertTrue(done.cut)
    }

    @Test
    fun allowExternalAppsOffIsARefusal() {
        val refused = Termux.outcome(
            mapOf(
                "err" to 1,
                "errmsg" to "RunCommandService requires `allow-external-apps` property to be set to `true` in `~/.termux/termux.properties` file.",
            ),
        )
        assertEquals(Termux.Outcome.Refused, refused)
        assertEquals(
            "Termux doesn't accept commands from other apps yet\nRun this in Termux, then try again:\n${TermuxMessages.ALLOW_COMMAND}",
            TermuxMessages.of(refused),
        )
        assertTrue("allow-external-apps=true" in TermuxMessages.ALLOW_COMMAND)
        assertTrue("termux-reload-settings" in TermuxMessages.ALLOW_COMMAND)
    }

    @Test
    fun anotherErrorIsItsFirstLine() {
        assertEquals(
            Termux.Outcome.Failed("Mandatory extra missing"),
            Termux.outcome(mapOf("err" to 1, "errmsg" to "\nMandatory extra missing\nVisit the wiki")),
        )
        assertEquals(Termux.Outcome.Failed("Termux sent no result"), Termux.outcome(null))
    }

    @Test
    fun eachMissingPieceSaysHowToFixIt() {
        assertEquals("Termux isn't installed\nGet it from F-Droid or from GitHub\nTap to open its F-Droid page", TermuxMessages.of(Termux.Outcome.NotInstalled))
        // A plugin's line has no tap.
        assertEquals("Termux isn't installed\nGet it from F-Droid or from GitHub", TermuxMessages.of(Termux.Outcome.NotInstalled, plugin = true))
        assertEquals("Permission needed to run commands in Termux\nTap to allow it", TermuxMessages.of(Termux.Outcome.NoPermission))
        // Only t asks for it, and t may be off: then typing t opens an app.
        assertEquals(
            "Permission needed to run commands in Termux\nTurn on t in Settings → Commands, if it is off\nThen type t at the prompt to allow it",
            TermuxMessages.of(Termux.Outcome.NoPermission, plugin = true),
        )
        assertEquals("Termux didn't answer in 60 seconds\nThe command may still be running there", TermuxMessages.of(Termux.Outcome.NoAnswer(60_000)))
        assertNull(TermuxMessages.of(Termux.Outcome.Done("", "", 0)))
        assertEquals("Exit code 2", TermuxMessages.exitCode(2))
        // Every first line fits a line of the log.
        for (o in listOf(Termux.Outcome.NotInstalled, Termux.Outcome.NoCommands, Termux.Outcome.NoPermission, Termux.Outcome.Refused)) {
            val first = TermuxMessages.of(o)!!.substringBefore('\n')
            assertTrue(first, first.length <= 52)
        }
    }

    /** The log shows the output without terminal colors, with the last state of a line a carriage return rewrote. */
    @Test
    fun theOutputIsCleanedForTheLog() {
        assertEquals("red plain", Termux.shown("\u001B[31mred\u001B[0m plain\n\n").text)
        assertEquals("100%", Termux.shown("10%\r50%\r100%").text)
        assertEquals("a\nb", Termux.shown("a\r\nb\r\n").text)
        assertEquals("title gone", Termux.shown("\u001B]0;tab title\u0007title gone").text)
        // The log's own style markers can't come in from outside.
        assertEquals("bold", Termux.shown(StyledText.wrap(StyledText.Style.BOLD, "bold")).text)
    }

    /** The manifest asks for Termux's permission and may see Termux (package visibility), in every build. */
    @Test
    fun theManifestHasThePermissionAndTheQuery() {
        val manifest = sourceFile("src/main/AndroidManifest.xml").readText()
        assertTrue("<uses-permission android:name=\"${Termux.PERMISSION}\" />" in manifest)
        assertTrue("<package android:name=\"${Termux.PACKAGE}\" />" in manifest)
        assertFalse(Termux.PERMISSION in sourceFile("src/play/AndroidManifest.xml").readText())
    }

    @Test
    fun longOutputKeepsItsEnd() {
        val long = (1..20_000).joinToString("\n") { "line $it" }
        val shown = Termux.shown(long)
        assertTrue(shown.text.length <= Termux.MAX_SHOWN)
        assertTrue(shown.text.endsWith("line 20000"))
        assertTrue(shown.text.startsWith("line "))
        assertTrue(shown.cut)
        assertEquals(Termux.Shown("short", cut = false), Termux.shown("short"))
    }
}
