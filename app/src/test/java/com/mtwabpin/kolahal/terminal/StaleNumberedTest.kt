// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.terminal.commands.ProductivityCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which earlier lines the prompt's history leaves out because they named an item by its number ([Completer.staleNumbered]). */
class StaleNumberedTest {
    @Test
    fun everyTodoSubcommandThatTakesANumberIsLeftOut() {
        listOf(
            "todo done 3", "todo undo 3", "todo toggle 3", "todo edit 3 milk", "todo due 2 friday",
            "todo pin 3", "todo unpin 1", "todo tag 4 work", "todo untag 4 work",
            "todo rm 3", "todo remove 3", "todo delete 3", "todo pin #12",
        ).forEach { assertTrue(it, Completer.staleNumbered(it)) }
    }

    /** A new todo subcommand is either numbered or one of these, so the history can't miss it. */
    @Test
    fun everyTodoSubcommandIsSorted() {
        val unnumbered = setOf("add", "all", "clear")
        assertEquals(
            emptyList<String>(),
            ProductivityCommands.TODO_SUBCOMMANDS.filter { it !in unnumbered && it !in ProductivityCommands.TODO_NUMBERED },
        )
    }

    @Test
    fun notesRemindersGuiTodoAndFeedsAreLeftOut() {
        listOf(
            "notes rm 3", "notes remove 3", "notes delete 3",
            "remind rm 2", "remind cancel 2", "remind remove 2", "remind past rm 2", "remind past remove 2",
            "gui todo 2", "gui todo #12",
            "when rm 1", "when off 2 3", "when on #4", "when run 1",
            "feed rm 4", "feed delete 4", "feed read 4", "feed history 4 off", "feed notify 4 on", "feed tag 2 tech", "feed untag 2 tech",
        ).forEach { assertTrue(it, Completer.staleNumbered(it)) }
    }

    @Test
    fun linesWithoutANumberAreOffered() {
        listOf(
            "todo add buy 3 apples", "todo all", "notes grep 2024", "remind 10m tea", "feed read #tech",
            "gui todo", "open maps", "todo pinned 3", "when headset: volume 30",
        ).forEach { assertFalse(it, Completer.staleNumbered(it)) }
    }
}
