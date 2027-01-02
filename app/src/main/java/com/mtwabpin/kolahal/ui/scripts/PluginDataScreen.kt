// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.ComingData
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ComingBar
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.copyText
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import java.util.Locale

/** The row on a plugin's sheet that opens this page, and the page's title. */
internal const val STORED_DATA = "Stored data"

/** The test tag of a key's row, then a space and the key. */
internal const val DATA_ROW_TAG = "plugin-data-row"

/** Test tags: the items of a row's menu. Show as stored stands in place of the view in use. */
internal const val DATA_COPY_TAG = "plugin-data-copy"
internal const val DATA_BEAUTIFY_TAG = "plugin-data-beautify"
internal const val DATA_PARSE_TAG = "plugin-data-parse"
internal const val DATA_STORED_TAG = "plugin-data-as-stored"

/** The lines a long value shows until its row is tapped. */
private const val VALUE_LINES = 4

/**
 * The characters of a value a closed row lays out: more than [VALUE_LINES] lines show. A value can be up to 1 MB, and
 * laying out all of it to show four lines stalls the page.
 */
internal const val PREVIEW_CHARS = VALUE_LINES * 200

/**
 * What a closed row draws of [text]: all of it while it is short, else its first [PREVIEW_CHARS] characters and "…".
 * Its second part says whether it was shortened, so a tap has more to show.
 */
internal fun preview(text: String): Pair<String, Boolean> =
    if (text.length <= PREVIEW_CHARS) text to false else text.takeWhole(PREVIEW_CHARS) + "…" to true

/**
 * The most of a value an open row lays out, in characters and in lines. All of 1 MB stalls the page, and JSON indented to
 * hundreds of thousands of lines is taller than Compose can lay out.
 */
internal const val OPEN_CHARS = 20_000
internal const val OPEN_LINES = 1_000

/** What an open row draws of [text]: its first [OPEN_CHARS] characters or [OPEN_LINES] lines, and whether that leaves some out. */
internal fun opened(text: String): Pair<String, Boolean> {
    var end = minOf(text.length, OPEN_CHARS)
    var lines = 0
    for (i in 0 until end) if (text[i] == '\n' && ++lines == OPEN_LINES) {
        end = i
        break
    }
    return if (end == text.length) text to false else text.takeWhole(end) to true
}

/** The line under an open value that shows [drawn] of its [all] characters. */
internal fun openedNote(drawn: Int, all: Int): String = String.format(Locale.ROOT, "The first %,d of %,d characters", drawn, all)

/**
 * The indented JSON views of [of] ([PluginData.beautified], [PluginData.parsedAndBeautified]), worked out off the main
 * thread: null where one doesn't apply.
 */
private class DataViews(val of: String, val beautified: String?, val parsed: String?)

