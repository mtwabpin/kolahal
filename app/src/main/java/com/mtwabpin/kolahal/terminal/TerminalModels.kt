// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Script

/**
 * One-off requests from the view model to the activity or the screen. The GUI pages ask the
 * activity for its file pickers this way too, so no page needs a callback from the activity.
 */
sealed interface UiEvent {
    data object RequestNotificationPermission : UiEvent
    data object ScrollToBottom : UiEvent
    data object FocusPrompt : UiEvent
    data object HideKeyboard : UiEvent
    data object PickScriptFolder : UiEvent
    data object RequestContactsPermission : UiEvent
    data object PickContact : UiEvent
    data object RequestCalendarPermission : UiEvent
    data object RequestCallLogPermission : UiEvent
    data object RequestTermuxPermission : UiEvent
    data object PickFont : UiEvent
    data object PickBackupFolder : UiEvent

    /** The switch of a plugin's folder, or Change folder: asks for the folder of the plugin [id] ([com.mtwabpin.kolahal.script.PluginFolders]). */
    data class PickPluginFolder(val id: Long) : UiEvent
    data object ShowQuick : UiEvent

    /** So many log [lines] couldn't be deleted (a full storage): home says so. */
    data class NotDeleted(val lines: Int) : UiEvent

    /** Remind me… in a log line's sheet: opens the sheet that asks when to be reminded of [text], with a row for each of [choices]. */
    data class RemindOfLine(val text: String, val choices: List<LogAction>) : UiEvent

    /** Settings → Backup → Export everything: asks where to save the backup file. */
    data object ExportBackup : UiEvent

    /** Settings → Backup → Import a backup: asks for the file. */
    data object ImportBackup : UiEvent

    /** Scripts → Add script → Import a file: asks for the script files. */
    data object ImportScripts : UiEvent

    /** Export, for one script: asks where to save [script]. */
    data class ExportScript(val script: Script) : UiEvent

    /** `edit`: asks for a file, to open in the text editor. */
    data object PickTextFile : UiEvent

    /** `edit new`: asks where to make a file called [name], to open in the text editor. */
    data class NewTextFile(val name: String) : UiEvent

    /** `edit <file>`: opens the file at [uri] in the text editor. */
    data class OpenTextFile(val uri: String) : UiEvent

    /**
     * `gui notes`, `gui todo`, `gui usage`, `gui feeds`: opens [window], a window of its own ([GuiWindow]). With
     * [note], the Notes window opens that note in its editor: a tap on a `note` line. With [newNote], it opens its
     * editor on a new note: the Notes card's +. With [todo], the Todo window opens that todo's page:
     * `gui todo <id>`, a todo's words on the Todos card. With [compose], the Todo or Reminders window
     * opens with its composer ready to type: an empty card's Add todo or Add reminder. With [reminder],
     * the Reminders window opens that reminder's Edit: a reminder on the Agenda card.
     */
    data class OpenWindow(
        val window: GuiWindow,
        val note: Long? = null,
        val newNote: Boolean = false,
        val todo: Long? = null,
        val compose: Boolean = false,
        val reminder: Long? = null,
    ) : UiEvent

    /**
     * `script edit`, the script's sheet, an error line's tap: opens script [id] in the script editor, a
     * window of its own for each script. With [line], the cursor goes to that line, also in a window
     * that is open already.
     */
    data class OpenScriptEditor(val id: Long, val line: Int? = null, val module: String? = null) : UiEvent

    /** `shader edit`, the shader's details: opens shader [name] in the shader editor, a window of its own for each shader. */
    data class OpenShaderEditor(val name: String) : UiEvent

    /** `gui <plugin>`, a widget's tap with `page = "plugin"`: brings up the window of the plugin [script]'s page ([PluginWindows]). */
    data class OpenPluginPage(val script: String) : UiEvent
}

/** Something the user can tap in the suggestion strip. Immutable, as each kind of it is. */
@androidx.compose.runtime.Immutable
sealed interface Suggestion {
    val label: String

    /** Identifies the row in the suggestion lists. [TerminalViewModel.suggestions] never returns two rows with the same key. */
    val key: String

    /** True when Enter does what this row does. Only the first row can have it. That row is marked with a ⏎. */
    val enter: Boolean

    /**
     * An app: a tap opens it. [line] is the command that opens this app and no other (`open Gmail -w`), for
     * where the row goes into the prompt: Tab, and after `&&`. Its name alone may be a command's, or another
     * profile's copy.
     */
    // Immutable: a row whose suggestion is equal to the last one is skipped as you type.
    @androidx.compose.runtime.Immutable
    data class App(val app: AppEntry, override val enter: Boolean = false, val line: String = "open ${app.label}") : Suggestion {
        override val label get() = app.label
        override val key get() = "a:" + app.key
    }

