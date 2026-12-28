// LAST_UPDATED: [2026-12-28 Mon 18:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.pictures

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.os.SystemClock
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.pictures.Left
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.pictures.SampleEnd
import com.mtwabpin.kolahal.pictures.SampleEntries
import com.mtwabpin.kolahal.pictures.SamplePlugin
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginItems
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginWallpaper
import com.mtwabpin.kolahal.script.RunDb
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.terminal.WidgetActions
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Tries a plugin that a computer sent ([SamplePlugin]) on this phone for its pictures, with its sample entries, and takes it
 * away again with all that is its own.
 * - It never touches a plugin that is there: one of the same name stops it ([SamplePlugin.taken]).
 * - It has no timers and no events, isn't on a widgets page, and counts as nobody's copy.
 * - It gets what it asks for but for [WITHHELD], what taking the plugin away wouldn't undo. So what it reads on the phone is real, and
 *   can be in the pictures ([readsPhone]): the question says so. Its runs change nothing of what they may read ([HostApi.sample]).
 * - A note of it is on the disk before it is put in place ([Left]), so that one whose process died is taken away at the
 *   next start ([SampleEnd]).
 */
internal object SampleRun {
    /**
     * What a sample run is never allowed: it would reach past the plugin, and stay when the plugin has gone. A full backup that a
     * plugin sent away can't be taken back either. SampleRunTest asks for each access whether it belongs here.
     */
    val WITHHELD = setOf(PluginWallpaper.USES, PluginFolders.USES, PluginItems.USES, HostApi.TERMUX, HostApi.BACKUP, "commands", "clipboard", "dnd", "work", "effects")

    /** Whether a plugin that asks for [uses] can read what is yours in a sample run, such as your todos or your calendar. */
    fun readsPhone(uses: Collection<String>): Boolean = uses.any { it in ScriptAccess.PRIVATE && it !in WITHHELD }

    /**
     * Puts [plugin] in place, gives it its sample entries, runs it and hands its [PictureParts] to [draw], which needs its files. Then the
     * plugin goes, whatever happened, also when this is cancelled. Throws an [IllegalStateException] with a sentence when it can't be put
     * in place, and [PictureRuns.TooLong] at the first run that takes too long.
     */
    suspend fun <T> with(context: Context, plugin: SamplePlugin, draw: suspend (PictureParts) -> T): T = SampleEnd.one.withLock {
        val app = context.applicationContext
        withContext(Dispatchers.IO) { SampleEnd.takeAway(app) }
        val scripts = ScriptRepository.get(app)
        check(withContext(Dispatchers.IO) { scripts.byName(plugin.name) } == null) { SamplePlugin.taken(plugin.name) }
        try {
            val script = withContext(Dispatchers.IO) { install(app, plugin) }
            draw(PictureRuns(app, plugin.name).use { runs -> parts(app, runs, script, plugin.sample) })
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { SampleEnd.takeAway(app) }
        }
    }

    private fun install(context: Context, plugin: SamplePlugin): Script {
        val scripts = ScriptRepository.get(context)
        val left = Left(
            plugin.name, Left.hashOf(plugin.code), null, WidgetStates.placedIds(context, plugin.name).orEmpty(), LogRepository.get(context).maxId(),
        )
        left.write(context)
        // Again, as writing took a moment: making a plugin clears what is kept under its name.
        check(scripts.byName(plugin.name) == null) { SamplePlugin.taken(plugin.name) }
        val script = try {
            scripts.create(
                plugin.name, plugin.lang, plugin.code,
                enabled = false, serviceSeen = ScriptMeta.service(plugin.code).fingerprint, files = plugin.files,
            )
        } catch (e: SQLiteConstraintException) {
            throw IllegalStateException(SamplePlugin.taken(plugin.name), e)
        }
        left.copy(id = script.id).write(context)
        for (item in ScriptMeta.uses(plugin.code)) scripts.setAccess(script.id, item, item !in WITHHELD)
        // An event runs a plugin unless it is switched off ([ScriptAccess.Grants]).
        for (event in ScriptMeta.events(plugin.code)) scripts.setAccess(script.id, event, false)
        scripts.setEnabled(script.id, true)
        // As if its widget were on a page: only then is what it shows stored.
        if (ScriptMeta.widget(plugin.code) != null) scripts.setWidgetPlaced(plugin.name, setOf(""))
        val options = ScriptOptions(context)
        plugin.sample.options.forEach { (option, value) -> options.set(plugin.name, option, value) }
        return checkNotNull(scripts.byId(script.id)) { "The plugin couldn't be put in place." }
    }

