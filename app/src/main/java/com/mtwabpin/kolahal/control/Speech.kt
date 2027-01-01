// REVIEWED: no
package com.mtwabpin.kolahal.control

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.VisibleForTesting
import com.mtwabpin.kolahal.data.Singleton
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Speaks a text with the phone's own text to speech engine, for the `tts` command and the pages of web cards
 * ([com.mtwabpin.kolahal.web.WebVoice]). One text at a time: a new one stops the one before. The engine is started on the
 * first use, and given up [IDLE_MS] after the last one.
 */
class Speech(private val context: Context) {
    /** Why nothing was spoken, or not all of it. */
    enum class Problem { NO_ENGINE, NOT_STARTED, NO_VOICE, IN_CALL, FAILED }

    class Failed(val problem: Problem) : Exception(problem.name)

    /**
     * One call of [speak], for who may stop its own text and no other ([stop]). It can be stopped before it began: the
     * call then speaks nothing.
     */
    class Turn {
        @Volatile
        var over = false
            internal set
    }

    /** One text being spoken, in its [turn]. Its pieces are named `<id>:0`, `<id>:1`, …, and [last] is the last one's name. */
    private class Run(val id: String, val last: String, val turn: Turn) {
        val ended = CountDownLatch(1)

        @Volatile
        var failed = false
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** Whether the phone rings or is in a call, also an app's own. Tests say so themselves. */
    @VisibleForTesting
    internal var inCall: () -> Boolean = { audio.mode != AudioManager.MODE_NORMAL }

    /** Held while the engine starts or is given up. The main thread only tries it: the engine starts there. */
    private val starting = ReentrantLock()

    @Volatile
    private var tts: TextToSpeech? = null

    /** The text being spoken, or null. Changed under the lock of this object. */
    @Volatile
    private var current: Run? = null
    private var runs = 0

    private val giveUp = Runnable {
        // When another thread holds the lock, it is using the engine, and asks for this again.
        if (starting.tryLock()) try {
            if (current == null) release()
        } finally {
            starting.unlock()
        }
    }

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String) = Unit

        override fun onDone(id: String) {
            current?.takeIf { it.last == id }?.ended?.countDown()
        }

        override fun onStop(id: String, interrupted: Boolean) = onDone(id)

        @Deprecated("Android calls the one with a code")
        override fun onError(id: String) {
            val run = current?.takeIf { id.startsWith("${it.id}:") } ?: return
            run.failed = true
            run.ended.countDown()
        }

