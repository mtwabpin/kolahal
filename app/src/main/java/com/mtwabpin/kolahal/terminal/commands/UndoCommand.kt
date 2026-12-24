// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import com.mtwabpin.kolahal.data.Changes
import com.mtwabpin.kolahal.data.Changes.Area
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.terminal.LastChange

/** `undo` ([com.mtwabpin.kolahal.data.Lab.Feature.UNDO]): takes back the last change ([LastChange]) and says what that was. */
class UndoCommand(context: Context) : CommandGroup(context) {
    private val last = LastChange.get(context)
    private val conf = Config.get(context)

    fun run() = when (val result = last.undo()) {
        LastChange.Result.Nothing -> info("Nothing to undo\n$TAKES")
        is LastChange.Result.Not -> info(
            "undo can't take back '${result.name}'\n$TAKES" + if (result.earlier) "\nType undo again for the change before it" else "",
        )

        is LastChange.Result.Done -> done(result)
    }

    private fun done(result: LastChange.Result.Done) {
        val changes = result.done
        if (changes.isNotEmpty()) {
            val what = if (changes.size > SHOWN) "${changes.size} changes" else changes.joinToString("\n") { says(it) }
            // About one app, the line is that app's: it hides with a locked private space.
            val app = changes.singleOrNull()?.let { app(it.item) }
            app?.let { typedFor(it.profile) }
            info(
                "${if (result.again) "Redone" else "Undone"}: $what\nType undo again to ${if (result.again) "undo it" else "put it back"}",
                app?.let(::appContext) ?: LogContext.EMPTY,
            )
        }
        if (result.left.isNotEmpty()) {
            val names = result.left.take(SHOWN).joinToString(", ", transform = ::name)
            info("Not undone: $names${if (result.left.size > SHOWN) " and ${result.left.size - SHOWN} more" else ""}\nChanged again since, or the app isn't available now")
        }
    }

    private fun app(item: Changes.Item) = if (item.area == Area.HIDDEN || item.area == Area.LABEL) last.appOf(item.name) else null

    /** What [change] left, as the commands say it. */
    private fun says(change: Changes.Change): String {
        val (item, _, value) = change
        return when (item.area) {
            Area.SETTING -> "${item.name} = ${Keys.byName(item.name)?.let { conf.display(it) }.orEmpty()}"
            Area.HIDDEN -> "${name(item)} ${if (value != null) "is hidden" else "isn't hidden"}"
            Area.LABEL -> (app(item)?.originalLabel ?: "The app").let { if (value != null) "$it → $value" else "$it has its own name" }
            Area.ALIAS -> if (value == null) "no alias ${item.name}" else "alias ${Aliases.shown(item.name, value.drop(1), LastChange.eager(value))}"
        }
    }

    private fun name(item: Changes.Item): String = when (item.area) {
        Area.SETTING -> item.name
        Area.HIDDEN, Area.LABEL -> app(item)?.label ?: "an app"
        Area.ALIAS -> "alias ${item.name}"
    }

    private companion object {
        const val TAKES = "undo takes back settings, hidden and renamed apps, and aliases"

        /** More than this many changes are counted, not listed. */
        const val SHOWN = 3
    }
}
