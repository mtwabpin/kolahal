// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

/**
 * The setups of plugins, as home starts and follows them ([PluginSetup] says when one is due, [SetupRun] does it).
 * One of a plugin at a time: it is one queue of WorkManager's, so it goes on when you leave the page.
 */
internal object PluginSetups {
    /** What a setup needs: the [bytes] to download, or [why] it can't be done, in words for the plugin's page. */
    data class Plan(val bytes: Long, val why: String? = null)

    /** What the last setup of each plugin was of ([PluginSetup.stamp]), of those this process started. */
    private val started = ConcurrentHashMap<Long, String>()

    private fun queue(id: Long) = "script-$id-setup"

    /** Whether [script] was never set up on this phone and has to be: nothing of it runs until then. Reads a file. */
    fun blocked(context: Context, script: Script): Boolean =
        PluginSetup.needed(script.parsed) && PluginSetup.blocked(script.parsed, PluginDataFiles.state(context, script.id))

    /** What the log says of a run you started that needs the setup first, with the command that Copy gives. */
    fun line(script: Script): Pair<String, LogContext> = "gui ${script.name}".let { command ->
        "${script.parsed.title ?: script.name} isn't set up yet\n'$command' sets it up" to
            LogContext.of(LogContext.COMMAND to command, LogContext.COPY to command)
    }

    /**
     * Finds out what the setup of [script] needs. A plugin from Get plugins whose files this phone doesn't know (it came
     * back from a backup, say), or whose files weren't those in the list, gets them from the list, when that has the version
     * installed. That may go online.
     */
    fun plan(context: Context, script: Script): Plan {
        val p = script.parsed
        val known = PluginDataFiles.state(context, script.id)
        val wrong = PluginSetup.mismatched(p, known)
        val asked = wrong || PluginSetup.unknown(p, known).isNotEmpty() || stale(context, script, known)
        val listed = asked && relist(context, script, fresh = wrong)
        if (wrong && !listed) return Plan(0, known.failed?.text)
        val state = PluginDataFiles.state(context, script.id)
        PluginSetup.unknown(p, state).firstOrNull()?.let { file ->
            return Plan(
                0,
                if (ScriptCatalog(context).installedFrom(script.name) == null) "$file $IMPORT"
                else "$file isn't in the plugin list\n${PluginSetup.MISMATCH_HINT}",
            )
        }
        val missing = PluginDataFiles.missing(context, script.id, state.wanted.filter { it.name in p.data })
        missing.firstOrNull { it.url == null }?.let { return Plan(0, "${it.name} $IMPORT") }
        return Plan(missing.sumOf { it.size })
    }

    private const val IMPORT = "isn't on this phone\nImport the plugin again, as a zip with its data folder"

    private fun stale(context: Context, script: Script, state: SetupState): Boolean =
        state.of != null && PluginSetup.stale(state, ScriptCatalog(context).origin(script.name)?.sha256)

    /**
     * Takes the data files that the list has for the version of [script] that is installed. [fresh]: not from the list as it is
     * kept. Returns whether it has that version.
     */
    private fun relist(context: Context, script: Script, fresh: Boolean): Boolean {
        val catalog = ScriptCatalog(context)
        val origin = catalog.origin(script.name) ?: return false
        val source = catalog.sources().firstOrNull { it.name == origin.source } ?: return false
        fun find(entries: List<ScriptCatalog.Entry>?) = entries?.firstOrNull { it.name == script.name && it.stamp == origin.sha256 }
        val entry = (if (fresh) null else find(catalog.cached(source))) ?: find(catalog.listing(source, refresh = true).entries) ?: return false
        PluginDataFiles.want(context, script.id, catalog.dataFiles(entry), of = entry.stamp)
        return true
    }

