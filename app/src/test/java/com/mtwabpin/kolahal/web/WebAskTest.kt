// REVIEWED: no
package com.mtwabpin.kolahal.web

import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.RunDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a web card's page may ask of home: how it is read, how it is answered, and how much of it there may be. */
class WebAskTest {
    private fun ask(text: String) = (WebSaid.read(text) as? WebSaid.Ask)?.ask

    @Test
    fun whatItAsksIsRead() {
        assertEquals(WebSaid.Ask(7, WebAsk.Get("a")), WebSaid.read("""{"ask":[7,"get","a"]}"""))
        assertEquals(WebAsk.Save("a", "b"), ask("""{"ask":[1,"set","a","b"]}"""))
        assertEquals(WebAsk.Save("a", null), ask("""{"ask":[1,"set","a",null]}"""))
        assertEquals(WebAsk.Query("SELECT 1", emptyList()), ask("""{"ask":[1,"query","SELECT 1",[]]}"""))
        assertEquals(WebAsk.Speak("a", "en"), ask("""{"ask":[1,"speak","a","en"]}"""))
        assertEquals(WebAsk.Speak("a", null), ask("""{"ask":[1,"speak","a",null]}"""))
        val query = ask("""{"ask":[1,"query","SELECT ?, ?, ?, ?",[1,"a",true,null]]}""") as WebAsk.Query
        assertEquals(listOf(1L, "a", 1L, null), RunDb.values(query.values, 4, pad = false))
    }

    @Test
    fun anythingElseIsNothing() {
        for (text in listOf(
            """{"ask":[]}""", """{"ask":[1]}""", """{"ask":["1","get","a"]}""", """{"ask":[1,"get"]}""", """{"ask":[1,"get",2]}""", """{"ask":[1,"get","a","b"]}""",
            """{"ask":[1,"set","a"]}""", """{"ask":[1,"set","a",1]}""", """{"ask":[1,"set",null,"a"]}""", """{"ask":[1,"set","a","b","c"]}""",
            """{"ask":[1,"query","SELECT 1"]}""", """{"ask":[1,"query","SELECT 1","a"]}""", """{"ask":[1,"exec","DELETE FROM a",[]]}""", """{"ask":[null,"get","a"]}""",
            """{"ask":[1,"speak","a"]}""", """{"ask":[1,"speak","a",1]}""", """{"ask":[1,"speak",null,null]}""",
            """{"ask":"get"}""", """{"ask":{"get":"a"}}""", """{"ask":[1,"get","a"],"run":"a"}""", """{"ask":[1,"get","a"]""",
        )) assertNull(text, WebSaid.read(text))
    }

    /** A value as large as a store takes is read, whatever is in it. Nothing else a page says may be that long. */
    @Test
    fun theLongestValueIsRead() {
        val value = "\\u0001".repeat(KvStore.MAX_VALUE)
        assertEquals(KvStore.MAX_VALUE, (ask("""{"ask":[1,"set","a","$value"]}""") as WebAsk.Save).value!!.length)
        assertNull(ask("""{"ask":[1,"set","a","${"a".repeat(WebAsk.MAX_LENGTH)}"]}"""))
        assertNull(WebSaid.read("""{"run":"$value"}"""))
    }

    /** A value that is no value of a statement is refused in the words a run gets. */
    @Test
    fun aListIsNoValue() {
        val query = ask("""{"ask":[1,"query","SELECT ?",[[1]]]}""") as WebAsk.Query
        val why = runCatching { RunDb.values(query.values, 1, pad = false) }.exceptionOrNull()?.message.orEmpty()
        assertTrue(why, why.startsWith("A list or a table can't be a value"))
    }

    // ---- the answer ----------------------------------------------------------------------------

    @Test
    fun anAnswerIsJson() {
        assertEquals(WebAnswer(true, "null"), WebAnswer.given(null))
        assertEquals("a \"b\"\n</script>", Json.decode(WebAnswer.given("a \"b\"\n</script>").json))
        val no = WebAnswer.refused("no such table: a")
        assertFalse(no.ok)
        assertEquals("no such table: a", Json.decode(no.json))
        assertEquals(WebAnswer(true, "[]"), WebAnswer.rows(emptyList()))
        assertEquals("""[{"n":1}]""", WebAnswer.rows(listOf(mapOf("n" to 1L))).json)
        assertEquals("""[{"n":null}]""", WebAnswer.rows(listOf(mapOf("n" to null))).json)
    }

    @Test
    fun rowsThatDontFitAreRefused() {
        fun why(rows: List<Map<String, Any?>>) = runCatching { WebAnswer.rows(rows) }.exceptionOrNull()?.message.orEmpty()
        assertTrue(why(listOf(mapOf("n" to Long.MAX_VALUE))).startsWith("n has a number too large for JavaScript"))
        val row = mapOf<String, Any?>("a".repeat(1_000) to 1L)
        assertEquals("", why(List(2_000) { row }))
        assertTrue(why(List(2_001) { row }).startsWith("The names of the columns take over 2 MB"))
    }

    // ---- how much ------------------------------------------------------------------------------

    @Test
    fun aSecondHasSoManyCalls() {
        val limits = WebLimits()
        repeat(WebLimits.MAX_SECOND) { assertNull(limits.ask(5_000L + it, 10)) }
        assertTrue(limits.ask(5_999, 10)!!.startsWith("Over 100 calls in a second"))
        assertNull("another second", limits.ask(6_000, 10))
    }

    @Test
    fun aMinuteHasSoManySavesAndMegabytes() {
        val limits = WebLimits()
        repeat(WebLimits.MAX_SAVES) { assertNull(limits.save(it * 100L)) }
        assertTrue(limits.save(59_999)!!.startsWith("Over 120 saves in a minute"))
        assertNull("another minute", limits.save(60_000))

        val mb = 1024 * 1024
        repeat(8) { assertNull(limits.ask(it * 2_000L, mb)) }
        assertTrue(limits.ask(20_000, 1)!!.startsWith("Over 8 MB in a minute"))
        assertNull(limits.ask(60_000, mb))
        assertNotNull("one alone", WebLimits().ask(0, 8 * mb + 1))
    }

    /** Asks have a count of their own: they don't stop a page as its other messages would, until there are far more. */
    @Test
    fun asksAreCountedApart() {
        val gate = WebGate()
        repeat(WebGate.MAX_ASKS) { assertFalse(gate.floods(1_000, ask = true)) }
        assertFalse(gate.floods(1_000))
        assertTrue(gate.floods(1_000, ask = true))
        assertFalse(gate.floods(2_000, ask = true))
        assertTrue(WebSaid.asks("""{"ask":[1,"get","a"]}"""))
        for (text in listOf(null, "", """{"run":"a"}""", """ {"ask":[1,"get","a"]}""")) assertFalse(WebSaid.asks(text))
    }

    /** The page's own code keeps to what is read here, so none of its promises is left without an answer. */
    @Test
    fun thePagesCodeHasTheSameLimits() {
        val page = WebPage.of("", "", null)
        for (part in listOf(
            "async get(key)", "async set(key,value)", "async query(sql,values)", "async speak(text,language)", "send({ask:[++asked,name,...a]})",
            "s.length>${WebAsk.MAX_LENGTH})", "asks.size>=${WebLimits.MAX_WAITING})", "Use JSON.stringify",
        )) assertTrue(part, part in page)
        // As the page's own code writes one: read as it is.
        assertNotNull(ask("""{"ask":[1,"get","a"]}"""))
    }
}
