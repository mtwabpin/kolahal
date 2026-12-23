// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.pending
import com.mtwabpin.kolahal.terminal.commands.useCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch

class PipesTest {
    private fun lines(vararg t: String) =
        t.mapIndexed { i, s -> pending(LogKind.OUTPUT, s, ts = i.toLong()) }

    private fun run(stages: String, vararg t: String) =
        Pipes.apply(lines(*t), Pipes.split("x | $stages").drop(1)).getOrThrow().map { it.text }

    @Test
    fun splitOnlyOnKnownFilters() {
        assertEquals(listOf("help", "grep app", "head 3"), Pipes.split("help | grep app | head 3"))
        assertEquals(listOf("js a || b"), Pipes.split("js a || b"))
        assertEquals(listOf("lua return 1 | 2"), Pipes.split("lua return 1 | 2"))
    }

    /** The key bar's `|` adds no spaces. */
    @Test
    fun spacesAroundThePipeAreOptional() {
        for (line in listOf(
            "help|grep feed",
            "help |grep feed",
            "help| grep feed",
            "help | grep feed"
        )) {
            assertEquals(line, listOf("help", "grep feed"), Pipes.split(line))
        }
        // Still not a pipe: `||` is code, whatever follows it.
        assertEquals(listOf("js a ||grep"), Pipes.split("js a ||grep"))
        assertEquals(listOf("js a || grep"), Pipes.split("js a || grep"))
    }

    /** What worked before the spaces were optional means what it meant. */
    @Test
    fun aPipeWithNoSpaceBeforeItStaysInWordsKeptAsTyped() {
        assertEquals(listOf("help", "grep head|tail"), Pipes.split("help | grep head|tail"))
        assertEquals(
            listOf("help", "grep sort|count", "head 3"),
            Pipes.split("help | grep sort|count | head 3")
        )
        for (line in listOf(
            "lua print(x|count)",
            "js a|head",
            "=1|count",
            "echo \"a|head\"",
            "echo 'a|head'",
            "todo buy milk|sort stuff",
            "note a|head",
            "url https://x.test/?q=a|sort",
            "web https://x.test/?q=a|sort",
            "alias x = lua a|count",
            "config set keybar.row1 a|head",
        )) {
            assertEquals(line, listOf(line), Pipes.split(line))
        }
        // With a space before it, it's a filter, as it always was.
        assertEquals(listOf("help", "grep head", "tail"), Pipes.split("help | grep head |tail"))
        assertEquals(listOf("todo", "sort"), Pipes.split("todo |sort"))
    }

    @Test
    fun spacedPutsASpaceAroundEachFiltersPipe() {
        assertEquals("hf | head 5", Pipes.spaced("hf|head 5"))
        assertEquals("help | grep head|tail | sort", Pipes.spaced("help|grep head|tail | sort"))
        assertEquals("lua a|count", Pipes.spaced("lua a|count"))
        assertEquals("help", Pipes.spaced(" help "))
    }

    @Test
    fun grepIsCaseInsensitiveAndInvertible() {
        assertEquals(listOf("Apple", "pineapple"), run("grep apple", "Apple", "pear", "pineapple"))
        assertEquals(listOf("pear"), run("grep -v apple", "Apple", "pear", "pineapple"))
        assertEquals(
            "bad regex falls back to a literal",
            listOf("a(b"),
            run("grep a(", "a(b", "ab")
        )
    }

    /** A two-column row (help, config, script ls) is found by its description too. */
    @Test
    fun grepReadsTheDescriptionColumn() {
        val row = pending(LogKind.OUTPUT, "todo", LogContext.of(LogContext.DESC to "tasks"))
        val out = Pipes.apply(listOf(row) + lines("tasks aside", "other"), listOf("grep tasks"))
            .getOrThrow()
        assertEquals(listOf("todo", "tasks aside"), out.map { it.text })
        assertEquals(
            listOf("other"),
            Pipes.apply(listOf(row) + lines("other"), listOf("grep -v tasks")).getOrThrow()
                .map { it.text })
    }

