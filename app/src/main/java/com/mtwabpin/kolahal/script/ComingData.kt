// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest

/**
 * The next data of a plugin that goes on with the data it has: after an update, or after Download again. Its page and its Stored
 * data page say where that is, in a bar.
 * - [text]: what goes on, or why it doesn't, the first line first. [amount]: how much of it is here ("6 MB / 15 MB"), or "".
 * - [going]: it goes on now, and [share] of it is done, from 0 to 1, or null when that isn't known.
 * - [button]: what starts it at once when it doesn't go on, or null while it does.
 */
data class ComingData(val text: String, val amount: String = "", val going: Boolean = false, val share: Float? = null, val button: String? = null) {
    companion object {
        const val DOWNLOAD = "Download"
        const val TRY_AGAIN = "Try again"
        const val TRY_NOW = "Try now"

        /**
         * The words. [now]: where the setup is, at the [step]. [failed]: why the last one of this version failed, if it did. [bytes]: what is
         * still to download. [again]: you asked for the data anew, so it is no update.
         */
        internal fun of(now: PluginSetups.Now, step: SetupStep?, failed: String?, bytes: Long, again: Boolean): ComingData {
            val what = if (again) "data" else "update"
            return when {
                now == PluginSetups.Now.WAITING -> ComingData("Waiting for a network to download the $what", button = TRY_NOW)
                now == PluginSetups.Now.WORKING && (step?.bytes ?: (bytes > 0)) -> ComingData(
                    "Downloading $what",
                    step?.total?.let { PluginDownloads.amount((step.done ?: 0.0).toLong(), it.toLong()) }.orEmpty(),
                    going = true,
                    share = step?.share,
                )
                now == PluginSetups.Now.WORKING -> ComingData("Setting up the $what", going = true, share = step?.share)
                failed != null -> ComingData(failed, button = TRY_AGAIN)
                bytes > 0 -> ComingData("${if (again) "The data" else "This update"} needs ${PluginData.bytes(bytes)} of downloads", button = DOWNLOAD)
                else -> ComingData("The $what isn't set up yet", button = "Set up")
            }
        }

        /**
         * Where the next data of the plugin [name] is, each time that changes, and null while there is none to come or the plugin
         * has none to go on with ([PluginSetup.blocked]: its page asks then). It looks at the files only while a setup goes on.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        internal fun flow(context: Context, name: String): Flow<ComingData?> = flow {
            val script = ScriptRepository.get(context).byName(name)
            if (script == null || !PluginSetup.needed(script.parsed)) emit(null)
            else PluginSetups.now(context, script.id).transformLatest { works ->
                val now = PluginSetups.now(works)
                do {
                    emit(at(context, name, now))
                    delay(LOOK_MS)
                } while (now == PluginSetups.Now.WORKING)
            }.collect { emit(it) }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

        private fun at(context: Context, name: String, now: PluginSetups.Now): ComingData? {
            val s = ScriptRepository.get(context).byName(name)?.takeIf { it.enabled } ?: return null
            val p = s.parsed
            val state = PluginDataFiles.state(context, s.id)
            if (!PluginSetup.due(p, state) || PluginSetup.blocked(p, state)) return null
            return of(
                now,
                PluginDataFiles.step(context, s.id).takeIf { now == PluginSetups.Now.WORKING },
                state.failed?.takeIf { it.stamp == PluginSetup.stamp(p, state) }?.text,
                PluginDataFiles.missing(context, s.id, state.wanted.filter { it.name in p.data }).sumOf { it.size },
                again = state.again != null,
            )
        }

        private const val LOOK_MS = 400L
    }
}
