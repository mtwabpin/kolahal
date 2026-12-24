// LAST_UPDATED: [2026-12-24 Thu 16:13]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.ui.rememberStartPress
import com.mtwabpin.kolahal.ui.startPress
import com.mtwabpin.kolahal.ui.home.RichText
import com.mtwabpin.kolahal.ui.home.TAG_CHIP
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.home.widgetText
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.time.ZoneOffset
import kotlin.math.ceil
import kotlin.math.floor

/** Height of the "+3 more" line under a list, in dp. */
private const val MORE_DP = 20

/**
 * `list`: as many rows as fit, then "+3 more", with its [WidgetSpec.Lead] over them when it has one.
 * On a plugin's page ([LocalOnPage]), every row in the large layout: the card is as tall as they
 * need ([pageListDp]), and an empty list as tall as its words.
 * - The rows are in the one card, with no tile and no line between them, and their words reach
 *   the card's content edges.
 * - A row is 44 dp tall when it can be tapped or has a second line, and 32 dp otherwise; on a
 *   plugin's page every one-line row is 44 dp, tap or none, so the lists there share one row height
 *   ([listRowLeastDp]). A tap row is a little under the 48 dp of a button: a list is read more than
 *   it is tapped, and a 4x2 card then shows three rows. With a larger font a row is as tall as its
 *   lines ([WidgetWords.textRowDp]).
 * - The rows drawn grow to share the height evenly, up to 56 dp ([WidgetWords.rowHeight]), so
 *   they fill the card: three days of a forecast fill a 2x2 card, and so do three of five todos. Rows under a lead
 *   keep their height, as the mockup's Reminders card has them, or are a little lower where two fit only so
 *   ([leadRows]). Rows on a page keep theirs too.
 * - A narrow list (under 200 dp) leaves the second lines out, but in a tall card.
 * - A tall card ([listForm]) uses its height: longer titles, and second lines where every row still
 *   fits with them ([tallRows]). One cell wide, a row's texts are under each other ([NarrowRows]).
 * - Rows with a range have a bar between their words and their trailing text ([RangeBars]).
 * - A row's texts draw their tags (`fmt.tag`) as chips ([RowText]), and the titles of rows without
 *   a checkbox line up, whether a row has a mark in front or not ([rowLeadDp]).
 * - A large list has the card's name over its rows ([CardName]): "Groceries", with "+3 more" at
 *   the end of that line ([NamedRows]). The card's button is at the end of that line too
 *   ([NameLine]); a list without the line has no button. Elsewhere "+3 more" is the line under the rows.
 * - The lead: in a large box, the big value and its label over the rows, with "+3 more" at the end of
 *   the value's line where it fits beside it. A small or a wide box has room for the lead alone.
 * - With no rows (and no lead): the card's icon and its `empty` words, centered ([EmptyCard]).
 * - The card's badge ([shownBadge]): at the end of the name line in a large box, else at the end
 *   of the first line: the lead's value, or the first row's words, before its trailing text.
 * - Rows' pictures ([RowPictures]) in a large box only, in the icon's place.
 * - The Todos card's Undo ([LocalListUndo]): at the end of the name line, or in the bottom end
 *   corner of a list without one ([UndoCorner]).
 */
@Composable
internal fun RowsBody(spec: WidgetSpec.Rows, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val lead = spec.lead
    val look = LocalWidgetLook.current
    val badge = shownBadge(spec, box)
    val role = roleColor(spec.base)
    when {
        // An empty list on the widgets page: its icon and its words ([EmptyCard]). On a plugin's page, its
        // words under its name, as tall as they are ([pageListDp]).
        lead == null && spec.items.isEmpty() && !LocalOnPage.current ->
            EmptyCard(spec.empty ?: WidgetWords.NOTHING, spec.emptyDetail, spec.base.icon, box, role, badge)

        lead == null && spec.items.isEmpty() && box == WidgetSizes.Box.LARGE -> SplitWhole {
            Column(Modifier.fillMaxSize()) {
                // An empty large list says which list it is over its words ("All read"), as it does over its rows.
                NameLine(badge, role)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    QuietLine(spec.empty ?: WidgetWords.NOTHING, detail = spec.emptyDetail)
                }
            }
        }

        // A small or a wide list has no name line: the Todos card's Undo is in its corner ([UndoCorner]).
        lead == null && spec.items.isEmpty() -> UndoCorner(role) {
            QuietLine(spec.empty ?: WidgetWords.NOTHING, small = box == WidgetSizes.Box.SMALL, detail = spec.emptyDetail)
        }
        look.untitled() -> RowsLook(spec, box, onTap, look)
        lead == null && box == WidgetSizes.Box.LARGE -> if (LocalOnPage.current || nameShown()) {
            NamedRows(spec, onTap, badge, role)
        } else {
            // The name is hidden: the rows start at the top, and the Todos card's Undo is in the corner.
            UndoCorner(role) { NamelessRows(spec, onTap, badge, role) }
        }

        lead == null -> UndoCorner(role) { RowList(spec.items, onTap, roleColor(spec.base), badge = badge) }
        box != WidgetSizes.Box.LARGE -> {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = if (box == WidgetSizes.Box.SMALL) Alignment.Center else Alignment.CenterStart
            ) {
                LeadLine(lead, valueStyle(box), centered = box == WidgetSizes.Box.SMALL, badge, role)
            }
        }

        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val form = listForm(maxWidth, maxHeight, LocalOnPage.current)
            val plan = leadRows(spec, maxWidth, maxHeight, form)
            Column(Modifier.fillMaxSize()) {
                Box(if (plan != null) Modifier.height(plan.leadDp.dp) else Modifier) {
                    LeadLine(lead, MaterialTheme.typography.headlineMedium, centered = false, badge, role, form, plan?.more ?: 0)
                }
                if (spec.items.isNotEmpty()) {
                    Spacer(Modifier.height(LEAD_GAP_DP.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        RowList(
                            spec.items,
                            onTap,
                            roleColor(spec.base),
                            growDp = plan?.growDp ?: 0,
                            pictures = RowPictures.shape(spec.avatars),
                            moreDp = if (plan != null) 0 else MORE_DP,
                            least = plan?.least,
                            form = form,
                        )
                    }
                }
            }
        }
    }
}

/** The room under a list's lead, over its rows, in dp. */
private const val LEAD_GAP_DP = 8

/**
 * How a list's rows go under its lead where "+3 more" is at the end of the lead's line ([leadRows]): the lead is
 * [leadDp] tall, [more] rows are left out, and a row is [least] tall at least, or null for its usual least, and
 * grows to [growDp].
 */
private class LeadRows(val leadDp: Int, val more: Int, val least: Int?, val growDp: Int)

/**
 * The rows of [spec] under its lead in a large card [width] wide and [height] tall ([LeadRows]), as many as fit.
 * "+3 more" is at the end of the value's line, as it is at the end of a name line, so it takes no room of the
 * rows'. Where only one row of the usual height fits, the rows may be as low as with the name hidden
 * ([NAMELESS_ROW_DP]), so a second one shows. Null on a page, where every row shows, one cell wide, and where the
 * words don't fit beside the value: "+3 more" is under the rows there.
 */
