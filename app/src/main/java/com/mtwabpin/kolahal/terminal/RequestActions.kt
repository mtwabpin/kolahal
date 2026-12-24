// LAST_UPDATED: [2026-12-25 Fri 01:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.contacts.Contact
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.terminal.commands.AllowCommands
import com.mtwabpin.kolahal.terminal.commands.PeopleCommands
import com.mtwabpin.kolahal.terminal.commands.TermuxCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * What Kolahal asks Android or the user for, and what it does with the answer:
 * - permissions: contacts, notifications, calendar and call log;
 * - notification access and Display over other apps, which Kolahal explains first;
 * - pickers: a contact, the script folder, a font, and a theme file to import or export;
 * - the file pickers of the GUI pages: a backup to export or import, script files to import, and
 *   where to save a script. The activity opens them and gives the answer to [BackupActions] or [ScriptActions].
 * - the text editor (`edit`): a file to pick or make, and the editor's window for it.
 *
 * The view model holds one as `requests`. Its [TerminalUi] calls and result handlers hand over to it.
 */
class RequestActions(private val context: Context, private val host: Host) {
    /** What these actions need from the view model. */
    interface Host {
        /** Runs [block] on the serial command queue. */
        fun io(block: suspend () -> Unit)

        /** Runs [block] outside the command queue. A failure shows as a notice on the GUI page. */
        fun fileOp(label: String, block: suspend () -> Unit)

        /** Shows [text] on the GUI page and logs it. */
        fun notice(text: String)
        fun emit(event: UiEvent)

        /** Runs the setup checks again, because a permission may have changed. */
        fun refreshSetup()
        fun startActivity(intent: Intent)
    }

    private val logs = LogRepository.get(context)
    private val config = Config.get(context)

    private fun io(block: suspend () -> Unit) = host.io(block)
    private fun fileOp(label: String, block: suspend () -> Unit) = host.fileOp(label, block)
    private fun notice(text: String) = host.notice(text)
    private fun refreshSetup() = host.refreshSetup()

    // ---- contacts -------------------------------------------------------------------------

    fun requestContactsPermission() {
        host.emit(UiEvent.RequestContactsPermission)
    }

    /** What to do with the contact being picked. Null once the picker returns (or after the process restarted). */
    @Volatile
    private var contactPicked: ((Contact) -> Unit)? = null

    fun pickContact(then: (Contact) -> Unit) {
        contactPicked = then
        host.emit(UiEvent.PickContact)
    }

    /**
     * Android's contact picker returned [uri], or null when nothing was picked. The contact's numbers
     * are read now, while the picker allows it, and remembered for the next time the name is typed.
     */
    fun onContactPicked(uri: Uri?) {
        val then = contactPicked
        contactPicked = null
        if (uri == null) return
        io {
            val picked = com.mtwabpin.kolahal.contacts.ContactPicker.read(context, uri)
            val c = picked.firstOrNull() ?: run {
                logs.add(LogKind.ERROR, "That contact has no phone number")
                return@io
            }
            com.mtwabpin.kolahal.contacts.ContactsRepository.get(context).remember(picked)
            if (then != null) then(c) else logs.add(
                LogKind.OUTPUT,
                c.name,
                ctx = PeopleCommands.ctx(c)
            )
        }
    }

    fun onContactPickerMissing() {
        contactPicked = null
        io { logs.add(LogKind.ERROR, "This phone has no contact picker") }
    }

    fun onContactsPermission(granted: Boolean) {
        refreshSetup()
        AllowCommands.answered(Accesses.CONTACTS, granted)
        if (granted) com.mtwabpin.kolahal.contacts.ContactsRepository.get(context).refresh()
        io {
            logs.add(
                if (granted) LogKind.INFO else LogKind.ERROR,
                if (granted) "Contacts allowed" else "Contacts permission denied\nTap to open app settings",
                ctx = if (granted) LogContext.EMPTY else LogContext.of(LogContext.RUN to "allow contacts"),
            )
        }
    }

    // ---- script folder --------------------------------------------------------------------

    fun pickScriptFolder() {
        host.emit(UiEvent.PickScriptFolder)
    }

    fun onScriptFolderPicked(uri: Uri?) {
        if (uri == null) return
        io {
            ScriptFolder(context).setFolder(uri)
            logs.add(LogKind.INFO, "Plugin folder set\n'plugin export' and 'plugin import' sync it")
        }
    }

    // ---- backup and script files ----------------------------------------------------------

    fun requestBackupExport() {
        host.emit(UiEvent.ExportBackup)
    }

