// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.ROW
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.turned
import com.mtwabpin.kolahal.widgets.ContentsWords
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap

/*
 * A `contents` card on a plugin's page: each section is a card of its own, with a header that folds and unfolds its
 * items. The header and each item are items of the page's lazy list, as a list's rows are ([pageList]), so a page of 600
 * items makes only the rows in view. The rows of a card touch, and each draws its part of the card's ground.
 */

/**
 * Which sections of a contents card are open, by their keys ([ContentsPlan.Section.key]). A section the user folded or
 * unfolded stays so when a run gives the page again. One nobody touched opens when a run says so, and none folds by itself.
 */
@Stable
internal class ContentsFolds(kept: Map<String, Boolean> = emptyMap()) {
    private val open = mutableStateMapOf<String, Boolean>().apply { putAll(kept) }

    /** Whether the section [key] is open; [start]: it starts open ([ContentsWords.startOpen]). */
    fun isOpen(key: String, start: Boolean): Boolean = open[key] ?: start

    fun set(key: String, isOpen: Boolean) {
        open[key] = isOpen
    }

    /** Keeps the sections that show open now open, also when a later run says another one is where the user is. */
    fun settle(sections: List<ContentsPlan.Section>) {
        for (s in sections) if (s.start && s.key !in open) open[s.key] = true
    }

    companion object {
        val Saver = listSaver<ContentsFolds, Any>(
            save = { folds -> folds.open.flatMap { (key, isOpen) -> listOf(key, isOpen) } },
            restore = { all -> ContentsFolds(all.chunked(2).associate { (key, isOpen) -> (key as String) to (isOpen as Boolean) }) },
        )
    }
}

/**
 * What the drawing of a contents card needs besides its description, worked out once for each one: the [sections], each
 * with a key made of its title and one for each of its items ([rowKeys]), and [rings]: some item says how much is done.
 */
@Immutable
internal class ContentsPlan(val sections: List<Section>, val rings: Boolean) {
    class Section(val key: String, val items: List<String>, val start: Boolean)

    companion object {
        fun of(spec: WidgetSpec.Contents): ContentsPlan {
            val start = ContentsWords.startOpen(spec)
            val keys = rowKeys(spec.sections.map { it.title })
            return ContentsPlan(
                sections = spec.sections.mapIndexed { s, section ->
                    Section(
                        key = keys[s].let { (title, nth) -> "$nth:$title" },
                        items = rowKeys(section.items.map { it.title }).map { (title, nth) -> "$nth:$title" },
                        start = s in start,
                    )
                },
                rings = ContentsWords.hasDone(spec),
            )
        }
    }
}

/** A contents card as the page's list draws it: its [plan], and which of its sections are [open] now. */
@Immutable
internal class PageContents(val plan: ContentsPlan, val folds: ContentsFolds, val open: List<Boolean>)

/** The [PageContents] of [spec]. Its folds last as long as the page ([LocalPageKey]), also while another page is over it. */
@Composable
internal fun rememberPageContents(spec: WidgetSpec.Contents): PageContents {
    val page = LocalPageKey.current
    val plan = remember(spec) { ContentsPlan.of(spec) }
    val folds = rememberSaveable(page, saver = ContentsFolds.Saver) { ContentsFolds() }
    SideEffect { folds.settle(plan.sections) }
    return PageContents(plan, folds, plan.sections.map { folds.isOpen(it.key, it.start) })
}

/**
 * The contents card [spec], the page's card [index], as items of its lazy list: each section's header, and the items of
 * the sections that are open. The first header has the card's test tag ([pageCardTag]); each header has
 * [pageSectionTag], and each item [pageSectionRowTag].
 */
internal fun LazyListScope.pageContents(index: Int, spec: WidgetSpec.Contents, contents: PageContents, onTap: (WidgetTap) -> Unit) {
    val plan = contents.plan
    spec.sections.forEachIndexed { s, section ->
        val keys = plan.sections[s]
        val open = contents.open[s]
        animatedItem("$index:section:${keys.key}", contentType = SECTION) {
            Box(
                Modifier
                    .padding(top = if (index == 0 && s == 0) 0.dp else WidgetLayout.GAP_DP.dp)
                    .then(if (s == 0) Modifier.testTag(pageCardTag(index)) else Modifier)
            ) {
                SectionHeader(section, plan.rings, open, Modifier.testTag(pageSectionTag(index, s))) { contents.folds.set(keys.key, !open) }
            }
        }
        if (open) items(section.items.size, key = { "$index:item:${keys.key}\n${keys.items[it]}" }, contentType = { ROW }) { i ->
            Column(Modifier.animateItem()) {
                SectionRow(section.items[i], plan.rings, last = i == section.items.lastIndex, onTap, Modifier.testTag(pageSectionRowTag(index, s, i)))
            }
        }
    }
}