@Composable
private fun leadRows(spec: WidgetSpec.Rows, width: Dp, height: Dp, form: ListForm?): LeadRows? {
    val lead = spec.lead ?: return null
    if (LocalOnPage.current || form == ListForm.NARROW || spec.items.isEmpty()) return null
    val type = MaterialTheme.typography
    val valueDp = titleWidthDp(lead.value, type.headlineMedium) + (lead.unit?.let { titleWidthDp(it, type.titleMedium) + 4f } ?: 0f)
    val badgeDp = shownBadge(spec, WidgetSizes.Box.LARGE)?.let { titleWidthDp(it, type.labelMediumEmphasized) + 16f + BADGE_GAP.value } ?: 0f
    if (valueDp + badgeDp + 8f + titleWidthDp("+${spec.items.size} more", type.labelMedium) > width.value) return null
    val leadDp = linesDp(type.headlineMedium) +
        (lead.label?.let { textDp(AnnotatedString(it), type.bodySmall, width.value.toInt(), maxLines = if (form == ListForm.TALL) 2 else 1) } ?: 0)
    val roomDp = height.value.toInt() - leadDp - LEAD_GAP_DP
    val usual = listRowDp(spec.items, listDetails(spec.items, width.value), page = false)
    val least = NAMELESS_ROW_DP.takeIf { spec.items.size > 1 && 2 * usual > roomDp }
    val shown = if (form == ListForm.TALL) {
        plainTallRows(spec.items, width, roomDp.toFloat(), moreDp = 0, pictures = true, least, usual).shown
    } else {
        WidgetWords.rowsShown(spec.items.size, roomDp, listRowDp(spec.items, listDetails(spec.items, width.value), page = false, least), 0)
    }
    return LeadRows(leadDp, spec.items.size - shown, least, usual)
}

/** How wide [text] is on one line in [style], in dp. */
@Composable
private fun titleWidthDp(text: String, style: TextStyle): Float =
    with(LocalDensity.current) { titleWidth(AnnotatedString(text), style).toDp().value }

/** The room under a large list's name line, over its rows, in dp ([NamedRows]). */
private const val NAME_GAP_DP = 8

/**
 * A large list with no lead, under its name line ([NameLine]), as Plain and Tonal draw it: the rows
 * fill the room under the line, as many as fit, and "+3 more" is at the end of the name line, so it
 * takes no room of the rows' own. On a plugin's page every row shows, under the line as tall as its
 * words ([pageNameDp]). One cell wide, the name has its line alone and "+3 more" is under the rows.
 */
