// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.ui.LeftToRight
import com.mtwabpin.kolahal.ui.editor.EditorLogic
import com.mtwabpin.kolahal.ui.editor.Syntax
import com.mtwabpin.kolahal.ui.editor.SyntaxHighlighter
import com.mtwabpin.kolahal.ui.theme.Term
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

/** The text of each file a plugin brings ([files], by name as [PluginPack] has them), under its name. */
@Composable
internal fun PluginFilesCode(files: Map<String, String>) = files.forEach { (name, text) ->
    // A web file and a module have their ending in their name.
    val whole = PluginPack.isWeb(name) || PluginPack.isModule(name)
    Text(
        if (whole) name else "$name.${ShaderCatalog.EXT}",
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
    ReadOnlyCode(text, if (whole) EditorLogic.syntaxFor(name) else Syntax.AGSL)
}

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
