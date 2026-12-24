// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.documents.ContentDocuments
import com.mtwabpin.kolahal.documents.TextFiles
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.SharedFile
import com.mtwabpin.kolahal.productivity.SharedNote
import com.mtwabpin.kolahal.script.PluginShare
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.applyTermSettings
import com.mtwabpin.kolahal.ui.theme.darkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Add to Notes: text from another app becomes a new note at once, and the person stays in that app.
 * - From its share menu ([Intent.ACTION_SEND], `text/plain`): the text, with the subject as its first
 *   line when there is one (a web page: its title, then its link) ([SharedNote.of]).
 * - A text file from there ([Intent.EXTRA_STREAM], without a text beside it): what it holds, under its
 *   name ([SharedNote.ofFile]).
 * - From the menu over selected text ([Intent.ACTION_PROCESS_TEXT]): the selection. Nothing is given
 *   back, so the selection stays as it was.
 *
 * The note is saved as the Notes window and `note` save one ([NoteStore.add]), off the main thread:
 * Notes, the Notes card and plugins have it as any other new note. Then a bar at the bottom, over the
 * other app, says "Saved to Notes", with Open: the note in the Notes window ([GuiWindows.open]). It
 * goes by itself after [SHOW_MS] (longer when the phone asks for more time to read, as with TalkBack),
 * and at once on a touch outside it, which goes on to the app below.
 *
 * In the manifest it is a small floating window, see-through around the bar, never in home's task,
 * with no card in Recents (Theme.Kolahal.Share, `taskAffinity=""`, `excludeFromRecents`, `noHistory`).
 * Each profile's Kolahal (work profile, private space) has its own entry in those menus, and saves to
 * its own notes: the store is that profile's.
 */
