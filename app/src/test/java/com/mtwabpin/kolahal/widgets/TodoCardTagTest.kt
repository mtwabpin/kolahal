// LAST_UPDATED: [2026-12-17 Thu 10:44]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.ui.widgets.OwnCards
import com.mtwabpin.kolahal.ui.widgets.OwnDesigns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Tag ([TodoCardTag]): the tag whose todos the Todos card shows, All by default, kept with the card
 * ([PlacedWidget.tag]) in the saved list and in backups; the card's title and its words say it.
 */
class TodoCardTagTest {
    private fun todos(tag: String? = null, topDp: Int = 0) =
        PlacedWidget(null, WidgetSource.builtin(WidgetSource.TODOS), 0L, 176, 0, span = 12, column = 0, topDp = topDp, tag = tag)

    /** Only the built-in Todos card has the choice. */
    @Test
    fun onlyTheTodosCardOffersIt() {
        assertTrue(TodoCardTag.offered(WidgetSource.TODOS))
        listOf(WidgetSource.AGENDA, WidgetSource.BATTERY, WidgetSource.NOTES, null)
            .forEach { assertFalse("$it", TodoCardTag.offered(it)) }
    }

    /** It is the line's eighteenth field, written only when chosen; it round-trips, and each card has its own. */
    @Test
    fun theSavedListKeepsIt() {
        val all = listOf(todos(tag = "work"), todos(topDp = 400))
        val text = WidgetCodec.encode(all)
        assertEquals(
            listOf(
                "-|builtin:todos|0|176|0|panel|12|plain|0|0||||||||work",
                "-|builtin:todos|0|176|0|panel|12|plain|0|400",
            ),
            text.lines()
        )
        assertEquals(all, WidgetCodec.decode(text))
        assertFalse(WidgetCodec.start(text).changed)
        // A word that is no tag, and an app's widget, have none; a tag in capitals is read in lower case.
        assertNull(WidgetCodec.decode("-|builtin:todos|0|176|0|panel|12|plain|0|0||||||||4th").single().tag)
        assertNull(WidgetCodec.decode("5|com.a/.W|0|88|0|panel|6|plain|0|0||||||||work").single().tag)
        assertEquals("work", WidgetCodec.decode("-|builtin:todos|0|176|0|panel|12|plain|0|0||||||||Work").single().tag)
    }

    /** A backup carries it only when chosen, as `tag`, and reads it back, also through JSON; Undo after Reset puts it back. */
    @Test
    fun backupsCarryIt() {
        val all = listOf(todos(tag = "home"), todos(topDp = 400))
        val exported = WidgetCodec.export(all)
        assertEquals(listOf("home", null), exported.map { it[TodoCardTag.BACKUP] })
        assertFalse(exported[1].containsKey(TodoCardTag.BACKUP))
        assertEquals(all, WidgetCodec.fromExport(exported))
        @Suppress("UNCHECKED_CAST")
        val read = Json.parse(Json.stringify(exported)) as List<Map<String, Any?>>
        assertEquals(all, WidgetCodec.fromExport(read))
        assertEquals("home", todos().withOptionsOf(todos(tag = "home")).tag)
    }

    /** The card's title says its tag: "Todos · work"; its words when empty and for a screen reader too. */
    @Test
    fun theCardSaysItsTag() {
        assertEquals("Todos", TodoCardTag.title(null))
        assertEquals("Todos · work", TodoCardTag.title("work"))
        val list = listOf(Todo(1, "Send the report", false, tags = listOf("work")), Todo(2, "Call the bank", true, tags = listOf("work")))
        val card = OwnCards.todos(list, today = LocalDate.of(2026, 12, 17), tag = "work")
        assertEquals("Todos · work", card.base.title)
        assertEquals("No todos tagged work", OwnCards.todos(emptyList(), tag = "work").empty)
        assertEquals("No todos yet", OwnCards.todos(emptyList()).empty)
        assertEquals("Todos · work: 1 open", OwnCards.todosSaid(list, "work"))
        assertEquals("Todos: 1 open", OwnCards.todosSaid(list))
        assertTrue(OwnDesigns.nextSaid(OwnDesigns.nextTodos(list, tag = "work")).startsWith("Todos · work: 1 open"))
    }
}
