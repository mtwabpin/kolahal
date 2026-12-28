// LAST_UPDATED: [2026-12-28 Mon 18:20]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetJson
import org.junit.Assert.assertEquals
import org.junit.Test

/** A script's buttons under its line, as the line's context keeps them ([LogContext.buttonsOf]). */
class LineButtonsTest {
    private fun ctx(actions: String) = LogContext(mapOf(LogContext.ACTIONS to actions))

    private val form = WidgetForm(
        title = "Snooze",
        fields = listOf(
            FormField.Number("minutes", value = 30.0, min = 1.0, max = 600.0, unit = "min"),
            FormField.Choice("why", choices = listOf(FormField.Choice.Option("busy", "Busy"))),
        ),
    )

    @Test
    fun aPlainButtonIsALabelAndItsArgs() {
        val c = ctx("""[["Snooze 30 min","snooze 30"],["Done","done"]]""")
        assertEquals(listOf(LineButton("Snooze 30 min", "snooze 30"), LineButton("Done", "done")), LogContext.buttonsOf(c))
        assertEquals(listOf("Snooze 30 min" to "snooze 30", "Done" to "done"), LogContext.actionsOf(c))
    }

    @Test
    fun aButtonWithAFormOrDanger() {
        val json = Json.stringify(
            listOf(
                listOf("Snooze", "snooze", WidgetJson.formMap(form), false),
                listOf("Delete", "delete 3", null, true),
            )
        )
        assertEquals(
            listOf(LineButton("Snooze", "snooze", form), LineButton("Delete", "delete 3", danger = true)),
            LogContext.buttonsOf(ctx(json)),
        )
        // The older reader sees each as its label and args.
        assertEquals(listOf("Snooze" to "snooze", "Delete" to "delete 3"), LogContext.actionsOf(ctx(json)))
    }

    /** A link button keeps its style as a fifth element; a line from before styles has none, and its buttons are pills. */
    @Test
    fun aLinkButtonAndOlderLines() {
        val c = ctx("""[["Copy","copy 1"],["Next definition","--next 2 no cap",null,false,"link"]]""")
        assertEquals(
            listOf(LineButton("Copy", "copy 1"), LineButton("Next definition", "--next 2 no cap", link = true)),
            LogContext.buttonsOf(c),
        )
        assertEquals(listOf("Copy" to "copy 1", "Next definition" to "--next 2 no cap"), LogContext.actionsOf(c))
        // A style it doesn't know is a pill, and so are the four-element buttons older lines keep.
        assertEquals(
            listOf(LineButton("A", "a", danger = true), LineButton("B", "b")),
            LogContext.buttonsOf(ctx("""[["A","a",null,true],["B","b",null,false,"chip"]]""")),
        )
    }

    @Test
    fun aButtonWhoseFormCantBeReadIsLeftOut() {
        val c = ctx("""[["Snooze","snooze",{"fields":[{"name":"x"}]},false],["Done","done"]]""")
        assertEquals(listOf(LineButton("Done", "done")), LogContext.buttonsOf(c))
    }

    @Test
    fun nothingThatCantBeRead() {
        assertEquals(emptyList<LineButton>(), LogContext.buttonsOf(LogContext()))
        assertEquals(emptyList<LineButton>(), LogContext.buttonsOf(ctx("not json")))
        assertEquals(listOf(LineButton("A", "a")), LogContext.buttonsOf(ctx("""[["  ","x"],"y",["A","a"]]""")))
    }

    /** A line written again by its run keeps the button that was tapped, but only while it has the same buttons. */
    @Test
    fun theTappedButtonStaysDone() {
        val same = """[["Snooze","snooze"],["Off","off"]]"""
        val before = LogContext.of(LogContext.ACTIONS to same, LogContext.ACTION_DONE to "1")
        fun after(vararg pairs: Pair<String, String?>) = LogContext.of(*pairs).keepingDone(before).values[LogContext.ACTION_DONE]
        assertEquals("1", after(LogContext.ACTIONS to same, LogContext.BODY to "new words"))
        assertEquals(null, after(LogContext.ACTIONS to """[["Other","other"]]"""))
        assertEquals(null, after(LogContext.BODY to "no buttons"))
        assertEquals("0", after(LogContext.ACTIONS to same, LogContext.ACTION_DONE to "0"))
        assertEquals(null, LogContext.of(LogContext.ACTIONS to same).keepingDone(LogContext.of(LogContext.ACTIONS to same)).values[LogContext.ACTION_DONE])
    }
}
