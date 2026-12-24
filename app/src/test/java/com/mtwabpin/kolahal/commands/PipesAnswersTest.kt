// LAST_UPDATED: [2026-12-24 Thu 14:59]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.calls.CallEvents
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.pending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** What `Pipes` reads with Lab's Answers ([Lab.Feature.ANSWERS]). PipesTest has what it reads without. */
class PipesAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private fun lines(vararg t: String) =
        t.mapIndexed { i, s -> pending(LogKind.OUTPUT, s, ts = i.toLong()) }

    private fun run(stages: String, vararg t: String) =
        Pipes.apply(lines(*t), Pipes.split("x | $stages").drop(1)).getOrThrow().map { it.text }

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
        // After a filter, or with no words, there is no text left for it to be in.
        assertEquals(listOf("remind", "grep tea", "copy"), Pipes.split("remind | grep tea | copy"))
        assertEquals(listOf("todo tea", "head 1", "share"), Pipes.split("todo tea | head 1 | share"))
        assertEquals(listOf("todo", "copy"), Pipes.split("todo | copy"))
        assertEquals("no space before it: the text, as with a filter", listOf("todo|copy"), Pipes.split("todo|copy"))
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
        assertEquals(listOf("count", "copy"), names("remind | grep tea | c"))
        assertEquals(listOf("count", "copy"), names("todo | c"))
        for (line in listOf("help", "help | grep ", "help | grep", "help | zz", "help ||", "todo a | c", "js a | c", "t ls | c", "= 1 | c", "|", "")) {
            assertEquals(line, null, names(line))
        }
    }

    /** A pipe that a line of somebody else's words went through: what is made of it keeps the mark, a copy, a search, a note. */
    @Test
    fun linesOfPeopleAreKnown() {
        fun line(source: String?, vararg ctx: Pair<String, String?>) = pending(LogKind.SCRIPT, "x").copy(source = source, ctx = LogContext.of(*ctx))
        val own = line("weather", LogContext.COPY to "x")
        assertFalse(Pipes.ofPeople(listOf(own)) { false })
        assertFalse(Pipes.ofPeople(emptyList()) { true })
        for (theirs in listOf(
            line("Chat", KolahalNotificationListener.CTX_KEY to "0|chat|1"),
            line(CallEvents.SOURCE),
            line(null, LogContext.PHONE to "+15550122"),
            line(null, LogContext.PERSONAL to "1"),
        )) assertTrue(theirs.toString(), Pipes.ofPeople(listOf(own, theirs)) { false })
        // An app's line from the private space, too.
        assertTrue(Pipes.ofPeople(listOf(line("Chat", LogContext.USER to "11"))) { it == 11L })
        assertFalse(Pipes.ofPeople(listOf(line("Chat", LogContext.USER to "10"))) { it == 11L })
    }
}