@Composable
private fun NamedRows(spec: WidgetSpec.Rows, onTap: ((WidgetTap) -> Unit)?, badge: String?, role: Color) {
    val pictures = RowPictures.shape(spec.avatars)
    if (LocalOnPage.current) {
        Column(Modifier.fillMaxSize()) {
            NameLine(badge, role, Modifier.padding(bottom = NAME_GAP_DP.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { RowList(spec.items, onTap, role, pictures = pictures) }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The name line is as tall as a badge, or as the card's button: the rows have the rest, so the
        // count of rows left out is known before they are drawn.
        val form = plainRowsForm(spec.items, maxWidth, maxHeight)
        val width = maxWidth.value
        val height = maxHeight.value
        val nameDp = if (form == ListForm.NARROW) narrowNameDp(width, height) else nameLineDp()
        val roomDp = maxHeight.value.toInt() - nameDp - NAME_GAP_DP
        val shown = when (form) {
            ListForm.NARROW -> spec.items.size
            ListForm.TALL -> plainTallRows(spec.items, maxWidth, roomDp.toFloat(), moreDp = 0, pictures = true).shown
            null -> listShown(spec.items, maxWidth.value, roomDp, moreDp = 0)
        }
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(nameDp.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (form == ListForm.NARROW) NarrowName(badge, role, width, height)
                else NameLine(badge, role, more = spec.items.size - shown)
            }
            Spacer(Modifier.height(NAME_GAP_DP.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { RowList(spec.items, onTap, role, pictures = pictures, moreDp = 0, form = form) }
        }
    }
}

/**
 * Whether the card has a name line over its content: its name, unless it is hidden on its
 * settings page ([LocalHiddenParts], which leaves [LocalUntitled] null), or its button, which sits
 * in that line ([LocalCardButton]).
 */
@Composable
internal fun nameShown(): Boolean = LocalUntitled.current != null || LocalCardButton.current != null

/**
 * A list whose rows may be as low as this with the card's name hidden, in dp, where a tap row is
 * [TAP_ROW_DP]: the name's room goes to the rows, and a 2x2 Todos shows four (at 36 dp, with the
 * "+3 more" line under them, the fourth just missed). The rows share the room and touch, so a whole
 * row is still its tap.
 */
internal const val NAMELESS_ROW_DP = 34

/** From this width a list is wide, in dp: there "+3 more" ends its last row, not a line of its own. */
internal const val WIDE_LIST_DP = 200

/**
 * A large list with no lead and its name hidden ([nameShown]), as Plain and Tonal draw it: the rows
 * start at the top, as low as [NAMELESS_ROW_DP], so more of them show. "+3 more" is a small line
 * under them, at its end, in a narrow card, and ends the last row in a wide one ([WIDE_LIST_DP]).
 * The card's [badge] is on the first row.
 */
@Composable
private fun NamelessRows(spec: WidgetSpec.Rows, onTap: ((WidgetTap) -> Unit)?, badge: String?, role: Color) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth.value >= WIDE_LIST_DP
        RowList(
            spec.items,
            onTap,
            role,
            badge = badge,
            pictures = RowPictures.shape(spec.avatars),
            moreDp = if (wide) 0 else MORE_DP,
            least = NAMELESS_ROW_DP,
            moreEnds = wide,
            moreAtEnd = true,
            form = plainRowsForm(spec.items, maxWidth, maxHeight),
        )
    }
}

/** [rowsForm] for a Plain or Tonal list with no lead. */
@Composable
private fun plainRowsForm(items: List<WidgetSpec.Row>, width: Dp, height: Dp): ListForm? {
    val type = MaterialTheme.typography
    return rowsForm(items, width, height, type.bodyMedium, type.labelLarge, LocalUntitled.current, type.labelMedium)
}

/**
 * How many of [items] a list [widthDp] wide and [heightDp] tall draws on the widgets page
 * ([RowList]), with [moreDp] kept for a "+3 more" line under them (0 where it is elsewhere).
 */
@Composable
private fun listShown(items: List<WidgetSpec.Row>, widthDp: Float, heightDp: Int, moreDp: Int): Int {
    val rowDp = listRowDp(items, listDetails(items, widthDp), page = false)
    return WidgetWords.rowsShown(items.size, heightDp, rowDp, moreDp)
}

/**
 * How tall a large list's name line is on the widgets page, in dp ([NameLine]): as tall as a badge,
 * or as the card's 40 dp button.
 */
@Composable
internal fun nameLineDp(): Int =
    maxOf(linesDp(MaterialTheme.typography.labelMedium) + 2, if (LocalCardButton.current != null) 40 else 0)

/**
 * A list's lead: the value big, its unit small, and the label under them. The card's [badge], in
 * [role], is at the end of the value's line where it fits beside it ([BadgedLine]). In a tall card
 * ([form]) the label takes two lines, or in a narrow one three, and there the unit goes under a value
 * it doesn't fit beside ([BesideOrUnder]). With [more] rows left out under it, "+3 more" ends the value's line.
 */
@Composable
private fun LeadLine(
    lead: WidgetSpec.Lead,
    style: TextStyle,
    centered: Boolean,
    badge: String? = null,
    role: Color = Color.Unspecified,
    form: ListForm? = null,
    more: Int = 0,
) {
    val type = MaterialTheme.typography
    val muted = lookColors().muted
    val unit = lead.unit
    val value = @Composable {
        BadgedLine(badge, role) {
            if (form == ListForm.NARROW && unit != null) BesideOrUnder(
                first = { BigText(lead.value, style) },
                second = { Text(unit, style = type.titleMedium, color = muted, maxLines = 1, softWrap = false) }
            ) else Row {
                BigText(
                    lead.value, style, Modifier
                        .weight(1f, fill = false)
                        .alignByBaseline()
                )
                unit?.let {
                    Text(
                        it,
                        style = type.titleMedium,
                        color = muted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .alignByBaseline()
                    )
                }
            }
        }
    }
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        if (more > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { value() }
            MoreWords(more, muted)
        } else value()
        lead.label?.let {
            Text(
                it,
                style = type.bodySmall,
                color = muted,
                maxLines = when (form) {
                    ListForm.NARROW -> 3
                    ListForm.TALL -> 2
                    null -> 1
                },
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * The rows of a Plain or Tonal list in a tall card two cells wide ([ListForm.TALL], [rememberTallRows]),
 * [width] wide and [roomDp] tall, with [moreDp] kept for a "+3 more" line under them. A title has the
 * room [ListRow] leaves it. The details don't show where a range would lose its bar or its row's mark for them.
 */
@Composable
private fun plainTallRows(
    items: List<WidgetSpec.Row>,
    width: Dp,
    roomDp: Float,
    moreDp: Int,
    pictures: Boolean,
    least: Int? = null,
    growDp: Int = WidgetWords.ROW_MAX_DP,
): TallRows {
    val type = MaterialTheme.typography
    val mark = LocalDoneMark.current
    val picture = if (pictures && items.any { it.hasPicture }) RowPictures.LEAST_DP else null
    val lead = rowLeadDp(items, picture?.toFloat(), iconWidth(items, type.titleMedium).value, mark)
    val widths = remember(items, width, lead, mark, picture) {
        items.map { row ->
            width.value - if (checked(row, mark)) {
                CHECK_DP + if (picture != null && row.hasPicture) (picture + RowPictures.GAP_DP).toFloat() else if (row.icon != null) 28f else 0f
            } else lead
        }
    }
    val own = listRowLeastDp(items, details = false, page = false)
    return rememberTallRows(
        items,
        ListForm.TALL,
        widths,
        roomDp,
        moreDp.toFloat(),
        WidgetWords.textRowDp(least?.let { minOf(own, it) } ?: own, linesDp(type.bodyMedium)),
        growDp = growDp.toFloat(),
        style = type.bodyMedium,
        endStyle = type.labelLarge,
        detailsFit = listBars(items, width, true, picture?.dp)?.marks == listBars(items, width, false, picture?.dp)?.marks,
    )
}

/** Whether a list [widthDp] wide draws the second lines of [items] ([RowList]). */
private fun listDetails(items: List<WidgetSpec.Row>, widthDp: Float): Boolean =
    widthDp >= 200f && items.any { it.detail != null }

/**
 * The height of each of [items]' rows in a list, in dp, before rows that all fit share the room
 * ([RowList]): at least [listRowLeastDp], or their lines when those are taller.
 */
@Composable
private fun listRowDp(items: List<WidgetSpec.Row>, details: Boolean, page: Boolean, least: Int? = null): Int {
    val type = MaterialTheme.typography
    val lines = if (details) linesDp(type.bodyMedium, type.bodySmall) else linesDp(type.bodyMedium)
    val own = listRowLeastDp(items, details, page)
    return WidgetWords.textRowDp(least?.let { minOf(own, it) } ?: own, lines)
}

/**
 * The least height of a list's rows, in dp: [TAP_ROW_DP] with [details], a tap or a menu, and on a
 * plugin's [page] for every list, else [PLAIN_ROW_DP]. On a page every row is an item of its own
 * ([rowPress]) and the lists are seen one under the other, so rows of one kind share one height
 * whether or not a row takes a tap; on the widgets page a list without one keeps its lower rows,
 * so more of them fit the card. Pure.
 */
internal fun listRowLeastDp(items: List<WidgetSpec.Row>, details: Boolean, page: Boolean): Int = when {
    details || page || items.any { it.tap != null || it.menu.isNotEmpty() } -> TAP_ROW_DP
    else -> PLAIN_ROW_DP
}

/**
 * A list's rows, as many as fit the box, then "+3 more" ([RowsBody]); on a plugin's page
 * ([LocalOnPage]), every row, each as tall as its title's one or two lines ([pageRows]). The
 * rows drawn share the box's height (up to [growDp] each; with 0 they keep their own), less the
 * "+3 more" line, but not on a page. [role] is the card's color, for the bars of rows with a range.
 * The card's [badge] is on the first row ([ListRow]). With [pictures] (a large box's), rows with an
 * `image` have it at their start in that shape, and rows with an `app` its icon, as big as the rows'
 * height lets it be ([RowPictures.plainDp]). With [moreDp] 0, "+3 more" is elsewhere (the end of
 * the name line, [NamedRows], or of the lead's, [leadRows]) and the rows take all the room; with [moreEnds] too, it ends the last
 * row ([NamelessRows]). With [moreAtEnd] its line is at the list's end side. [least] lets rows be
 * lower than their own least height ([NAMELESS_ROW_DP]). In a tall card ([form]) the rows are the ones
 * [plainTallRows] picks, or in a narrow one [NarrowRows], which always has "+3 more" under them.
 *
 * The rows are in the one card, with no tile and no line between them.
 */
@Composable
private fun RowList(
    items: List<WidgetSpec.Row>,
    onTap: ((WidgetTap) -> Unit)?,
    role: Color,
    growDp: Int = WidgetWords.ROW_MAX_DP,
    badge: String? = null,
    pictures: Shape? = null,
    moreDp: Int = MORE_DP,
    least: Int? = null,
    moreEnds: Boolean = false,
    moreAtEnd: Boolean = false,
    form: ListForm? = null,
) {
    val all = LocalOnPage.current
    if (form == ListForm.NARROW) {
        val type = MaterialTheme.typography
        NarrowRows(
            items,
            onTap,
            role,
            type.bodyMedium,
            type.labelLarge,
            pictures ?: RowPictures.shape(false),
            lookColors(role = role).card,
            check = MaterialTheme.colorScheme.primary,
            growDp = growDp.toFloat(),
        )
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val plan = if (form == ListForm.TALL) {
            plainTallRows(items, maxWidth, maxHeight.value, moreDp, pictures != null, least, growDp)
        } else null
        val details = plan?.details ?: listDetails(items, maxWidth.value)
        val rowDp = listRowDp(items, details, all, least.takeUnless { all })
        val heightDp = maxHeight.value.toInt()
        val shown = plan?.shown ?: if (all) items.size else WidgetWords.rowsShown(items.size, heightDp, rowDp, moreDp)
        val more = items.size - shown
        val moreLine = plan?.moreLine ?: (moreDp > 0 && WidgetWords.showsMore(items.size, shown, heightDp, rowDp, moreDp))
        // The rows drawn share the height, so they fill the card. On a page the card is as tall as its
        // rows ([pageListDp]), so each keeps its own height.
        val rowHeight = if (!all) WidgetWords.rowHeight(
            items.size,
            shown,
            maxHeight.value,
            rowDp,
            moreDp = if (moreLine) moreDp else 0,
            maxDp = growDp,
        ).dp else rowDp.dp
        val rows = items.take(shown)
        val picture = pictures?.takeIf { rows.any { it.hasPicture } }
            ?.let { RowPictureAt(RowPictures.plainDp(rowHeight.value, maxWidth.value).dp, it) }
        val bars = listBars(rows, maxWidth, details, picture?.side)
        // The room in front of the titles, so they line up ([rowLeadDp]).
        val lead = rowLeadDp(rows, picture?.side?.value, iconWidth(rows, MaterialTheme.typography.titleMedium).value, LocalDoneMark.current).dp
        // On a page a title may take two lines, and its row grows with them ([pageRows]).
        val paged = if (all) pageRows(rows, maxWidth.value.toInt(), details, rowDp, picture?.side?.value?.toInt()) else null
        // Each row by its words, so rows that come, go or move slide to their places.
        val keys = rowKeys(rows.map { it.title })
        Column(Modifier.fillMaxSize()) {
            rows.forEachIndexed { i, row ->
                key(keys[i]) {
                    MovingRow() {
                        ListRow(
                            row,
                            paged?.get(i)?.heightDp?.dp ?: plan?.heights?.get(i)?.dp ?: rowHeight,
                            details,
                            onTap,
                            bars,
                            role,
                            badge.takeIf { i == 0 },
                            picture,
                            titleLines = paged?.get(i)?.lines ?: plan?.lines ?: 1,
                            titleStyle = plan?.titles?.getOrNull(i) ?: MaterialTheme.typography.bodyMedium,
                            detailLines = if (plan != null) detailLines(items) else 1,
                            lead = lead,
                            more = if (moreEnds && i == shown - 1) more else 0,
                        )
                    }
                }
            }
            if (moreLine) {
                // With [LocalListOpen], the line's whole width opens the list. Its touches reach 48 dp
                // (Compose's minimum), more than the line is tall.
                val open = LocalListOpen.current
                Text(
                    "+$more more",
                    style = MaterialTheme.typography.labelMedium,
                    color = lookColors().muted,
                    maxLines = 1,
                    textAlign = if (moreAtEnd) TextAlign.End else TextAlign.Start,
                    modifier = Modifier
                        .then(
                            if (open == null && !moreAtEnd) Modifier else Modifier
                                .fillMaxWidth()
                                .opensList()
                        )
                        .height(MORE_DP.dp)
                        .wrapContentHeight(),
                )
            }
        }
    }
}

/**
 * The height of a list's or an agenda's row that can be tapped, or that has two lines, in dp. With
 * a larger font such a row is as tall as its lines, when they are taller ([WidgetWords.textRowDp]).
 */
internal const val TAP_ROW_DP = 44

/** The height of a list's one-line row with no tap or menu on the widgets page, in dp ([listRowLeastDp]). */
internal const val PLAIN_ROW_DP = 32

/** The room between two rows of the Next look's list ([OwnDesigns]), in dp. A list's rows in one card touch. */
internal const val ROW_GAP_DP = 2

/**
 * The height of list card [spec] on a plugin's page, [widthDp] wide, in dp: as tall as what it draws
 * in the large layout ([RowsBody]), which [WidgetCard] gives it there at any height ([growsOnPage]),
 * whatever its size. Counted at the phone's font size, as [CardLayout] and [RowsBody] place it:
 * - the card's edges, 14 dp over and under its content;
 * - over the rows, the name line (as tall as a badge, or the card's 40 dp button) and 8 dp under it,
 *   or the lead's value and label and 8 dp under them. A card on a page is named by its own title
 *   alone ([LocalOnPage]): one with no title, badge or button has no name line;
 * - every row ([LocalOnPage]) at its own height ([rowsDp]); an empty list's words in their place, on
 *   up to three lines, and its `emptyDetail` under them on up to two, as [QuietLine] draws them;
 * - the foot line with the plugin's note or footer.
 */
@Composable
internal fun pageListDp(spec: WidgetSpec.Rows, widthDp: Int): Int {
    val items = spec.items
    val type = MaterialTheme.typography
    val base = spec.base
    val lead = spec.lead
    // The rows are as wide as the card less its 16 dp sides.
    val innerDp = widthDp - PAGE_SIDES_DP
    val nameDp = pageNameDp(base)
    val emptyDp = textDp(AnnotatedString(spec.empty ?: WidgetWords.NOTHING), type.bodyMedium, innerDp, maxLines = 3) +
        (spec.emptyDetail?.let { 2 + textDp(AnnotatedString(it), type.bodySmall, innerDp, maxLines = 2) } ?: 0)
    val details = listDetails(items, innerDp.toFloat())
    val rowDp = listRowDp(items, details, page = true)
    // The rows' pictures, as [RowList] sizes them at the rows' height.
    val pictureDp = if (items.any { it.hasPicture }) RowPictures.plainDp(rowDp.toFloat(), innerDp.toFloat()) else null
    val rows = rowsDp(pageRows(items, innerDp, details, rowDp, pictureDp).map { it.heightDp })
    val content = when {
        lead == null && items.isEmpty() -> nameDp + emptyDp
        lead == null -> (if (nameDp > 0) nameDp + 8 else 0) + rows
        else -> linesDp(type.headlineMedium) + (if (lead.label != null) linesDp(type.bodySmall) else 0) +
                (if (items.isEmpty()) 0 else 8 + rows)
    }
    return PAGE_EDGES_DP + content + pageFootDp(base) + PAGE_SPARE_DP
}

/** What a large card has over and under its content, in dp: 14 dp each ([CardLayout]). */
internal const val PAGE_EDGES_DP = CARD_EDGE_DP * 2

/** What a large card has at its sides, together, in dp: its content is as wide as the card less this ([CardLayout]). */
internal const val PAGE_SIDES_DP = CARD_SIDE_DP * 2

/**
 * How tall the name line over a large list or text is on a plugin's page, in dp ([NameLine]): as
 * tall as a badge, or as the card's 40 dp button. 0 for a card with no title, badge or button of its
 * own, which has no name line there ([LocalOnPage]).
 */
@Composable
internal fun pageNameDp(base: WidgetBase): Int {
    if (base.title == null && base.badge == null && base.button == null) return 0
    return maxOf(linesDp(MaterialTheme.typography.labelMedium) + 2, if (base.button != null) 40 else 0)
}

/** How tall a large card's foot line is with the plugin's note or footer, in dp, and 4 over it ([FootLine]); 0 without either. */
@Composable
internal fun pageFootDp(base: WidgetBase): Int =
    if (base.note != null || base.footer != null) 4 + linesDp(MaterialTheme.typography.labelMedium) else 0

/** How tall rows of the heights [rowDps] are in a list, in dp: they touch. Pure. */
internal fun rowsDp(rowDps: List<Int>): Int = rowDps.sum()

/**
 * The room in front of the titles of a Plain or Tonal list's [rows] that have no checkbox, in dp, so
 * that their titles line up ([ListRow]): the widest of their marks with the gap after it. A picture
 * is [pictureDp] (null where the list draws none) and [RowPictures.GAP_DP], an icon [iconDp]
 * ([iconWidth]) and 10, a dot ([dotted]) 8 and 10. A row without a mark keeps the same room, so a dot
 * on some rows indents no title. 0 when none of them has a mark. A row with a checkbox keeps its
 * own: its color is on the box, and the checkboxes line up. In the Todos card ([DoneMark.DOT]) a
 * row with `done` has no checkbox but a dot, so its title lines up with the others'. Pure.
 */
internal fun rowLeadDp(rows: List<WidgetSpec.Row>, pictureDp: Float?, iconDp: Float, mark: DoneMark = DoneMark.CHECK): Float =
    rows.filter { !checked(it, mark) }.maxOfOrNull { r ->
        when {
            pictureDp != null && r.hasPicture -> pictureDp + RowPictures.GAP_DP
            r.icon != null -> iconDp + 10f
            dotted(r, mark) -> DoneDots.LEAD_DP
            else -> 0f
        }
    } ?: 0f

/**
 * What a screen reader says for list card [spec] on a plugin's page, where each row is an item of
 * its own after it ([rowPress]): what [WidgetWords.description] says around the rows ([title], the
 * badge and the note, the lead, the footer), with how many rows there are in their place: "Front
 * page: 25 items". An empty list says its words, as on the widgets page. Pure.
 */
internal fun pageListWords(title: String?, spec: WidgetSpec.Rows): String {
    // A list has no time in its words: the moment and the zone are not read.
    if (spec.items.isEmpty()) return WidgetWords.description(title, spec, 0L, ZoneOffset.UTC)
    val count = if (spec.items.size == 1) "1 item" else "${spec.items.size} items"
    val lead = spec.lead?.let { listOfNotNull(WidgetWords.joined(it.value, it.unit), it.label).joinToString(", ") }
    // The count, after the lead, in the place of the words an empty list says.
    val counted = spec.copy(items = emptyList(), lead = null, empty = listOfNotNull(lead, count).joinToString(", "), emptyDetail = null)
    return WidgetWords.description(title, counted, 0L, ZoneOffset.UTC)
}

/** A row of a list on a plugin's page ([pageRows]): its title's [lines], one or two, and its height. */
@Immutable
internal data class PageRow(val lines: Int, val heightDp: Int)

/** The most lines a row's title takes on a plugin's page ([pageRows]). On the widgets page it takes one. */
internal const val PAGE_TITLE_LINES = 2

/** The room over and under a row's lines where its title takes two, in dp: what a 44 dp row with a second line has. */
private const val ROW_LINES_PAD_DP = 4

/** The room after a row's checkbox, in dp ([RowCheck]). */
private const val CHECK_GAP_DP = 8

/** What a row's checkbox takes at its start, with the room after it, in dp ([RowCheck]): the row has no tile, so the box is at its edge. */
private const val CHECK_DP = 18f + CHECK_GAP_DP

/**
 * The height of a row on a plugin's page, in dp: [rowDp], the list's own row height, where its title
 * takes one line; with [lines] more, as tall as the title ([titleDp]) and its second line ([detailDp],
 * 0 for none) with [ROW_LINES_PAD_DP] over and under them, when that is taller. Pure.
 */
internal fun pageRowDp(rowDp: Int, lines: Int, titleDp: Int, detailDp: Int): Int =
    if (lines <= 1) rowDp else maxOf(rowDp, titleDp + detailDp + 2 * ROW_LINES_PAD_DP)

/**
 * The lines and the height of each of [rows] on a plugin's page, in a list [widthDp] wide whose rows
 * are [rowDp] tall ([listRowDp]): [RowList] draws them so, and [pageListDp] counts them so.
 * - A title takes a second line where one is too short, and a third is cut with "…"
 *   ([PAGE_TITLE_LINES]). Its row is as tall as its lines ([pageRowDp]).
 * - A title has the room [ListRow] leaves it: the row less its checkbox, the room in
 *   front of the list's titles ([rowLeadDp]) or after its checkbox its picture ([pictureDp], where
 *   the list has pictures) or icon, and its trailing text, which gives the title up to half the row
 *   where both don't fit ([trailingShare]).
 * - A list with a range keeps its titles on one line: its bars share one column.
 * Measured at the phone's font size, with the styles the rows draw ([widgetText]).
 */
@Composable
private fun pageRows(rows: List<WidgetSpec.Row>, widthDp: Int, details: Boolean, rowDp: Int, pictureDp: Int?): List<PageRow> {
    val type = MaterialTheme.typography
    val titleStyle = type.bodyMedium
    val trailingStyle = type.labelLarge
    val detailDp = linesDp(type.bodySmall)
    val iconDp = iconWidth(rows, type.titleMedium).value
    val doneMark = LocalDoneMark.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(rows, widthDp, details, rowDp, pictureDp, titleStyle, trailingStyle, detailDp, iconDp, doneMark, measurer, density) {
        if (rows.any { it.range != null }) return@remember rows.map { PageRow(1, rowDp) }
        fun dpOf(px: Int): Float = with(density) { px.toDp().value }
        fun oneLine(text: AnnotatedString, style: TextStyle): Float =
            dpOf(measurer.measure(text, style, softWrap = false, maxLines = 1).size.width)
        val lead = rowLeadDp(rows, pictureDp?.toFloat(), iconDp, doneMark)
        rows.map { row ->
            val title = widgetText(row.title, tags = true)
            // A row without a checkbox has the list's room in front of its title; one with a checkbox, its own mark's.
            val mark = when {
                !checked(row, doneMark) -> lead
                pictureDp != null && row.hasPicture -> (pictureDp + RowPictures.GAP_DP).toFloat()
                row.icon != null -> iconDp + 10f
                else -> 0f
            }
            val room = widthDp - (if (checked(row, doneMark)) CHECK_DP else 0f) - mark
            // The trailing text with the 8 dp before it, as wide as it is where it fits ([trailingShare]).
            val trailing = row.trailing?.let { oneLine(widgetText(it, tags = true), trailingStyle) + 8f } ?: 0f
            val taken = if (trailing <= room) trailing else room - minOf(oneLine(title, titleStyle), room / 2f)
            val width = with(density) { (room - taken).dp.toPx() }.toInt().coerceAtLeast(0)
            val fit = measurer.measure(title, titleStyle, maxLines = PAGE_TITLE_LINES, constraints = Constraints(maxWidth = width))
            val lines = fit.lineCount.coerceIn(1, PAGE_TITLE_LINES)
            val titleDp = ceil(dpOf(fit.size.height)).toInt()
            PageRow(lines, pageRowDp(rowDp, lines, titleDp, if (details && row.detail != null) detailDp else 0))
        }
    }
}

/**
 * How tall [text] is in [style] in a column [widthDp] wide, on [maxLines] at most, in whole dp
 * rounded up: what a page counts for words that wrap ([pageListDp]).
 */
@Composable
internal fun textDp(text: AnnotatedString, style: TextStyle, widthDp: Int, maxLines: Int = Int.MAX_VALUE): Int {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, widthDp, maxLines, measurer, density) {
        val width = with(density) { widthDp.dp.roundToPx() }.coerceAtLeast(0)
        val px = measurer.measure(text, style, maxLines = maxLines, constraints = Constraints(maxWidth = width)).size.height
        with(density) { ceil(px.toDp().value).toInt() }
    }
}

/** A few dp to spare around a card on a page that is as tall as its content ([pageListDp]), for lines that round up to whole pixels. */
internal const val PAGE_SPARE_DP = 4

/**
 * The shape of row [index] of [count] in a segmented list: 16 dp corners at the list's two ends,
 * 4 dp between rows, as Settings groups its rows ([com.mtwabpin.kolahal.ui.theme.segShapes]) in less room.
 */
internal fun segmentShape(index: Int, count: Int): Shape {
    val outer = 16.dp
    val inner = 4.dp
    return RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        topEnd = if (index == 0) outer else inner,
        bottomStart = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner,
    )
}

/** A row's picture: [side] across, in [shape] ([RowPicture]). */
@Immutable
internal data class RowPictureAt(val side: Dp, val shape: Shape)

/** The tint of a segmented row ([segmentShape]): a little lighter than the card. */
@Composable
internal fun segmentColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)

/**
 * One row of a list, in the card with no tile of its own. Its color is on its icon, or else on a dot at
 * its start. The text at its end is dim: the color says what the row is, not what its number is.
 * A row with a tap takes the press before the card does, so it hands a long-press on to the card
 * ([LocalCardLongPress]).
 *
 * A row with `done` has a checkbox at its start, in the row's color.
 * - The box takes no tap of its own. A tap anywhere on the row is the row's tap, and the row is
 *   the checkbox for a screen reader.
 * - The box shows what the description says. Kolahal does not tick it on a tap: the script shows
 *   the new state.
 * - In the Todos card ([DoneMark.DOT]) it has a dot in the room in front of the titles, as a row's
 *   color has, and no box. A tap on the dot, the row's start, marks the todo done: its row is struck
 *   through and dimmed, then fades out ([struck]). A tap on its words opens the todo ([rowPress]).
 *
 * With [bars], the row has its range's bar before its trailing text ([RangeSlot]). Without
 * [RangeBars.marks], its icon or its color's dot gives way to the bar. Its words reach the card's
 * content edges, as the name line over them does. [role] is the card's color: the bar's, when the row has none of its own.
 *
 * With [badge] (the card's, on the first row of a list with no name line over it), the badge is at
 * the end of the row's words, before its trailing text, where the words leave it room ([BadgedLine]).
 *
 * With [picture], a row with an `image` has it in its icon's place, after its checkbox, and a row
 * with an `app` that app's icon ([RowPicture]): its icon or its color's dot is left out. It gives
 * way to the bar as an icon does.
 *
 * Its title takes up to [titleLines] lines, the last cut with "…": two on a plugin's page where one
 * is too short ([pageRows]), as many as fit in a tall card ([tallRows]), else one. It is in [titleStyle]. Its detail takes up to [detailLines].
 *
 * Without a checkbox, its picture, icon or dot sits at the start of [lead], the room the list keeps
 * in front of its titles ([rowLeadDp]), so its title lines up with its neighbors' whether it has a
 * mark or not. Where the marks give way to the bars, so does that room.
 *
 * Its texts draw their tags as chips ([RowText]).
 *
 * With [more], the rows left out of the list after it, it ends with "+3 more" ([MoreWords]).
 */
@Composable
private fun ListRow(
    row: WidgetSpec.Row,
    height: Dp,
    details: Boolean,
    onTap: ((WidgetTap) -> Unit)?,
    bars: RangeBars?,
    role: Color,
    badge: String? = null,
    picture: RowPictureAt? = null,
    titleLines: Int = 1,
    titleStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    detailLines: Int = 1,
    lead: Dp = 0.dp,
    more: Int = 0,
) {
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val done = row.done
    // A checkbox at the start, but in the Todos card, whose rows have a dot ([DoneMark.DOT]).
    val doneMark = LocalDoneMark.current
    val boxed = checked(row, doneMark)
    // A todo ticked in the Todos card: struck through and dimmed, until it fades out ([struck]).
    val struck = isStruck(done)
    val color = row.color?.let { colorOf(it) }
    val look = LocalWidgetLook.current
    // Tonal's quiet text is a little brighter, on its tinted card.
    val colors = lookColors(look, role)
    val muted = colors.muted
    val press = rowPress(row, onTap)
    val marks = bars?.marks ?: true
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .struck(done)
            .then(press),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val pictured = picture?.takeIf { row.hasPicture && marks }
        val icon = row.icon.takeIf { marks }
        if (boxed) RowCheck(
            done == true,
            color ?: scheme.primary,
            Modifier.padding(end = CHECK_GAP_DP.dp)
        )
        val mark: @Composable () -> Unit = {
            if (pictured != null) {
                RowPicture(
                    row,
                    pictured.side,
                    pictured.shape,
                    role,
                    Modifier.padding(end = RowPictures.GAP_DP.dp)
                )
            } else if (icon != null) {
                // Small and quiet, as in the mockup: the row's text says what it is, the icon only helps.
                WidgetIconText(
                    icon,
                    type.titleMedium,
                    color ?: muted,
                    size = 18.dp,
                    modifier = Modifier.padding(end = 10.dp)
                )
            } else if (dotted(row, doneMark) && marks) {
                // Its color's dot, or a todo's in the quiet text color.
                RowDot(color ?: muted, Modifier.padding(end = DoneDots.GAP_DP.dp))
            }
        }
        // The list's room in front of its titles, with the row's own mark at its start.
        if (!boxed && marks && lead > 0.dp) {
            Box(Modifier.width(lead), contentAlignment = Alignment.CenterStart) { mark() }
        } else {
            mark()
        }
        BadgedLine(badge, role, Modifier.weight(1f)) {
            Column(Modifier.weight(1f)) {
                RowText(
                    rowText(row.title),
                    titleStyle.struck(struck),
                    if (struck) muted else scheme.onSurface,
                    maxLines = titleLines
                )
                if (details) row.detail?.let {
                    RowText(rowText(it), type.bodySmall, muted, maxLines = detailLines)
                }
            }
        }
        if (bars != null) {
            // The row is on the card: the ring around a value's dot has the card's color.
            RangeSlot(
                row,
                bars,
                color ?: role,
                colors.card,
                type.labelLarge,
                muted
            )
        } else {
            row.trailing?.let {
                RowText(
                    rowText(it),
                    type.labelLarge,
                    muted,
                    Modifier
                        .trailingShare(titleWidth(rowText(row.title), titleStyle))
                        .padding(start = 8.dp)
                )
            }
        }
        // The last row of a wide list with its name hidden ends with "+3 more" ([NamelessRows]).
        if (more > 0) MoreWords(more, muted)
    }
}

/**
 * "+3 more" at the end of a list's last row, where a wide card with its name hidden says it
 * ([NamelessRows]): the [more] rows left out, small, in [muted], 8 dp after what is before it. With
 * [LocalListOpen] a tap on it opens the whole list ([opensList]).
 */
@Composable
internal fun MoreWords(more: Int, muted: Color, modifier: Modifier = Modifier) {
    Text(
        "+$more more",
        style = MaterialTheme.typography.labelMedium,
        color = muted,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .opensList()
            .padding(start = 8.dp)
    )
}

/**
 * A list row's [text], its title, detail or trailing text, as a card draws it, with its tags marked
 * for their chips ([cardText]): only a row's texts keep tags ([com.mtwabpin.kolahal.widgets.WidgetParser]).
 */
@Composable
internal fun rowText(text: String): AnnotatedString {
    val marked = cardText(text, tags = true)
    return remember(marked) { spacedChips(marked) }
}

/**
 * [text] with room around its tags' chips ([TAG_CHIP]), which are drawn a little wider than their
 * words ([RichText]). Pure.
 * - A chip after other words has an en space before it, in place of a plain space there: it
 *   doesn't touch the word before it, nor a chip before it ("2 h nix devops").
 * - A text that starts with a chip starts with a thin space: the chip's edge, not its words, lines
 *   up with the texts above and under it.
 */
internal fun spacedChips(text: AnnotatedString): AnnotatedString {
    val starts = text.getStringAnnotations(TAG_CHIP, 0, text.length).map { it.start }.distinct().sorted()
    if (starts.isEmpty()) return text
    return buildAnnotatedString {
        var at = 0
        for (s in starts) {
            if (s == 0) {
                append(CHIP_INSET)
                continue
            }
            val end = if (s - 1 >= at && text[s - 1] == ' ') s - 1 else s
            append(text.subSequence(at, end))
            append(CHIP_GAP)
            at = s
        }
        append(text.subSequence(at, text.length))
    }
}

/** The room before a tag's chip after other words: an en space. */
private const val CHIP_GAP = "\u2002"

/** The room before a tag's chip at a text's start: a thin space, about the chip's padding. */
private const val CHIP_INSET = "\u2009"

/**
 * A list row's [text] ([rowText]) in [style] and [color], on [maxLines], cut with "…" (or as
 * [overflow] says). Where it has tags (`fmt.tag`), each is on its chip, drawn behind its words as
 * the log draws it ([RichText]); else it is a plain [Text]. A screen reader hears the tag's words in
 * their place.
 */
@Composable
internal fun RowText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    if (text.getStringAnnotations(TAG_CHIP, 0, text.length).isEmpty()) {
        Text(text, modifier, color = color, style = style, maxLines = maxLines, softWrap = softWrap, overflow = overflow)
    } else {
        RichText(text, style.copy(color = color), modifier, maxLines = maxLines, softWrap = softWrap, overflow = overflow)
    }
}

