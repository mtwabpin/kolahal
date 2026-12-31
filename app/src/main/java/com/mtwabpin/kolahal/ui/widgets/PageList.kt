// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.ui.ROW
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap

/*
 * A `list` card on a plugin's page, drawn as the app's own lists are: its title is a heading over a group of
 * segments, one for each row ([SegmentedListItem], [segShapes]). Each row is an item of the page's lazy list, so
 * a page of long lists makes only the rows in view. On the widgets page a list is one card ([RowsBody]).
 */

/** What a list's row does and shows on a page, worked out without drawing. Pure, so it can be unit tested. */
internal object PageListRows {
    /** The largest share of a row its trailing text takes beside the words; a longer one goes under them. */
    const val TRAILING_SHARE = 0.4f

    /** What a tap on [row] does: its own, else the card's ([cardTap]). */
    fun tap(row: WidgetSpec.Row, cardTap: WidgetTap?): WidgetTap? = row.tap ?: cardTap

    /**
     * Whether [row] ends with an arrow: only where a tap opens a page (`page = "plugin"`). One that runs the plugin in
     * place, opens a link or asks with a form has none, as a row of the app's own lists.
     */
    fun opensPage(row: WidgetSpec.Row, cardTap: WidgetTap?): Boolean = opensPage(tap(row, cardTap))

    /** Whether [tap] opens a page: a row's, or a contents card's item's ([pageContents]). */
    fun opensPage(tap: WidgetTap?): Boolean = tap != null && tap.toPage && tap.form == null

    /** Whether the trailing texts, the widest of them [trailingDp], go under the words in rows with [roomDp] for both. */
    fun trailingUnder(trailingDp: Float, roomDp: Float, largeText: Boolean): Boolean =
        trailingDp > 0f && (largeText || trailingDp > roomDp * TRAILING_SHARE)
}

/**
 * How a list draws its rows on a page, the same for all of them, so their words and values line up.
 * - [keys]: each row's, by its words, so rows that come, go or move are seen to.
 * - [mark]: the room its rows' pictures, icons or dots take, 0 for none; [leading] with the checkbox too.
 * - [under]: the trailing texts are under the words ([PageListRows.trailingUnder]).
 * - [scale]: the range all bars share, null without bars; [bars]: their place beside the words, null where they go
 *   under them.
 * - [arrow]: some row ends with an arrow. [picture]: the shape of the rows' pictures.
 */
@Immutable
internal class PageListPlan(
    val keys: List<Pair<String, Int>>,
    val mark: Dp,
    val leading: Dp,
    val under: Boolean,
    val scale: Pair<Float, Float>?,
    val bars: RangeBars?,
    val arrow: Boolean,
    val picture: Shape,
)

/** The [PageListPlan] of [spec] on a page whose cards are [widthDp] wide. */
@Composable
internal fun rememberPageList(spec: WidgetSpec.Rows, widthDp: Int): PageListPlan {
    val type = MaterialTheme.typography
    val rows = spec.items
    val icon = iconWidth(rows, type.titleMedium)
    val trailing = widestText(rows.mapNotNull { it.trailing }, type.labelLarge)
    val hasRange = rows.any { it.range != null }
    val words = if (!hasRange) 0.dp else maxOf(
        widestText(rows.map { it.title }, type.bodyLarge),
        widestText(rows.mapNotNull { it.detail }, type.bodyMedium),
    )
    val large = largeText()
    return remember(spec, widthDp, icon, trailing, words, large) {
        val mark = rows.maxOfOrNull {
            when {
                it.hasPicture -> PICTURE
                it.icon != null -> maxOf(ICON, icon)
                it.color != null && it.done == null -> DoneDots.DOT_DP.dp
                else -> 0.dp
            }
        } ?: 0.dp
        val check = if (rows.any { it.done != null }) CHECK else 0.dp
        val leading = check + mark + if (check > 0.dp && mark > 0.dp) MARK_GAP else 0.dp
        val arrow = rows.any { PageListRows.opensPage(it, spec.cardTap) }
        val room = widthDp.dp - ROW_SIDE * 2 - (if (leading > 0.dp) leading + SLOT_GAP else 0.dp) - (if (arrow) ARROW + ARROW_GAP else 0.dp)
        val under = PageListRows.trailingUnder(trailing.value, room.value, large)
        PageListPlan(
            keys = rowKeys(rows.map { it.title }),
            mark = mark,
            leading = leading,
            under = under,
            scale = WidgetWords.rangeScale(rows.map { it.range }),
            bars = if (!hasRange || large) null else rangeBars(rows, room - SLOT_GAP, words, if (under) 0.dp else trailing, mark = 0.dp),
            arrow = arrow,
            picture = RowPictures.shape(spec.avatars),
        )
    }
}

