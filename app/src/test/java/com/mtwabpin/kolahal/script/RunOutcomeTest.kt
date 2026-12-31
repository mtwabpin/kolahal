// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a run that threw is reported: from what stopped it ([HostApi.stoppedBy]), not from the error's text. */
class RunOutcomeTest {
    private fun outcome(
        error: Throwable,
        stop: RunStop? = null,
        repl: Boolean = false,
        line: Int? = null,
        redact: (String) -> String = { it },
    ) = runOutcome("hn", error, stop, repl, redact, { line }, timeoutS = 60)

    private val denied = RunStop.Denied(ScriptAccess.INTERNET, "internet is off for this plugin")

    @Test
    fun anUnlistedHostSaysWhatItListsAndHowToAllowIt() {
        val stop = RunStop.Unlisted("example.com", listOf("api.a.com", "*.b.org"), "hn can't reach example.com")
        val o = outcome(java.io.IOException("hn:3: hn can't reach example.com"), stop, line = 3)
        assertEquals(
            "hn can't reach example.com\nIts @connects lists: api.a.com, *.b.org\nAdd the host to @connects to allow it",
            o.line,
        )
        assertEquals("stopped: can't reach example.com", o.status)
        assertTrue(o.extra.isEmpty())
        assertFalse(o.switchOff)
    }

    /** A plugin without the `@uses` line has no Internet switch to turn on: the line says what to write, with the call's place. */
    @Test
    fun aCallWithoutItsUsesLineSaysWhatToWrite() {
        val o = outcome(IllegalStateException("http.get needs a `-- @uses internet` line\nAdd it at the top of the plugin"), line = 3)
        assertEquals("hn: http.get needs a `-- @uses internet` line\nAdd it at the top of the plugin\nTap to edit line 3", o.line)
        assertFalse(o.switchOff)
    }

    /** A host beside one the line lists under the same domain: the line offers the `*.` for both. */
    @Test
    fun aHostBesideAListedOneOffersItsDomain() {
        val stop = RunStop.Unlisted(
            "thumb.wikimedia.org",
            listOf("*.wikipedia.org", "upload.wikimedia.org"),
            "wikipedia can't reach thumb.wikimedia.org",
        )
        assertEquals(
            "wikipedia can't reach thumb.wikimedia.org\nIts @connects lists: *.wikipedia.org, upload.wikimedia.org" +
                "\nAdd the host to @connects to allow it\nOr add *.wikimedia.org for every subdomain of wikimedia.org",
            unlistedLine(stop),
        )
        assertEquals("*.wikimedia.org", subdomainsOf("thumb.wikimedia.org", listOf("*.img.wikimedia.org")))
        // Nothing listed under the domain, a host of two parts, or an address: no `*.` offered.
        assertNull(subdomainsOf("thumb.wikimedia.org", listOf("*.wikipedia.org")))
        assertNull(subdomainsOf("example.com", listOf("api.example.com")))
        assertNull(subdomainsOf("10.0.0.2", listOf("10.0.0.1")))
        assertNull(subdomainsOf("::1", listOf("a.b.c")))
    }

    /**
     * `termux` not decided yet stopped a run you started: the offer to allow it is the only line, not
     * also "is off for this plugin". A timer's run has no offer, so it keeps its error line.
     */
    @Test
    fun anUndecidedItemIsAskedForOnce() {
        val termux = RunStop.Denied(HostApi.TERMUX, "Running commands in Termux is off for this plugin")
        assertTrue(askedInstead(termux, setOf(HostApi.TERMUX), asks = true))
        assertFalse(askedInstead(termux, setOf(HostApi.TERMUX), asks = false))
        // Switched off on purpose: the line says so.
        assertFalse(askedInstead(termux, emptySet(), asks = true))
        assertFalse(askedInstead(denied, setOf(HostApi.TERMUX), asks = true))
        assertFalse(askedInstead(RunStop.Timeout, setOf(HostApi.TERMUX), asks = true))
        assertFalse(askedInstead(null, setOf(HostApi.TERMUX), asks = true))
    }

    @Test
    fun aTimeoutSaysSo() {
        val o = outcome(IllegalStateException("plugin timed out after 60s"), RunStop.Timeout)
        assertEquals(RunOutcome("hn: timed out after 60s", "timeout"), o)
    }

    /** A request that asked for more time gives the run up to 120 s, and the line names the time it had. */
    @Test
    fun aTimeoutNamesTheTimeTheRunHad() {
        val start = 1_000_000L
        assertEquals(60L, limitSeconds(start, 0L))
        assertEquals(100L, limitSeconds(start, start + 100_000))
        // The host's clock starts a moment after the run's.
        assertEquals(120L, limitSeconds(start, start + 7 + HostApi.MAX_RUN_MS))
        val o = runOutcome("hn", RuntimeException("x"), RunStop.Timeout, false, { it }, { null }, limitSeconds(start, start + 120_000))
        assertEquals(RunOutcome("hn: timed out after 120s", "timeout"), o)
    }

    @Test
    fun aScriptsOwnErrorAboutATimeoutIsAnError() {
        val o = outcome(RuntimeException("plugin timed out"))
        assertEquals("hn: plugin timed out", o.line)
        assertEquals("error: plugin timed out", o.status)
    }

    @Test
    fun aSwitchThatIsOffSaysWhichWithATapToAllowIt() {
        val o = outcome(java.io.IOException("hn:3: internet is off for this plugin"), denied)
        assertEquals("hn: internet is off for this plugin\nTap to allow it", o.line)
        assertEquals("stopped: internet off", o.status)
        assertEquals(mapOf(LogContext.RUN to "plugin allow hn internet"), o.extra)
    }