/**
 * A plugin's Stored data ([PluginData]), opened from its sheet: what it keeps with `store.set`, and
 * what Kolahal keeps for it there (the items `rss.fresh` saw, `http.cached`'s responses), and its database and data files.
 * - First how much each of those takes, a row each that says whether it is in a backup ([SizeRow]), with all of it under the title.
 * - Each key, sorted, in the code font, with its value as text under it. A long value shows its first
 *   lines; a tap on its row shows all of it (a very long one up to a limit, [opened]), and another tap its first lines
 *   again. A long-press opens a menu: Copy, and for stringified JSON Beautify as JSON or Parse and beautify
 *   as JSON, which show it indented ([DataRow]). It reads only: a plugin's code sets its values.
 * - Download again at the bottom, for a plugin whose data files have an address: it gets them anew and keeps what it saved. While
 *   they come, their row shows it and the button is Cancel.
 * - Clear data beside it, in a thumb's reach. Its dialog says what goes and what stays. Then the
 *   page says there is none, and the snackbar offers Undo, which puts back exactly what was there.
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
    val context = LocalContext.current
    val coming by remember(s.name) { ComingData.flow(context.applicationContext, s.name) }.collectAsStateWithLifecycle(null)
    val size by produceIo<PluginData.Size?>(null, s.id, s.lastRun, version, coming == null, what = "Reading the size of a plugin's data") {
        vm.scriptActions.dataSize(s)
    }
    val anew by produceIo(false, s.id, s.enabled, s.lastRun, what = "Reading where a plugin's data files are from") { vm.scriptActions.canDownloadAgain(s) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val title = remember(s.code, s.name) { ScriptMeta.title(s.code) ?: s.name }

    GuiTheme {
        val snackbar = rememberNoticeSnackbar(vm)
        val shown = data
        val keeps = size?.takeIf { !it.isNone }
        GuiListPage(
            title = { Text(STORED_DATA) },
            subtitle = {
                Text(listOfNotNull(title, keeps?.let { PluginData.bytes(it.all) }).joinToString(" · "))
            },
            onBack = vm::closeScreen,
            snackbar = snackbar,
            actions = {
                if (coming?.going == true) TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.scriptActions.stopDownloadAgain(s) }) { Text("Cancel") }
                else if (anew && coming == null) TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.scriptActions.downloadAgain(s) }) {
                    IconLabel(R.drawable.ic_download, "Download again")
                }
                Spacer(Modifier.weight(1f))
                if (keeps != null) ErrorTextButton(onClick = { confirm = true }) {
                    IconLabel(R.drawable.ic_delete, "Clear data")
                }
            },
        ) {
            if (shown == null || size == null) return@GuiListPage
            val rows = keeps?.let(::sizeRows).orEmpty()
            animatedItemsIndexed(rows, key = { _, r -> "size:" + r.title }) { i, r ->
                SizeRow(r, i, rows.size, coming.takeIf { r.downloads }) { vm.scriptActions.startNextData(s) }
            }
            if (rows.isNotEmpty() && shown.isNotEmpty()) item(key = "values") { GroupHeader("Saved values") }
            when {
                shown.isEmpty() -> if (rows.isEmpty()) animatedItem(key = "none") {
                    EmptyPage(EmptyPicture.DATA, "No stored data", "What this plugin saves is listed here")
                }
                else -> {
                    val entries = shown.entries.toList()
                    // The prefix keeps the plugin's keys apart from the page's own ("about").
                    animatedItemsIndexed(entries, key = { _, e -> "key:" + e.key }) { i, e ->
                        DataRow(e.key, e.value, i, entries.size)
                    }
                }
            }
            if (keeps != null) animatedItem(key = "about") {
                PageHint("Clear data deletes all of this, also what the plugin saved. Its code, options, secrets and timers stay.")
            }
        }

        if (confirm) ConfirmDialog(
            "Clear data?",
            PluginData.clearText(title, shown?.size ?: 0, (size?.database ?: 0) > 0, (size?.data ?: 0) > 0),
            "Clear",
            icon = R.drawable.ic_delete,
            onDismiss = { confirm = false },
        ) {
            confirm = false
            vm.scriptActions.clearData(s)
        }
    }
}

/** One kind of what a plugin keeps: what it is, what becomes of it, and the [bytes] it takes. [downloads]: it is the files that are downloaded. */
internal data class DataSize(val title: String, val about: String, val bytes: Long, val downloads: Boolean = false)

/** The rows of the page for [size], those of a kind that there is none of left out. The saved values are rows of their own, so they aren't here. */
internal fun sizeRows(size: PluginData.Size): List<DataSize> = listOf(
    DataSize("Saved by the plugin", "Such as your progress. In your backup", size.database),
    DataSize("Downloaded files", "Can be downloaded again. Not in your backup", size.files, downloads = true),
    DataSize("Database made from them", "Made again when needed. Not in your backup", size.made),
).filter { it.bytes > 0 }

/** The test tag of a row that says how much one kind of data takes, then a space and its title. */
internal const val DATA_SIZE_TAG = "plugin-data-size"

/** [row] with how much it takes at its end. While its files come anew, or can't, that is in the place of what it is ([coming]). */
@Composable
private fun SizeRow(row: DataSize, index: Int, count: Int, coming: ComingData?, onStart: () -> Unit) {
    SegmentedListItem(
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = { if (coming == null) Text(row.about) else ComingBar(coming, Modifier.padding(top = 4.dp), onStart) },
        trailingContent = { Text(PluginData.bytes(row.bytes), style = MaterialTheme.typography.bodyMedium) },
        modifier = Modifier.fillMaxWidth().testTag("$DATA_SIZE_TAG ${row.title}"),
    ) { Text(row.title) }
}

/** How a row shows its value: as stored, or as indented JSON ([PluginData.beautified], [PluginData.parsedAndBeautified]). */
private enum class DataView { STORED, BEAUTIFIED, PARSED }

