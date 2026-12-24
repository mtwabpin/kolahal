// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.script.LineDiff
import com.mtwabpin.kolahal.script.PluginModules
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.LabeledIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Compare: the user's copy of a shared plugin against the shared version.
 * - The shared version is the one in the list kept from Get plugins. It is downloaded when it isn't the one installed
 *   ([com.mtwabpin.kolahal.script.ScriptCatalog.sourceCode]). Offline, it says that it can't be.
 * - It shows the changed lines, each with three unchanged lines around it.
 * - Lines only in the shared version are red.
 * - Lines only in the user's copy use the theme's color.
 * - Other unchanged lines are only counted.
 * - For a plugin with modules, each file that differs has its name above its lines.
 * - Reset (or Update) is available from here, when the list has the plugin.
 */
@Composable
internal fun CompareDialog(
    vm: TerminalViewModel,
    s: Script,
    copy: ScriptCopy,
    onDismiss: () -> Unit,
    onReset: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    // Read the diff here, outside the dialog's composition, and pass it in. Then the counts and the
    // lines change together. If read inside, the lines could show while the counts still said 0.
    val read = produceState<Result<List<PluginModules.FileDiff>>?>(null, s.allCode, copy.shared) {
        value = withContext(Dispatchers.IO) {
            try {
                val shared = vm.scriptActions.sourceCode(s.name, copy.shared) ?: throw IOException("it isn't from Get plugins")
                Result.success(PluginModules.compare(s, shared, vm.scriptActions.sourceModules(s.name, copy.shared)))
            } catch (e: IOException) {
                Result.failure(e)
            }
        }
    }.value
    val files = read?.getOrNull()
    val hunks = files?.flatMap { it.hunks }
    // Without modules on either side the title says which file it is.
    val named = files.orEmpty().any { PluginPack.isModule(it.file) }
    val removed = hunks.orEmpty().sumOf { h -> h.lines.count { it.kind == LineDiff.Kind.REMOVED } }
    val added = hunks.orEmpty().sumOf { h -> h.lines.count { it.kind == LineDiff.Kind.ADDED } }
    fun lines(n: Int) = if (n == 1) "1 line" else "$n lines"
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogBars()
        Surface(
            color = colors.surface, modifier = Modifier
                .fillMaxSize()
                .testTag("compare")
        ) {
            // The bar folds to its small height as the lines scroll, as a page's bar does.
            val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
            Column(
                Modifier
                    .safeDrawingPadding()
                    .nestedScroll(scroll.nestedScrollConnection)
            ) {
                MediumFlexibleTopAppBar(
                    title = {
                        Text(
                            "${s.name}.${s.lang.ext}",
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = { LabeledIconButton(R.drawable.ic_close, "Close", onClick = onDismiss) },
                    // The column keeps clear of the system bars already.
                    windowInsets = WindowInsets(0.dp),
                    scrollBehavior = scroll,
                )
                // A legend: what each color means and how many lines have it.
                if (hunks != null) FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    DiffKey(
                        "- ${lines(removed)} only in the shared version",
                        colors.errorContainer
                    )
                    DiffKey("+ ${lines(added)} only in yours", colors.primaryContainer)
                }
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    if (read == null) item { ListLoading() }
                    read?.exceptionOrNull()?.let { e ->
                        item {
                            Text(
                                downloadFailed(e),
                                color = colors.error,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    if (hunks != null && hunks.isEmpty()) item {
                        Text(
                            "No differences",
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    files.orEmpty().forEach { file ->
                        if (named) item {
                            Text(
                                file.file,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        file.hunks.forEach { hunk ->
                            if (hunk.skipped > 0) item {
                                Text(
                                    "⋯ ${lines(hunk.skipped)} unchanged",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.outline,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(hunk.lines) { DiffLine(it) }
                        }
                    }
                }
                if (copy.canRestore) Row(Modifier.padding(16.dp)) { CopyButton(copy, onReset) }
            }
        }
    }
}

/** One legend entry: what a color in Compare means. */
@Composable
private fun DiffKey(label: String, color: Color) {
    Surface(shape = MaterialTheme.shapes.small, color = color) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * One line in Compare.
 * - `-` in red: only in the shared version.
 * - `+` in the theme's color: only in the user's copy.
 * - A long line wraps and stays aligned under its text.
 */
@Composable
private fun DiffLine(line: LineDiff.Line) {
    val colors = MaterialTheme.colorScheme
    val (sign, background) = when (line.kind) {
        LineDiff.Kind.REMOVED -> "-" to colors.errorContainer
        LineDiff.Kind.ADDED -> "+" to colors.primaryContainer
        LineDiff.Kind.SAME -> " " to Color.Transparent
    }
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    val color = if (line.kind == LineDiff.Kind.SAME) colors.onSurfaceVariant else colors.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .background(background)
            .padding(horizontal = 16.dp, vertical = 1.dp)
    ) {
        Text("$sign ", style = style, color = color)
        Text(
            line.text.replace("\t", "    "),
            style = style,
            color = color,
            modifier = Modifier.weight(1f)
        )
    }
}
