// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * What you install or update now, with `plugin get` or a button, and how far each is ([Progress]): the files of the plugin and then
 * the data that its setup downloads, as one. Home shows it above the prompt, and Get more, the plugins' list and a plugin's
 * sheet in their rows. What the daily check updates isn't here, as nobody waits for it.
 */
internal object PluginDownloads {
    /**
     * How far the one with the [title] is: [done] of its [total] bytes. [total] is 0 until it is known. Once all are here,
     * a setup may follow: [settingUp], with the [share] of it that is done, from 0 to 1, or null when that isn't known.
     */
    data class Progress(val title: String, val done: Long = 0, val total: Long = 0, val settingUp: Boolean = false, val share: Float? = null) {
        /** The part of the bar that is filled, or null when nobody knows. */
        val filled: Float? get() = if (settingUp) share else if (total <= 0) null else (done.toFloat() / total).coerceIn(0f, 1f)

        /** "Downloading" or "Setting up". */
        val verb: String get() = if (settingUp) "Setting up" else "Downloading"

        /** "12 MB / 28 MB", or "" when there is nothing to count. */
        val amount: String get() = if (settingUp || total <= 0) "" else amount(done, total)

        /** "12 MB / 28 MB  43%", what stands at the end of home's line. */
        val figures: String get() = listOfNotNull(amount.ifEmpty { null }, filled?.let { "${(it * 100).toInt()}%" }).joinToString("  ")
    }

    /** "6 MB / 15 MB". */
    fun amount(done: Long, total: Long): String = "${PluginData.bytes(done.coerceAtMost(total))} / ${PluginData.bytes(total)}"

    private val _all = MutableStateFlow<Map<String, Progress>>(emptyMap())

    /** Each one, by [ScriptSources.Listed.key], the first one begun first. */
    val all: StateFlow<Map<String, Progress>> = _all.asStateFlow()

    /** Runs [block], which installs or updates [e] and tells its [Track] how far it is, and shows that until it has ended. */
    suspend fun <T> following(e: ScriptSources.Listed, block: suspend (Track) -> T): T {
        _all.update { it + (e.key to Progress(e.title)) }
        try {
            return block(Track(e))
        } finally {
            _all.update { it - e.key }
        }
    }

    /** How the data of a plugin came out ([Track.data]). [NONE]: it needs none now. [WAITS]: for a network, and it goes on by itself then. */
    enum class Data { NONE, READY, FAILED, WAITS }

    /**
     * What a message says of the data [data] of the plugin [name] under "Installed" or, with [update], "Updated". Null when there is
     * nothing to say: it is ready, or needs none.
     */
    fun said(data: Data, name: String, update: Boolean): String? = when (data) {
        Data.NONE, Data.READY -> null
        Data.WAITS -> "Its data is downloaded once there is a network"
        Data.FAILED -> if (update) "It goes on with the data it has: the new data couldn't be set up\n'gui $name' tries again"
        else "It couldn't be set up\n'gui $name' tries again"
    }

    /** Counts what comes of one plugin. The parts of it may call it from threads of their own. */
    class Track internal constructor(private val e: ScriptSources.Listed) {
        private val got = AtomicLong()
        private val all = AtomicLong()

        /** The bytes that are here so far. */
        val done: Long get() = got.get()

        private fun show(to: (Progress) -> Progress) = _all.update { now -> now[e.key]?.let { now + (e.key to to(it)) } ?: now }

        /** [bytes] more are to come. */
        fun expect(bytes: Long) {
            all.addAndGet(bytes)
            show { it.copy(done = got.get(), total = all.get()) }
        }

        /** [bytes] more are here. */
        fun add(bytes: Long) {
            got.addAndGet(bytes)
            show { it.copy(done = got.get(), total = all.get()) }
        }

        /**
         * Sets [script] up, which was just installed or updated, when it needs that: its data is downloaded, and its setup runs.
         * You asked for the plugin, so nothing asks again. This returns once that has ended, or waits for a network for
         * [WAITS_MS]. [expected]: the bytes of it that [expect] was told already.
         */
        suspend fun data(context: Context, script: Script, expected: Long = 0): Data {
            val s = ScriptRepository.get(context).byId(script.id)?.takeIf { it.enabled } ?: return Data.NONE
            if (!PluginSetup.due(s.parsed, PluginDataFiles.state(context, s.id))) return Data.NONE
            val plan = PluginSetups.plan(context, s)
            if (plan.why != null) return Data.FAILED
            expect(plan.bytes - expected)
            val before = done
            PluginSetups.start(context, s, asked = true).result.get()
            var waited = 0L
            while (true) {
                when (PluginSetups.now(PluginSetups.now(context, s.id).first())) {
                    PluginSetups.Now.NONE -> return if (PluginSetup.due(s.parsed, PluginDataFiles.state(context, s.id))) Data.FAILED else Data.READY
                    PluginSetups.Now.WAITING -> {
                        waited += LOOK_MS
                        if (waited > WAITS_MS) return Data.WAITS
                    }
                    PluginSetups.Now.WORKING -> {
                        waited = 0
                        val step = PluginDataFiles.step(context, s.id)
                        if (step?.bytes == true) {
                            got.set(before + (step.done ?: 0.0).toLong())
                            show { it.copy(done = got.get(), total = all.get(), settingUp = false) }
                        } else if (step != null) show { it.copy(settingUp = true, share = step.share) }
                    }
                }
                delay(LOOK_MS)
            }
        }
    }

    /** How often it is looked at where a setup is. */
    private const val LOOK_MS = 400L

    /** How long a setup may wait for a network until nobody follows it any more. */
    private const val WAITS_MS = 10_000L
}
