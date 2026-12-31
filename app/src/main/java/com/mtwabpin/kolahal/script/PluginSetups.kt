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
import com.mtwabpin.kolahal.data.Script
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap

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
     * back from a backup, say) gets them from the list, when that has the version installed. That may go online.
     */
    fun plan(context: Context, script: Script): Plan {
        val p = script.parsed
        var state = PluginDataFiles.state(context, script.id)
        PluginSetup.unknown(p, state).firstOrNull()?.let { file ->
            listed(context, script)?.let { PluginDataFiles.want(context, script.id, it) }
            state = PluginDataFiles.state(context, script.id)
            PluginSetup.unknown(p, state).firstOrNull() ?: return@let
            return Plan(
                0,
                if (ScriptCatalog(context).installedFrom(script.name) == null) "$file isn't on this phone\nImport the plugin again with its data folder"
                else "$file isn't in the plugin list\nUpdate the plugin, or check your internet connection",
            )
        }
        val missing = PluginDataFiles.missing(context, script.id, state.wanted.filter { it.name in p.data })
        missing.firstOrNull { it.url == null }?.let { return Plan(0, "${it.name} isn't on this phone\nImport the plugin again with its data folder") }
        return Plan(missing.sumOf { it.size })
    }

    /** The data files that the list has for the version of [script] that is installed, or null. */
    private fun listed(context: Context, script: Script): List<DataFile>? {
        val catalog = ScriptCatalog(context)
        val origin = catalog.origin(script.name) ?: return null
        val source = catalog.sources().firstOrNull { it.name == origin.source } ?: return null
        fun find(entries: List<ScriptCatalog.Entry>?) = entries?.firstOrNull { it.name == script.name && it.stamp == origin.sha256 }
        val entry = find(catalog.cached(source)) ?: find(catalog.listing(source, refresh = true).entries) ?: return null
        return catalog.dataFiles(entry)
    }

    /**
     * Starts the setup of [script]. [asked]: you did, on its page, so it starts anew at once. Otherwise one that is on goes
     * on, and a large download waits for a network that costs nothing.
     */
    fun start(context: Context, script: Script, asked: Boolean): Operation {
        val state = PluginDataFiles.state(context, script.id)
        val bytes = PluginDataFiles.missing(context, script.id, state.wanted.filter { it.name in script.parsed.data }).sumOf { it.size }
        val code = work(context, script, SetupRun.CODE, asked).build()
        val wm = WorkManager.getInstance(context)
        val stamp = PluginSetup.stamp(script.parsed, state)
        // One of the version before is of no use any more.
        val other = started.put(script.id, stamp).let { it != null && it != stamp }
        val policy = if (asked || other) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        if (bytes == 0L) return wm.enqueueUniqueWork(queue(script.id), policy, code)
        val network = if (!asked && bytes >= PluginSetup.ASKS_FROM) NetworkType.UNMETERED else NetworkType.CONNECTED
        val files = work(context, script, SetupRun.FILES, asked)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .build()
        return wm.beginUniqueWork(queue(script.id), policy, files).then(code).enqueue()
    }

    private fun work(context: Context, script: Script, part: String, asked: Boolean): OneTimeWorkRequest.Builder =
        OneTimeWorkRequestBuilder<ScriptWorker>()
            .setInputData(ScriptScheduler.remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putString(ScriptWorker.KEY_SETUP, part)
                putBoolean(ScriptWorker.KEY_INTERACTIVE, asked)
            })
            .addTag("script")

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
     * Starts the setup of [script] when it is due and it was set up before ([PluginSetup.byItself]): after an update.
     * One of a plugin that was switched off is stopped. For [ScriptScheduler.sync], which every change of a plugin and each start of Kolahal calls.
     */
    fun sync(context: Context, script: Script) {
        val p = script.parsed
        if (!PluginSetup.needed(p)) return
        if (!script.enabled) {
            cancel(context, script.id)
            return
        }
        if (PluginSetup.byItself(p, PluginDataFiles.state(context, script.id), System.currentTimeMillis())) start(context, script, asked = false)
    }
}
