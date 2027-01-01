// REVIEWED: no
package com.mtwabpin.kolahal.control

import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.control.Tts.Ask
import com.mtwabpin.kolahal.data.Keys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** `tts`: what its words ask for, the pieces of a long text, and the voice. */
class TtsTest {
    @Test
    fun itsOwnWordsCountOnlyAlone() {
        assertNull(Tts.parse("  "))
        assertEquals(Ask.Stop, Tts.parse("stop"))
        assertEquals(Ask.Stop, Tts.parse(" STOP "))
        assertEquals(Ask.Say("stop the car"), Tts.parse("stop the car"))
        assertEquals(Ask.Voices, Tts.parse("voices"))
        assertEquals(Ask.Voices, Tts.parse("voice"))
        assertEquals(Ask.Say("voices of spring"), Tts.parse("voices of spring"))
        assertEquals(Ask.Settings, Tts.parse("settings"))
        assertEquals(Ask.Say("Hello, I'm here"), Tts.parse("Hello, I'm here"))
    }

    @Test
    fun aTextInQuotesIsSpoken() {
        assertEquals(Ask.Say("stop"), Tts.parse("\"stop\""))
        assertEquals(Ask.Say("speed 2"), Tts.parse("'speed 2'"))
        assertNull(Tts.parse("\"\""))
    }

    @Test
    fun voiceAndSpeedTakeOneWord() {
        assertEquals(Ask.Voice("en-GB"), Tts.parse("voice en-GB"))
        assertEquals(Ask.Voice("English (America)"), Tts.parse("voice \"English (America)\""))
        assertEquals(Ask.Voice(null), Tts.parse("voice default"))
        assertEquals(Ask.Say("voice of reason"), Tts.parse("voice of reason"))
        assertEquals(Ask.Speed(null), Tts.parse("speed"))
        assertEquals(Ask.Speed(1.5), Tts.parse("speed 1.5"))
        assertEquals(Ask.Say("speed limit"), Tts.parse("speed limit"))
    }

    /** A plugin may speak and stop, but not change a setting or open Android's settings. */
    @Test
    fun aScriptMaySpeakButNotSet() {
        for (ok in listOf("tts hello", "tts stop", "tts", "tts voices", "tts speed", "tts \"voice default\"")) {
            assertFalse(ok, InstantRun.isSensitive(ok))
        }
        for (no in listOf("tts voice en-GB", "tts voice default", "tts speed 2", "tts settings", "echo a && tts speed 2")) {
            assertTrue(no, InstantRun.isSensitive(no))
        }
    }

    @Test
    fun aShortTextIsOnePiece() {
        assertEquals(listOf("One. Two."), Tts.split(" One. Two. ", 9))
        assertEquals(emptyList<String>(), Tts.split(" ", 9))
    }

    @Test
    fun aLongTextIsSplitAtSentenceEnds() {
        assertEquals(listOf("One two. Three!", "Four five six."), Tts.split("One two. Three! Four five six.", 20))
        // The mark is the last character that fits.
        assertEquals(listOf("One.", "Two."), Tts.split("One. Two.", 4))
        assertEquals(listOf("He said \"no.\"", "Then he left."), Tts.split("He said \"no.\" Then he left.", 16))
        // A dot inside a number ends nothing.
        assertEquals(listOf("It costs", "3.50 now"), Tts.split("It costs 3.50 now", 11))
    }

    @Test
    fun withoutASentenceEndItIsSplitAtASpaceOrWhereItIsFull() {
        assertEquals(listOf("one two", "three"), Tts.split("one two three", 9))
        assertEquals(listOf("abcd", "efgh", "ij"), Tts.split("abcdefghij", 4))
        // An emoji is two characters, which stay together.
        assertEquals(listOf("abc", "\uD83D\uDE00d"), Tts.split("abc\uD83D\uDE00d", 4))
    }

    @Test
    fun noPieceIsLongerThanTheLimit() {
        val text = "Some words, and more of them. ".repeat(500)
        val parts = Tts.split(text, 400)
        assertTrue(parts.all { it.length in 1..400 })
        assertEquals(text.trim(), parts.joinToString(" "))
    }

    private val us = Tts.Voice("en-us-a", Locale.US, offline = true, quality = 300)
    private val usBetter = Tts.Voice("en-us-b", Locale.US, offline = true, quality = 400)
    private val gb = Tts.Voice("en-gb-a", Locale.UK, offline = true, quality = 500)
    private val network = Tts.Voice("en-us-network", Locale.US, offline = false, quality = 500)
    private val german = Tts.Voice("de-a", Locale.forLanguageTag("deu"), offline = true, quality = 300)
    private val all = listOf(us, usBetter, gb, network, german)

    @Test
    fun thePhonesOwnVoiceUnlessItNeedsANetwork() {
        assertEquals(us, Tts.choose(all, "", "en-us-a", Locale.GERMANY))
        assertEquals(usBetter, Tts.choose(all, "", "en-us-network", Locale.US))
        assertEquals(gb, Tts.choose(all, "", null, Locale.UK))
        // Another country's voice before none, and one named with three letters.
        assertEquals(gb, Tts.choose(all, "", null, Locale.CANADA))
        assertEquals(german, Tts.choose(all, "", null, Locale.GERMANY))
        assertNull(Tts.choose(all, "", null, Locale.JAPAN))
        assertNull(Tts.choose(listOf(network), "", "en-us-network", Locale.US))
    }

    @Test
    fun aVoiceIsChosenByNameOrLanguage() {
        assertEquals(us, Tts.choose(all, "EN-US-A", null, Locale.UK))
        assertEquals(german, Tts.choose(all, "de", "en-us-a", Locale.US))
        assertEquals(gb, Tts.choose(all, "en-GB", null, Locale.US))
        assertNull(Tts.choose(all, "alan", "en-us-a", Locale.US))
        // Asked for by name, it still needs a network: another of its language speaks.
        assertEquals(usBetter, Tts.choose(all, "en-us-network", null, Locale.US))
    }

    /** A web card's page names the language of its text. */
    @Test
    fun aTextInALanguageGetsAVoiceOfIt() {
        // The user's own voice, when it speaks the language, whatever the country.
        assertEquals(us, Tts.chooseFor("en-GB", all, "en-us-a", "en-gb-a", Locale.UK))
        assertEquals(german, Tts.chooseFor("de", all, "en-us-a", "en-us-a", Locale.US))
        // The phone's own, unless another one is of the country asked for.
        assertEquals(us, Tts.chooseFor("en", all, "", "en-us-a", Locale.US))
        assertEquals(gb, Tts.chooseFor("en-GB", all, "", "en-us-a", Locale.US))
        // Never one of another language, nor one that needs a network.
        assertNull(Tts.chooseFor("ja", all, "en-us-a", "en-us-a", Locale.US))
        assertNull(Tts.chooseFor("en", listOf(network, german), "", "en-us-network", Locale.US))
    }

    @Test
    fun theSpeedsAreNumbersFromHalfToTwo() {
        assertTrue(Keys.TTS_SPEED.choices.all { it.toDouble() in 0.5..2.0 })
        assertEquals(1.0, Keys.TTS_SPEED.default.toDouble(), 0.0)
    }
}
