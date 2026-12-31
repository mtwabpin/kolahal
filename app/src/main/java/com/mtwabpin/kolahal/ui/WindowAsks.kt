// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.Manifest
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.contacts.ContactPicker
import com.mtwabpin.kolahal.data.BackupZip
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.script.PluginFile
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.editor.ScriptEditorActivity
import com.mtwabpin.kolahal.ui.editor.ShaderEditorActivity
import kotlinx.coroutines.launch

/**
 * What the screens ask of a window through the view model's events (`vm.events`): Android's
 * permission questions, the file and contact pickers, and the windows of their own (Notes, the
 * editors, a plugin's page). Home's window, the pages' window and each plugin's window have one; only the
 * window in front ([TerminalViewModel.front]) answers an event, so one picker opens, over the window that
 * asked, and its result comes back there.
 *
 * Make it while the activity is being constructed (the pickers must be registered before it
 * starts), and call [start] in `onCreate`, after `super.onCreate`. [vm] and [window], which window this is,
 * are read only from then on.
 */
class WindowAsks(
    private val activity: ComponentActivity,
    private val window: () -> Navigation.Window,
    private val vm: () -> TerminalViewModel,
) {
    private val notificationPermission =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm().onNotificationPermission(it) }

    private val contactsPermission =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm().onContactsPermission(it) }

    private val contactPicker =
        activity.registerForActivityResult(ContactPicker) { vm().onContactPicked(it) }

    private val calendarPermission =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm().onCalendarPermission(it) }

    private val callLogPermission =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm().onCallLogPermission(it) }

    private val termuxPermission =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm().onTermuxPermission(it) }

    private val pickFolder =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { vm().onScriptFolderPicked(it) }

    private val pickBackupFolder =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { vm().backupActions.onBackupFolderPicked(it) }

    /**
     * The plugin, by its id, that the open folder picker is for. This window's own, and in its saved state
     * ([start]): the answer reaches the plugin that asked, also when Android stopped the process meanwhile.
     */
    private var folderFor: Long? = null

    private val pickPluginFolder =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val id = folderFor
            folderFor = null
            if (id != null) vm().scriptActions.onPluginFolderPicked(id, uri)
        }

    /** Asks for the folder of the plugin [id]. A second tap while the picker opens adds no second picker. */
    private fun askPluginFolder(id: Long) {
        if (folderFor != null) return
        folderFor = id
        val opened = launchPicker(activity) { pickPluginFolder.launch(null) }
        // No picker: nothing waits for its answer.
        if (!opened) folderFor = null
    }

    private val exportBackup =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument(BackupZip.MIME)) { vm().backupActions.exportBackup(it) }

    private val importBackup =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { vm().backupActions.importBackup(it) }

    private val fontPicker =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { vm().importFont(it) }

    // File managers rarely set font MIME types correctly. importFont checks the name and header.
    private fun launchFontPicker() {
        val types = arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")
        launchPicker(activity) { fontPicker.launch(types) }
    }

    // Many file managers label .lua / .js files as octet-stream or text. So accept any file and filter by name.
    private val importScripts =
        activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm().scriptActions.importScriptFiles(it) }

    private val exportScript =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
            vm().scriptActions.finishExportScript(it)
        }

    // `edit`: the picked or new file opens in the text editor, which is a window of its own
    // ([TextEditorActivity]). Any file may be picked: the editor refuses what isn't text.
    private val pickTextFile =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> TextEditorActivity.open(activity, uri) } }

    private val newTextFile =
        activity.registerForActivityResult(CreateTextFile) { it?.let { uri -> TextEditorActivity.open(activity, uri) } }

    /** Asks where to save [s], then saves it there ([com.mtwabpin.kolahal.terminal.ScriptActions.finishExportScript]). */
    private fun exportScriptFile(s: Script) {
        vm().scriptActions.beginExportScript(s)
        val opened = launchPicker(activity) { exportScript.launch(PluginFile.nameFor(s)) }
        // No picker: nothing waits for its answer.
        if (!opened) vm().scriptActions.pendingExport = null
    }

    /**
     * Keeps the script that waits for the "save as" picker in the window's saved state, so its export
     * still happens when Android stopped the process meanwhile, and the same for the plugin that waits
     * for its folder. It answers the events from now on.
     */
    fun start() {
        val registry = activity.savedStateRegistry
        registry.consumeRestoredStateForKey(KEY_EXPORT)?.let { saved ->
            if (saved.containsKey(KEY_EXPORT)) vm().scriptActions.pendingExport = saved.getLong(KEY_EXPORT)
        }
        registry.registerSavedStateProvider(KEY_EXPORT) {
            vm().scriptActions.pendingExport?.let { bundleOf(KEY_EXPORT to it) } ?: bundleOf()
        }
        registry.consumeRestoredStateForKey(KEY_FOLDER)?.let { saved ->
            if (saved.containsKey(KEY_FOLDER)) folderFor = saved.getLong(KEY_FOLDER)
        }
        registry.registerSavedStateProvider(KEY_FOLDER) {
            folderFor?.let { bundleOf(KEY_FOLDER to it) } ?: bundleOf()
        }
        activity.lifecycleScope.launch {
            vm().events.collect { if (vm().front.value == window()) handle(it) }
        }
    }

    private fun handle(event: UiEvent) {
        when (event) {
            UiEvent.RequestNotificationPermission ->
                if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

            UiEvent.RequestContactsPermission -> contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            UiEvent.PickContact ->
                try {
                    contactPicker.launch(Unit)
                } catch (_: android.content.ActivityNotFoundException) {
                    vm().onContactPickerMissing()
                }

            UiEvent.RequestCalendarPermission -> calendarPermission.launch(Manifest.permission.READ_CALENDAR)
            UiEvent.RequestCallLogPermission -> callLogPermission.launch(Manifest.permission.READ_CALL_LOG)
            UiEvent.RequestTermuxPermission -> termuxPermission.launch(com.mtwabpin.kolahal.termux.Termux.PERMISSION)
            UiEvent.PickFont -> launchFontPicker()
            UiEvent.PickBackupFolder -> {
                val opened = launchPicker(activity) { pickBackupFolder.launch(null) }
                // As a picker closed without a folder: no backup waits for one.
                if (!opened) vm().backupActions.onBackupFolderPicked(null)
            }

            UiEvent.PickScriptFolder -> launchPicker(activity) { pickFolder.launch(null) }
            is UiEvent.PickPluginFolder -> askPluginFolder(event.id)
            UiEvent.ExportBackup -> launchPicker(activity) { exportBackup.launch(BackupZip.FILE_NAME) }
            // Any file: the backup is a zip, an older one is JSON, and a browser or a file manager may give either
            // another type or none. The import tells them by what is in them.
            UiEvent.ImportBackup -> launchPicker(activity) { importBackup.launch(arrayOf("*/*")) }

            UiEvent.ImportScripts -> launchPicker(activity) { importScripts.launch(arrayOf("*/*")) }
            is UiEvent.ExportScript -> exportScriptFile(event.script)
            UiEvent.PickTextFile -> launchPicker(activity) { pickTextFile.launch(arrayOf("*/*")) }
            is UiEvent.NewTextFile -> launchPicker(activity) { newTextFile.launch(event.name) }
            is UiEvent.OpenTextFile -> TextEditorActivity.open(activity, event.uri.toUri())
            // Notes, Todo and Usage: each a window of its own (terminal/GuiScreens.kt).
            is UiEvent.OpenWindow -> GuiWindows.open(activity, event.window, event.note, newNote = event.newNote, todo = event.todo, compose = event.compose, reminder = event.reminder)
            // The script and shader editors: a window of their own for each script and shader.
            is UiEvent.OpenScriptEditor -> ScriptEditorActivity.open(activity, event.id, event.line, event.module)
            is UiEvent.OpenShaderEditor -> ShaderEditorActivity.open(activity, event.name)
            // A plugin's page: a window of its own for each plugin.
            is UiEvent.OpenPluginPage -> PluginPageActivity.open(activity, event.script)
            // The terminal screen handles these: they are about its log, prompt and menu.
            UiEvent.ScrollToBottom, UiEvent.FocusPrompt, UiEvent.HideKeyboard, UiEvent.ShowQuick, is UiEvent.NotDeleted, is UiEvent.RemindOfLine -> Unit
        }
    }

    private companion object {
        const val KEY_EXPORT = "kolahal.pending_export"
        const val KEY_FOLDER = "kolahal.pending_plugin_folder"
    }
}
