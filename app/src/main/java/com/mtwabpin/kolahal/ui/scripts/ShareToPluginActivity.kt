// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginShare
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.MaterialYouPalettes
import com.mtwabpin.kolahal.ui.theme.applyTermSettings
import com.mtwabpin.kolahal.ui.theme.darkTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.WidgetIconText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * "Kolahal plugin" in other apps' share menus: a sheet over that app with the plugins that take what
 * was shared (`@share`), the ones you shared with last first. A tap runs the plugin in the
 * background, a short notice says "Shared with …", and you stay in that app.
 *
 * It shows the sheet for a single plugin too: any app can open this window without the share menu,
 * and Android doesn't tell the two apart, so the tap here is what shows that you want it. Only
 * [ScriptScheduler.runIfOn], after that tap, starts a plugin. For the same reason:
 * - what the intent holds is read as untrusted ([PluginShare.item], [PluginShare.picture]);
 * - a tap counts only once the sheet has shown for a moment ([SETTLE_MS]), and not through another
 *   app's window over it.
 *
 * The picture is copied before this window closes, as Android's permission to read it ends with it.
 * Closing the sheet during the copy stops it, and nothing runs.
 *
 * In the manifest this window isn't exported: two `activity-alias` entries are, for text and for a
 * picture, each off until a plugin takes that kind ([com.mtwabpin.kolahal.script.ShareTargets]).
 */
class ShareToPluginActivity : ComponentActivity() {
    /** The share and the plugins that take it, once read. */
    private var choice by mutableStateOf<Choice?>(null)

    /** The plugin that gets the share now, by the name the sheet shows. */
    private var sharingWith by mutableStateOf<String?>(null)
    private var shownAt = 0L