/**
 * The list card [spec], the page's card [index], as items of its lazy list: the heading (its title, badge and button), its
 * lead, a segment for each row, and its note and footer under them. An empty list is one segment with its words.
 * - [title] names its menu: its own title, else the page's.
 * - A row with no tap of its own takes the card's, and one with no menu the card's menu on a long-press.
 * - The first item has the card's test tag ([pageCardTag]), and each row [pageRowTag].
 */
internal fun LazyListScope.pageList(
    index: Int,
    spec: WidgetSpec.Rows,
    plan: PageListPlan,
    title: String,
    menus: CardMenus,
    onTap: (WidgetTap) -> Unit,
) {
    val base = spec.base
    val own = PageCardPress(spec.cardTap, cardMenu(title, base), menus, onTap)
    val headed = base.title != null || base.badge != null || base.button != null
    val before = if (index == 0) 0.dp else WidgetLayout.GAP_DP.dp
    if (headed) animatedItem("$index:heading") {
        PageListHeading(spec, own, onTap, Modifier.padding(top = if (index == 0) 0.dp else HEADING_TOP).testTag(pageCardTag(index)))
    }
    val lead = spec.lead
    val count = (if (lead != null) 1 else 0) + if (lead == null && spec.items.isEmpty()) 1 else spec.items.size
    // The room over segment [i], and its tag: the card's where it is the card's first item.
    fun place(i: Int, tag: String): Modifier = Modifier
        .padding(top = if (i > 0) ListItemDefaults.SegmentedGap else if (headed) 0.dp else before)
        .testTag(if (i == 0 && !headed) pageCardTag(index) else tag)
    if (lead != null) animatedItem("$index:lead") {
        PageSegment(0, count, own, place(0, pageWordsTag(index))) {
            LeadLine(lead, MaterialTheme.typography.headlineMedium, centered = false, form = ListForm.TALL)
        }
    } else if (spec.items.isEmpty()) animatedItem("$index:empty") {
        PageSegment(0, count, own, place(0, pageWordsTag(index)), supporting = spec.emptyDetail?.let { { Text(it) } }) {
            Text(spec.empty ?: WidgetWords.NOTHING, color = rowWords().grey)
        }
    }
    val first = count - spec.items.size
    items(
        spec.items.size,
        key = { plan.keys[it].let { (words, nth) -> "$index:row:$nth:$words" } },
        contentType = { ROW },
    ) { i ->
        Column(Modifier.animateItem()) {
            PageListRow(spec.items[i], first + i, count, plan, roleColor(base), own, place(first + i, pageRowTag(index, i)))
        }
    }
    if (base.note != null || base.footer != null) animatedItem("$index:foot") { PageListFoot(base, Modifier.testTag(pageFootTag(index))) }
}

/**
 * What a screen reader says for a list's heading: its [title], its badge, and how many rows follow, "Front page: 25 items". Its
 * lead, note and footer are items of their own, and so are an empty list's words. Pure.
 */
internal fun pageListWords(title: String?, spec: WidgetSpec.Rows): String {
    val name = listOfNotNull(title, spec.base.badge).joinToString(", ") { StyledText.plain(it) }
    val count = spec.items.size
    if (count == 0) return name
    return listOfNotNull(name.ifEmpty { null }, if (count == 1) "1 item" else "$count items").joinToString(": ")
}

/** The test tag of row [row] of a plugin page's card [card], both from 0 ([pageCardTag]). */
internal fun pageRowTag(card: Int, row: Int) = "${pageCardTag(card)}-row-$row"

/** The test tags of a list's lead or an empty list's words under a heading, and of its note and footer. */
internal fun pageWordsTag(card: Int) = "${pageCardTag(card)}-words"
internal fun pageFootTag(card: Int) = "${pageCardTag(card)}-foot"

/** What the card itself does on a press: its [tap], and its [menu] on a long-press. */
@Immutable
private class PageCardPress(val tap: WidgetTap?, val menu: CardMenu?, val menus: CardMenus, val onTap: (WidgetTap) -> Unit)