        @Suppress("DEPRECATION")
        override fun onError(id: String, code: Int) = onError(id)
    }

    /**
     * Speaks [text] and waits until it is spoken or stopped, so never call it on the main thread. [wanted] is
     * `tts.voice` ([Tts.choose]), [speed] is 1 for the normal one. With a [language] the voice speaks that one
     * ([Tts.chooseFor]). Throws [Failed] when it can't be spoken.
     * Returns whether it was spoken to its end: false when it was stopped, by [stop], a newer text, another player or a call.
     */
    fun speak(text: String, wanted: String, speed: Float, language: String? = null, turn: Turn = Turn()): Boolean {
        val parts = Tts.split(text, TextToSpeech.getMaxSpeechInputLength())
        val run = synchronized(this) {
            if (turn.over) return false
            stop()
            val id = "${++runs}"
            Run(id, "$id:${parts.lastIndex}", turn).also { current = it }
        }
        try {
            val engine = engine()
            val voice = choose(engine, wanted, language) ?: throw Failed(Problem.NO_VOICE)
            if (inCall()) throw Failed(Problem.IN_CALL)
            // Music lowers while it speaks. A call, or a player started meanwhile, stops it. Android may refuse
            // the focus to an app in the background: the text is spoken all the same.
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener { change ->
                    val lost = change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    if (lost && current === run) stop()
                }
                .build()
            audio.requestAudioFocus(focus)
            try {
                synchronized(this) {
                    // Stopped, or a newer text came, while the engine started.
                    if (current !== run) return false
                    var ok = engine.setVoice(voice) == TextToSpeech.SUCCESS
                    engine.setSpeechRate(speed)
                    parts.forEachIndexed { i, part ->
                        val queue = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                        ok = ok && engine.speak(part, queue, null, "${run.id}:$i") == TextToSpeech.SUCCESS
                    }
                    if (!ok) run.failed = true
                }
                if (!run.failed) await(run, engine)
            } finally {
                audio.abandonAudioFocusRequest(focus)
            }
            if (run.failed) {
                // A new engine is started for the next text.
                starting.withLock { if (tts === engine) release() }
                throw Failed(Problem.FAILED)
            }
            return current === run
        } finally {
            synchronized(this) { if (current === run) current = null }
            idle()
        }
    }

    /**
     * Waits for the end of [run]. An engine that crashed says nothing: it is silent at two looks in a row. A call that
     * began is seen here too: Android may have refused the focus, and then nothing tells of the call.
     */
    private fun await(run: Run, engine: TextToSpeech) {
        var silent = 0
        while (!run.ended.await(LOOK_S, TimeUnit.SECONDS)) {
            if (inCall()) {
                synchronized(this) { if (current === run) stop() }
                return
            }
            silent = if (engine.isSpeaking) 0 else silent + 1
            if (silent == 2) {
                run.failed = true
                return
            }
        }
    }

    /** Stops the text being spoken. False when there is none. */
    @Synchronized
    fun stop(): Boolean {
        val run = current ?: return false
        current = null
        tts?.stop()
        run.ended.countDown()
        return true
    }

    /** Stops the text of [turn], also one that hasn't begun yet, and no other. */
    @Synchronized
    fun stop(turn: Turn) {
        turn.over = true
        if (current?.turn === turn) stop()
    }

    /** The voices that work offline, and the one that [wanted] (`tts.voice`) speaks with now. Waits for the engine. */
    fun voices(wanted: String): Pair<List<Tts.Voice>, Tts.Voice?> = try {
        val engine = engine()
        val all = all(engine).map { it.second }
        all.filter { it.offline } to Tts.choose(all, wanted, default(engine), phone())
    } finally {
        idle()
    }

    private fun choose(engine: TextToSpeech, wanted: String, language: String?): android.speech.tts.Voice? {
        val all = all(engine)
        val voices = all.map { it.second }
        val chosen = if (language == null) Tts.choose(voices, wanted, default(engine), phone())
        else Tts.chooseFor(language, voices, wanted, default(engine), phone())
        return all.firstOrNull { it.second == chosen }?.first
    }

    private fun all(engine: TextToSpeech): List<Pair<android.speech.tts.Voice, Tts.Voice>> =
        runCatching { engine.voices }.getOrNull().orEmpty().filterNotNull().map {
            val installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            it to Tts.Voice(it.name, it.locale, installed && !it.isNetworkConnectionRequired, it.quality)
        }

    private fun default(engine: TextToSpeech): String? = runCatching { engine.defaultVoice?.name }.getOrNull()

    private fun phone() = context.resources.configuration.locales[0]

    /** The engine, started when it isn't. Waits for it, so never on the main thread. */
    private fun engine(): TextToSpeech = starting.withLock {
        main.removeCallbacks(giveUp)
        tts?.let { return it }
        val answered = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val made = TextToSpeech(context) {
            status = it
            answered.countDown()
        }
        if (!answered.await(START_S, TimeUnit.SECONDS) || status != TextToSpeech.SUCCESS) {
            val none = made.engines.isEmpty()
            made.shutdown()
            throw Failed(if (none) Problem.NO_ENGINE else Problem.NOT_STARTED)
        }
        made.setOnUtteranceProgressListener(listener)
        made.setAudioAttributes(attributes)
        tts = made
        made
    }

    private fun release() {
        tts?.shutdown()
        tts = null
    }

    /** Gives the engine up in [IDLE_MS], unless it is used again. */
    private fun idle() {
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, IDLE_MS)
    }

    companion object : Singleton<Speech>(::Speech) {
        private const val IDLE_MS = 60_000L
        private const val START_S = 10L
        private const val LOOK_S = 5L
    }
}