    fun requestBackupImport() {
        host.emit(UiEvent.ImportBackup)
    }

    fun requestScriptImport() {
        host.emit(UiEvent.ImportScripts)
    }

    fun requestScriptExport(script: Script) {
        host.emit(UiEvent.ExportScript(script))
    }

    // ---- the text editor ------------------------------------------------------------------
    // The activity opens the picker and then the editor's own window: the editor reads the file.

    fun pickTextFile() {
        host.emit(UiEvent.PickTextFile)
    }

    fun newTextFile(name: String) {
        host.emit(UiEvent.NewTextFile(name))
    }

    fun openTextFile(uri: String) {
        host.emit(UiEvent.OpenTextFile(uri))
    }

    // ---- fonts and themes -----------------------------------------------------------------

    fun requestFontImport() {
        host.emit(UiEvent.PickFont)
    }

    /**
     * Copies a picked .ttf/.otf to filesDir/fonts/custom.<ext> (replacing any earlier import),
     * checks that Android can load it, and switches `font` to custom.
     */
    fun importFont(uri: Uri?) {
        if (uri == null) return
        fileOp("font import") {
            val name = FontFiles.importFrom(context, uri)
            fontErrorShown = false
            withContext(Dispatchers.Main) {
                LastChange.get(context).settings { config.set(Keys.FONT, FontFiles.CUSTOM) }
            }
            notice("Font = custom (${name ?: "imported font"})")
        }
    }

    /** Settings → Your themes → Import a theme: imports a theme someone shared, saves it with yours, and uses it. */
    fun importTheme(uri: Uri?) {
        if (uri == null) return
        fileOp("theme import") {
            val (name, added) = CustomThemes.import(
                context,
                Files.readText(context, uri),
                Files.displayName(context, uri)
            )
            withContext(Dispatchers.Main) { LastChange.get(context).settings { config.set(Keys.THEME, name) } }
            notice(if (added) "Theme $name imported and in use" else "You already have theme $name: it's in use")
        }
    }

    /** The theme builder's Export: writes one of your themes, as last saved, to a file to share. */
    fun exportTheme(name: String, uri: Uri?) {
        if (uri == null) return
        fileOp("theme export") {
            val colors =
                CustomThemes.colors(name) ?: throw IllegalStateException("$name was deleted")
            Files.writeText(context, uri, CustomThemes.encode(colors, name))
            notice("Exported theme $name")
        }
    }

    @Volatile
    private var fontErrorShown = false

    /** The configured font could not be loaded (e.g. custom is set but the file is gone). Reported once per run. */
    fun onFontUnavailable(font: String) {
        if (fontErrorShown) return
        fontErrorShown = true
        io {
            logs.add(
                LogKind.ERROR,
                "Font '$font' can't be loaded\nThe system's monospace font is used\nTap to import a font",
                ctx = LogContext.of(LogContext.RUN to "font import"),
            )
        }
    }

    // ---- notifications --------------------------------------------------------------------

    fun requestNotificationPermission() {
        host.emit(UiEvent.RequestNotificationPermission)
    }

    fun onNotificationPermission(granted: Boolean) {
        refreshSetup()
        AllowCommands.answered(Accesses.SEND_NOTIFICATIONS, granted)
        io {
            logs.add(
                if (granted) LogKind.INFO else LogKind.ERROR,
                if (granted) "Notifications allowed" else "Notifications denied\nTap to open notification settings",
                ctx = if (granted) LogContext.EMPTY else LogContext.of(LogContext.RUN to "allow send-notifications"),
            )
        }
    }

    private val _notificationAccessAsk = MutableStateFlow(false)

    /** True while Kolahal asks before Android's Notification access screen opens ([askNotificationAccess]). */
    val notificationAccessAsk: StateFlow<Boolean> = _notificationAccessAsk.asStateFlow()

    fun askNotificationAccess() {
        _notificationAccessAsk.value = true
    }

    /** The user's answer. Allow opens Android's screen. Not now opens nothing and leaves a line to ask again. */
    fun answerNotificationAccess(allow: Boolean) {
        _notificationAccessAsk.value = false
        if (allow) {
            host.startActivity(
                com.mtwabpin.kolahal.notifications.NotificationActions.settingsIntent(
                    context
                )
            )
        } else {
            io {
                logs.add(
                    LogKind.INFO,
                    "Notification access is off\nTap to turn it on",
                    ctx = LogContext.of(LogContext.RUN to "allow read-notifications")
                )
            }
        }
    }