/**
 * The line over a list: its title as a group's heading ([com.mtwabpin.kolahal.ui.GroupHeader]), its badge, and its button
 * at the end. A screen reader hears it as a heading that says how many rows follow ([pageListWords]). The card's own tap and
 * menu are on it too, as every row may have its own.
 */
@Composable
private fun PageListHeading(spec: WidgetSpec.Rows, own: PageCardPress, onTap: (WidgetTap) -> Unit, modifier: Modifier) {
    val base = spec.base
    val words = remember(spec) { pageListWords(base.title, spec) }
    val button = remember(base.button, onTap) { base.button?.let { CardButtonSlot(it, onTap) } }
    Row(modifier.fillMaxWidth().padding(bottom = HEADING_BOTTOM), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {
                    contentDescription = words
                    if (base.title != null) heading()
                }
                .then(if (own.tap != null || own.menu != null) Modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium) else Modifier)
                .then(cardPress(own))
                .padding(start = ROW_SIDE, end = if (button == null) ROW_SIDE else 8.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            base.title?.let {
                Text(
                    cardText(it),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            base.badge?.let { CardBadge(it, roleColor(base)) }
        }
        if (button != null) CardButton(button)
    }
}

/** The card's own tap and menu, on the heading. */
@Composable
private fun cardPress(own: PageCardPress): Modifier {
    val hold = own.menu?.let { menu -> { own.menus.open(menu) } }
    val press = when {
        own.tap != null -> Modifier.combinedClickable(
            onClickLabel = own.tap.label,
            role = Role.Button,
            onLongClickLabel = if (hold != null) WidgetMenus.OPEN_LABEL else null,
            onLongClick = hold,
            onClick = { own.onTap(own.tap) },
        )
        hold != null -> Modifier.heldOnly(WidgetMenus.OPEN_LABEL, hold)
        else -> Modifier
    }
    return if (own.menu == null) press else press.menuActions(own.menu, own.menus)
}

/** A long-press on what has no tap of its own: [hold], which a screen reader calls [label]. */
@Composable
internal fun Modifier.heldOnly(label: String, hold: () -> Unit): Modifier {
    val haptics = currentHaptics()
    return this
        .semantics(mergeDescendants = true) { onLongClick(label = label) { hold(); true } }
        .pointerInput(hold) {
            detectTapGestures(onLongPress = {
                haptics.play(Haptic.PRESS)
                hold()
            })
        }
}

/**
 * Segment [index] of [count] in a list's group. A tap is [tap]'s, or the card's ([own]), and a long-press opens [menu],
 * or the card's. With a menu and no tap at all, a tap opens the menu. With neither, it takes no press and is still one item
 * for a screen reader.
 */
@Composable
private fun PageSegment(
    index: Int,
    count: Int,
    own: PageCardPress,
    modifier: Modifier = Modifier,
    tap: WidgetTap? = own.tap,
    menu: CardMenu? = null,
    role: Role = Role.Button,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val menus = own.menus
    val held = menu ?: own.menu
    val hold = held?.let { { menus.open(it) } }
    val click = if (tap != null) ({ own.onTap(tap) }) else menu?.let { { menus.open(it) } }
    val clickLabel = if (tap != null) tap.label else WidgetMenus.OPEN_LABEL
    val actions = modifier.fillMaxWidth().then(if (held != null) Modifier.menuActions(held, menus) else Modifier)
    val shapes = segShapes(index, count)
    if (click == null) SegmentedListItem(
        shapes = shapes,
        modifier = if (hold != null) actions.heldOnly(WidgetMenus.OPEN_LABEL, hold) else actions,
        colors = segColors(),
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = supporting,
        content = content,
    ) else SegmentedListItem(
        onClick = click,
        onLongClick = hold,
        onLongClickLabel = if (hold != null) WidgetMenus.OPEN_LABEL else null,
        shapes = shapes,
        modifier = actions.semantics {
            this.role = role
            if (clickLabel != null) onClick(clickLabel) { click(); true }
        },
        colors = segColors(),
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = supporting,
        content = content,
    )
}

/**
 * A list's [row] as segment [index] of [count]: its checkbox and its picture, icon or color's dot, its title and detail, whole,
 * its value, and an arrow where a tap opens a page ([PageListRows.opensPage]). With large text the value and the bar go under the words.
 */
@Composable
private fun PageListRow(
    row: WidgetSpec.Row, index: Int, count: Int, plan: PageListPlan, role: Color, own: PageCardPress, modifier: Modifier,
) {
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val muted = rowWords().grey
    val color = row.color?.let { colorOf(it) }
    val arrow = PageListRows.opensPage(row, own.tap)
    val value = row.trailing.takeIf { !plan.under }
    val barUnder = row.range?.takeIf { plan.bars == null }
    val valueUnder = row.trailing.takeIf { plan.under }
    PageSegment(
        index, count, own, modifier.semantics(properties = rowStates(row, boxed = row.done != null)),
        tap = PageListRows.tap(row, own.tap),
        menu = rowMenu(row),
        role = if (row.done != null) Role.Checkbox else Role.Button,
        leading = if (plan.leading <= 0.dp) null else ({ Box(Modifier.onFirstLine()) { PageRowMark(row, plan, color, role) } }),
        trailing = if (value == null && !arrow && plan.bars == null) null else ({
            Row(Modifier.onFirstLine(), verticalAlignment = Alignment.CenterVertically) {
                if (plan.bars != null) RangeSlot(row, plan.bars, color ?: role, scheme.surfaceContainerHigh, type.labelLarge, muted)
                else if (value != null) RowText(rowText(value), type.labelLarge, muted)
                if (arrow) Icon(
                    painterResource(R.drawable.ic_chevron_right), null,
                    Modifier.padding(start = ARROW_GAP).size(ARROW).testTag(ROW_ARROW_TAG),
                    tint = muted,
                )
                // The bars stay in one column where only some rows have an arrow.
                else if (plan.arrow && plan.bars != null) Spacer(Modifier.width(ARROW + ARROW_GAP))
            }
        }),
        supporting = if (row.detail == null && barUnder == null && valueUnder == null) null else ({
            Column {
                row.detail?.let { RowText(rowText(it), type.bodyMedium, muted, maxLines = Int.MAX_VALUE) }
                if (barUnder != null && plan.scale != null) {
                    RangeBar(barUnder, plan.scale, color ?: role, scheme.surfaceContainerHigh, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                }
                valueUnder?.let { RowText(rowText(it), type.labelLarge, muted, maxLines = Int.MAX_VALUE) }
            }
        }),
    ) { RowText(rowText(row.title), type.bodyLarge, scheme.onSurface, maxLines = Int.MAX_VALUE) }
}

/** What a row has before its words, in the room every row of its list keeps for it, so the titles line up. */
@Composable
private fun PageRowMark(row: WidgetSpec.Row, plan: PageListPlan, color: Color?, role: Color) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.width(plan.leading), verticalAlignment = Alignment.CenterVertically) {
        row.done?.let {
            Box(Modifier.width(CHECK), contentAlignment = Alignment.CenterStart) { RowCheck(it, color ?: MaterialTheme.colorScheme.primary) }
            if (plan.mark > 0.dp) Spacer(Modifier.width(MARK_GAP))
        }
        Box(Modifier.width(plan.mark), contentAlignment = Alignment.Center) {
            val icon = row.icon
            when {
                row.hasPicture -> RowPicture(row, PICTURE, plan.picture, role)
                icon != null -> WidgetIconText(icon, MaterialTheme.typography.titleMedium, color ?: muted, size = ICON)
                color != null && row.done == null -> RowDot(color)
            }
        }
    }
}

