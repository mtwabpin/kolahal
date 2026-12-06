// LAST_UPDATED: [2026-12-04 Fri 15:32]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.logEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.random.Random

/** ↑ history kept up to date from the new lines, as reading it again from the log would give it. */
class HistoryMergeTest {
    private var id = 0L
    private fun line(kind: LogKind, text: String) = logEntry(kind, text, id = ++id)
    private fun command(text: String) = line(LogKind.COMMAND, text)

    /** A command typed for an app of the private space with [serial]. */
    private fun privateCommand(text: String, serial: Long = SPACE) =
        logEntry(LogKind.COMMAND, text, ctx = LogContext.of(LogContext.USER to serial.toString()), id = ++id)

    /**
     * What [com.mtwabpin.kolahal.data.LogRepository.commandHistory] reads: each command once, by its
     * newest line that a locked private space ([locked]) doesn't hide.
     */
    private fun read(lines: List<LogEntry>, limit: Int, locked: Set<Long> = emptySet()) =
        lines.filter { it.kind == LogKind.COMMAND && it.ctx.userSerial !in locked }
            .groupBy { it.text }.entries.sortedByDescending { e -> e.value.maxOf { it.id } }
            .map { it.key }.take(limit)

    @Test
    fun aNewCommandComesFirst() {
        val old = listOf("ls", "apps")
        assertEquals(
            listOf("torch on", "ls", "apps"),
            withNewCommands(old, listOf(command("torch on"), line(LogKind.INFO, "Torch on")))
        )
    }

    /** Typed again, it moves up, and is there once. */
    @Test
    fun aRepeatedCommandMovesUp() {
        assertEquals(
            listOf("apps", "ls"),
            withNewCommands(listOf("ls", "apps"), listOf(command("apps")))
        )
    }

    /** The newest of several new ones first. */
    @Test
    fun severalNewOnesNewestFirst() {
        assertEquals(
            listOf("b", "a", "ls"),
            withNewCommands(
                listOf("ls"),
                listOf(command("a"), command("b"), command("a"), command("b"))
            )
        )
    }

    /** Only output came: nothing to change, and the list is the one there was. */
    @Test
    fun outputAloneChangesNothing() {
        val old = listOf("ls")
        assertSame(
            old,
            withNewCommands(old, listOf(line(LogKind.OUTPUT, "x"), line(LogKind.SCRIPT, "y")))
        )
        assertSame(old, withNewCommands(old, emptyList()))
    }

    @Test
    fun itKeepsToTheLimit() {
        assertEquals(
            listOf("d", "c", "a"),
            withNewCommands(listOf("a", "b"), listOf(command("c"), command("d")), limit = 3)
        )
    }

    /** A command typed for a locked private space's app is left out; with the space unlocked, it comes first. */
    @Test
    fun aLockedSpacesCommandIsLeftOut() {
        val old = listOf("ls")
        val fresh = listOf(privateCommand("open signal -s"))
        assertSame(old, withNewCommands(old, fresh, locked = setOf(SPACE)))
        assertEquals(listOf("open signal -s", "ls"), withNewCommands(old, fresh))
        // Another space being locked doesn't hide it.
        assertEquals(listOf("open signal -s", "ls"), withNewCommands(old, fresh, locked = setOf(SPACE + 1)))
    }

    /** The same words typed otherwise stay in the history, at their own place. */
    @Test
    fun theSameWordsTypedOtherwiseStay() {
        assertEquals(
            listOf("ls", "maps"),
            withNewCommands(listOf("ls", "maps"), listOf(privateCommand("maps")), locked = setOf(SPACE))
        )
        assertEquals(
            listOf("maps"),
            withNewCommands(emptyList(), listOf(command("maps"), privateCommand("maps")), locked = setOf(SPACE))
        )
    }

    /** Against reading the whole log again: any log, cut anywhere into what was read and what came after. */
    @Test
    fun itIsWhatReadingAgainGives() {
        val random = Random(4)
        repeat(500) {
            id = 0
            val words = listOf("ls", "apps", "torch", "date", "calc 1+1", "open maps", "notes", "x")
            val log = List(random.nextInt(0, 60)) {
                if (random.nextInt(3) == 0) line(
                    LogKind.OUTPUT,
                    "out"
                ) else command(words[random.nextInt(words.size)])
            }
            val limit = random.nextInt(1, 10)
            val cut = random.nextInt(0, log.size + 1)
            val history = read(log.take(cut), limit)
            assertEquals(
                "cut at $cut, limit $limit",
                read(log, limit),
                withNewCommands(history, log.drop(cut), limit)
            )
        }
    }

    /** The same with a locked private space: some commands were typed for its apps, some of them in other words too. */
    @Test
    fun itIsWhatReadingAgainGivesWithALockedSpace() {
        val random = Random(5)
        val locked = setOf(SPACE)
        repeat(500) {
            id = 0
            val words = listOf("ls", "maps", "open signal -s", "date", "notes")
            val log = List(random.nextInt(0, 60)) {
                val text = words[random.nextInt(words.size)]
                when (random.nextInt(4)) {
                    0 -> line(LogKind.OUTPUT, "out")
                    1 -> privateCommand(text)
                    else -> command(text)
                }
            }
            val limit = random.nextInt(1, 10)
            val cut = random.nextInt(0, log.size + 1)
            val history = read(log.take(cut), limit, locked)
            assertEquals(
                "cut at $cut, limit $limit",
                read(log, limit, locked),
                withNewCommands(history, log.drop(cut), limit, locked)
            )
        }
    }

    private companion object {
        /** The serial of the private space in these tests. */
        const val SPACE = 77L
    }
}
