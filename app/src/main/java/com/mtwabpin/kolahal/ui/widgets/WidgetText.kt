// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec

/**
 * `text`: a few lines, and a caption under them. Lines that don't fit get smaller, down to 11 sp, and
 * only then are cut with "…" where the box ends ([FittedLines]), as the other looks' texts do. A
 * small box has no caption. A large box has the text in bold, as the mockup has it: there it is the card's main thing.
 * A large box has the card's name over the text ([CardName]): "Word of the day", with the card's
 * button at the end of that line ([NameLine]).
 * The card's badge ([shownBadge]) is at the end of the name line; a wide box, with no name line,
 * has it at the top end beside the text, where the whole text still fits in the width it leaves
 * ([BadgedBlock]).
 * On a plugin's page ([LocalOnPage]) a text is a paragraph: body text in regular weight, every line,
 * in the large layout, and the card as tall as they are ([pageTextDp]).
 */
@Composable
internal fun TextBody(spec: WidgetSpec.Text, box: WidgetSizes.Box) {
    val look = LocalWidgetLook.current
    if (look.untitled()) {
        TextLook(spec, box, look)
        return
    }
    NarrowOr(box, narrow = { PlainText(spec, box, maxWidth, maxHeight) }) { PlainText(spec, box, null, 0.dp) }
}

/**
 * Plain's and Tonal's text. In a tall, narrow card [narrow] is its width, else null: no word of the
 * text is broken there ([fitWords]), and from [height] three rows up its name takes two lines.
 */
@Composable
private fun PlainText(spec: WidgetSpec.Text, box: WidgetSizes.Box, narrow: Dp?, height: Dp) {
    val look = LocalWidgetLook.current
    val type = MaterialTheme.typography
    val whole = when {
        LocalOnPage.current -> type.bodyLarge
        box == WidgetSizes.Box.SMALL -> type.bodySmall
        box == WidgetSizes.Box.WIDE -> type.bodyMedium
        else -> type.titleMediumEmphasized
    }
    val style = if (narrow != null) fitWords(cardText(spec.text).text, whole, narrow.value) else whole
    val badge = shownBadge(spec, box)
    val role = roleColor(spec.base)
    Column(Modifier.fillMaxSize()) {
        if (narrow != null && LocalCardButton.current == null) {
            LocalUntitled.current?.let {
                NarrowText(cardText(it), type.labelMedium, lookColors(look).muted, if (narrowLong(height)) 2 else 1, Modifier.padding(bottom = 4.dp))
            }
            StackBadge(badge, role)
        } else if (box == WidgetSizes.Box.LARGE) {
            NameLine(badge, role, Modifier.padding(bottom = 4.dp))
        }
        // The text gets the height that is left: smaller to fit it, and only then its last line that fits ends in "…".
        val text: @Composable (Modifier) -> Unit = { modifier ->
            FittedLines(cardText(spec.text), style, MaterialTheme.colorScheme.onSurface, modifier)
        }
        if (badge != null && box == WidgetSizes.Box.WIDE) BadgedBlock(
            badge,
            role,
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { text(Modifier.fillMaxSize()) }
        else text(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        )
        if (box != WidgetSizes.Box.SMALL) spec.caption?.let {
            CaptionText(cardText(it), type.labelMedium, lookColors(look).muted, low = 1)
        }
    }
}

/**
 * The height of text card [spec] on a plugin's page, [widthDp] wide, in dp: as tall as what it draws
 * in the large layout ([TextBody]), which [WidgetCard] gives it there at any height ([growsOnPage]),
 * whatever its size: a line of text is a card as low as the line, not a 4x1 card with its lower half
 * empty, and a long text takes every line it needs. Counted at the phone's font size: the card's edges, the
 * name line and 4 dp under it ([pageNameDp]), every line of the text in body type, its caption, and
 * the foot line ([pageFootDp]).
 */
@Composable
internal fun pageTextDp(spec: WidgetSpec.Text, widthDp: Int): Int {
    val type = MaterialTheme.typography
    val nameDp = pageNameDp(spec.base).let { if (it > 0) it + 4 else 0 }
    // The text is as wide as the card less its 16 dp sides.
    val wordsDp = textDp(cardText(spec.text), type.bodyLarge, widthDp - PAGE_SIDES_DP)
    val captionDp = if (spec.caption != null) linesDp(type.labelMedium) else 0
    return PAGE_EDGES_DP + nameDp + wordsDp + captionDp + pageFootDp(spec.base) + PAGE_SPARE_DP
}
