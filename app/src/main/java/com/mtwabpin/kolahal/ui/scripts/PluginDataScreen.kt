// LAST_UPDATED: [2026-12-20 Sun 10:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.copyText
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

/** The row on a plugin's sheet that opens this page, and the page's title. */
internal const val STORED_DATA = "Stored data"

/** Test tags: a key's row (then a space and the key), and Clear data. */
internal const val DATA_ROW_TAG = "plugin-data-row"
internal const val CLEAR_DATA_TAG = "plugin-data-clear"

/** The lines a long value shows until its row is tapped. */
private const val VALUE_LINES = 4

/**
 * A plugin's Stored data ([PluginData]), opened from its sheet: what it keeps with `store.set`, and
 * what Kolahal keeps for it there (the items `rss.fresh` saw, `http.cached`'s responses).
 * - Each key, sorted, in the code font, with its value as text under it. A long value shows its first
 *   lines; a tap on its row shows all of it, and another tap its first lines again. A long-press copies
 *   the value. It reads only: a plugin's code sets its values.
 * - Clear data at the bottom, in a thumb's reach. Its dialog says what goes and what stays. Then the
 *   page says None, and the snackbar offers Undo, which puts back exactly what was there.
 * - It reads the store again after a run of the plugin and after Clear data or its Undo, here or by
 *   `plugin data`.
 * - A plugin deleted while it is open, or a page put back without its plugin (a new process), closes.
 */
@Composable
internal fun PluginDataScreen(vm: TerminalViewModel) {
    val id = remember { vm.pluginData.value }
    PageBack { vm.closeScreen() }
    val all by vm.scriptList.collectAsStateWithLifecycle()
    val s = all.firstOrNull { it.id == id }
    if (s == null) {
        // Only once the list is read: an empty list is the one before it.
        if (id == null || all.isNotEmpty()) LaunchedEffect(Unit) { vm.closeScreen() }
        return
    }
    val version by vm.scriptActions.dataVersion.collectAsStateWithLifecycle()
    val data by produceIo<Map<String, String>?>(null, s.id, s.lastRun, version, what = "Reading a plugin's stored data") {
        vm.scriptActions.storedData(s)
    }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val title = remember(s.code, s.name) { ScriptMeta.title(s.code) ?: s.name }

    GuiTheme {
        val snackbar = rememberNoticeSnackbar(vm)
        val shown = data
        GuiListPage(
            title = { Text(STORED_DATA) },
            subtitle = {
                Text(
                    listOfNotNull("${s.name}.${s.lang.ext}", shown?.let { PluginData.summary(PluginData.size(it)) })
                        .joinToString(" · "),
                )
            },
            onBack = vm::closeScreen,
            snackbar = snackbar,
            actions = {
                Spacer(Modifier.weight(1f))
                ErrorTextButton(onClick = { confirm = true }, enabled = !shown.isNullOrEmpty()) {
                    IconLabel(R.drawable.ic_delete, "Clear data")
                }
            },
        ) {
            when {
                shown == null -> Unit
                shown.isEmpty() -> animatedItem(key = "none") { EmptyNote(PluginData.NONE) }
                else -> {
                    val entries = shown.entries.toList()
                    animatedItemsIndexed(entries, key = { _, e -> e.key }) { i, e ->
                        DataRow(e.key, e.value, i, entries.size)
                    }
                }
            }
            animatedItem(key = "about") {
                PageHint(
                    "What the plugin keeps between runs, with store.set. Clear data leaves its code, options, " +
                            "secrets and timers. Terminal: plugin data ${s.name} · plugin data ${s.name} clear",
                )
            }
        }

        if (confirm) ConfirmDialog(
            "Clear data?",
            PluginData.clearText(title, shown?.size ?: 0),
            "Clear",
            icon = R.drawable.ic_delete,
            onDismiss = { confirm = false },
        ) {
            confirm = false
            vm.scriptActions.clearData(s)
        }
    }
}

/**
 * One key and its value. A value longer than [VALUE_LINES] lines shows them with "…"; a tap shows
 * all of it. A long-press copies the value, and a screen reader offers that as the row's action.
 */
@Composable
private fun DataRow(key: String, value: String, index: Int, count: Int) {
    val context = LocalContext.current
    var open by rememberSaveable(key) { mutableStateOf(false) }
    // Whether the value is cut at its lines: only then a tap has more to show.
    var cut by remember(key, value) { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { if (cut || open) open = !open },
        onLongClick = { copyText(context, key, value) },
        onLongClickLabel = "Copy value",
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = {
            Text(
                value.ifEmpty { "\"\"" },
                maxLines = if (open) Int.MAX_VALUE else VALUE_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!open) cut = it.hasVisualOverflow },
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("$DATA_ROW_TAG $key"),
    ) {
        Text(key, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
    }
}