    @Test
    fun aDenialTheScriptCaughtIsNotWhatEndedTheRun() {
        val o = outcome(RuntimeException("no stories"), denied)
        assertEquals("hn: no stories", o.line)
        assertEquals("error: no stories", o.status)
    }

    @Test
    fun aTimeoutAfterACaughtDenialIsATimeout() {
        assertEquals(
            "timeout",
            outcome(RuntimeException("internet is off for this plugin"), RunStop.Timeout).status
        )
    }

    @Test
    fun anErrorGivesItsFirstLineAndALineToEdit() {
        val message = "\nbad value\n    at main (hn.js:12)"
        val o = outcome(RuntimeException(message), line = 12)
        assertEquals("hn: bad value\nTap to edit line 12", o.line)
        assertEquals("error: bad value (line 12)", o.status)
        assertEquals(
            mapOf(LogContext.COPY to message, LogContext.LINE to "12"),
            o.extra
        )
    }

    /**
     * An API error gives the reason and the fix on the lines under its first. They follow it, two
     * at most, above the line to edit. A stack trace is left out. The status keeps the first line.
     */
    @Test
    fun theLinesUnderAnErrorFollowIt() {
        val o = outcome(
            RuntimeException("hn:4: status: no option colour\nOptions: progress, color, refresh\nstack traceback: …"),
            line = 4,
        )
        assertEquals("hn: status: no option colour\nOptions: progress, color, refresh\nTap to edit line 4", o.line)
        assertEquals("error: status: no option colour (line 4)", o.status)
        assertEquals("hn: a\nb\nc", outcome(RuntimeException("a\nb\nc\nd")).line)
        assertEquals("hn: a\nb", outcome(RuntimeException("a\nb\n\nc")).line)
        assertEquals("hn: a\nb", outcome(RuntimeException("a\nb\n    at f (hn.js:3)")).line)
    }

    /** A Lua error starts with where it happened. The line says the name once, and the line number at its end. */
    /** The error of a call of Kolahal's has no place in its text: the one kept beside it counts, and only for that error. */
    @Test
    fun aCallsErrorGetsItsPlace() {
        val said = "http.get: argument #1 must be a string"
        val failed = FailedCall(said, "hn:12:")
        assertEquals("hn:12: $said", placed(said, failed))
        assertEquals(ErrorPlace("forecast", 7), errorPlace(placed(said, FailedCall(said, "forecast:7:")), null, ScriptLang.LUA, "hn", listOf("forecast")))
        // The plugin caught it and ended in another, or threw it again from a line of its own.
        assertEquals("no stories", placed("no stories", failed))
        assertEquals("hn:40: $said", placed("hn:40: $said", failed))
        assertEquals(said, placed(said, null))
    }

    @Test
    fun aLuaErrorSaysTheNameOnce() {
        val message = "hn:12: attempt to index a nil value\nstack traceback: …"
        val o = outcome(RuntimeException(message), line = 12)
        assertEquals("hn: attempt to index a nil value\nTap to edit line 12", o.line)
        assertEquals("error: attempt to index a nil value (line 12)", o.status)
        // What is copied is the whole message, as Lua gave it.
        assertEquals(message, o.extra[LogContext.COPY])
        // An error thrown again has two places.
        assertEquals(
            "hn: no stories\nTap to edit line 40",
            outcome(RuntimeException("hn:40: hn:12: no stories"), line = 40).line
        )
        // Another script's place, or one inside the message, stays.
        assertEquals("hn: hnx:3: bad", outcome(RuntimeException("hnx:3: bad")).line)
        assertEquals("hn: see hn:3: here", outcome(RuntimeException("see hn:3: here")).line)
        // A message that is only the place keeps it: there is nothing else to say.
        assertEquals("hn: hn:12:", outcome(RuntimeException("hn:12:")).line)
    }

    /** Only a switch that stopped the run marks it: the card then leads to the Scripts screen. */
    @Test
    fun onlyASwitchThatStoppedTheRunMarksIt() {
        assertTrue(outcome(java.io.IOException("hn:3: internet is off for this plugin"), denied).switchOff)
        assertFalse(outcome(RuntimeException("no stories"), denied).switchOff)
        assertFalse(outcome(RuntimeException("plugin timed out after 60s"), RunStop.Timeout).switchOff)
        assertFalse(outcome(RuntimeException("bad value"), line = 12).switchOff)
    }

    @Test
    fun aReplRunHasNoLineToEdit() {
        val o = outcome(RuntimeException("bad value"), repl = true, line = 12)
        assertEquals("hn: bad value", o.line)
        assertEquals(mapOf(LogContext.COPY to "bad value"), o.extra)
    }

    @Test
    fun theMessageIsMasked() {
        val o = outcome(
            RuntimeException("GET https://x?key=s3cret failed"),
            redact = { it.replace("s3cret", "•••") })
        assertEquals("hn: GET https://x?key=••• failed", o.line)
        assertEquals("GET https://x?key=••• failed", o.extra[LogContext.COPY])
    }

    @Test
    fun noMessageGivesTheErrorsKind() {
        val o = outcome(IllegalArgumentException())
        assertEquals("hn: IllegalArgumentException", o.line)
        assertEquals(mapOf(LogContext.COPY to "IllegalArgumentException"), o.extra)
    }

    @Test
    fun aLongMessageIsCut() {
        val o = outcome(RuntimeException("x".repeat(500)))
        assertEquals("error: " + "x".repeat(ScriptRepository.STATUS_MAX), o.status)
    }
}
