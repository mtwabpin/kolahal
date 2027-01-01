// REVIEWED: no
package com.mtwabpin.kolahal.web

import com.mtwabpin.kolahal.control.Speech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a web card's page speaks: one text at a time, stopped with its page's view, and each answered once. */
class WebVoiceTest {
    private class Begun(val text: String, val turn: Speech.Turn, val end: (WebAnswer) -> Unit)

    private val begun = mutableListOf<Begun>()
    private val stopped = mutableListOf<Speech.Turn>()
    private val answers = mutableListOf<Pair<Int, WebAnswer>>()
    private var inView = true
    private val voice = WebVoice(
        { inView },
        speak = { ask, turn, then -> begun += Begun(ask.text, turn, then) },
        stop = { stopped += it },
        answer = { number, answer -> answers += number to answer },
    )

    private val whole = WebAnswer(true, "true")
    private val cut = WebAnswer(true, "false")
    private fun say(number: Int, text: String) = voice.say(number, WebAsk.Speak(text, null))

    @Test
    fun aTextIsAnsweredOnceItIsSpoken() {
        say(1, "one")
        assertEquals(emptyList<Any>(), answers)
        begun.single().end(whole)
        say(2, "two")
        begun.last().end(WebAnswer.refused("no voice"))
        assertEquals(listOf(1 to whole, 2 to WebAnswer(false, "\"no voice\"")), answers)
        voice.hush(2)
        assertEquals("nothing is left to stop", emptyList<Any>(), stopped)
    }

    /** The newest waits until the first is off its thread. Those between never begin. */
    @Test
    fun aNewerTextStopsTheOneBeforeAndNoneQueues() {
        for (n in 1..4) say(n, "$n")
        assertEquals(listOf("1"), begun.map { it.text })
        assertEquals(listOf(begun[0].turn), stopped)
        assertEquals(listOf(1 to cut, 2 to cut, 3 to cut), answers)
        begun[0].end(cut)
        assertEquals(listOf("1", "4"), begun.map { it.text })
        begun[1].end(whole)
        assertEquals("each once", listOf(1 to cut, 2 to cut, 3 to cut, 4 to whole), answers)
    }

    /** Also a text that was asked for before the hush and comes after it, as what it was asked on was busy. */
    @Test
    fun hushStopsWhatWasAskedBeforeIt() {
        say(1, "one")
        voice.hush(3)
        say(3, "three")
        assertEquals(listOf(begun.single().turn), stopped)
        assertEquals(listOf(1 to cut, 3 to cut), answers)
        begun.single().end(cut)
        say(4, "four")
        assertEquals(listOf("one", "four"), begun.map { it.text })
    }

    @Test
    fun outOfViewNothingIsSpoken() {
        inView = false
        say(1, "one")
        assertEquals(emptyList<Any>(), begun)
        assertEquals(listOf(1 to cut), answers)
    }

    @Test
    fun whatIsWrongIsSaid() {
        fun wrong(text: String, language: String? = null, touched: Boolean = true) = WebVoice.wrong(WebAsk.Speak(text, language), touched)
        for (language in listOf(null, "en", "en-GB", "deu")) assertNull(language, wrong("a", language))
        assertNull(wrong("a".repeat(500)))
        assertTrue(wrong("a".repeat(501))!!.startsWith("The text is over 500 characters"))
        assertEquals("There is no text to speak", wrong(" \n"))
        for (language in listOf("", "en_GB", "?")) assertTrue(language, wrong("a", language)!!.startsWith("The language isn't one"))
        assertEquals("A page speaks only after a touch in its card", wrong("a", touched = false))
    }
}