/** The test tag of the header of section [section] of a plugin page's card [card], both from 0, and that of its item [row]. */
internal fun pageSectionTag(card: Int, section: Int) = "${pageCardTag(card)}-section-$section"
internal fun pageSectionRowTag(card: Int, section: Int, row: Int) = "${pageSectionTag(card, section)}-row-$row"

/**
 * A section's header, the top of its card: its title and detail, how many of its items are done with a ring (with
 * [rings]), and an arrow that turns as a tap folds or unfolds it. With large text the count is under the words. A screen
 * reader hears a heading, "3 of 6 done", and Expanded or Collapsed.
 */
@Composable
private fun SectionHeader(section: WidgetSpec.Section, rings: Boolean, open: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val type = MaterialTheme.typography
    val words = rowWords()
    val below by animateDpAsState(if (open) 0.dp else CORNER, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "corners")
    val shape = RoundedCornerShape(CORNER, CORNER, below, below)
    val under = rings && largeText()
    val count: @Composable () -> Unit = {
        val done = ContentsWords.count(section)
        Text(done, Modifier.clearAndSetSemantics { text = AnnotatedString("$done done") }, color = words.grey, style = type.labelLarge)
    }
    Box(Modifier.fillMaxWidth().clip(shape).background(words.ground)) {
        SegmentedListItem(
            onClick = onToggle,
            shapes = ListItemDefaults.shapes(shape = shape, pressedShape = shape),
            colors = clearColors(),
            modifier = modifier
                .fillMaxWidth()
                .semantics {
                    heading()
                    stateDescription = if (open) "Expanded" else "Collapsed"
                },
            trailingContent = {
                Row(Modifier.onFirstLine(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (rings) {
                        if (!under) count()
                        DoneRing(ContentsWords.done(section).toFloat() / section.items.size, words.accent, words.ground)
                    }
                    Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(24.dp).turned(open), tint = words.grey)
                }
            },
            supportingContent = if (section.detail == null && !under) null else ({
                Column {
                    section.detail?.let { RowText(rowText(it), type.bodyMedium, words.grey, maxLines = Int.MAX_VALUE) }
                    if (under) count()
                }
            }),
        ) { RowText(rowText(section.title), type.titleMedium, words.title, maxLines = Int.MAX_VALUE) }
    }
}

/**
 * An item of a section: its ring (with [rings]), its title and detail, whole, and an arrow where a tap opens a page, as a
 * list's row has. The one the user is at is on the theme's color. The [last] one ends the card.
 */
@Composable
private fun SectionRow(item: WidgetSpec.SectionItem, rings: Boolean, last: Boolean, onTap: (WidgetTap) -> Unit, modifier: Modifier) {
    val type = MaterialTheme.typography
    val card = rowWords()
    val words = if (item.now) rememberWordsOn(MaterialTheme.colorScheme.primaryContainer) else card
    val state = remember(item, rings) { ContentsWords.said(item, rings) }
    val tap = item.tap
    val said = modifier.fillMaxWidth().semantics { if (state != null) stateDescription = state }
    val shapes = ListItemDefaults.shapes(shape = NOW_SHAPE, pressedShape = NOW_SHAPE)
    val leading: (@Composable () -> Unit)? = if (!rings) null else ({
        Box(Modifier.onFirstLine().size(SLOT), contentAlignment = Alignment.Center) { DoneRing(item.done ?: 0f, words.accent, words.ground) }
    })
    val trailing: (@Composable () -> Unit)? = if (!PageListRows.opensPage(tap)) null else ({
        Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.onFirstLine().size(24.dp).testTag(ROW_ARROW_TAG), tint = words.grey)
    })
    val detail: (@Composable () -> Unit)? = item.detail?.let { { RowText(rowText(it), type.bodyMedium, words.grey, maxLines = Int.MAX_VALUE) } }
    val title: @Composable () -> Unit = { RowText(rowText(item.title), type.bodyLarge, words.title, maxLines = Int.MAX_VALUE) }
    val end = if (last) CORNER else 0.dp
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(0.dp, 0.dp, end, end))
            .background(card.ground)
            .padding(bottom = if (last) NOW_SIDE else 0.dp)
            .then(if (item.now) Modifier.nowGround(words.ground) else Modifier)
    ) {
        if (tap == null) SegmentedListItem(
            shapes = shapes, modifier = said, colors = clearColors(),
            leadingContent = leading, trailingContent = trailing, supportingContent = detail, content = title,
        ) else SegmentedListItem(
            onClick = { onTap(tap) },
            shapes = shapes,
            modifier = said.semantics {
                role = Role.Button
                tap.label?.let { label -> onClick(label) { onTap(tap); true } }
            },
            colors = clearColors(),
            leadingContent = leading, trailingContent = trailing, supportingContent = detail, content = title,
        )
    }
}

