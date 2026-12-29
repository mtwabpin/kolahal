// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.contacts.Contact
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang

/**
 * What a rule's command may ask of the screen while Kolahal has no window ([RuleRunner]). What only changes the log is done.
 * The rest, a page or a question, is of no use then: an error line says that it needs Kolahal open, and a `&&` line ends
 * there. The windows' own classes are in ui/, which terminal/ can't name.
 */
internal class NoWindowUi(context: Context) : TerminalUi {
    private val logs = LogRepository.get(context)

    /** "Open Kolahal to …", as an error of the command that asked. */
    private fun needsWindow(to: String) {
        logs.add(LogKind.ERROR, "Open Kolahal to $to")
    }

    override fun requestContactsPermission() = needsWindow("allow contacts")
    override fun pickContact(then: (Contact) -> Unit) = needsWindow("pick a contact")
    override fun openScreen(screen: Screen) = needsWindow(PAGE)
    override fun openWindow(window: GuiWindow) = needsWindow(PAGE)
    override fun openTodo(id: Long) = needsWindow(PAGE)
    override fun openPluginPage(script: String, args: String) = needsWindow("see the page of $script")
    override fun pickScriptFolder() = needsWindow("pick a folder")
    override fun requestFontImport() = needsWindow("import a font")
    override fun openEditor(script: Script) = needsWindow("edit ${script.name}")
    override fun openShaderEditor(name: String) = needsWindow("edit $name")
    override fun pickPluginFolder(script: Script) = needsWindow("pick a folder for ${script.name}")
    override fun askSecret(script: Script, name: String) = needsWindow("set $name")
    override fun requestNotificationPermission() = needsWindow("allow notifications")

    /** `clear` is none of the commands a rule can run. */
    override fun clearScreen() = needsWindow("clear the log")

    /** Nothing shows Undo, and nothing that a rule can run deletes. */
    override fun offerUndo(text: String, undo: () -> Unit) = Unit
    override fun freshScreen() = logs.hideScreen()
    override fun requestCalendarPermission() = needsWindow("allow the calendar")
    override fun requestCallLogPermission() = needsWindow("allow the call log")
    override fun requestTermuxPermission() = needsWindow("allow Termux")
    override fun askNotificationAccess() = needsWindow("allow notification access")
    override fun askOverlayAccess() = needsWindow("allow display over other apps")
    override fun askLockAccess() = needsWindow("allow the screen lock")

    /** Kept for home's next window, which reads it when it opens. */
    override fun filterLog(filter: LogFilter?) {
        logs.filter = filter?.kept
    }

    override fun logWidthPx(): Int? = null
    override fun askBackupFolder(thenBackUp: Boolean) = needsWindow("pick a backup folder")
    override fun pickTextFile() = needsWindow("pick a file")
    override fun newTextFile(name: String) = needsWindow("make a file")
    override fun openTextFile(uri: String) = needsWindow("edit a file")
    override fun askResume(app: AppEntry) = needsWindow("open ${app.label}")
    override fun showWidgetsPage() = needsWindow("see your widgets")
    override fun showWidgetsPage(page: Int) = needsWindow("see your widgets")
    override fun showTtyScreen(name: String) = needsWindow("see $name")
    override fun openReference(lang: ScriptLang) = needsWindow("see the reference")

    private companion object {
        const val PAGE = "see this page"
    }
}
