// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.mtwabpin.kolahal.control.Speech
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import java.util.Locale

/**
 * What the page of one web card speaks (`kolahal.speak`), one text at a time: a newer one stops the one before, so texts never
 * queue up. Each gets its answer: true once it was spoken to its end, false as soon as it is stopped.
 * - [inView]: whether the page's card is in view. What a page speaks while it isn't is stopped before it begins.
 * - [speak] begins a text off the main thread, and then says how it went. [stop] stops the text of that turn and nothing else
 *   that is spoken ([Speech.stop]), also when it hasn't begun yet.
 * - [answer] gets the answer to the ask of that number. The numbers of a page rise.
 *
 * Main thread only. Pure but for [aloud], so JVM tests cover it.
 */
internal class WebVoice(
    private val inView: () -> Boolean,
    private val speak: (WebAsk.Speak, Speech.Turn, then: (WebAnswer) -> Unit) -> Unit,
    private val stop: (Speech.Turn) -> Unit,
    private val answer: (number: Int, WebAnswer) -> Unit,
) {
    private class Line(val number: Int, val ask: WebAsk.Speak) {
        val turn = Speech.Turn()
        var answered = false
    }

    /** The text given to [speak], until that is done with it. It can take a while to stop, as when the engine only starts. */
    private var now: Line? = null

    /** The one to speak after it. */
    private var next: Line? = null

    /** What was asked up to this number is stopped. */
    private var hushed = 0

    fun say(number: Int, ask: WebAsk.Speak) {
        if (number <= hushed || !inView()) return answer(number, WebAnswer.spoken(false))
        stopAll()
        next = Line(number, ask)
        begin()
    }

    /** Stops what the page speaks, with what it asked for up to the number [upTo] and that hasn't come to [say] yet. */
    fun hush(upTo: Int) {
        hushed = upTo
        stopAll()
    }

    private fun stopAll() {
        now?.takeUnless { it.answered }?.let {
            stop(it.turn)
            end(it, WebAnswer.spoken(false))
        }
        next?.let { end(it, WebAnswer.spoken(false)) }
        next = null
    }

    private fun begin() {
        if (now != null) return
        val line = next ?: return
        next = null
        now = line
        speak(line.ask, line.turn) { got ->
            now = null
            if (!line.answered) end(line, got)
            begin()
        }
    }

    private fun end(line: Line, got: WebAnswer) {
        line.answered = true
        answer(line.number, got)
    }

    companion object {
        /** The longest text of one call: a few sentences. */
        const val MAX_TEXT = 500

        /** Why [ask] can't be spoken, in words for the page's author, or null. [touched]: the page was, since it loaded. */
        fun wrong(ask: WebAsk.Speak, touched: Boolean): String? = when {
            !touched -> "A page speaks only after a touch in its card"
            ask.text.isBlank() -> "There is no text to speak"
            ask.text.length > MAX_TEXT -> "The text is over $MAX_TEXT characters\nSpeak it in parts, such as one sentence at a time"
            ask.language != null && Locale.forLanguageTag(ask.language).language.isEmpty() -> "The language isn't one\nUse one such as en or en-GB"
            else -> null
        }

        /** Speaks [ask] and waits for its end, so never on the main thread. */
        fun spoken(context: Context, ask: WebAsk.Speak, turn: Speech.Turn): WebAnswer = try {
            WebAnswer.spoken(aloud(context, ask, turn))
        } catch (e: Speech.Failed) {
            WebAnswer.refused(why(e.problem, ask.language))
        } catch (e: Exception) {
            WebAnswer.refused(e.message ?: "The call failed")
        }

        /** How a text is spoken: with the user's voice and speed. Tests, which can't count on a voice, put their own here. */
        @VisibleForTesting
        var aloud: (Context, WebAsk.Speak, Speech.Turn) -> Boolean = { context, ask, turn ->
            val conf = Config.get(context)
            Speech.get(context).speak(ask.text, conf[Keys.TTS_VOICE], conf[Keys.TTS_SPEED].toFloat(), ask.language, turn)
        }

        private fun why(problem: Speech.Problem, language: String?): String = when (problem) {
            Speech.Problem.NO_ENGINE -> "This phone has no text to speech"
            Speech.Problem.NOT_STARTED -> "The phone's text to speech didn't start"
            Speech.Problem.NO_VOICE -> "This phone has no offline voice" + (if (language != null) " for $language" else "") +
                    "\nAndroid's text to speech settings can add one"
            Speech.Problem.IN_CALL -> "Can't speak during a call"
            Speech.Problem.FAILED -> "The phone's text to speech failed"
        }
    }
}
