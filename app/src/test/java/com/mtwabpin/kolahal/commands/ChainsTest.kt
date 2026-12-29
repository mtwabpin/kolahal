// REVIEWED: no
package com.mtwabpin.kolahal.commands

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ChainsTest {
    @Test
    fun splitsAtEachAnd() {
        assertEquals(listOf("wifi on", "feed read"), Chains.split("wifi on && feed read"))
        assertEquals(listOf("a", "b", "c"), Chains.split("a && b && c"))
        assertEquals(listOf("echo hi"), Chains.split("echo hi"))
    }

    /** As in a shell, the spaces around `&&` are optional, and extra ones are dropped. */
    @Test
    fun spacesAroundAndAreOptional() {
        for (line in listOf("a&&b", "a &&b", "a&& b", "a   &&   b", " a && b ")) {
            assertEquals(line, listOf("a", "b"), Chains.split(line))
        }
    }

    /** A pipe stays in its own command: `(help | grep feed) && feeds`. */
    @Test
    fun aPipeStaysInItsCommand() {
        assertEquals(listOf("help | grep feed", "feeds"), Chains.split("help | grep feed && feeds"))
        assertEquals(listOf("feeds", "help | grep feed | head 3"), Chains.split("feeds && help | grep feed | head 3"))
    }

    @Test
    fun andInQuotesIsText() {
        assertEquals(listOf("note \"milk && eggs\""), Chains.split("note \"milk && eggs\""))
        assertEquals(listOf("note 'milk && eggs'", "echo done"), Chains.split("note 'milk && eggs' && echo done"))
        // A quote opens only at the start of a word: an apostrophe in a word is a letter.
        assertEquals(listOf("note don't forget", "echo done"), Chains.split("note don't forget && echo done"))
        // A quote right after the `&&` opens too.
        assertEquals(listOf("echo a", "\"b && c\""), Chains.split("echo a &&\"b && c\""))
        // An unclosed quote runs to the end of the line.
        assertEquals(listOf("note \"milk && eggs"), Chains.split("note \"milk && eggs"))
    }

    @Test
    fun aSingleAmpersandIsText() {
        assertEquals(listOf("url https://x.test/?a=1&b=2"), Chains.split("url https://x.test/?a=1&b=2"))
        assertEquals(listOf("echo a & b"), Chains.split("echo a & b"))
        assertEquals(listOf("echo a&b", "echo c"), Chains.split("echo a&b && echo c"))
    }

    /** `a &&`, `&& b` and `a && && b` have an empty command, which the processor refuses. */
    @Test
    fun emptyCommandsAreEmptyStrings() {
        assertEquals(listOf("a", ""), Chains.split("a &&"))
        assertEquals(listOf("", "b"), Chains.split("&& b"))
        assertEquals(listOf("a", "", "b"), Chains.split("a && && b"))
        assertEquals(listOf("", ""), Chains.split("&&"))
    }

    /** An alias's definition and JavaScript keep `&&`, to the end of the line. */
    @Test
    fun aliasAndJsKeepTheRest() {
        assertEquals(listOf("alias morning = wifi on && feed read"), Chains.split("alias morning = wifi on && feed read"))
        assertEquals(listOf("js a && b"), Chains.split("js a && b"))
        assertEquals(listOf("echo hi", "js a && b && c"), Chains.split("echo hi && js a && b && c"))
        assertEquals(listOf("echo hi", "alias m = a && b"), Chains.split("echo hi && alias m = a && b"))
        assertEquals(listOf("echo hi", "when headset: open music && mp"), Chains.split("echo hi && when headset: open music && mp"))
        // Lua has no `&&`: it is split there.
        assertEquals(listOf("lua print(1)", "echo done"), Chains.split("lua print(1) && echo done"))
    }

    @Test
    fun lastStartIsAfterTheLastAnd() {
        assertNull(Chains.lastStart("wifi on"))
        assertEquals(10, Chains.lastStart("wifi on &&"))
        assertEquals(" spo", "wifi on && spo".substring(Chains.lastStart("wifi on && spo")!!))
        assertEquals(" c", "a && b && c".substring(Chains.lastStart("a && b && c")!!))
        assertNull(Chains.lastStart("note \"a && b"))
    }

    // ---- running ---------------------------------------------------------------------------

    /** A run of [parts] where [outcome] says how each ended; the later parts run on another thread, as home does. */
    private class Run(private val outcome: (String) -> Chains.Ended) {
        val ran: MutableList<String> = Collections.synchronizedList(ArrayList())
        private val pending = ArrayList<Thread>()

        fun go(vararg parts: String): List<String> {
            Chains.run(parts.toList(), start = { ran += it; outcome(it) }, later = { rest ->
                synchronized(pending) {
                    pending += Thread { runBlocking { rest() } }.also { it.start() }
                }
            })
            // Each later part may hand on to another thread in turn.
            while (true) {
                val next = synchronized(pending) { pending.removeFirstOrNull() } ?: break
                next.join(5_000)
            }
            return ran.toList()
        }
    }

    @Test
    fun runsEachInOrderWhileTheyWork() {
        assertEquals(listOf("a", "b", "c"), Run { Chains.Ended.Ok }.go("a", "b", "c"))
    }

    @Test
    fun stopsAtTheFirstFailure() {
        val run = Run { if (it == "b") Chains.Ended.Failed else Chains.Ended.Ok }
        assertEquals(listOf("a", "b"), run.go("a", "b", "c", "d"))
        assertEquals(listOf("b"), Run { Chains.Ended.Failed }.go("b", "c"))
    }

    /** A command whose work ends later (a script run): the next one starts only after it, and only if it worked. */
    @Test
    fun waitsForWorkThatEndsLater() {
        val events = Collections.synchronizedList(ArrayList<String>())
        val scriptDone = CountDownLatch(1)
        val run = Run {
            events += "start $it"
            if (it == "script") Chains.Ended.Later {
                // The script prints its line after a while, on its own.
                Thread.sleep(200)
                events += "script printed"
                scriptDone.countDown()
                true
            } else Chains.Ended.Ok
        }
        assertEquals(listOf("echo a", "script", "echo b"), run.go("echo a", "script", "echo b"))
        assertEquals(listOf("start echo a", "start script", "script printed", "start echo b"), events)
        assertEquals(true, scriptDone.await(1, TimeUnit.SECONDS))
    }

    @Test
    fun workThatFailsLaterStopsTheRest() {
        val run = Run { if (it == "script") Chains.Ended.Later { false } else Chains.Ended.Ok }
        assertEquals(listOf("echo a", "script"), run.go("echo a", "script", "echo b", "echo c"))
    }

    /** Nothing comes after the last command, so its work isn't waited for. */
    @Test
    fun theLastCommandsWorkIsNotAwaited() {
        var waited = false
        val run = Run { if (it == "script") Chains.Ended.Later { waited = true; true } else Chains.Ended.Ok }
        assertEquals(listOf("echo a", "script"), run.go("echo a", "script"))
        assertEquals(false, waited)
    }

    /** Two commands in a row that end later: each waits for the one before. */
    @Test
    fun severalLaterCommandsHandOnInTurn() {
        val run = Run { if (it.startsWith("script")) Chains.Ended.Later { true } else Chains.Ended.Ok }
        assertEquals(listOf("script 1", "script 2", "echo"), run.go("script 1", "script 2", "echo"))
    }
}
