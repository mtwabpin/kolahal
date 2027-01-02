// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDownloads
import com.mtwabpin.kolahal.script.PluginSetup
import com.mtwabpin.kolahal.script.PluginSetups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * What a plugin's page shows while the plugin has to be set up ([PluginPageState.setup]), in place of its cards.
 * - [stage]: where it is. [ASK][Stage.ASK]: it waits for Download, and [bytes] is how much that is. [DONE][Stage.DONE] is only for a
 *   plugin without a page of its own: another one's page opens then.
 * - [step]: what the setup is at, and [share] how much of that is done, from 0 to 1. Null when it isn't known. [amount]: the same of
 *   a download in bytes ("6 MB / 15 MB"), or "".
 * - [why]: what went wrong, the first line first.
 * - [icon]: the plugin's own icon, if it has one.
 */
data class SetupShown(
    val stage: Stage,
    val bytes: Long = 0,
    val step: String? = null,
    val share: Float? = null,
    val amount: String = "",
    val why: String = "",
    val icon: String? = null,
) {
    enum class Stage { ASK, WORKING, FAILED, DONE }
}

/**
 * The setup of a plugin as its page shows it ([SetupShown]): [begin] when the page opens and the plugin was never set up,
 * then [start], [cancel] and Try again ([start] too). The setup itself goes on without the page ([PluginSetups]): a page
 * that opens while it does shows where it is. When it has ended well, [done] opens the plugin's page.
 *
 * All but what [PluginPageRuns.Host.io] runs is on the main thread. [page] is what the plugin's window shows, and [change] puts another in its place.
 */
internal class PluginPageSetup(
    private val context: Context,
    private val host: PluginPageRuns.Host,
    private val page: (String) -> PluginPageState?,
    private val change: (PluginPageState) -> Unit,
    private val done: (PluginPageState) -> Unit,
) {
    private val scripts = ScriptRepository.get(context)

    /** The plugins whose setup is followed now. */
    private val watched = HashSet<String>()

    private fun show(script: String, setup: SetupShown) {
        page(script)?.let { change(it.copy(busy = false, failure = null, setup = setup)) }
    }

    /** The page of [s] opened, and [s] was never set up. It says how much is downloaded and asks, whatever the size. With nothing to download it starts at once. */
    fun begin(s: Script) = host.io {
        val icon = s.parsed.icon
        val goesOn = PluginSetups.goesOn(context, s.id)
        // The list may have to be read again, which goes online: no command waits for it.
        val plan = if (goesOn) PluginSetups.Plan(0) else withContext(Dispatchers.IO) { PluginSetups.plan(context, s) }
        val state = PluginDataFiles.state(context, s.id)
        val failed = state.failed?.takeIf { it.stamp == PluginSetup.stamp(s.parsed, state) }?.text
        host.onMain {
            val why = plan.why ?: failed
            when {
                goesOn -> follow(s, icon)
                why != null -> show(s.name, SetupShown(SetupShown.Stage.FAILED, why = why, icon = icon))
                plan.bytes > 0 -> show(s.name, SetupShown(SetupShown.Stage.ASK, plan.bytes, icon = icon))
                else -> start(s.name)
            }
        }
    }

    /** Set up, or Try again, on the page of [script]. */
    fun start(script: String) {
        val icon = page(script)?.setup?.icon
        show(script, SetupShown(SetupShown.Stage.WORKING, icon = icon))
        host.io {
            val s = scripts.byName(script)?.takeIf { it.enabled }
                ?: return@io host.onMain { show(script, SetupShown(SetupShown.Stage.FAILED, why = "$script is off or was deleted", icon = icon)) }
            val plan = withContext(Dispatchers.IO) { PluginSetups.plan(context, s) }
            if (plan.why == null) withContext(Dispatchers.IO) { PluginSetups.start(context, s, asked = true).result.get() }
            host.onMain {
                if (plan.why != null) show(script, SetupShown(SetupShown.Stage.FAILED, why = plan.why, icon = s.parsed.icon))
                else follow(s, s.parsed.icon)
            }
        }
    }

    /** Cancel on the page of [script]: the setup stops, and the page asks again. */
    fun cancel(script: String) = host.io {
        val s = scripts.byName(script) ?: return@io
        withContext(Dispatchers.IO) { PluginSetups.cancel(context, s.id).result.get() }
        val plan = PluginSetups.plan(context, s)
        host.onMain {
            // It may have ended just before.
            if (page(script)?.setup?.stage == SetupShown.Stage.WORKING) show(script, SetupShown(SetupShown.Stage.ASK, plan.bytes, icon = s.parsed.icon))
        }
    }

    /** Shows where the setup of [s] is until it has ended or the page shows something else. */
    private fun follow(s: Script, icon: String?) {
        show(s.name, SetupShown(SetupShown.Stage.WORKING, icon = icon))
        if (!watched.add(s.name)) return
        fun shown() = page(s.name)?.setup?.stage == SetupShown.Stage.WORKING
        host.io {
            while (true) {
                val now = PluginSetups.now(PluginSetups.now(context, s.id).first())
                val step = if (now == PluginSetups.Now.WORKING) PluginDataFiles.step(context, s.id) else null
                // Read after it was seen to have ended.
                val state = if (now == PluginSetups.Now.NONE) PluginDataFiles.state(context, s.id) else null
                val on = withContext(Dispatchers.Main) {
                    if (!shown()) {
                        watched -= s.name
                        return@withContext false
                    }
                    if (state != null) {
                        watched -= s.name
                        ended(s, state.done != null, state.failed?.text, icon)
                        return@withContext false
                    }
                    val text = if (now == PluginSetups.Now.WAITING) WAITING else step?.text
                    val amount = step?.takeIf { it.bytes }?.total?.let { PluginDownloads.amount((step.done ?: 0.0).toLong(), it.toLong()) }.orEmpty()
                    show(s.name, SetupShown(SetupShown.Stage.WORKING, step = text, share = step?.share, amount = amount, icon = icon))
                    true
                }
                if (!on) break
                delay(LOOK_MS)
            }
        }
    }

    private fun ended(s: Script, well: Boolean, why: String?, icon: String?) {
        val state = page(s.name) ?: return
        when {
            !well -> show(s.name, SetupShown(SetupShown.Stage.FAILED, why = why ?: STOPPED, icon = icon))
            s.parsed.hasPage && s.pageOn -> done(state)
            else -> show(s.name, SetupShown(SetupShown.Stage.DONE, icon = icon))
        }
    }

    /** The button of the bar that says where the next data of [script] is ([com.mtwabpin.kolahal.script.ComingData]): it starts at once. */
    fun next(script: String) = host.io {
        val s = scripts.byName(script)?.takeIf { it.enabled } ?: return@io
        withContext(Dispatchers.IO) { PluginSetups.startNow(context, s) }?.let { why -> host.onMain { host.say(script, why) } }
    }

    private companion object {
        /** How often the page looks where the setup is. */
        const val LOOK_MS = 400L
        const val WAITING = "Waiting for network"
        const val STOPPED = "The setup was stopped"
    }
}
