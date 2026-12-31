// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.data.utf8Size
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.ui.LeftToRight
import com.mtwabpin.kolahal.ui.editor.EditorLogic
import com.mtwabpin.kolahal.ui.editor.Syntax
import com.mtwabpin.kolahal.ui.editor.SyntaxHighlighter
import com.mtwabpin.kolahal.ui.resultOf
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.turned
import com.mtwabpin.kolahal.ui.wordsAtStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A script's code to read before installing it, not to edit: in the terminal font on the log's
 * background, colored as the script editor colors it, each line whole. The text can be
 * selected, to copy a part. The colors are worked out off the main thread: until then the code
 * shows without them.
 */
@Composable
internal fun ReadOnlyCode(code: String, lang: ScriptLang, modifier: Modifier = Modifier) =
    ReadOnlyCode(code, Syntax.of(lang), modifier)

/** The same for code of any [syntax]: a shader's, too. Null: text in one color, such as an HTML file's. */
@Composable
internal fun ReadOnlyCode(code: String, syntax: Syntax?, modifier: Modifier = Modifier) {
    val palette = Term.palette
    val styled by produceState(AnnotatedString(code), code, syntax, palette) {
        if (value.text != code) value = AnnotatedString(code)
        if (syntax != null) value = withContext(Dispatchers.Default) { SyntaxHighlighter(syntax).filter(AnnotatedString(code)).text }
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Term.bg,
        modifier = modifier
            .fillMaxWidth()
            .testTag("read-only-code")
    ) {
        // Each line whole, as in the editor: a long one scrolls sideways rather than breaking.
        LeftToRight {
            SelectionContainer(Modifier.horizontalScroll(rememberScrollState())) {
                Text(
                    styled,
                    style = Term.code.copy(color = Term.fg, fontSize = 12.sp, lineHeight = 16.sp),
                    softWrap = false,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

/**
 * The files a plugin brings ([names], as [PluginPack] has them), each folded under its name: a tap reads it and shows its text.
 * [read] gives the text of one, off the main thread, and is asked again when [version] is another one. A plugin can bring
 * hundreds of files, so the first [FILES_AT_ONCE] names show, and a button shows more.
 */
@Composable
internal fun PluginFilesCode(names: List<String>, version: Any?, read: suspend (String) -> String) {
    var shown by remember(names) { mutableIntStateOf(FILES_AT_ONCE) }
    Spacer(Modifier.height(8.dp))
    names.take(shown).forEach { name -> key(name) { PluginFileCode(name, version, read) } }
    val left = names.size - shown
    if (left > 0) TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = { shown += FILES_AT_ONCE },
        modifier = Modifier.wordsAtStart(),
    ) { Text("Show ${left.coerceAtMost(FILES_AT_ONCE)} more files".removeSuffix(if (left == 1) "s" else "")) }
}

/** One file of [PluginFilesCode]: its name, and its text once that is tapped. The main thread lays a text out whole, so all of them at once would take too long. */
@Composable
private fun PluginFileCode(name: String, version: Any?, read: suspend (String) -> String) {
    var open by remember { mutableStateOf(false) }
    // A web file and a module have their ending in their name.
    val whole = PluginPack.isWeb(name) || PluginPack.isModule(name)
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = { open = !open },
        modifier = Modifier
            .wordsAtStart()
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .testTag("plugin-file $name"),
    ) {
        Text(if (whole) name else "$name.${ShaderCatalog.EXT}", Modifier.weight(1f, fill = false), fontFamily = FontFamily.Monospace)
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(ButtonDefaults.IconSize).turned(open))
    }
    if (open) PluginFileText(name, whole, version, read)
}

/** The text of the file [name] of [PluginFilesCode]. Of a large one, its first part. */
@Composable
private fun PluginFileText(name: String, whole: Boolean, version: Any?, read: suspend (String) -> String) {
    val text by produceState<Result<String>?>(null, version) { value = resultOf { read(name) } }
    val said = MaterialTheme.typography.bodyMedium
    val (all, failed) = text?.getOrNull() to text?.exceptionOrNull()
    if (all != null) {
        ReadOnlyCode(all.takeWhole(SHOWN_CODE), if (whole) EditorLogic.syntaxFor(name) else Syntax.AGSL)
        if (all.length > SHOWN_CODE) Text(
            "The first ${SHOWN_CODE / 1024} KB of ${utf8Size(all) / 1024} KB",
            style = said,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    } else Text(
        if (failed != null) downloadFailed(failed) else "Reading…",
        style = said,
        color = if (failed != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** How many names of a plugin's files show at once ([PluginFilesCode]). */
internal const val FILES_AT_ONCE = 20

/** How much of one file shows, in characters: a longer text takes too long to lay out. */
private const val SHOWN_CODE = 64 * 1024

/** How a script runs, read from its code: `command · every 1h · daily 06:00 · on unlock`. This is what installing it sets up. */
internal fun scriptRuns(code: String): String =
    runsLine(ScriptMeta.isCommand(code), ScriptMeta.every(code), ScriptMeta.at(code), ScriptMeta.eventsText(code))

/** The line [scriptRuns] makes, from a command flag, an interval in minutes, daily times and events. */
internal fun runsLine(command: Boolean, every: Int?, at: List<String>, on: List<String>): String = buildList {
    if (command) add("command")
    every?.let { add("every ${CommandParsing.formatInterval(it)}") }
    if (at.isNotEmpty()) add("daily ${at.joinToString(", ")}")
    if (on.isNotEmpty()) add("on ${on.joinToString(", ")}")
}.joinToString(" · ")
