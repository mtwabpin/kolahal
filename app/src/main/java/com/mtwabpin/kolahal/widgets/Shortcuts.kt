// LAST_UPDATED: [2026-12-25 Fri 00:19]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.takeSeen
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Json

/**
 * One button of the built-in Shortcuts widget.
 * - [label]: what the button says.
 * - [command]: what a tap runs, as if you had typed it and pressed Enter.
 * - [icon]: an emoji or a letter, or null.
 */
data class Shortcut(val label: String, val command: String, val icon: String? = null)

/**
 * The list of the Shortcuts widget: the commands you picked, in the order of the buttons.
 * - You change it in the Widgets screen, and nowhere else. A tap on a button runs its command as a
 *   gesture runs the command you set for it, so the command may be a sensitive one (`torch`).
 * - No command and no script function writes the list, so a script can't plant a command behind a
 *   button. ShortcutsWriteTest checks that.
 * - It is a JSON list under one key of home's own preferences ([Stores.LAUNCHER]): no new store.
 *   A backup carries it with that file.
 *
 * [decode], [encode] and [clean] are pure.
 */
object Shortcuts {
    /** The most buttons the widget has. */
    const val MAX = 8
    const val MAX_LABEL = 24

    /** A command is as long as the arguments of a widget's tap may be. */
    const val MAX_COMMAND = 200
    /** An icon that is no name: at most this many characters as they are seen, within [WidgetParser.MAX_ICON_UNITS], as a widget's. */
    const val MAX_ICON = 4

    /** What the editor lets you type for an icon: room for a name ([WidgetIcons]). */
    const val MAX_ICON_TYPED = 16

    /** Only this file names the key. */
    private const val KEY = "widget.shortcuts"

    private val BREAKS = Regex("""\s*[\r\n]+\s*""")

    /** [text] on one line, without spaces at its ends. */
    private fun oneLine(text: String): String = text.replace(BREAKS, " ").trim()

    /**
     * [list] as it is stored and shown.
     * - A shortcut without a command is left out. Only the first [MAX] of the others are kept.
     * - A command is one line, at most [MAX_COMMAND] characters. The cut adds no "…": that would be
     *   part of what runs.
     * - A label is one line, cut at [MAX_LABEL] with "…". Without a label, the command is the label.
     * - An icon is a name ([WidgetIcons]), or else at most [MAX_ICON] characters as they are seen.
     *   An emoji made of several is kept whole or left out, with no "…". An empty one is null.
     */
    fun clean(list: List<Shortcut>): List<Shortcut> = list.mapNotNull { s ->
        val command = oneLine(s.command).takeWhole(MAX_COMMAND).trim()
        if (command.isEmpty()) return@mapNotNull null
        val label = cutLabel(oneLine(s.label).ifEmpty { command })
        val icon = s.icon?.let(::oneLine)
            ?.let { if (WidgetIcons.isName(it)) it else it.takeSeen(MAX_ICON, WidgetParser.MAX_ICON_UNITS) }
            ?.takeIf { it.isNotEmpty() }
        Shortcut(label, command, icon)
    }.take(MAX)

    /** [label] cut at [MAX_LABEL] with "…". */
    private fun cutLabel(label: String): String =
        if (label.length <= MAX_LABEL) label else label.takeWhole(MAX_LABEL - 1).trimEnd() + "…"

    /** The label you gave [shortcut], which is [clean], or empty where its command is its label, cut or whole: then a new command is the label too. */
    fun ownLabel(shortcut: Shortcut): String = shortcut.label.takeIf { it != cutLabel(shortcut.command) }.orEmpty()

    // ---- what the editor does to a list: each gives a new, clean list -------------------------

    /** [list] with [shortcut] at [index]: in the place of the one there, or at the end when [index] is the list's size. */
    fun with(list: List<Shortcut>, index: Int, shortcut: Shortcut): List<Shortcut> = clean(
        when (index) {
            in list.indices -> list.mapIndexed { i, s -> if (i == index) shortcut else s }
            list.size -> list + shortcut
            else -> list
        },
    )

    /** [list] without the shortcut at [index]. */
    fun without(list: List<Shortcut>, index: Int): List<Shortcut> =
        clean(list.filterIndexed { i, _ -> i != index })

    /** [list] with the shortcut at [index] one place earlier ([direction] -1) or later (+1). No change at an end of the list. */
    fun moved(list: List<Shortcut>, index: Int, direction: Int): List<Shortcut> {
        val to = index + direction.coerceIn(-1, 1)
        if (index !in list.indices || to !in list.indices) return list
        return clean(list.toMutableList().apply { add(to, removeAt(index)) })
    }

    /** The longest command a review line shows whole, as for an alias. A longer one ends in "…". */
    private const val MAX_REVIEW = 60

    /**
     * What is worth a look after a backup file was imported: one line for each shortcut that the
     * file brought, such as `shortcut Torch = torch`. A button runs its command at one tap, so you
     * should see each command that you did not set yourself.
     * - [before] is the list on the phone before the import, and [after] the list after it.
     * - A shortcut that was there before with the same label and the same command is yours: it is
     *   not listed. One whose command changed under its old label is listed.
     * - A file that brought no list changes nothing, so nothing is listed.
     */
    fun review(before: List<Shortcut>, after: List<Shortcut>): List<String> {
        val mine = before.map { it.label to it.command }.toSet()
        return after.filter { (it.label to it.command) !in mine }.map { s ->
            val command =
                if (s.command.length > MAX_REVIEW) s.command.takeWhole(MAX_REVIEW - 1) + "…" else s.command
            // A shortcut with no label of its own has its command as the label: say it once.
            if (ownLabel(s).isEmpty()) "shortcut $command" else "shortcut ${s.label} = $command"
        }
    }

    /**
     * The list stored as [text]. Anything that isn't a list gives an empty list, and an item that
     * isn't a shortcut is skipped: it never throws. What it returns is [clean].
     */
    fun decode(text: String?): List<Shortcut> {
        if (text.isNullOrBlank()) return emptyList()
        // Throwable, not Exception: deeply nested rubbish ends the reader with a StackOverflowError.
        val items = try {
            Json.parse(text) as? List<*>
        } catch (_: Throwable) {
            null
        }
        return clean(
            items.orEmpty().mapNotNull { item ->
                val m = item as? Map<*, *> ?: return@mapNotNull null
                val command = m["command"] as? String ?: return@mapNotNull null
                Shortcut(
                    label = m["label"] as? String ?: "",
                    command = command,
                    icon = m["icon"] as? String
                )
            },
        )
    }

    /** The JSON for [list], after [clean]: `[{"label":"Torch","command":"torch","icon":"🔦"}]`. An icon that is null is left out. */
    fun encode(list: List<Shortcut>): String = Json.stringify(
        clean(list).map { s ->
            buildMap {
                put("label", s.label); put(
                "command",
                s.command
            ); s.icon?.let { put("icon", it) }
            }
        },
    )

    /** The stored list. It reads a preferences file, so call it off the main thread. */
    fun read(context: Context): List<Shortcut> =
        decode(Stores.LAUNCHER.open(context).getString(KEY, null))

    /**
     * Stores [list], after [clean]. Only the Widgets screen's editor calls this, through the view
     * model. Never call it for a command or for a script.
     */
    fun write(context: Context, list: List<Shortcut>) {
        Stores.LAUNCHER.open(context).edit { putString(KEY, encode(list)) }
    }
}