/**
 * A row's trailing text, after its title. One that fits in the room the row leaves the two is as wide
 * as it is, as a forecast's "22–31°" on a narrow card. One that doesn't fit is cut anyway, so it is
 * cut further, to leave the title what it needs, up to half the room: it ends in "…" and the title
 * shows. [title] is how wide the title is on one line, in pixels ([titleWidth]).
 */
internal fun Modifier.trailingShare(title: Int): Modifier = layout { measurable, constraints ->
    val room = constraints.maxWidth
    val max = if (constraints.hasBoundedWidth && measurable.maxIntrinsicWidth(constraints.maxHeight) > room) {
        maxOf(constraints.minWidth, room - minOf(title, room / 2))
    } else {
        room
    }
    val placeable = measurable.measure(constraints.copy(maxWidth = max))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * The bars of a Plain or Tonal list's [rows], in rows [width] wide ([RangeBars]). The rows have no
 * tile, so their words reach the card's content edges, as the name line does.
 * - A checkbox takes 26 dp from a row's start, and stays. An icon takes 28 dp more, a color's
 *   dot 18 and a [picture] its side and 10: those give way to the bars.
 * - On a plugin's page ([LocalOnPage]) the icons never give way: a list with no room for both has
 *   no bars.
 */
@Composable
private fun listBars(
    rows: List<WidgetSpec.Row>,
    width: Dp,
    details: Boolean,
    picture: Dp? = null
): RangeBars? {
    if (rows.none { it.range != null }) return null
    val type = MaterialTheme.typography
    val icon = iconWidth(rows, type.titleMedium) + 10.dp
    // A row's second line sits under its title, in the same column: it must fit too.
    val titles = widestText(rows.map { it.title }, type.bodyMedium)
    val seconds =
        widestText(if (details) rows.mapNotNull { it.detail } else emptyList(), type.bodySmall)
    val words = maxOf(titles, seconds)
    val trailing = widestText(rows.mapNotNull { it.trailing }, type.labelLarge)
    val doneMark = LocalDoneMark.current
    fun mark(r: WidgetSpec.Row) = when {
        picture != null && r.hasPicture -> picture + RowPictures.GAP_DP.dp
        r.icon != null -> icon
        dotted(r, doneMark) -> DoneDots.LEAD_DP.dp
        else -> 0.dp
    }
    fun start(r: WidgetSpec.Row) = if (checked(r, doneMark)) CHECK_DP.dp else 0.dp
    val bare = rows.maxOf { start(it) }
    val bars = rangeBars(
        rows,
        room = width - bare,
        words = words,
        trailing = trailing,
        mark = rows.maxOf { start(it) + mark(it) } - bare)
    // On a plugin's page the rows keep their icons and pictures (an app's icon says which app a row is):
    // the bars give way to them there.
    return bars?.takeIf { it.marks || !LocalOnPage.current }
}

/**
 * How a list draws its rows' ranges ([WidgetSpec.Row.range]): one [scale] for the rows it shows
 * ([WidgetWords.rangeScale]), and one place for every bar, so the bars line up and compare.
 * - [bar] is the bars' length. Each row has it between its words and its trailing text.
 * - [trailing] is the width of the column the trailing texts share, at the row's end (0 for none).
 * - [marks] is false when the rows' icons give way to the bars ([WidgetWords.rangeFit]).
 */
@Immutable
internal data class RangeBars(
    val scale: Pair<Float, Float>,
    val bar: Dp,
    val trailing: Dp,
    val marks: Boolean
)

/**
 * The bars of the [rows] a list shows, or null when none of them has a range, or when the rows
 * leave no room for a bar ([WidgetWords.rangeFit]).
 * - [room] is a row's width for its icon, its words, its bar and its trailing text.
 * - [words] and [trailing] are the widest of the rows' words and trailing texts ([widestText]).
 * - [mark] is what a row's icon takes, with its gap: the icons give way first.
 */
internal fun rangeBars(
    rows: List<WidgetSpec.Row>,
    room: Dp,
    words: Dp,
    trailing: Dp,
    mark: Dp
): RangeBars? {
    val scale = WidgetWords.rangeScale(rows.map { it.range }) ?: return null
    val fit =
        WidgetWords.rangeFit(room.value, words.value, trailing.value, mark.value) ?: return null
    // A whole number of dp, rounded down: the words keep all of their room.
    return RangeBars(scale, floor(fit.barDp).dp, trailing, fit.marks)
}

/**
 * The width of the widest of [texts] in [style], each on one line with its styles and its tags, as
 * a row draws them ([widgetText], [rowText]), rounded up to a whole dp and one more: a text laid out
 * in it is never cut. 0 for no texts.
 */
@Composable
internal fun widestText(texts: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, measurer, density) {
        val px = texts.maxOfOrNull {
            measurer.measure(
                widgetText(it, tags = true),
                style,
                softWrap = false,
                maxLines = 1
            ).size.width
        }
        if (px == null) 0.dp else with(density) { ceil(px.toDp().value).dp } + 1.dp
    }
}