/**
 * One key and its value. A value longer than [VALUE_LINES] lines shows them with "…"; a tap shows
 * all of it, up to [OPEN_CHARS] characters or [OPEN_LINES] lines, and a line under it says when there is more ([opened]).
 * A closed row lays out only the value's first [PREVIEW_CHARS] characters ([preview]).
 * A long-press opens a menu, which a screen reader offers as the row's action:
 * - Copy: the value as the row shows it.
 * - Beautify as JSON: a JSON object or array, indented in the code font.
 * - Parse and beautify as JSON: a JSON string that holds JSON, the JSON in it indented.
 * - Show as stored, in place of the one in use: the value as it is.
 * A choice that doesn't apply to the value isn't offered: text that isn't JSON has Copy alone. The
 * JSON views are worked out off the main thread when the value is read ([DataViews]); until then the
 * menu has Copy alone. A row shows indented JSON open, and goes back to the value as stored when a
 * new value no longer is JSON.
 */
@Composable
private fun DataRow(key: String, value: String, index: Int, count: Int) {
    val context = LocalContext.current
    var open by rememberSaveable(key) { mutableStateOf(false) }
    var view by rememberSaveable(key) { mutableStateOf(DataView.STORED) }
    var menu by remember { mutableStateOf(false) }
    // Up to 1 MB of JSON each: indented on the IO thread, and only those of this value count.
    val worked by produceIo<DataViews?>(null, value, what = "Reading a stored value as JSON") {
        DataViews(value, PluginData.beautified(value), PluginData.parsedAndBeautified(value))
    }
    val views = worked?.takeIf { it.of == value }
    val json = when (view) {
        DataView.STORED -> null
        DataView.BEAUTIFIED -> views?.beautified
        DataView.PARSED -> views?.parsed
    }
    if (views != null && view != DataView.STORED && json == null) LaunchedEffect(value) { view = DataView.STORED }
    val text = json ?: value
    val (drawn, shortened) = remember(text, open) { if (open) opened(text) else preview(text) }
    // Whether the value is cut at its lines: only then a tap has more to show.
    var cut by remember(key, text) { mutableStateOf(false) }
    Box {
        SegmentedListItem(
            onClick = { if (cut || open) open = !open },
            onLongClick = { menu = true },
            onLongClickLabel = "Show the menu",
            shapes = segShapes(index, count),
            colors = segColors(),
            supportingContent = {
                Column {
                    Text(
                        drawn.ifEmpty { "\"\"" },
                        maxLines = if (open) Int.MAX_VALUE else VALUE_LINES,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!open) cut = shortened || it.hasVisualOverflow },
                        fontFamily = if (json != null) FontFamily.Monospace else null,
                    )
                    if (open && shortened) Text(
                        openedNote(drawn.length, text.length),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("$DATA_ROW_TAG $key"),
        ) {
            Text(key, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
        }
        MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
            // Shows the value as [to], open; or as stored, when [to] is the view in use.
            val pick = { to: DataView ->
                menu = false
                view = if (json != null && view == to) DataView.STORED else to
                if (view != DataView.STORED) open = true
            }
            // Only the views the value has: one that doesn't apply isn't offered, so text that isn't JSON
            // has Copy alone. A value is never both: an object or array isn't a string.
            val offered = buildList {
                if (views?.beautified != null) add(DataView.BEAUTIFIED)
                if (views?.parsed != null) add(DataView.PARSED)
            }
            val count = 1 + offered.size
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                DropdownMenuItem(
                    text = { Text("Copy") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), null) },
                    shape = MenuDefaults.itemShape(0, count).shape,
                    onClick = {
                        menu = false
                        copyText(context, key, text)
                    },
                    modifier = Modifier.testTag(DATA_COPY_TAG),
                )
                offered.forEachIndexed { i, v ->
                    val beautify = v == DataView.BEAUTIFIED
                    ViewItem(
                        if (beautify) "Beautify as JSON" else "Parse and beautify as JSON",
                        inUse = json != null && view == v,
                        shape = MenuDefaults.itemShape(i + 1, count).shape,
                        tag = if (beautify) DATA_BEAUTIFY_TAG else DATA_PARSE_TAG,
                    ) { pick(v) }
                }
            }
        }
    }
}

/**
 * A view in a row's menu, offered only for a value it applies to: [label] while it isn't the one in
 * use ([inUse]); Show as stored while it is.
 */
@Composable
private fun ViewItem(label: String, inUse: Boolean, shape: Shape, tag: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(if (inUse) "Show as stored" else label) },
        leadingIcon = { Icon(painterResource(if (inUse) R.drawable.ic_undo else R.drawable.ic_code), null) },
        shape = shape,
        onClick = onClick,
        modifier = Modifier.testTag(if (inUse) DATA_STORED_TAG else tag),
    )
}
