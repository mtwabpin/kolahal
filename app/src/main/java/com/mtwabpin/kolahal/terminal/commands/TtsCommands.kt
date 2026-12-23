// LAST_UPDATED: [2026-12-23 Wed 16:35]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.control.Speech
import com.mtwabpin.kolahal.control.Tts
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.WorkWatch

/**
 * `tts <text>` speaks the text aloud with the phone's own text to speech engine ([Speech]). It writes to the log
 * only when it can't. `tts` alone stops what is being spoken, or says how to use it.
 */
class TtsCommands(
    context: Context,
    private val background: (String, () -> Unit) -> Unit,
) : CommandGroup(context) {
    private val conf = Config.get(context)
    private val speech get() = Speech.get(context)

    fun run(rest: String) {
        when (val ask = Tts.parse(rest)) {
            null -> if (!speech.stop()) usage(NAME)
            Tts.Ask.Stop -> if (!speech.stop()) info("Nothing is being spoken")
            // It waits until the text is spoken, off the command's thread. So `tts one && tts two` speaks both. One that
            // is stopped, also by a new text or a call, ends its `&&` line: the rest would speak over what stopped it.
            is Tts.Ask.Say -> background(NAME) {
                attempt {
                    val spoken = speech.speak(ask.text, conf[Keys.TTS_VOICE], conf[Keys.TTS_SPEED].toFloat())
                    if (!spoken) WorkWatch.now?.noteStopped()
                }
            }

            Tts.Ask.Voices -> attempt(::voices)
            is Tts.Ask.Voice -> if (ask.name == null) {
                conf.reset(Keys.TTS_VOICE)
                info("Voice: the phone's own")
            } else attempt { voice(ask.name) }

            is Tts.Ask.Speed -> speed(ask.value)
            Tts.Ask.Settings -> if (runCatching { startActivity(Intent(SETTINGS)) }.isFailure) {
                error("This phone has no text to speech settings")
            }
        }
    }

    private fun voices() {
        val (offline, now) = speech.voices(conf[Keys.TTS_VOICE])
        if (offline.isEmpty()) throw Speech.Failed(Speech.Problem.NO_VOICE)
        val width = offline.maxOf { it.name.length }
        for (voice in offline.sortedWith(compareBy<Tts.Voice>({ it.locale.displayName }, { it.name }))) {
            val mark = if (voice == now) "*" else " "
            // A name with a space needs quotes to be read back as one word.
            val name = if (' ' in voice.name) "\"${voice.name}\"" else voice.name
            out(
                "$mark ${voice.name.padEnd(width)}  ${voice.locale.displayName}",
                LogContext.of(LogContext.RUN to "tts voice $name") + LogContext.ALIGNED
            )
        }
        info("Tap a voice to use it\n'tts voice default' uses the phone's own\n'tts settings' opens Android's settings, to add more")
    }

    private fun voice(name: String) {
        val chosen = speech.voices(name).second
            ?: return error("No offline voice '$name'\n'tts voices' lists them", LogContext.of(LogContext.COPY to "tts voices"))
        // A language (`de`) is kept as typed: it finds a voice on another phone too.
        conf.set(Keys.TTS_VOICE, if (chosen.name.equals(name, ignoreCase = true)) chosen.name else name)
        info("Voice: ${chosen.name}, ${chosen.locale.displayName}")
    }

    private fun speed(value: Double?) {
        if (value != null) {
            val choice = Keys.TTS_SPEED.choices.firstOrNull { it.toDouble() == value }
                ?: return error("Speed is one of ${Keys.TTS_SPEED.choices.joinToString(", ")}")
            conf.set(Keys.TTS_SPEED, choice)
        }
        info("Speed: ${conf[Keys.TTS_SPEED]}", LogContext.of(LogContext.COMMAND to "tts speed "))
    }

    /** Runs [block], and says in one line why when the engine can't do it, with the tap that fixes it. */
    private fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (e: Speech.Failed) {
            when (e.problem) {
                Speech.Problem.NO_ENGINE ->
                    fix("This phone has no text to speech engine\nTap to look for one in the app store", "play text to speech")

                Speech.Problem.NOT_STARTED ->
                    fix("The text to speech engine didn't start\nTap to open its settings", "tts settings")

                Speech.Problem.NO_VOICE -> conf[Keys.TTS_VOICE].let { voice ->
                    if (voice.isEmpty()) fix("No offline voice for the phone's language\nTap to add one in Android's settings", "tts settings")
                    else fix("No offline voice '$voice'\nTap to use the phone's own", "tts voice default")
                }

                Speech.Problem.IN_CALL -> error("Can't speak during a call")
                Speech.Problem.FAILED -> fix("The text to speech engine failed\nTap to open its settings", "tts settings")
            }
        }
    }

    private companion object {
        const val NAME = "tts"

        /** Android's text to speech page. The SDK has no constant for it. */
        const val SETTINGS = "com.android.settings.TTS_SETTINGS"
    }
}