    /**
     * The row's icon is chosen in this order:
     * - [app]: the app this completion is about (`uninstall maps`, `open maps:…`). Its icon is shown.
     * - [icon]: a drawable for the kind of thing it is (a feed, a script, a contact).
     * - Otherwise, the terminal glyph.
     *
     * [help] is shown beside the row when the command and config descriptions don't apply.
     *
     * [ownFrom]: where the user's own words start in [label] (an earlier note's text, an app named in
     * the log), which `scramble` hides from there on. Null when the label holds none.
     *
     * [runs]: a tap runs [replacement] at once, as Enter would, rather than put it in the prompt.
     */
    @androidx.compose.runtime.Immutable
    data class Completion(
        override val label: String,
        val replacement: String,
        val app: AppEntry? = null,
        val icon: Int? = null,
        val help: String? = null,
        override val enter: Boolean = false,
        /** The calculator's answer while you type: (the value, what goes under it), drawn large as in the log. */
        val big: Pair<String, String>? = null,
        val ownFrom: Int? = null,
        val runs: Boolean = false,
    ) : Suggestion {
        override val key get() = "c:" + replacement.trimEnd()
    }
}

/**
 * What the Undo bar under the log offers.
 * - [text] says what was done.
 * - [undo] reverses it.
 * - [expire] runs when undo is no longer possible: the offer timed out, or another offer replaced it.
 * - [oneLine]: one line went (a delete). The log fades it out, and in again on Undo
 *   ([com.mtwabpin.kolahal.ui.home.LineMotion]); a clear goes and comes back at once.
 */
class UndoOffer(val text: String, val expire: () -> Unit = {}, val oneLine: Boolean = false, val undo: () -> Unit)

/**
 * One entry of a log line's long-press menu.
 * - [label]: the full words. A screen reader hears them, the TTY sheet shows them, and a sheet
 *   without [place] shows them in a row, with [icon] in a fixed-width column so the labels line up.
 * - [short]: the word or two on its chip, or under its icon in the sheet's row. The group's heading
 *   already names the thing, so it doesn't repeat it: "Run now" for "Run weather now".
 * - [place]: where the GUI sheet puts it ([ActionPlace]). Without one, the sheet is a list of words
 *   (quick actions, the editor's menu).
 */
data class LogAction(
    val label: String,
    val destructive: Boolean = false,
    val icon: ActionIcon? = null,
    val short: String = label,
    val place: ActionPlace? = null,
    val run: () -> Unit
)

/** Where a line's or an app's sheet (ActionSheet) puts an action. */
sealed interface ActionPlace {
    /**
     * In the row of icons at the foot of the sheet, at [slot] (0 to [SLOTS] - 1). A slot is the same on every
     * line, and stays empty when the line hasn't its action, so the thumb learns the row.
     */
    data class Row(val slot: Int) : ActionPlace

    /**
     * Among the chips under [heading], which names the thing the line names: a script, an app, a
     * link. [key] tells two groups apart (two links); [own]: the heading holds the user's words (a
     * name, an address), which `scramble` hides.
     */
    data class Group(val key: String, val heading: String, val own: Boolean = false) : ActionPlace

    companion object {
        const val SLOTS = 5

        /** A line's row: Copy, Fresh (from here), Star, Filter, Delete. */
        val COPY = Row(0)
        val FRESH = Row(1)
        val STAR = Row(2)
        val ONLY = Row(3)
        val DELETE = Row(4)

        /** An app's row, when it is held in a list: Open, App info, Favorite, Hide, Uninstall. */
        val OPEN = Row(0)
        val APP_INFO = Row(1)
        val FAVORITE = Row(2)
        val HIDE = Row(3)
        val UNINSTALL = Row(4)
    }
}

/** A menu icon in the header's style and size. */
sealed interface ActionIcon {
    /**
     * A drawable [id]. It is dim like the header's icons, or colored the way the header colors it:
     * - [profile]: that profile's color;
     * - [alert]: red.
     */
    data class Drawable(val id: Int, val profile: ProfileKind? = null, val alert: Boolean = false) :
        ActionIcon

    /** The header's battery icon, filled to the battery level. */
    data class Battery(val pct: Int, val charging: Boolean) : ActionIcon

    /**
     * An app's shortcut's own picture, which the sheet loads: shortcut [id] of [pkg], in the profile
     * with serial [profile]. It is drawn as it is, not tinted. Until it has loaded, and when there is
     * none, the plain shortcut icon ([NEUTRAL]) shows.
     */
    data class Shortcut(val pkg: String, val id: String, val profile: Long) : ActionIcon {
        companion object {
            val NEUTRAL = R.drawable.ic_shortcut
        }
    }
}