/**
 * The width of the widest icon of [rows], drawn as [WidgetIconText] draws it: 18 dp for an icon of
 * the list, and the text's own width for an emoji or a letter in [style]. 0 for rows without icons.
 */
@Composable
internal fun iconWidth(rows: List<WidgetSpec.Row>, style: TextStyle): Dp {
    val icons = rows.mapNotNull { it.icon }
    if (icons.isEmpty()) return 0.dp
    return maxOf(18.dp, widestText(icons.filter { !isDrawnIcon(it) }, style))
}

/**
 * A row's place for its range ([RangeBars]): its bar, or the room for one when the row has none, then
 * its trailing text in [style] and [muted], at the end of the column the rows share for those.
 * [color] is the bar's, and [under] the color beneath it, for the ring around a value's dot.
 */
@Composable
internal fun RangeSlot(
    row: WidgetSpec.Row,
    bars: RangeBars,
    color: Color,
    under: Color,
    style: TextStyle,
    muted: Color
) {
    val gap = WidgetWords.RANGE_GAP_DP.dp
    Box(
        Modifier
            .padding(start = gap)
            .width(bars.bar)
    ) {
        row.range?.let { RangeBar(it, bars.scale, color, under, Modifier.fillMaxWidth()) }
    }
    if (bars.trailing > 0.dp) {
        Box(
            Modifier
                .padding(start = gap)
                .width(bars.trailing),
            contentAlignment = Alignment.CenterEnd
        ) {
            row.trailing?.let {
                RowText(rowText(it), style, muted, softWrap = false, overflow = TextOverflow.Clip)
            }
        }
    }
}

