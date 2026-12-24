// LAST_UPDATED: [2026-12-24 Thu 16:05]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.CodePlace
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.FilesToSave
import com.mtwabpin.kolahal.terminal.PluginFilesEdits
import com.mtwabpin.kolahal.terminal.ScriptEditorViewModel
import com.mtwabpin.kolahal.ui.WindowActivity
import com.mtwabpin.kolahal.ui.theme.Term
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The script editor ([ScriptEditor]): one script, in a window of its own, as the text editor has one
 * for each file ([com.mtwabpin.kolahal.ui.TextEditorActivity]).
 *
 * Why a window of its own. The editor was a page of home, which is one task, cleared when you press
 * Home and kept out of Recents: to look at Notes, or at another script, the editor had to close. Each
 * script is a task of its own now (the manifest's `documentLaunchMode`), with a card in Recents named
 * after its file ("clock.lua"), so Recents, the quick switch and split screen go between it, home and
 * the other windows, and going home closes nothing.
 * - Its address is the script's id ([address]), not its name: a rename keeps the window. Opening the
 *   same script again brings its window back as it was, at the error's line when one is given
 *   ([onNewIntent]); another script opens another window.
 * - Back, Esc and Close save unsaved changes, then close the window and its card. Going to the
 *   background saves them too, so after Android closed the window, it opens the script from storage,
 *   with the text and cursor it had.
 * - Home has no part in it: saving and running are [ScriptEditorViewModel]'s, which home hears of.
 * - A script that draws a screen of its own (`tty.screen`) draws it over home: Run brings home to the
 *   front for it ([showHome]). Home's questions (a profile to resume, an access to allow) bring home
 *   to the front by themselves (MainActivity).
 */
class ScriptEditorActivity : WindowActivity() {
    private val vm: ScriptEditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = idOf(intent) ?: return close()
        // Opened again from Recents, or built again after Android closed it: the line asked for when the
        // window first opened has been gone to already.
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        val withFiles = savedInstanceState?.takeIf { STATE_FILES in it.keySet() }?.getBoolean(STATE_FILES)
        vm.open(id, placeOf(intent).takeIf { savedInstanceState == null && !fromHistory }, withFiles)
        lifecycleScope.launch {
            vm.script.filterNotNull().map { "${it.name}.${it.lang.ext}" }.distinctUntilChanged().collect(::nameWindow)
        }
        lifecycleScope.launch {
            vm.missing.first { it }
            Toast.makeText(this@ScriptEditorActivity, "That plugin was deleted", Toast.LENGTH_SHORT).show()
            close()
        }
        setWindowContent { ScriptEditorWindow(vm, onClose = ::close, onScreen = ::showHome) }
    }

    /** The same script, opened again: at an error's line, the cursor goes there. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        placeOf(intent)?.let(vm::jump)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_FILES, vm.files != null)
    }

    override fun onStart() {
        super.onStart()
        vm.onShown()
    }

    /** Brings home to the front, where a script's own screen shows. The window stays, with its card. */
    private fun showHome() {
        runCatching { startActivity(Intent(this, MainActivity::class.java)) }
    }

    companion object {
        private const val EXTRA_LINE = "com.mtwabpin.kolahal.extra.LINE"
        private const val EXTRA_MODULE = "com.mtwabpin.kolahal.extra.MODULE"

        /** In the window's saved state: whether its editor has the plugin's modules too ([ScriptEditorViewModel.files]). */
        internal const val STATE_FILES = "files"

        /** Script [id]'s window's address: one window for each. */
        fun address(id: Long): Uri = Uri.parse("kolahal://script/$id")

        private fun idOf(intent: Intent?): Long? =
            intent?.data?.takeIf { it.scheme == "kolahal" && it.host == "script" }?.lastPathSegment?.toLongOrNull()

        private fun placeOf(intent: Intent): CodePlace? =
            intent.getIntExtra(EXTRA_LINE, 0).takeIf { it > 0 }?.let { CodePlace(intent.getStringExtra(EXTRA_MODULE), it) }

        /**
         * Opens script [id] in its window, or brings that window to the front as it was. With [line],
         * the cursor goes to that line (an error's), also in a window that was open. [module]: the plugin's file it is in, null for the main one.
         */
        fun open(context: Context, id: Long, line: Int? = null, module: String? = null) {
            val intent = Intent(Intent.ACTION_EDIT, address(id), context, ScriptEditorActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or if (context is android.app.Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK)
            if (line != null) intent.putExtra(EXTRA_LINE, line).putExtra(EXTRA_MODULE, module)
            context.startActivity(intent)
        }
    }
}

/** The editor in its window, once the script is read; solid, as it was over home. */
@Composable
private fun ScriptEditorWindow(vm: ScriptEditorViewModel, onClose: () -> Unit, onScreen: () -> Unit) {
    val script by vm.script.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Term.bg),
    ) {
        val s = script ?: return@Box
        // A plugin that draws a screen of its own draws it over home.
        val edits = remember(vm) {
            vm.files?.let { edits ->
                object : PluginFilesEdits by edits {
                    override suspend fun run(files: FilesToSave, args: List<String>, event: Map<String, Any?>?) =
                        edits.run(files, args, event).also {
                            if (it.result is CodeSave.Done && it.held.isEmpty() && ScriptMeta.isScreen(vm.script.value?.code.orEmpty())) onScreen()
                        }
                }
            }
        }
        ScriptEditor(
            script = s,
            jumpToLine = vm.start?.line,
            jumpToModule = vm.start?.module,
            lastRun = s.lastRun,
            lastStatus = s.lastStatus,
            onSave = vm::save,
            onRun = { request, args, event ->
                vm.run(request, args, event).also {
                    if (it is CodeSave.Done && ScriptMeta.isScreen(request.text)) onScreen()
                }
            },
            runLines = vm::runLines,
            onClose = { saved ->
                vm.script.value?.let { EditorDrafts.of(context, it.id).clear() }
                vm.closed(saved)
                onClose()
            },
            gone = gone,
            jumps = vm.jumps,
            edits = edits,
            unsaved = vm.unsaved,
            onKept = vm::kept,
        )
    }
}
