// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.pictures

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.pictures.Left
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.pictures.SampleEntries
import com.mtwabpin.kolahal.pictures.SamplePlugin
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginItems
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginWallpaper
import com.mtwabpin.kolahal.script.RunDb
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.terminal.WidgetActions
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Tries a plugin that a computer sent ([SamplePlugin]) on this phone for its pictures, with its sample entries, and takes it
 * away again with all that is its own.
 * - It never touches a plugin that is there: one of the same name stops it ([SamplePlugin.taken]).
 * - It has no timers and no events, isn't on a widgets page, and counts as nobody's copy.
 * - It gets what it asks for but for [WITHHELD], what taking the plugin away wouldn't undo.
 * - A note of it is on the disk before it is put in place ([Left]), so that one whose process died is taken away at the
 *   next start ([clean]).
 */
internal object SampleRun {
    /** What a sample run is never allowed: it would reach past the plugin, and stay when the plugin has gone. */
    val WITHHELD = setOf(PluginWallpaper.USES, PluginFolders.USES, PluginItems.USES, HostApi.TERMUX, "commands", "clipboard", "dnd", "work", "effects")

    /** One at a time, and [clean] never during one. */
    private val one = Mutex()

    /**
     * Puts [plugin] in place, gives it its sample entries, runs it and hands its [PictureParts] to [draw], which needs its files. Then the
     * plugin goes, whatever happened. Throws an [IllegalStateException] with a sentence when it can't be put in place.
     */
    suspend fun <T> with(context: Context, plugin: SamplePlugin, draw: suspend (PictureParts) -> T): T = one.withLock {
        val app = context.applicationContext
        withContext(Dispatchers.IO) { takeAway(app) }
        val scripts = ScriptRepository.get(app)
        check(withContext(Dispatchers.IO) { scripts.byName(plugin.name) } == null) { SamplePlugin.taken(plugin.name) }
        try {
            val script = withContext(Dispatchers.IO) { install(app, plugin) }
            draw(PictureRuns(app, plugin.name).use { runs -> parts(app, runs, script, plugin.sample) })
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { takeAway(app) }
        }
    }

    /** At the start of home's process: takes away the plugin of a sample run that the process before didn't end. Not on the main thread. */
    fun clean(context: Context) {
        if (!Left.file(context).exists() || !one.tryLock()) return
        try {
            takeAway(context)
        } finally {
            one.unlock()
        }
    }

    private fun install(context: Context, plugin: SamplePlugin): Script {
        val scripts = ScriptRepository.get(context)
        val left = Left(
            plugin.name, null, WidgetStates.placedIds(context, plugin.name).orEmpty(), LogRepository.get(context).maxId(),
            if ("todos" in ScriptMeta.uses(plugin.code)) TodoStore.get(context).all().associate { it.id to it.done } else emptyMap(),
        )
        left.write(context)
        val script = scripts.create(
            plugin.name, plugin.lang, plugin.code,
            enabled = false, serviceSeen = ScriptMeta.service(plugin.code).fingerprint, files = plugin.files,
        )
        left.copy(id = script.id).write(context)
        for (item in ScriptMeta.uses(plugin.code)) scripts.setAccess(script.id, item, item !in WITHHELD)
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
        PictureParts.widgets(context, script, sample.widgets, shots, missing) { "Its widget showed nothing." }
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

    /** Gives [script] what sample.json has for its store and its database. What couldn't be, in sentences. */
    private fun seed(context: Context, script: Script, sample: SampleEntries): List<String> {
        val wrong = ArrayList<String>()
        fun why(e: Throwable) = e.message?.lineSequence()?.firstOrNull() ?: "it failed"
        val store = KvStore(context, ScriptRepository.scopeOf(script.id))
        for ((key, value) in sample.store) runCatching { store.set(key, value) }.onFailure { wrong += "sample.json's store '${key.take(40)}' couldn't be set: ${why(it)}" }
        if (sample.db.isEmpty()) return wrong
        val db = RunDb(context, script.id, exists = { true }, remaining = { PictureRuns.LIMIT_MS })
        try {
            sample.db.forEachIndexed { i, sql ->
                runCatching { db.exec(sql, emptyList(), pad = false) }.onFailure { wrong += "Statement ${i + 1} of sample.json's db failed: ${why(it)}" }
            }
        } finally {
            db.close()
        }
        return wrong
    }

    /** Takes away the plugin of the last sample run, if any is left, and all it left behind. Does what it can: what fails is tried again at the next start. */
    private fun takeAway(context: Context) {
        val left = Left.read(context) ?: return
        val scripts = ScriptRepository.get(context)
        val done = runCatching {
            val script = scripts.byName(left.name)
            // Another one of that name isn't ours: the run stopped before its own was there.
            if (script != null && (left.id == null || left.id == script.id)) scripts.delete(script.id)
            scripts.setWidgetPlaced(left.name, left.placed)
            WidgetStates.forgetScript(context, left.name)
            if (left.todos.isNotEmpty()) {
                val todos = TodoStore.get(context)
                todos.all().forEach { todo -> left.todos[todo.id]?.takeIf { it != todo.done }?.let { was -> todos.setDone(todo.id, was) } }
            }
            val logs = LogRepository.get(context)
            logs.recent(MOST_LINES, afterId = left.log)
                .filter { it.source == left.name || it.ctx.values[LogContext.SCRIPT] == left.name }
                .forEach { logs.delete(it.id) }
        }.isSuccess
        if (done) Left.file(context).delete()
    }

    private const val MOST_LINES = 5_000
}
