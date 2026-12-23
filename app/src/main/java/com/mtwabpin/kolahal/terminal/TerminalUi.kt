// LAST_UPDATED: [2026-12-24 Thu 11:47]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.data.Script

/**
 * Home's two screens, [TERMINAL] and [WIDGETS] (Arrange widgets), and the full-screen GUI pages, which
 * the pages' window shows. The script editor is separate. The screens
 * that only the `gui` command opens are windows of their own instead ([GuiWindow], [GuiScreens]).
 */
enum class Screen { TERMINAL, SETTINGS, SCRIPTS, GET_SCRIPTS, SCRIPT_SOURCES, SHADERS, GET_SHADERS, SETUP, ONBOARDING, FEEDS, WIDGETS, WIDGET_PICKER, WIDGET_SETTINGS, THEME_BUILDER, HEADER_PARTS, HEADER_MODULE, HOME_PAGES, PICTURE, CONFIG, ALIASES, PLUGIN_PAGE, PLUGIN_DATA }

/**
 * Operations that only the UI can do. The processor cannot do them from an application context.
 * No call has a default body: a new one must be written in every implementation, test fakes
 * included, rather than silently do nothing there.
 */
interface TerminalUi {
    fun requestContactsPermission()

    /** Opens Android's contact picker (used by the Play build, which has no READ_CONTACTS). [then] gets the picked contact, if any. */
    fun pickContact(then: (com.mtwabpin.kolahal.contacts.Contact) -> Unit)
    fun openScreen(screen: Screen)

    /**
     * For `gui notes`, `gui todo`, `gui usage` and `gui feeds`: opens that screen in its window of its own, or
     * brings the window to the front as it was left ([GuiWindow]).
     */
    fun openWindow(window: GuiWindow)

    /** For `gui todo <id>`: opens the Todo window on todo [id]'s page ([GuiWindow.TODO]). */
    fun openTodo(id: Long)

    /**
     * For `gui <plugin>` and a widget's tap with `page = "plugin"`: opens [script]'s page in the pages'
     * window, loading, and runs it with [args] so that it may fill the page ([PluginPageRuns.open]).
     */
    fun openPluginPage(script: String, args: String)
    fun pickScriptFolder()

    /** Opens the file picker for `font import` (a .ttf/.otf file). */
    fun requestFontImport()
    fun openEditor(script: Script)

    /** For `shader edit <name>`: opens the shader in the editor ([ShaderActions.edit]). */
    fun openShaderEditor(name: String)

    /** After `plugin get`, for a plugin that was allowed its files: asks for the folder they are in ([ScriptActions.pickPluginFolder]). */
    fun pickPluginFolder(script: Script)

    /** For `script secret <name> <NAME>`: shows a masked box for that secret's value. */
    fun askSecret(script: Script, name: String)
    fun requestNotificationPermission()
    fun clearScreen()

    /**
     * For a command that deletes (`plugin data <name> clear`): the Undo bar under the log, saying
     * [text], for a few seconds, as after `clear`. Its Undo runs [undo] off the main thread.
     */
    fun offerUndo(text: String, undo: () -> Unit)

    /**
     * For `reply`: puts [line] in the prompt with the keyboard up, for the user to read, change and enter. A line
     * already being typed there stays.
     */
    fun fillPrompt(line: String)

    /** For `fresh`: hides what is on screen now. `log.fresh` does the same after you are away for a while. */
    fun freshScreen()

    /** Asks for READ_CALENDAR, for `agenda`. */
    fun requestCalendarPermission()

    /** Asks for READ_CALL_LOG, for calls in the log and for `calls`. */
    fun requestCallLogPermission()

    /** Asks for Termux's permission to run commands (com.termux.permission.RUN_COMMAND), for `t`. */
    fun requestTermuxPermission()

    /**
     * For `allow read-notifications` when access is off. Explains what notification access reads and why,
     * and lets the user choose, before Android's Notification access screen opens.
     */
    fun askNotificationAccess()

    /**
     * For `allow overlay` when Display over other apps isn't given. Explains what a shader over other apps draws
     * and when, and lets the user choose, before Android's Display over other apps page opens.
     */
    fun askOverlayAccess()

    /**
     * For `allow lock` while the screen lock's accessibility service is off. Says what the service is for and what it
     * doesn't touch, and lets the user choose, before Android's accessibility settings open.
     */
    fun askLockAccess()

    /** Sets the lines the log shows: `log only …` ([filter]) or `log all` (null). */
    fun filterLog(filter: LogFilter?)

    /** The log's width on screen in px, so output can be laid out to fit. Null until home has been shown. */
    fun logWidthPx(): Int?

    /**
     * For `backup dir`: asks for a backup folder.
     * If [thenBackUp] is true, writes a backup once the folder is picked (used by `backup` when no folder is set yet).
     */
    fun askBackupFolder(thenBackUp: Boolean)

    /** For `edit`: opens Android's file picker, and then the picked file in the text editor. */
    fun pickTextFile()

    /** For `edit new`: asks where to make a file called [name], and then opens it in the text editor. */
    fun newTextFile(name: String)

    /** For `edit <file>`: opens the file at [uri], a `content:` address, in the text editor. */
    fun openTextFile(uri: String)

    /**
     * A tap on [app] while its profile is paused (the work profile) or locked (the private space):
     * asks whether to resume it and open [app]. A typed `open` writes a line in the log instead.
     */
    fun askResume(app: com.mtwabpin.kolahal.apps.AppEntry)

    /** For `widgets page`: turns home to the widgets page beside the log (page 1), and hides the keyboard. */
    fun showWidgetsPage()

    /** For `widget page 2`: turns home to the widgets page at [page], from 1, and hides the keyboard. */
    fun showWidgetsPage(page: Int)

    /**
     * For `tty <name>` and the screens' own commands (`matrix`, `clock`…): shows that full-screen screen over home
     * ([com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens]) until a key, a tap or Back.
     */
    fun showTtyScreen(name: String)

    /**
     * For `api`: shows the script editor's reference over home, in [lang], until Back. A tap on an
     * entry copies it ([com.mtwabpin.kolahal.commands.ApiCommand]).
     */
    fun openReference(lang: com.mtwabpin.kolahal.data.ScriptLang)
}