/** What a list says under its rows: its note in the card's color, then its footer, as a page's hint. */
@Composable
private fun PageListFoot(base: WidgetBase, modifier: Modifier) {
    val type = MaterialTheme.typography
    Column(modifier.padding(start = ROW_SIDE, end = ROW_SIDE, top = 8.dp)) {
        base.note?.let { Text(it, style = type.labelMedium, color = roleColor(base)) }
        base.footer?.let {
            Text(it, style = type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag(SCRIPT_FOOTER_TAG))
        }
    }
}

/** The test tag of the arrow at the end of a row that opens a page. */
internal const val ROW_ARROW_TAG = "page-row-arrow"

/** A segment's room at its sides, and between its parts: Material's own for a list's item. */
private val ROW_SIDE = 16.dp
private val SLOT_GAP = 16.dp

/** What a row has before its words: a checkbox, an icon, a picture, and the room between the first and the others. */
private val CHECK = 18.dp
private val ICON = 24.dp
private val PICTURE = RowPictures.MOST_DP.dp
private val MARK_GAP = 12.dp

private val ARROW = 24.dp
private val ARROW_GAP = 4.dp

/** The room over a list's heading after another card, and under it. */
private val HEADING_TOP = 8.dp
private val HEADING_BOTTOM = 8.dp