    /** A row of `help` is found by the arguments under its description too. */
    @Test
    fun grepReadsTheArgumentsLine() {
        val row = pending(
            LogKind.OUTPUT,
            "ring",
            LogContext.of(
                LogContext.DESC to "Ringer mode",
                LogContext.ARGS to "normal · vibrate · silent"
            )
        )
        assertEquals(
            listOf("ring"),
            Pipes.apply(listOf(row) + lines("other"), listOf("grep vibrate")).getOrThrow()
                .map { it.text })
    }

    /** A use in `help <command>` puts its words in the prompt, up to the first one to fill in or choose. */
    @Test
    fun aUsePutsItsFixedWordsInThePrompt() {
        assertEquals("todo ", useCommand("todo"))
        assertEquals("todo done ", useCommand("todo done <n>"))
        assertEquals("script ", useCommand("script on|off <name>"))
        assertEquals("feed fetch ", useCommand("feed fetch [<id>]"))
    }

    @Test
    fun grepWithoutAPatternSaysHow() {
        for (stage in listOf("grep", "grep -v")) {
            val failure = Pipes.apply(lines("a"), listOf(stage)).exceptionOrNull()
            assertTrue(stage, failure is IllegalArgumentException)
            assertEquals(stage, "Usage: … | grep [-v] <pattern>", failure!!.message)
        }
    }

    /** A quick match gives its result; one that fails says why. */
    @Test
    fun aMatchWithinTheLimit() {
        val limit = MatchLimit(ms = 5_000, maxThreads = 2)
        assertEquals(2, limit.run { 1 + 1 })
        val failure =
            assertThrows(IllegalStateException::class.java) { limit.run<Int> { error("broken") } }
        assertEquals("broken", failure.message)
    }

    /**
     * A match that has given its answer has let go of its place: the next one, straight after, has
     * room. A place given back after the answer could still look taken (GitHub's runner hit it).
     */
    @Test
    fun aFinishedMatchFreesItsPlaceAtOnce() {
        val limit = MatchLimit(ms = 5_000, maxThreads = 1)
        repeat(5_000) { assertEquals(it, limit.run { it }) }
    }

    /** The real regex engine is native, so `GrepOnDeviceTest` runs a real pattern: this one just takes too long. */
    @Test
    fun aSlowMatchStopsBeingWaitedFor() {
        val release = CountDownLatch(1)
        val limit = MatchLimit(ms = 50, maxThreads = 2)
        try {
            val started = System.currentTimeMillis()
            val failure =
                assertThrows(IllegalArgumentException::class.java) { limit.run { release.await() } }
            assertTrue(failure.message!!, "too slow" in failure.message!!)
            assertTrue("not left waiting", System.currentTimeMillis() - started < 5_000)
        } finally {
            release.countDown()
        }
    }

    /** A native match can't be stopped, so slow ones can't pile up; as they end, there's room again. */
    @Test
    fun slowMatchesCantPileUp() {
        val release = CountDownLatch(1)
        val limit = MatchLimit(ms = 50, maxThreads = 2)
        try {
            repeat(2) { assertThrows(IllegalArgumentException::class.java) { limit.run { release.await() } } }
            val refused = assertThrows(IllegalArgumentException::class.java) { limit.run { } }
            assertTrue(refused.message!!, "still running" in refused.message!!)
        } finally {
            release.countDown()
        }
        var result: Result<Int>
        val until = System.currentTimeMillis() + 5_000
        do {
            result = runCatching { limit.run { 1 } }
        } while (result.isFailure && System.currentTimeMillis() < until)
        assertEquals(1, result.getOrThrow())
    }