/** A range bar's line ([RangeBar]): 4 dp, as the mockup draws it. */
private val RANGE_LINE = 4.dp

/** A range's value is a dot this wide, with a ring of [RANGE_RING] around it. */
private val RANGE_DOT = 8.dp
private val RANGE_RING = 2.dp

/**
 * One row's [range] on its list's [scale] ([WidgetWords.rangePlace]): a capsule from its low to its
 * high, on a track as long as the scale. Both are [RANGE_LINE] thick with round ends, in [color]
 * on a lighter tone of it.
 * - A value is a dot in [color], with a ring in [under] (the color beneath the bar), so it stays
 *   clear of the capsule, as a chart's last point does ([Plot]).
 * - A range of one number is as long as the line is thick, so it still shows.
 * - Right to left, the scale runs from the right.
 * - It stands still, and it is no item for a screen reader: the row's text says the numbers.
 */
@Composable
internal fun RangeBar(
    range: WidgetSpec.Range,
    scale: Pair<Float, Float>,
    color: Color,
    under: Color,
    modifier: Modifier = Modifier
) {
    val place = WidgetWords.rangePlace(range, scale)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(
        modifier
            .height(RANGE_DOT + RANGE_RING * 2)
            .testTag("range-bar")
    ) {
        val line = RANGE_LINE.toPx()
        val y = size.height / 2
        val round = CornerRadius(line / 2)
        fun x(f: Float) = size.width * (if (rtl) 1f - f else f)
        drawRoundRect(
            color.copy(alpha = 0.24f),
            Offset(0f, y - line / 2),
            Size(size.width, line),
            round
        )
        val a = minOf(x(place.start), x(place.end))
        val b = maxOf(x(place.start), x(place.end))
        val length = maxOf(b - a, line).coerceAtMost(size.width)
        val from = ((a + b - length) / 2).coerceIn(0f, size.width - length)
        drawRoundRect(color, Offset(from, y - line / 2), Size(length, line), round)
        place.value?.let { v ->
            val dot = Offset(x(v), y)
            drawCircle(under, radius = RANGE_DOT.toPx() / 2 + RANGE_RING.toPx(), center = dot)
            drawCircle(color, radius = RANGE_DOT.toPx() / 2, center = dot)
        }
    }
}

