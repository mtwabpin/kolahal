// LAST_UPDATED: [2026-12-25 Fri 01:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.LineButton
import com.mtwabpin.kolahal.data.LogContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a script's `ctx.actions` are read and stored ([HostApi.lineActions]), as the engines pass them: lists and maps. */
class LineActionsTest {
    private fun stored(raw: Any?) = HostApi.lineActions(raw, redact = { it })

    private fun refused(raw: Any?): String =
        assertThrows(IllegalArgumentException::class.java) { stored(raw) }.message.orEmpty()

    @Test
    fun aPillStoresAsBefore() {
        assertEquals(
            """[["Snooze 30 min","snooze 30"],["Done","done"]]""",
            stored(listOf(listOf("Snooze 30 min", "snooze 30"), mapOf("label" to "Done", "args" to "done"))),
        )
        // "button" is the pill, written out: it stores no style.
        assertEquals(
            """[["Done","done"]]""",
            stored(listOf(mapOf("label" to "Done", "args" to "done", "style" to "button"))),
        )
    }

    @Test
    fun aLinkStoresItsStyleAfterFormAndDanger() {
        val json = stored(
            listOf(
                listOf("Copy", "copy 1"),
                mapOf("label" to "Next definition", "args" to "--next 2 no cap", "style" to "link"),
            )
        )
        assertEquals("""[["Copy","copy 1"],["Next definition","--next 2 no cap",null,false,"link"]]""", json)
        assertEquals(
            listOf(LineButton("Copy", "copy 1"), LineButton("Next definition", "--next 2 no cap", link = true)),
            LogContext.buttonsOf(LogContext(mapOf(LogContext.ACTIONS to json!!))),
        )
        // With danger, the link still comes fifth.
        assertEquals(
            """[["Remove","rm 3",null,true,"link"]]""",
            stored(listOf(mapOf("label" to "Remove", "args" to "rm 3", "danger" to true, "style" to "link"))),
        )
    }

    @Test
    fun aStyleThatIsntOneSaysWhichWork() {
        val e = refused(listOf(listOf("A", "a"), mapOf("label" to "B", "args" to "b", "style" to "chip")))
        assertTrue(e, e.startsWith("ctx.actions: button 2: style must be \"button\" or \"link\""))
        assertTrue(e, "'chip'" in e)
        assertTrue(refused(listOf(mapOf("label" to "B", "style" to true))).contains("style must be"))
    }

    /** A button's args are never cut, as a widget's tap's aren't: a cut link would run with other args. */
    @Test
    fun argsOverTheMostAreAnError() {
        val most = "open " + "x".repeat(HostApi.MAX_ACTION_ARGS - 5)
        assertEquals("""[["Open","$most"]]""", stored(listOf(listOf("Open", most))))
        val e = refused(listOf(listOf("Open", most + "x")))
        assertEquals(
            "ctx.actions: button 1: args is over ${HostApi.MAX_ACTION_ARGS} characters: keep the long part in store and pass its key",
            e,
        )
        assertTrue(refused(listOf(mapOf("label" to "Open", "args" to most + "x"))).startsWith("ctx.actions: button 1: args is over"))
    }

    /** A form runs the plugin with its args on Save: without them, the button is an error, as on a widget. */
    @Test
    fun aFormGoesWithArgs() {
        val form = mapOf("button" to "Add", "fields" to listOf(mapOf("name" to "what", "kind" to "text")))
        assertEquals(
            "ctx.actions: button 2: form goes with args",
            refused(listOf(listOf("A", "a"), mapOf("label" to "Add", "form" to form))),
        )
        assertTrue(stored(listOf(mapOf("label" to "Add", "args" to "add", "form" to form)))!!.startsWith("""[["Add","add",{"""))
    }

    @Test
    fun styleIsANamedField() {
        val e = refused(listOf(mapOf("label" to "B", "stlye" to "link")))
        assertTrue(e, e.startsWith("ctx.actions: button 1: no field 'stlye'; use label, args, form, danger, style"))
    }

    /** A text cut at its limit never ends in half an emoji, which shows as a box: a button's words, and a feed item's summary. */
    @Test
    fun aCutTextKeepsItsEmojiWhole() {
        assertEquals("a".repeat(23), HostApi.storedAction("a".repeat(23) + "😀", "x", form = null, danger = false)[0])
        assertEquals("a".repeat(22) + "😀", HostApi.storedAction("a".repeat(22) + "😀😀", "x", form = null, danger = false)[0])
        assertEquals("a".repeat(278) + "…", RssParser.shortSummary("a".repeat(278) + "😀 and more"))
    }
}
