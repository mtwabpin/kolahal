// LAST_UPDATED: [2026-12-25 Fri 00:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Markdown

/**
 * An answer's simple Markdown as styled text, read the way `md.log` reads it ([Markdown]): bold, italic,
 * code, strike, list items, and `#` headings as bold lines. A link shows its text only: nothing in an
 * answer opens anything. The app's own style markers in [text] are dropped first.
 * [block]: list items and headings too (an answer); without, styles within lines only (a label).
 */
internal fun answerText(text: String, block: Boolean, code: Color): AnnotatedString {
    val clean = StyledText.strip(text).replace(LONG_CODE, "`$1`")
    val marked = if (!block) Markdown.inline(clean) else Markdown.block(
        clean.lines().joinToString("\n") { line ->
            HEADING.find(line)?.let { StyledText.wrap(StyledText.Style.BOLD, withoutBold(it.groupValues[1].trim())) } ?: line
        }
    )
    val lines = StyledText.lines(marked)
    return buildAnnotatedString {
        lines.forEachIndexed { i, line ->
            if (i > 0) append('\n')
            if (line.level > 0) append("  ".repeat(line.level - 1) + line.prefix + " ")
            for (span in line.spans) {
                withStyle(spanStyle(span.styles, code)) { append(span.text) }
            }
        }
    }
}

/** Code within a line between two or three marks a side: read as between one ([Markdown] knows that only). */
private val LONG_CODE = Regex("(?<!`)`{2,}([^`\n]+)`{2,}(?!`)")

private val HEADING = Regex("^#{1,6}\\s+(.+)$")

/** A heading's [words] without the `**` in them, code aside: the whole line is bold, and bold in bold isn't read. */
private fun withoutBold(words: String): String = CODE_OR_BOLD.replace(words) { m -> m.value.takeIf { it != "**" }.orEmpty() }

private val CODE_OR_BOLD = Regex("`[^`]+`|\\*\\*")

private fun spanStyle(styles: Set<StyledText.Style>, code: Color): SpanStyle {
    var s = SpanStyle()
    if (StyledText.Style.BOLD in styles) s = s.merge(SpanStyle(fontWeight = FontWeight.SemiBold))
    if (StyledText.Style.ITALIC in styles) s = s.merge(SpanStyle(fontStyle = FontStyle.Italic))
    val lines = listOfNotNull(
        TextDecoration.LineThrough.takeIf { StyledText.Style.STRIKE in styles },
        TextDecoration.Underline.takeIf { StyledText.Style.UNDERLINE in styles },
    )
    if (lines.isNotEmpty()) s = s.merge(SpanStyle(textDecoration = TextDecoration.combine(lines)))
    if (StyledText.Style.CODE in styles) s = s.merge(SpanStyle(fontFamily = FontFamily.Monospace, color = code))
    return s
}