/**
 * The press of a list's [row] with a tap or a menu ([partPress]): its own tap, and a long-press
 * that opens its menu, or else is the card's, handed on ([LocalCardLongPress]). A row with `done`
 * is a checkbox for a screen reader, with its state; in the Todos card ([DoneMark.DOT]) it is a
 * button, its tap's label says what it does ("open todo"), and a ticked one says "done". A row
 * whose range has no trailing text beside it says the range in words ([WidgetWords.rowRange]). No
 * press for a row with neither, or where nothing takes taps. On a plugin's page ([LocalOnPage]) such
 * a row is still an item of its own for a screen reader, with its state, not part of the card's one
 * item: a page shows every row.
 *
 * A row with a [WidgetSpec.Row.markTap] (the Todos card's) has two taps, in every look: a tap within
 * [MARK_REACH_DP] of its start, where its dot is, is the mark's (it ticks the todo), and a tap anywhere
 * else is the row's (it opens the todo), as on the Todo page ([com.mtwabpin.kolahal.ui.StartPress]).
 * A screen reader has the mark's as an action on the row, and the row's as its click. With [mark]
 * false (a look that draws no dot: the small Bold card) every tap is the row's, and the action stays.
 * This is the one place the dot's tap is made, so every look gets it.
 */
@Composable
internal fun rowPress(row: WidgetSpec.Row, onTap: ((WidgetTap) -> Unit)?, mark: Boolean = true): Modifier {
    val tap = row.tap
    val done = row.done
    val boxed = checked(row, LocalDoneMark.current)
    val range = WidgetWords.rowRange(row)
    // The menu's title and detail are the row's words, without their styles.
    val menu = if (row.menu.isEmpty()) null else CardMenu(
        cardText(row.title).text,
        row.detail?.let { cardText(it).text },
        row.menu,
    )
    // Said after the row's words: with a range, the range and a checkbox's state; a todo ticked in the
    // Todos card, "done". A checkbox without a range says its state as a checkbox does.
    val words = when {
        range != null -> listOfNotNull(range, WidgetWords.doneWord(done)).joinToString(", ")
        !boxed && done == true -> WidgetWords.doneWord(true)
        else -> null
    }
    val states: SemanticsPropertyReceiver.() -> Unit = {
        if (boxed && done != null) toggleableState = ToggleableState(done)
        if (words != null) stateDescription = words
    }
    val markTap = row.markTap
    if (markTap != null && tap != null && onTap != null) {
        // Where the press went down: on the mark or not ([StartPress]).
        val press = rememberStartPress()
        val split: (WidgetTap) -> Unit = { t ->
            val onMark = press.take() && mark && t == tap
            onTap(if (onMark) markTap else t)
        }
        return Modifier
            .startPress(press, MARK_REACH_DP.dp)
            .partPress(tap, menu, split, role = Role.Button)
            .semantics {
                states()
                customActions = listOf(CustomAccessibilityAction(markTap.label ?: "") {
                    onTap(markTap)
                    true
                })
            }
    }
    return if ((tap != null || menu != null) && onTap != null) {
        Modifier
            .partPress(tap, menu, onTap, role = if (boxed) Role.Checkbox else Role.Button)
            .then(if (!boxed && words == null) Modifier else Modifier.semantics(properties = states))
    } else if (LocalOnPage.current) {
        Modifier.semantics(mergeDescendants = true, properties = states)
    } else {
        Modifier
    }
}

/** How far from a row's start a tap is its mark's ([WidgetSpec.Row.markTap]), in dp: Material's least touch target. */
internal const val MARK_REACH_DP = 48

/**
 * A row's checkbox, as the mockup draws it: a rounded square, 18 dp. Open: an outline in the
 * quiet text color. Done: filled with [color], with a check. The row says its state to a screen reader.
 */
@Composable
internal fun RowCheck(done: Boolean, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .size(18.dp)
            .clip(shape)
            .then(
                if (done) Modifier.background(color) else Modifier.border(
                    2.dp,
                    lookColors().muted,
                    shape
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Icon(
            painterResource(R.drawable.wi_check),
            contentDescription = null,
            tint = scheme.surfaceContainerHigh,
            modifier = Modifier.size(14.dp)
        )
    }
}

/** How wide [text] is on one line in [style], in pixels: what a row's title needs beside its trailing text ([trailingShare]). */
@Composable
internal fun titleWidth(text: AnnotatedString, style: TextStyle): Int {
    val measurer = rememberTextMeasurer()
    return remember(measurer, text, style) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width }
}