    @Test
    fun headTailCountSortUniq() {
        assertEquals(listOf("1", "2"), run("head 2", "1", "2", "3"))
        assertEquals(listOf("3"), run("tail 1", "1", "2", "3"))
        assertEquals(listOf("2"), run("grep a | count", "a", "b", "ca"))
        assertEquals(listOf("a", "b", "c"), run("sort", "c", "a", "b"))
        assertEquals("either case", listOf("C", "b", "a"), run("sort -r", "b", "a", "C"))
        assertEquals("nothing to count", listOf("0"), run("grep z | count", "a", "b"))
        assertEquals(
            listOf("0"),
            Pipes.apply(emptyList(), listOf("wc")).getOrThrow().map { it.text })
        assertEquals(
            "ten without a number",
            (1..10).map { "l$it" },
            run("head", *(1..12).map { "l$it" }.toTypedArray())
        )
        assertEquals(listOf("a", "b"), run("uniq", "a", "a", "b"))
        // Every repeat, not only one next to its first, as Unix's uniq would.
        assertEquals(listOf("a", "b"), run("uniq", "a", "b", "a"))
    }

    /** Quotes and options as in a shell. `-i` and `-E` are the default. */
    @Test
    fun grepOptions() {
        val t = arrayOf("feed add", "feeds", "a|b", "note")
        assertEquals(listOf("feed add"), run("grep \"feed add\"", *t))
        assertEquals(listOf("feed add"), run("grep 'feed add'", *t))
        assertEquals(listOf("a|b", "note"), run("grep -vi FEED", *t))
        assertEquals(listOf("2"), run("grep -c feed", *t))
        assertEquals(listOf("2"), run("grep -vc feed", *t))
        assertEquals(listOf("feed add"), run("grep -w feed", *t))
        assertEquals(listOf("a|b"), run("grep -F a|b", *t))
        assertEquals("an option may come last", listOf("a|b", "note"), run("grep feed -v", *t))
        assertEquals("not an option", listOf("a -x b"), run("grep -x", "a -x b", "ab"))
        assertEquals(listOf("say \"hi\" \"you\""), run("grep \"hi\" \"you\"", "say \"hi\" \"you\"", "hi you"))
    }

    @Test
    fun sortByNumber() {
        assertEquals(listOf("2 b", "10 a", "100 c"), run("sort -n", "100 c", "10 a", "2 b"))
        assertEquals(listOf("100 c", "10 a", "2 b"), run("sort -rn", "10 a", "2 b", "100 c"))
        assertEquals(listOf("a", "b"), run("sort -u", "b", "a", "b"))
        assertEquals("no number first", listOf("x", "1"), run("sort -n", "1", "x"))
        // The second column of a row: its time or its size.
        fun row(name: String, detail: String) = pending(LogKind.OUTPUT, name, LogContext.of(LogContext.DESC to detail))
        fun sorted(vararg rows: Pair<String, String>) =
            Pipes.apply(rows.map { row(it.first, it.second) }, listOf("sort -n")).getOrThrow().map { it.text }
        assertEquals(listOf("c", "a", "b"), sorted("a" to "1h 5m", "b" to "2h", "c" to "50m"))
        assertEquals(listOf("7zip", "maps", "photos"), sorted("photos" to "1.2 GB", "maps" to "300 MB", "7zip" to "1,024 kB"))
    }

    @Test
    fun uniqCountsAndTacTurnsAround() {
        assertEquals(listOf("2 a", "1 b"), run("uniq -c", "a", "b", "a"))
        assertEquals(listOf("2 a", "1 b"), run("uniq -c | sort -rn", "b", "a", "a"))
        assertEquals(listOf("3", "2", "1"), run("tac", "1", "2", "3"))
    }