    /**
     * Starts the setup of [script], on any network. [asked]: you did, on its page, so it starts anew at once. Otherwise one that is
     * on goes on, but not one that waits for a network that isn't metered ([held]). [anyway]: also when Android sees no network, so
     * that it fails at once instead of waiting for one.
     */
    fun start(context: Context, script: Script, asked: Boolean, anyway: Boolean = false): Operation {
        val state = PluginDataFiles.state(context, script.id)
        val bytes = PluginDataFiles.missing(context, script.id, state.wanted.filter { it.name in script.parsed.data }).sumOf { it.size }
        val code = work(context, script, SetupRun.CODE, asked).build()
        val wm = WorkManager.getInstance(context)
        val stamp = PluginSetup.stamp(script.parsed, state)
        // One of the version before is of no use any more.
        val other = started.put(script.id, stamp).let { it != null && it != stamp }
        val policy = if (asked || other || held(wm, script.id)) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        if (bytes == 0L) return wm.enqueueUniqueWork(queue(script.id), policy, code)
        val files = work(context, script, SetupRun.FILES, asked)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (anyway) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED).build())
            .build()
        return wm.beginUniqueWork(queue(script.id), policy, files).then(code).enqueue()
    }

    /** Whether the setup of the plugin [id] waits for a network that isn't metered. 1.28.0 and 1.29.0 started such ones, and they would go on waiting. */
    private fun held(wm: WorkManager, id: Long): Boolean = runCatching {
        wm.getWorkInfosForUniqueWork(queue(id)).get().any { !it.state.isFinished && it.constraints.requiredNetworkType == NetworkType.UNMETERED }
    }.getOrDefault(false)

    private fun work(context: Context, script: Script, part: String, asked: Boolean): OneTimeWorkRequest.Builder =
        OneTimeWorkRequestBuilder<ScriptWorker>()
            .setInputData(ScriptScheduler.remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putString(ScriptWorker.KEY_SETUP, part)
                putBoolean(ScriptWorker.KEY_INTERACTIVE, asked)
            })
            .addTag("script")

    /**
     * Starts the next data of [script] at once, as its page's and its Stored data page's buttons do: also after it failed, or while it
     * waits for a network. Returns why it can't be, or null. It may go online: off the main thread.
     */
    suspend fun startNow(context: Context, script: Script): String? {
        plan(context, script).why?.let { return it }
        val waits = now(now(context, script.id).first()) == Now.WAITING
        start(context, script, asked = true, anyway = waits).result.get()
        return null
    }

    /** Stops the setup of the plugin [id]. What was downloaded whole stays. */
    fun cancel(context: Context, id: Long): Operation = WorkManager.getInstance(context).cancelUniqueWork(queue(id))

    /** Where a setup is. [WAITING]: for a network. */
    enum class Now { NONE, WAITING, WORKING }

    /** Where the setup of the plugin [id] is, each time that changes. */
    fun now(context: Context, id: Long): Flow<List<WorkInfo>> = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(queue(id))

    fun now(works: List<WorkInfo>): Now = when {
        works.any { it.state == WorkInfo.State.RUNNING } -> Now.WORKING
        works.none { !it.state.isFinished } -> Now.NONE
        works.any { it.state == WorkInfo.State.ENQUEUED && it.constraints.requiredNetworkType != NetworkType.NOT_REQUIRED } -> Now.WAITING
        else -> Now.WORKING
    }

    /** Whether a setup of the plugin [id] is on or waits. */
    suspend fun goesOn(context: Context, id: Long): Boolean = now(now(context, id).first()) != Now.NONE

    /**
     * Starts the setup of [script] when it is due and starts by itself ([PluginSetup.byItself]): after an update.
     * One whose files may not be those in the list asks the list first ([renew]). One that keeps ending with its process is said
     * once in the log.
     * One of a plugin that was switched off is stopped. For [ScriptScheduler.sync], which every change of a plugin and each start of Kolahal calls.
     */
    fun sync(context: Context, script: Script) {
        val p = script.parsed
        if (!PluginSetup.needed(p)) return
        if (!script.enabled) {
            cancel(context, script.id)
            return
        }
        val state = PluginDataFiles.state(context, script.id)
        val now = PluginSetup.byItself(p, state, System.currentTimeMillis())
        if (PluginSetup.toSay(p, state)) sayDied(context.applicationContext, script)
        if (stale(context, script, state) || now && PluginSetup.mismatched(p, state)) renew(context.applicationContext, script.id)
        else if (now) start(context, script, asked = false)
    }

    private val later = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The plugins whose files are asked for now. */
    private val renewing: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** Asks the list for the data files of the plugin [id] again, and then starts its setup. While it is being installed, this waits for the end of that. */
    private fun renew(context: Context, id: Long) {
        if (!renewing.add(id)) return
        later.launch {
            try {
                delay(INSTALL_MS.milliseconds)
                val script = ScriptRepository.get(context).byId(id)?.takeIf { it.enabled } ?: return@launch
                if (renewed(context, script) && PluginSetup.byItself(script.parsed, PluginDataFiles.state(context, id), System.currentTimeMillis())) start(context, script, asked = false)
            } catch (_: Exception) {
                // The next start of Kolahal asks again.
            } finally {
                renewing -= id
            }
        }
    }

    /**
     * Asks the list, if the files known of [script] may not be those in it. False when the list hasn't the version installed any
     * more: the files known would only be the wrong ones again, so nothing is downloaded, and the list is asked again later.
     */
    internal fun renewed(context: Context, script: Script): Boolean {
        val state = PluginDataFiles.state(context, script.id)
        val wrong = PluginSetup.mismatched(script.parsed, state)
        if (!wrong && !stale(context, script, state) || relist(context, script, fresh = wrong)) return true
        if (wrong) PluginDataFiles.stillFailed(context, script.id)
        return false
    }

    /** Says once in the log that the setup of [script] keeps ending with its process, when none goes on or waits. */
    private fun sayDied(context: Context, script: Script) {
        later.launch {
            runCatching {
                if (now(now(context, script.id).first()) != Now.NONE) return@launch
                val p = script.parsed
                val state = PluginDataFiles.state(context, script.id)
                if (!PluginSetup.toSay(p, state) || !PluginDataFiles.say(context, script.id, PluginSetup.stamp(p, state))) return@launch
                val blocked = PluginSetup.blocked(p, state)
                val command = "gui ${script.name}"
                LogRepository.get(context).add(
                    LogKind.ERROR, PluginSetup.died(p.title ?: script.name, script.name, blocked), script.name,
                    if (blocked) LogContext.of(LogContext.SCRIPT to script.name, LogContext.COMMAND to command, LogContext.COPY to command)
                    else LogContext.of(LogContext.SCRIPT to script.name),
                )
            }
        }
    }

    /** The log says that a plugin waits for its data from so many bytes on ([waits]). */
    private const val SAYS_FROM = 5L * 1000 * 1000

    /** Longer than it takes to store a plugin and what files it has. */
    private const val INSTALL_MS = 5_000L

    /**
     * What the log says after an update by itself of a plugin that ran before and now waits for its first setup, with the command
     * that Copy gives. Null when it doesn't, or when that downloads so little that it is done in a moment.
     */
    fun waits(context: Context, script: Script): Pair<String, LogContext>? {
        val state = PluginDataFiles.state(context, script.id)
        if (!script.enabled || !state.auto || !PluginSetup.blocked(script.parsed, state)) return null
        val bytes = PluginDataFiles.missing(context, script.id, state.wanted.filter { it.name in script.parsed.data }).sumOf { it.size }
        if (bytes < SAYS_FROM) return null
        val command = "gui ${script.name}"
        return "${script.parsed.title ?: script.name} needs ${PluginData.bytes(bytes)} of data\nIt runs again once that is downloaded\n'$command' shows how far it is" to
            LogContext.of(LogContext.COMMAND to command, LogContext.COPY to command)
    }
}
