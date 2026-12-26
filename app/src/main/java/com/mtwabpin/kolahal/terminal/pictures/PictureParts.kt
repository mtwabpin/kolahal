// LAST_UPDATED: [2026-12-26 Sat 11:51]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.pictures

import android.content.Context
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.pictures.SampleEntries
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.WidgetActions
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetStates
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** What there is to draw of a plugin ([plan]), and a sentence for each part there is nothing of ([missing]). */
internal class PictureParts(val plan: PicturePlan, val missing: List<String>) {
    companion object {
        /**
         * The parts of the plugin [script] as it is on this phone: its page, which it is run for as `gui` runs it, its widget
         * as it shows now, and its last typed line in the log with what that printed. A widget that is on no page shows nothing,
         * so it is run for its picture ([fill]).
         */
        suspend fun now(context: Context, script: Script): PictureParts {
            val meta = ScriptMeta.parse(script.code)
            val missing = ArrayList<String>()
            val shots = ArrayList<PicturePlan.Shot>()
            val widget = meta.widget != null
            if (!script.enabled) {
                val off = listOfNotNull("its page".takeIf { meta.hasPage }, "its widget".takeIf { widget })
                if (off.isNotEmpty()) missing += "${script.name} is off. Turn it on to have a picture of ${off.joinToString(" and ")}."
            } else {
                val waits = widget && WidgetHost.get(context).placedOf(script.name).none { it.first }
                try {
                    try {
                        if (waits || meta.hasPage) PictureRuns(context, script.name).use { runs ->
                            if (waits) fill(context, runs, script)
                            if (meta.hasPage) pages(context, runs, script, listOf(""), shots, missing)
                        }
                    } catch (e: PictureRuns.TooLong) {
                        // Its last command needs no run, nor does a widget that is on a page.
                        missing += e.message.orEmpty()
                    }
                    if (widget) widgets(context, script, null, shots, missing)
                } finally {
                    // Also when the sheet was closed meanwhile.
                    if (waits) withContext(NonCancellable + Dispatchers.IO) { empty(context, script.name) }
                }
            }
            if (meta.isCommand) {
                val last = withContext(Dispatchers.IO) { lastRun(LogRepository.get(context), script.name) }
                if (last == null) missing += "Nothing that ${script.name} printed is in the log. Run it so that it prints something to have a picture of that."
                else shots += PicturePlan.Shot.Command(last)
            }
            return PictureParts(plan(script, shots), missing)
        }

        /**
         * Runs [script] to fill its widget, which is on no page. As only a placed widget's content is stored, the database says for the
         * moment that it is placed, until [empty]. Should Kolahal be closed meanwhile, its next start puts that right ([WidgetHost.syncAccess]).
         */
        private suspend fun fill(context: Context, runs: PictureRuns, script: Script) {
            withContext(Dispatchers.IO) {
                ScriptRepository.get(context).setWidgetPlaced(script.name, WidgetStates.placedIds(context, script.name).orEmpty() + WidgetRef(script.name).id)
            }
            runs.widget(script)
        }

        /** After [fill]: the database follows the placed list again, and what the widget stored goes, unless you placed it meanwhile. */
        private fun empty(context: Context, name: String) {
            val host = WidgetHost.get(context)
            host.syncAccess()
            if (host.placedOf(name).none { it.first }) WidgetStates.forget(context, name)
        }

        fun plan(script: Script, shots: List<PicturePlan.Shot>) =
            PicturePlan(script.name, ScriptMeta.title(script.code) ?: script.name, ScriptMeta.icon(script.code), shots)

        /** Opens the pages of [script] by their [words] ([SampleEntries.pages]) into [shots]. What went wrong goes to [missing]. */
        suspend fun pages(
            context: Context, runs: PictureRuns, script: Script, words: List<String>, shots: MutableList<PicturePlan.Shot>, missing: MutableList<String>,
        ) {
            val state = withContext(Dispatchers.IO) { WidgetStates.read(context, script.name) }
            for (page in words.take(PluginPictures.Kind.PAGE.most)) {
                val tap = if (page.isBlank()) taps(state.spec).firstOrNull(::opens) else null
                val args = tap?.args ?: page.ifBlank { ScriptMeta.page(script.code).orEmpty() }
                val shown = runs.page(script, args, tap?.let { WidgetActions.event(it.label) })
                val which = if (page.isBlank()) "Its page" else "Its page '$page'"
                if (shown.page != null) shots += PicturePlan.Shot.Page(args, shown.page)
                else missing += "$which didn't open" + (shown.said.firstOrNull()?.lineSequence()?.firstOrNull()?.let { ": $it" } ?: ".")
            }
        }

        /** Adds the widget of [script] as it is stored, at [sizes] or its own ones, to [shots]. */
        suspend fun widgets(
            context: Context, script: Script, sizes: List<WidgetSize>?, shots: MutableList<PicturePlan.Shot>, missing: MutableList<String>,
        ) {
            val widget = ScriptMeta.widget(script.code) ?: return
            val state = withContext(Dispatchers.IO) { WidgetStates.read(context, script.name) }
            val spec = state.spec
            if (spec == null) {
                missing += state.error?.let { "Its widget has nothing to show: ${it.lineSequence().first()}" } ?: "Its widget showed nothing."
                return
            }
            val title = spec.base.title ?: ScriptMeta.title(script.code) ?: script.name
            for (size in sizes ?: sizesOf(widget)) shots += PicturePlan.Shot.Widget(title, size, state.setAt, spec)
        }

        /** The sizes a widget is pictured at when nobody says: its own, then 2x2 or 4x2 where its kind has it. Two at most. */
        fun sizesOf(widget: ScriptMeta.Widget): List<WidgetSize> =
            (listOf(widget.size) + listOf(WidgetSize.S2X2, WidgetSize.S4X2).filter { it in widget.kind.sizes }).distinct().take(2)

        /** The last line typed for the plugin [name] that printed something, with what it printed. Null when the log has none. */
        fun lastRun(logs: LogRepository, name: String): List<LogEntry>? {
            val lines = logs.recent(LOOK_BACK)
            val output = lines.filter { it.kind != LogKind.COMMAND && it.ctx.values[LogContext.FROM] != null }.groupBy { it.ctx.values[LogContext.FROM] }
            for (command in lines.asReversed()) {
                if (command.kind != LogKind.COMMAND || command.text.trim().substringBefore(' ') != name) continue
                val printed = printed(output[command.id.toString()].orEmpty(), name)
                if (printed.isNotEmpty()) return listOf(command) + printed
            }
            return null
        }

        /** Of a run's [lines], what it printed: not Kolahal's own word that there was nothing, nor an error. The first ones only, as more than those isn't drawn. */
        fun printed(lines: List<LogEntry>, name: String): List<LogEntry> =
            lines.filter { it.kind != LogKind.ERROR && it.text != "$name ran: nothing to show" && !it.text.startsWith("Running $name") }.take(PicturePlan.MOST_LINES)

        /** The taps of a card that run the plugin: the card's own, its button's and its parts'. */
        private fun taps(spec: WidgetSpec?): List<WidgetTap> = if (spec == null) emptyList() else
            listOfNotNull(spec.base.tap, spec.base.button?.tap) + when (spec) {
                is WidgetSpec.Rows -> spec.items.mapNotNull { it.tap }
                is WidgetSpec.Buttons -> spec.items.map { it.tap }
                is WidgetSpec.Tiles -> spec.items.mapNotNull { it.tap }
                is WidgetSpec.Agenda -> spec.events.mapNotNull { it.tap }
                else -> emptyList()
            }

        private fun opens(tap: WidgetTap) = tap.toPage && tap.args != null && tap.form == null

        /** How far back in the log a command's last run is looked for, in lines. */
        private const val LOOK_BACK = 5_000
    }
}