class ShareToNotesActivity : ComponentActivity() {
    /** What the bar says, once the note is saved; null before. */
    private var shown by mutableStateOf<Shown?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Built again after Android closed it: the text was saved the first time.
        if (savedInstanceState != null) return finish()
        val config = Config.get(this)
        MaterialYouPalettes.refresh(this)
        applyTermSettings(this, config, darkTheme(config, resources.configuration))
        setContent {
            GuiTheme {
                SavedBar(
                    shown,
                    onOpen = { id ->
                        GuiWindows.open(this@ShareToNotesActivity, GuiWindow.NOTES, note = id)
                        finish()
                    },
                    onGone = ::finish,
                )
            }
        }
        // After setContent: a floating window gets its own size there.
        placeAtTheBottom()
        val shared = sharedFile(this, intent)
        val words = if (shared == null) sharedNote(intent) else null
        if (shared == null && words == null) {
            // A file that Kolahal may not open is there, but can't be read.
            val file = runCatching { intent.hasExtra(Intent.EXTRA_STREAM) }.getOrDefault(false)
            shown = Shown(if (file) SharedFile.NOT_OPENED else NOTHING_TO_SAVE)
            return
        }
        lifecycleScope.launch {
            // Saved even when the person leaves at once: the bar can go, the note mustn't.
            val done = withContext(Dispatchers.IO + NonCancellable) {
                when (val read = if (shared != null) fileNote(applicationContext, shared) else null) {
                    is SharedFile.None -> Shown(read.why)
                    is SharedFile.Note -> save(read.note)
                    null -> words?.let(::save) ?: Shown(NOTHING_TO_SAVE)
                }
            }
            shown = done
            // The window's name, which TalkBack may read too.
            title = if (done.note != null) SAVED else done.message
        }
    }

    /** Saves [note], off the main thread, and says what the bar says then. */
    private fun save(note: SharedNote): Shown {
        val id = runCatching { NoteStore.get(applicationContext).add(note.text) }.getOrNull()?.takeIf { it > 0 }
        return when {
            id == null -> Shown(NOT_SAVED)
            note.cut -> Shown(SAVED + "\n" + cutTo(SharedNote.MAX_CHARS), id)
            else -> Shown(SAVED, id)
        }
    }

    /**
     * The window: the bar's height at the bottom, across the screen. A touch outside it goes on to the
     * app below ([WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL]), and this window hears of it
     * ([WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH]) to close the bar.
     */
    private fun placeAtTheBottom() {
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            finish()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    /** What the bar says, and the note Open opens ([note]): none when nothing was saved. */
    private class Shown(val message: String, val note: Long? = null)

    private class ShownVisuals(val shown: Shown) : SnackbarVisuals {
        override val message = shown.message
        override val actionLabel = "Open".takeIf { shown.note != null }
        override val withDismissAction = false
        override val duration = SnackbarDuration.Indefinite
    }

    /**
     * The bar, once [shown] is set, for [SHOW_MS] or the time the phone asks for. Material's
     * snackbar host makes it a live region, so TalkBack reads it out. Then [onOpen] after Open, or
     * [onGone].
     */
    @Composable
    private fun SavedBar(shown: Shown?, onOpen: (Long) -> Unit, onGone: () -> Unit) {
        val host = remember { SnackbarHostState() }
        val a11y = LocalAccessibilityManager.current
        LaunchedEffect(shown) {
            val s = shown ?: return@LaunchedEffect
            val ms = a11y?.calculateRecommendedTimeoutMillis(
                SHOW_MS,
                containsIcons = false,
                containsText = true,
                containsControls = s.note != null,
            ) ?: SHOW_MS
            val result = coroutineScope {
                val timer = launch {
                    delay(ms)
                    host.currentSnackbarData?.dismiss()
                }
                host.showSnackbar(ShownVisuals(s)).also { timer.cancel() }
            }
            val note = s.note
            if (result == SnackbarResult.ActionPerformed && note != null) onOpen(note) else onGone()
        }
        SnackbarHost(
            host,
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        ) { data ->
            val label = data.visuals.actionLabel
            val action: (@Composable () -> Unit)? = label?.let {
                @Composable {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                        onClick = data::performAction,
                    ) { Text(it) }
                }
            }
            Snackbar(action = action) { Text(data.visuals.message) }
        }
    }

    companion object {
        /** How long the bar shows, unless the phone asks for longer. */
        const val SHOW_MS = 3_000L

        const val SAVED = "Saved to Notes"
        const val NOTHING_TO_SAVE = "Nothing to save"
        const val NOT_SAVED = "Couldn't save to Notes"

        /** The bar's second line when the text was longer than a note keeps. */
        fun cutTo(max: Int) = "Cut to the first ${"%,d".format(Locale.ROOT, max)} characters"

        /**
         * The text file [intent] shares, or null when it shares none, or one Kolahal may not open ([PluginShare.file]).
         * An app that sends a text with its file means the text.
         */
        fun sharedFile(context: Context, intent: Intent?): Uri? = runCatching {
            intent?.takeIf { it.action == Intent.ACTION_SEND && it.getCharSequenceExtra(Intent.EXTRA_TEXT).isNullOrBlank() }
                ?.let { PluginShare.file(context, it) }
        }.getOrNull()

        /** The note from [file], or why there is none. Call it off the main thread. */
        fun fileNote(context: Context, file: Uri): SharedFile = runCatching {
            val source = ContentDocuments(context)
            val address = file.toString()
            SharedNote.ofFile(source.read(address, TextFiles.MAX_BYTES), source.info(address).takeIf { it.listed }?.name)
        }.getOrElse { SharedFile.None(SharedFile.NOT_OPENED) }

        /** The note from what [intent] brings: a share's text and subject, or the selected text. */
        fun sharedNote(intent: Intent?): SharedNote? = runCatching {
            when (intent?.action) {
                Intent.ACTION_SEND -> SharedNote.of(
                    intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
                    intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT),
                )

                Intent.ACTION_PROCESS_TEXT -> SharedNote.of(intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT))
                else -> null
            }
            // Extras the other app sent that can't be read: nothing to save.
        }.getOrNull()
    }
}
