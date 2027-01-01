// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.control.Speech
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** `tts`: what each form says and sets. The tests that speak are skipped on a phone with no engine or no offline voice. */
@RunWith(AndroidJUnit4::class)
class TtsCommandTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val speech = Speech.get(context)
    private val logs = LogRepository.get(context)

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val logLines = LogLinesSince()
    private val commands = CommandRunner(context)

    @After
    fun tearDown() {
        speech.stop()
    }

    private fun hasEngine() = context.packageManager
        .queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isNotEmpty()

    /** The offline voices. Skips the test when there are none. */
    private fun offlineVoices() = run {
        assumeTrue("no text to speech engine", hasEngine())
        val voices = runCatching { speech.voices("") }.getOrNull()
        assumeTrue("no offline voice", voices?.second != null)
        voices!!.first
    }

    @Test
    fun withNothingSpokenItSaysHowToUseIt() {
        assertTrue(commands.run("tts").single().startsWith("Usage: tts "))
        assertEquals(listOf("Nothing is being spoken"), commands.run("tts stop"))
    }

    @Test
    fun theSpeedIsASetting() {
        assertEquals(listOf("Speed: 1.5"), commands.run("tts speed 1.5"))
        assertEquals("1.5", config[Keys.TTS_SPEED])
        assertEquals(listOf("Speed is one of 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2"), commands.run("tts speed 3"))
        assertEquals("1.5", config[Keys.TTS_SPEED])
    }

    @Test
    fun aTapOnAVoiceUsesIt() {
        val voices = offlineVoices()
        val lines = commands.lines("tts voices")
        // A line for each, and the hint.
        assertEquals(voices.size + 1, lines.size)
        assertEquals(1, lines.count { it.text.startsWith("* ") })
        commands.run(lines.first().ctx.values.getValue(LogContext.RUN))
        assertTrue(config[Keys.TTS_VOICE], voices.any { it.name == config[Keys.TTS_VOICE] })
        assertEquals(listOf("Voice: the phone's own"), commands.run("tts voice default"))
        assertEquals("", config[Keys.TTS_VOICE])
    }

    @Test
    fun aVoiceThatIsNotThereIsRefused() {
        offlineVoices()
        assertEquals(listOf("No offline voice 'nosuchvoice'\n'tts voices' lists them"), commands.run("tts voice nosuchvoice"))
        assertEquals("", config[Keys.TTS_VOICE])
    }

    /** `&&` after a text: it waits for the end, and a text that was stopped, by hand, by a new one or by a call, ends the line silently. */
    @Test
    fun aStoppedTextEndsItsLine() {
        offlineVoices()
        commands.run("tts speed 2")
        val long = "This is a long sentence that goes on for a while. ".repeat(20).trim()
        var from = logs.maxId()
        fun printed() = logs.recent(400, afterId = from).filter { it.kind != LogKind.COMMAND }.map { it.text }
        commands.run("tts \"Done\" && echo after")
        waitUntil("the next command never came", 20_000) { "after" in printed() }

        fun stopped(how: String, by: () -> Unit) {
            from = logs.maxId()
            commands.run("tts \"$long\" && echo after")
            Thread.sleep(2_000)
            by()
            Thread.sleep(1_500)
            assertEquals(how, emptyList<String>(), printed())
        }
        stopped("stopped by hand") { commands.run("tts stop") }
        stopped("a new text") { commands.run("tts \"$long\"") }
        assertTrue("the new text was cut off", speech.stop())
        val inCall = speech.inCall
        try {
            stopped("a call") {
                speech.inCall = { true }
                // It looks every five seconds.
                Thread.sleep(6_000)
            }
            assertTrue("it speaks on in a call", !speech.stop())
        } finally {
            speech.inCall = inCall
        }
    }

    /** Who speaks in a turn of its own, as a web card's page does, stops that text and no other. */
    @Test
    fun aTurnStopsItsOwnTextAlone() {
        val early = Speech.Turn()
        speech.stop(early)
        assertFalse("stopped before it began", speech.speak("Done", "", 2f, turn = early))

        offlineVoices()
        val long = "This is a long sentence that goes on for a while. ".repeat(40)
        val turn = Speech.Turn()
        val text = Thread { speech.speak(long, "", 1f, turn = turn) }.apply { start() }
        Thread.sleep(2_000)
        speech.stop(Speech.Turn())
        Thread.sleep(500)
        assertTrue("another turn stopped it", text.isAlive)
        speech.stop(turn)
        text.join(2_000)
        assertFalse(text.isAlive)
    }

    /** [Speech.speak] comes back when the text is spoken, and at once when it is stopped or a new one starts. */
    @Test
    fun aTextIsSpokenUntilItEndsOrIsStopped() {
        offlineVoices()
        speech.speak("Done", "", 2f)
        assertTrue("nothing is spoken after it", !speech.stop())

        val long = "This is a long sentence that goes on for a while. ".repeat(40)
        val first = Thread { speech.speak(long, "", 1f) }.apply { start() }
        Thread.sleep(2_000)
        assertTrue(first.isAlive)
        speech.speak("New", "", 2f)
        first.join(2_000)
        assertTrue("the new text stopped the one before", !first.isAlive)

        val second = Thread { speech.speak(long, "", 1f) }.apply { start() }
        Thread.sleep(2_000)
        assertTrue(speech.stop())
        second.join(2_000)
        assertTrue(!second.isAlive)
    }
}