/** The ground of the item the user is at: [color], a little in from the card's sides, so the words stay in their column. */
private fun Modifier.nowGround(color: Color): Modifier = drawBehind {
    val side = NOW_SIDE.toPx()
    drawRoundRect(color, Offset(side, 0f), Size(size.width - 2 * side, size.height), CornerRadius(NOW_CORNER.toPx()))
}

/** A row's part of its card has no color of its own: the card's ground is behind it. */
@Composable
private fun clearColors() = ListItemDefaults.segmentedColors(containerColor = Color.Transparent)

/**
 * A ring that fills with [done], from 0 to 1, in [color], and a filled circle with a check once it is 1. It moves to a new
 * value, with no overshoot. The check is in the [ground]'s color. A screen reader has the words beside it.
 */
@Composable
private fun DoneRing(done: Float, color: Color, ground: Color) {
    val motion = MaterialTheme.motionScheme
    val level = animateFloatAsState(done, motion.slowEffectsSpec(), label = "done")
    val full = animateFloatAsState(if (done >= 1f) 1f else 0f, motion.defaultEffectsSpec(), label = "full")
    Box(
        Modifier
            .size(RING)
            .drawBehind {
                val line = RING_LINE.toPx()
                val at = Offset(line / 2, line / 2)
                val side = Size(size.width - line, size.height - line)
                val part = level.value.coerceIn(0f, 1f)
                drawArc(color.copy(alpha = 0.3f), 0f, 360f, useCenter = false, topLeft = at, size = side, style = Stroke(line))
                if (part > 0f) drawArc(color, -90f, 360f * part, useCenter = false, topLeft = at, size = side, style = Stroke(line, cap = StrokeCap.Round))
            },
        contentAlignment = Alignment.Center,
    ) {
        if (done >= 1f) Box(
            Modifier.size(RING).graphicsLayer { alpha = full.value }.background(color, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp), tint = ground) }
    }
}

/** The first open section of [spec] as a list: what one card can show of it, as in the editor's reference. Pure. */
internal fun contentsRows(spec: WidgetSpec.Contents): WidgetSpec.Rows {
    val section = spec.sections[ContentsWords.startOpen(spec).first()]
    val marked = ContentsWords.hasDone(spec)
    return WidgetSpec.Rows(
        spec.base.copy(title = StyledText.plain(section.title), badge = if (marked) ContentsWords.count(section) else null),
        items = section.items.map {
            WidgetSpec.Row(it.title, it.detail, trailing = ContentsWords.percent(it.done), tap = it.tap, done = if (marked) ContentsWords.isDone(it) else null)
        },
    )
}

/** The content type of a section's header in the page's list. */
private const val SECTION = "section"

/** A card's corners: a group of rows' ([com.mtwabpin.kolahal.ui.theme.segShapes]). */
private val CORNER = 24.dp

/** How far the ground of the item the user is at is from the card's sides, and its corners: round the same point as the card's. */
private val NOW_SIDE = 8.dp
private val NOW_CORNER = CORNER - NOW_SIDE
private val NOW_SHAPE = RoundedCornerShape(NOW_CORNER)

/** The room of a ring before an item's words, as an icon's, the ring in it, and its line. */
private val SLOT = 24.dp
private val RING = 20.dp
private val RING_LINE = 2.5.dp