    /** Gives [script] its entries, runs it as they say, and returns what there is to draw. */
    private suspend fun parts(context: Context, runs: PictureRuns, script: Script, sample: SampleEntries): PictureParts {
        val missing = ArrayList<String>()
        val command = ScriptMeta.isCommand(script.code)
        // It makes its tables. What it prints now is of no use: it has no entries yet.
        PictureRuns.errorIn(runs.typed(script, ""))?.let { missing += "Its first run failed: $it" }
        withContext(Dispatchers.IO) { missing += seed(context, script, sample) }
        sample.forms.forEachIndexed { i, form ->
            // As the plugin's page starts it, or its widget for a plugin without one.
            val event = if (ScriptMeta.hasPage(script.code)) PluginPages.event(null) else WidgetActions.event(null)
            runs.form(script, form.args, event + (FormRuns.VALUES to form.values))?.let { missing += "Form ${i + 1} of sample.json was refused: $it" }
        }
        var printed: Pair<String, List<LogEntry>>? = null
        for (words in sample.commands) {
            val lines = runs.typed(script, words)
            PictureRuns.errorIn(lines)?.let { missing += "'${script.name} $words' failed: $it" }
            if (PictureParts.printed(lines, script.name).isNotEmpty()) printed = words to lines
        }
        val shots = ArrayList<PicturePlan.Shot>()
        if (ScriptMeta.widget(script.code) != null) runs.widget(script)
        if (ScriptMeta.hasPage(script.code)) PictureParts.pages(context, runs, script, sample.pages ?: listOf(""), shots, missing)
        PictureParts.widgets(context, script, sample.widgets, shots, missing)
        if (command) {
            val typed = sample.command?.map { it to runs.typed(script, it) }
                // Without commands, what it prints when typed alone.
                ?: listOf(printed ?: ("" to runs.typed(script, "")))
            for ((words, lines) in typed.take(PluginPictures.Kind.COMMAND.most)) {
                val shown = PictureParts.printed(lines, script.name)
                val line = "${script.name} $words".trim()
                if (shown.isNotEmpty()) shots += PicturePlan.Shot.Command(listOf(typedLine(line, shown.first().ts)) + shown)
                // A plugin that is a page first prints nothing when it is typed: no fault, unless it was asked for.
                else if (sample.command != null || shots.isEmpty()) missing += "'$line' printed nothing" + (PictureRuns.errorIn(lines)?.let { ": $it" } ?: ".")
            }
        }
        return PictureParts(PictureParts.plan(script, shots.sortedBy { it.kind }), missing)
    }

    /** The typed line above its output in the picture. It isn't in the log: nobody typed it. */
    private fun typedLine(text: String, at: Long) = LogEntry(0, at, LogKind.COMMAND, null, text, LogContext.EMPTY)

    /**
     * Gives [script] what sample.json has for its store and its database. What couldn't be, in sentences. The database gets as long as
     * one run for all its statements, and [PictureRuns.TooLong] is thrown after that.
     */
    private suspend fun seed(context: Context, script: Script, sample: SampleEntries): List<String> {
        val wrong = ArrayList<String>()
        fun why(e: Throwable) = e.message?.lineSequence()?.firstOrNull() ?: "it failed"
        val store = KvStore(context, ScriptRepository.scopeOf(script.id))
        for ((key, value) in sample.store) runCatching { store.set(key, value) }.onFailure { wrong += "sample.json's store '${key.takeWhole(40)}' couldn't be set: ${why(it)}" }
        if (sample.db.isEmpty()) return wrong
        val end = SystemClock.elapsedRealtime() + PictureRuns.LIMIT_MS
        val db = RunDb(context, script.id, exists = { true }, remaining = { (end - SystemClock.elapsedRealtime()).coerceAtLeast(1) })
        try {
            sample.db.forEachIndexed { i, sql ->
                currentCoroutineContext().ensureActive()
                if (SystemClock.elapsedRealtime() >= end) throw PictureRuns.TooLong("The db statements of sample.json took longer than ${PictureRuns.LIMIT_MS / 1000} seconds.")
                runCatching { db.exec(sql, emptyList(), pad = false) }.onFailure { wrong += "Statement ${i + 1} of sample.json's db failed: ${why(it)}" }
            }
        } finally {
            db.close()
        }
        return wrong
    }
}
