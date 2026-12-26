// LAST_UPDATED: [2026-12-26 Sat 11:38]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.pictures.MadePictures
import com.mtwabpin.kolahal.pictures.PicturesStatus
import com.mtwabpin.kolahal.pictures.PicturesStatus.State
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.terminal.pictures.SampleRun
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.IgnoreObscuredTouches
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.scripts.PluginRequests
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.applyTermSettings
import com.mtwabpin.kolahal.ui.theme.darkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tags of the question and its buttons: tests find them by these. */
internal const val PICTURES_ASK_TAG = "pictures-ask"
internal const val PICTURES_AGREE_TAG = "pictures-ask-agree"
internal const val PICTURES_CANCEL_TAG = "pictures-ask-cancel"

/**
 * The question a computer's request for pictures opens on the phone (`adb shell am start`, from `tools/pictures.mjs` in kolahal-scripts):
 * what the plugin uses, and Make pictures or Cancel. Nothing of the plugin runs before the tap. How far it is goes to
 * [com.mtwabpin.kolahal.pictures.PicturesProvider], where the computer reads it.
 *
 * - `--es plugin <name>`: which one. `--ez sample true`: the one the computer sent, filled with its sample entries and
 *   taken away after; without it the one that is installed, as it is.
 * - `--ez yes true`: a debug build doesn't ask. Any other takes no notice of it.
 *
 * The manifest keeps it behind `android.permission.DUMP`, which adb's shell has and no app can ask for. One window: another request while one is asked
 * cancels that. Closing it before the tap is Cancel; after it, the pictures are made all the same, until Cancel in the window. A request
 * for a plugin whose pictures are being made is refused ([MadePictures.refuse]), and shows that run if no window does.
 */
class PluginPicturesActivity : ComponentActivity() {
    private var asked by mutableStateOf<ComputerPictures?>(null)
    private var making by mutableStateOf(false)
    private var shownAt = 0L

    /** The plugin whose request waits for an answer, by name. */
    private var waiting: String? = null
    private var reading: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Built again after Android closed it: the computer has its answer, that nobody goes on with it.
        if (savedInstanceState != null) return finish()
        val config = Config.get(this)
        MaterialYouPalettes.refresh(this)
        applyTermSettings(this, config, darkTheme(config, resources.configuration))
        setContent {
            GuiTheme { asked?.let { Sheet(it) } }
        }
        begin(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        begin(intent)
    }

    override fun onDestroy() {
        cancelOpen()
        super.onDestroy()
    }

    /** Reads what [intent] asks for, and asks. */
    private fun begin(intent: Intent) {
        val name = intent.getStringExtra(PLUGIN).orEmpty()
        // The name becomes a file's.
        if (!ScriptNames.NAME.matches(name)) return finish()
        val files = MadePictures(applicationContext)
        ComputerPictures.working(name)?.let { on ->
            files.refuse(name)
            Toast.makeText(applicationContext, MadePictures.busy(name), Toast.LENGTH_LONG).show()
            // What this window shows goes on: that run, or a question about another plugin. A new one shows the run, so that it can be cancelled.
            if (asked == null && waiting == null) follow(on)
            return
        }
        if (waiting != name) cancelOpen()
        reading?.cancel()
        asked = null
        making = false
        waiting = name
        files.setStatus(name, PicturesStatus(State.ASKING))
        reading = lifecycleScope.launch {
            val read = try {
                withContext(Dispatchers.IO) { ComputerPictures.read(applicationContext, name, sample = intent.getBooleanExtra(SAMPLE, false)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                waiting = null
                files.setStatus(name, PicturesStatus(State.FAILED, e.message ?: "The plugin can't be read."))
                return@launch close("The pictures of $name can't be made. The computer says why.")
            }
            asked = read
            shownAt = SystemClock.uptimeMillis()
            if (BuildConfig.DEV_BUILD && intent.getBooleanExtra(YES, false)) make(read)
        }
    }

    /** The request that waits gets no for an answer. */
    private fun cancelOpen() {
        val name = waiting ?: return
        waiting = null
        MadePictures(applicationContext).setStatus(name, PicturesStatus(State.CANCELLED, "Cancelled on the phone."))
    }

    private fun make(what: ComputerPictures) {
        if (making) return
        waiting = null
        what.make(applicationContext)
        follow(what)
    }

    /** Shows that the pictures of [what] are being made, with Cancel, until they are. */
    private fun follow(what: ComputerPictures) {
        val end = what.end ?: return
        asked = what
        making = true
        shownAt = SystemClock.uptimeMillis()
        lifecycleScope.launch {
            val done = end.await()
            // Another request came meanwhile: the window is its.
            if (asked !== what) return@launch
            // Whoever tapped Cancel knows.
            if (done.state == State.CANCELLED) return@launch finish()
            val count = done.pictures.size
            close(
                if (done.state == State.DONE) "Made ${if (count == 1) "1 picture" else "$count pictures"} of ${what.title}"
                else "The pictures of ${what.title} can't be made. The computer says why."
            )
        }
    }

    /** Whether a tap counts now: one meant for what was there before the question, or before Cancel took the place of its buttons, isn't one on this. */
    private fun settled() = SystemClock.uptimeMillis() - shownAt >= SETTLE_MS

    private fun close(notice: String) {
        Toast.makeText(applicationContext, notice, Toast.LENGTH_LONG).show()
        finish()
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Sheet(what: ComputerPictures) = GuiSheet(
        onDismiss = ::finish,
        scroll = true,
        foot = { sheet ->
            if (making) FilledTonalButton(
                { if (settled()) what.cancel() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(PICTURES_CANCEL_TAG),
            ) { Text("Cancel") }
            else {
                TwoButtons(
                    "Cancel", PICTURES_CANCEL_TAG, onQuiet = { sheet.close() },
                    MAKE_PICTURES, PICTURES_AGREE_TAG,
                    onMain = { if (settled()) make(what) },
                )
            }
        },
    ) {
        IgnoreObscuredTouches()
        val type = MaterialTheme.typography
        Column(Modifier.testTag(PICTURES_ASK_TAG), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                SheetTitle("Make pictures of ${what.title}?")
                Text(
                    listOfNotNull(what.name, ScriptMeta.version(what.code)?.let { "v$it" }).joinToString(" · "),
                    style = type.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (making) Working() else {
                Text(
                    if (what.isSample) "The computer attached to this phone sent this plugin. Kolahal runs it with sample entries, makes the pictures, and takes it away again."
                    else "The computer attached to this phone gets pictures of what this plugin shows now, with your entries.",
                    style = type.bodyMedium,
                )
                val uses = ScriptAccess.asksFor(what.code)
                val withheld = if (what.isSample) uses.filter { it in SampleRun.WITHHELD } else emptyList()
                PluginRequests(what.code, uses - withheld.toSet(), ServiceNotice.of(what.name, what.code))
                if (what.isSample && SampleRun.readsPhone(uses)) Text("What it reads on this phone can be in the pictures.", style = type.bodyMedium)
                if (withheld.isNotEmpty()) Text("Not allowed while it is here for pictures: ${withheld.joinToString { ScriptAccess.label(it) }}.", style = type.bodyMedium)
            }
        }
    }

    private companion object {
        const val PLUGIN = "plugin"
        const val SAMPLE = "sample"
        const val YES = "yes"

        /** How long a button shows before a tap on it counts. */
        const val SETTLE_MS = 400L
    }
}