    private val _overlayAccessAsk = MutableStateFlow(false)

    /** True while Kolahal asks before Android's Display over other apps page opens ([askOverlayAccess]). */
    val overlayAccessAsk: StateFlow<Boolean> = _overlayAccessAsk.asStateFlow()

    fun askOverlayAccess() {
        _overlayAccessAsk.value = true
    }

    /** The user's answer. Allow opens Android's page. Not now opens nothing and leaves a line to ask again. */
    fun answerOverlayAccess(allow: Boolean) {
        _overlayAccessAsk.value = false
        if (allow) {
            host.startActivity(com.mtwabpin.kolahal.shader.ShaderOverApps.accessIntent(context))
        } else {
            io {
                logs.add(
                    LogKind.INFO,
                    "Display over other apps is off\nTap to turn it on",
                    ctx = LogContext.of(LogContext.RUN to "allow overlay")
                )
            }
        }
    }

    private val _lockAccessAsk = MutableStateFlow(false)

    /** True while Kolahal asks before Android's accessibility settings open for the screen lock ([askLockAccess]). */
    val lockAccessAsk: StateFlow<Boolean> = _lockAccessAsk.asStateFlow()

    fun askLockAccess() {
        _lockAccessAsk.value = true
    }

    /**
     * The user's answer ([com.mtwabpin.kolahal.gesture.LockAccess.onAnswer]). Allow opens Android's accessibility
     * settings. Not now opens nothing and leaves a line to ask again.
     */
    fun answerLockAccess(allow: Boolean) {
        _lockAccessAsk.value = false
        when (com.mtwabpin.kolahal.gesture.LockAccess.onAnswer(allow)) {
            com.mtwabpin.kolahal.gesture.LockAccess.Step.OPEN_SETTINGS ->
                host.startActivity(com.mtwabpin.kolahal.gesture.LockService.settingsIntent())

            else -> io {
                logs.add(
                    LogKind.INFO,
                    "The screen lock is off\nTap to turn it on",
                    ctx = LogContext.of(LogContext.RUN to "allow lock")
                )
            }
        }
    }

    // ---- calendar and call log ------------------------------------------------------------

    fun requestCalendarPermission() {
        host.emit(UiEvent.RequestCalendarPermission)
    }

    fun onCalendarPermission(granted: Boolean) {
        refreshSetup()
        AllowCommands.answered(Accesses.CALENDAR, granted)
        io {
            if (granted) {
                logs.add(
                    LogKind.INFO,
                    "Calendar allowed\nTap to see your agenda",
                    ctx = LogContext.of(LogContext.RUN to "agenda")
                )
            } else {
                logs.add(
                    LogKind.ERROR,
                    "Calendar permission denied\nTap to open app settings",
                    ctx = LogContext.of(LogContext.RUN to "allow calendar")
                )
            }
        }
    }

    fun requestCallLogPermission() {
        host.emit(UiEvent.RequestCallLogPermission)
    }

    fun onCallLogPermission(granted: Boolean) {
        refreshSetup()
        AllowCommands.answered(Accesses.CALLS, granted)
        if (granted) com.mtwabpin.kolahal.calls.CallEvents.get(context).start()
        io {
            if (granted) {
                logs.add(
                    LogKind.INFO,
                    "Call log allowed\nNew calls appear here\nTap to list recent ones",
                    ctx = LogContext.of(LogContext.RUN to "calls")
                )
            } else {
                logs.add(
                    LogKind.ERROR,
                    "Call log permission denied\nTap to open app settings",
                    ctx = LogContext.of(LogContext.RUN to "allow calls")
                )
            }
        }
    }

    // ---- Termux ----------------------------------------------------------------------------

    /** Asks for Termux's permission to run commands, for `t`. It isn't one of the accesses: only someone who turned `t` on is asked. */
    fun requestTermuxPermission() {
        host.emit(UiEvent.RequestTermuxPermission)
    }

    fun onTermuxPermission(granted: Boolean) {
        AllowCommands.answered(TermuxCommands.WORD, granted)
        io {
            if (granted) {
                logs.add(LogKind.INFO, "Termux allowed\nt runs commands in Termux now")
            } else {
                // A tap runs `t` alone, which opens Kolahal's page in Android's settings after a no.
                logs.add(
                    LogKind.ERROR,
                    com.mtwabpin.kolahal.termux.TermuxMessages.PERMISSION_DENIED,
                    ctx = LogContext.of(LogContext.RUN to TermuxCommands.NAME)
                )
            }
        }
    }
}