    /** `copy`, `share`, `note`, `search` and `tts` take the output, last in the line. */
    @Test
    fun whatTakesTheOutput() {
        assertEquals(listOf("help", "grep feed", "copy"), Pipes.split("help | grep feed | copy"))
        assertEquals(listOf("notes", "share"), Pipes.split("notes|share "))
        assertEquals(listOf("= 5*3", "copy"), Pipes.split("= 5*3 | copy"))
        assertEquals("copy", Pipes.taker(Pipes.split("help | grep feed | copy")))
        assertEquals(null, Pipes.taker(Pipes.split("help | grep copy")))
        assertEquals(null, Pipes.taker(listOf("copy")))
        // Not last, or in a text or code of its own: words.
        for (line in listOf("help | copy paper", "todo print it | copy", "note tea | share", "js a | copy", "alias n = notes | copy", "search dog | cat | share", "help || copy")) {
            assertEquals(line, listOf(line), Pipes.split(line))
        }
        assertEquals(listOf("help", "grep a|copy"), Pipes.split("help | grep a|copy"))
    }

    @Test
    fun theTextThatIsTaken() {
        assertEquals("a\nb", Pipes.text(lines("a", "b")))
        assertEquals("the hint stays out", "a", Pipes.text(lines("a") + pending(LogKind.INFO, "Tap one")))
        assertEquals("Todo added", Pipes.text(listOf(pending(LogKind.INFO, "Todo added"))))
        assertEquals("", Pipes.text(listOf(pending(LogKind.ERROR, "boom"))))
        // A row with its second column, and an answer's value alone.
        assertEquals("maps  1h 5m\nb", Pipes.text(listOf(pending(LogKind.OUTPUT, "maps", LogContext.of(LogContext.DESC to "1h 5m"))) + lines("b")))
        assertEquals("15", Pipes.text(listOf(pending(LogKind.OUTPUT, "15 of 5*3", LogContext.of(LogContext.COPY to "15")))))
    }

    @Test
    fun namesAfterAPipe() {
        fun names(line: String) = Pipes.offers(line)?.second?.map { it.first }
        assertEquals(Pipes.SHOWN + Pipes.TAKERS.keys, names("help | "))
        assertEquals(Pipes.SHOWN + Pipes.TAKERS.keys, names("help |"))
        assertEquals("help | grep feed | ", Pipes.offers("help | grep feed | c")?.first)
        assertEquals(listOf("count", "copy"), names("help | grep feed | c"))
        for (line in listOf("help", "help | grep ", "help | grep", "help | zz", "help ||", "todo a | c", "js a | c", "t ls | c", "= 1 | c", "|", "")) {
            assertEquals(line, null, names(line))
        }
    }

    @Test
    fun errorsPassThrough() {
        val input = lines("x") + pending(LogKind.ERROR, "boom", ts = 5)
        val out = Pipes.apply(input, listOf("grep nothing")).getOrThrow()
        assertEquals(listOf("boom"), out.map { it.text })
        // Ahead of what the filters leave, so it isn't cut away by head or tail.
        val mixed = lines("a") + pending(LogKind.ERROR, "boom", ts = 5) + lines("b", "c")
        assertEquals(
            listOf("boom", "c"),
            Pipes.apply(mixed, listOf("tail 1")).getOrThrow().map { it.text })
    }

    /** The command's own line isn't data either. */
    @Test
    fun theCommandLinePassesThrough() {
        val mixed = lines("a") + pending(LogKind.COMMAND, "help", ts = 5) + lines("b", "c")
        assertEquals(
            listOf("help"),
            Pipes.apply(mixed, listOf("grep nothing")).getOrThrow().map { it.text })
        assertEquals(
            listOf("help", "c"),
            Pipes.apply(mixed, listOf("tail 1")).getOrThrow().map { it.text })
        assertEquals(
            listOf("help", "3"),
            Pipes.apply(mixed, listOf("count")).getOrThrow().map { it.text })
    }

    @Test
    fun unknownStageFails() {
        assertTrue(Pipes.apply(lines("a"), listOf("grepx")).isFailure)
    }

    @Test
    fun headAndTailAcceptDashN() {
        val t = (1..12).map { "l$it" }.toTypedArray()
        assertEquals(listOf("l1", "l2", "l3"), run("head -n 3", *t))
        assertEquals(listOf("l11", "l12"), run("tail -n 2", *t))
        assertEquals(listOf("l1", "l2"), run("head -2", *t))
    }
}