    private class Choice(val item: PluginShare.Item, val plugins: List<Script>)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Built again after Android closed it: share again rather than show an old sheet.
        if (savedInstanceState != null) return finish()
        val config = Config.get(this)
        MaterialYouPalettes.refresh(this)
        applyTermSettings(this, config, darkTheme(config, resources.configuration))
        setContent {
            GuiTheme { choice?.let { PluginSheet(it) } }
        }
        lifecycleScope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    PluginShare.item(applicationContext, intent)?.let { Choice(it, PluginShare.takers(applicationContext, it)) }
                }.getOrNull()
            }
            when {
                read == null -> close(NOTHING)
                // The entry goes a moment after the plugin was switched off, or the text has no link and only links are taken.
                read.plugins.isEmpty() -> close(if (read.item.picture) NO_PICTURES else NO_TEXT)
                else -> {
                    shownAt = SystemClock.uptimeMillis()
                    choice = read
                }
            }
        }
    }

    private fun close(notice: String) {
        Toast.makeText(applicationContext, notice, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun share(item: PluginShare.Item, script: Script, label: String) {
        if (sharingWith != null || SystemClock.uptimeMillis() - shownAt < SETTLE_MS) return
        sharingWith = label
        val picture = if (item.picture) PluginShare.picture(this, intent) ?: return close(NOTHING) else null
        lifecycleScope.launch { close(handOver(applicationContext, item, script.id, picture) ?: "Shared with $label") }
    }

    @Composable
    private fun PluginSheet(choice: Choice) = GuiSheet(onDismiss = ::finish, scroll = true) {
        val view = LocalView.current
        DisposableEffect(view) {
            // A tap through another app's window over this one isn't a tap on this.
            view.filterTouchesWhenObscured = true
            onDispose { }
        }
        val busy = sharingWith
        Text(
            if (busy == null) TITLE else "Sharing with $busy",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }.announced(),
        )
        Spacer(Modifier.height(16.dp))
        if (busy != null) Working() else Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            choice.plugins.forEachIndexed { i, script ->
                val meta = ScriptMeta.parse(script.code)
                val label = meta.title ?: script.name
                PluginRow(i, choice.plugins.size, label, meta.icon, meta.description) { share(choice.item, script, label) }
            }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Working() = Box(Modifier.fillMaxWidth().heightIn(min = 72.dp), contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun PluginRow(index: Int, count: Int, label: String, icon: String?, about: String?, onClick: () -> Unit) =
        SegmentedListItem(
            onClick = onClick,
            shapes = segShapes(index, count),
            colors = segColors(),
            leadingContent = {
                if (icon != null) WidgetIconText(icon, MaterialTheme.typography.bodyLarge, size = 24.dp)
                else Icon(painterResource(R.drawable.ic_extension), null, Modifier.size(24.dp))
            },
            supportingContent = about?.let {
                @Composable { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("share-with"),
        ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }

    companion object {
        const val TITLE = "Share with"
        const val NOTHING = "Kolahal can't read what was shared"
        const val NO_PICTURES = "No plugin that is on takes pictures"
        const val NO_TEXT = "No plugin that is on takes this text"

        /** How long the sheet shows before a tap counts: one meant for the app below, which opened this, doesn't. */
        const val SETTLE_MS = 400L

        /** How long the other app may take to give the picture. */
        private const val COPY_MS = 30_000L

        /**
         * Copies what is shared and queues the run of the plugin [id]. Returns null when it is queued, or else the
         * notice that says why not. The work is on a thread of its own, as another app's file may never answer: after
         * [COPY_MS], or when the caller is cancelled (the window closed), nothing runs and what was copied goes.
         */
        private suspend fun handOver(context: Context, item: PluginShare.Item, id: Long, picture: Uri?): String? {
            // Set by the first to decide: the thread, before it queues the run, or the wait here when it gives up.
            val decided = AtomicBoolean()
            val signal = CancellationSignal()
            val end = CompletableDeferred<String?>()
            thread(name = "share-to-plugin") {
                end.complete(
                    try {
                        queue(context, item, id, picture, signal, going = { !decided.get() }, mayRun = { decided.compareAndSet(false, true) })
                    } catch (e: PluginShare.Problem) {
                        e.message
                    } catch (_: Exception) {
                        // The other app's words, or Android's, say nothing useful here.
                        NOTHING
                    }
                )
            }
            try {
                val notice = withTimeoutOrNull(COPY_MS) { Ended(end.await()) }
                if (notice != null) return notice.text
                return if (decided.compareAndSet(false, true)) TOO_SLOW else end.await()
            } finally {
                if (decided.compareAndSet(false, true) || !end.isCompleted) runCatching { signal.cancel() }
            }
        }

        private class Ended(val text: String?)

        private const val TOO_SLOW = "The other app didn't give the picture"

        private fun queue(
            context: Context, item: PluginShare.Item, id: Long, picture: Uri?,
            signal: CancellationSignal, going: () -> Boolean, mayRun: () -> Boolean,
        ): String? {
            // Read again: it may have been switched off or changed while the sheet was open.
            fun takes() = ScriptRepository.get(context).byId(id)?.takeIf { PluginShare.takes(it, item) }
            val before = takes() ?: return NOT_ON
            val kind = item.kindFor(ScriptMeta.parse(before.code).shares) ?: return NOT_ON
            val token = PluginShare.handOver(context, item, kind, picture?.let { uri -> { file: File -> read(context, uri, file, signal, going) } })
            var queued = false
            try {
                val script = takes() ?: return NOT_ON
                if (!mayRun()) return TOO_SLOW
                PluginShare.used(context, id)
                ScriptScheduler.runIfOn(context, script, emptyList(), mapOf("name" to PluginShare.EVENT, "kind" to kind), share = token)
                queued = true
                return null
            } finally {
                if (!queued) PluginShare.drop(context, token)
            }
        }

        private const val NOT_ON = "This plugin is off now"

        private fun read(context: Context, uri: Uri, to: File, signal: CancellationSignal, going: () -> Boolean) {
            val opened = context.contentResolver.openAssetFileDescriptor(uri, "r", signal) ?: throw PluginShare.Problem(NOTHING)
            opened.use { file -> file.createInputStream().use { PluginShare.copy(it, to, going = going) } }
        }
    }
}
