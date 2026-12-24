// LAST_UPDATED: [2026-12-24 Thu 15:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap

/** What a screen reader hears a tap on a deck do: turn the card to its back, or go to the next one. */
internal const val DECK_TURN = "Turn"
internal const val DECK_NEXT = "Next"

/**
 * Where a deck is: at [card], from 0. [turned] is the card whose back shows ([face]), null at its front.
 * It is the card and not only its place, so a run that puts another card there shows that one's front.
 */
internal data class DeckPlace(val card: Int = 0, val turned: String? = null) {
    /** This place in [items], which a run may have changed: at the last card where there are fewer, and at the front of one that isn't the card turned. */
    fun on(items: List<WidgetSpec.DeckCard>): DeckPlace {
        val at = card.coerceIn(items.indices)
        return DeckPlace(at, turned?.takeIf { it == face(items[at]) })
    }

    /** Where a tap goes from here: to the card's back, else to the next card, and after the last to the first. */
    fun next(items: List<WidgetSpec.DeckCard>): DeckPlace {
        val now = on(items)
        val face = face(items[now.card])
        return if (now.turned == null && face != null) now.copy(turned = face) else DeckPlace((now.card + 1) % items.size)
    }

    companion object {
        /** What tells a card with a back from another: its title and that back. Null for one without. A new `text` or button is the same card's. */
        fun face(card: WidgetSpec.DeckCard): String? = card.back?.let { card.title + "\n" + it }

        val Saver: Saver<DeckPlace, Any> = listSaver(
            save = { listOf(it.card, it.turned) },
            restore = { DeckPlace(it[0] as Int, it[1] as String?) },
        )
    }
}

/**
 * `deck`: several cards in one place.
 * - A tap turns the card in place, with no run: to its `back` where it has one, else to the next one,
 *   and after the last to the first. A turn flips, and a next card fades in.
 * - The place is kept while home stays; on a plugin's page, while the cards are the same. A run that brings fewer cards leaves it at the last one, and one that brings
 *   another card to a place that is turned shows that card's front ([DeckPlace]).
 * - The card's `button` stands at its end and acts on the card that shows. It doesn't turn the card.
 * - A large card has the name and "2 of 6" at the top and a dot for each card at the bottom, a long row
 *   has "2 of 6" at its end, and a small card has the title alone.
 * - A tall, narrow card has the button under the words, as wide as the card.
 * - One card with no back has nothing to turn to: a tap is the card's. A null [onTap] (the Widgets
 *   screen) takes no taps.
 */
@Composable
internal fun DeckBody(spec: WidgetSpec.Deck, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val items = spec.items
    // [drawn] follows [place] once the old card is gone.
    val deck = spec.takeIf { LocalOnPage.current }
    var place by rememberSaveable(deck, stateSaver = DeckPlace.Saver) { mutableStateOf(DeckPlace()) }
    var drawn by remember(deck) { mutableStateOf(place) }
    val seen = remember { Animatable(1f) }
    val motion = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(items) {
        // A card that is gone isn't found turned when a later run brings it back.
        place = place.on(items)
        drawn = drawn.on(items)
    }
    LaunchedEffect(place) {
        if (drawn != place) {
            seen.animateTo(0f, motion)
            drawn = place
        }
        seen.animateTo(1f, motion)
    }
    // A run can leave fewer cards than there were, or another one in this place.
    val shown = drawn.on(items)
    val at = shown.card
    val item = items[at]
    val turned = shown.turned != null
    val flips = turned || (place.card == drawn.card && item.back != null)
    // From the card tapped to, also while it still fades in: quick taps each count.
    val turn: (() -> Unit)? = if (onTap == null || (items.size == 1 && item.back == null)) null else {
        { place = place.next(items) }
    }
    val title = if (turned) item.back.orEmpty() else item.title
    val text = if (turned) item.title else item.text
    val count = "${at + 1} of ${items.size}".takeIf { items.size > 1 }
    val large = box == WidgetSizes.Box.LARGE
    val small = box == WidgetSizes.Box.SMALL
    val looks = lookColors(role = cardRoleColor(spec.base))
    val type = MaterialTheme.typography

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .partTap(if (item.back != null && !turned) DECK_TURN else DECK_NEXT, onClick = turn)
            .semantics { contentDescription = listOfNotNull(title, text, count).joinToString(", ") }
    ) {
        val high = maxHeight
        if (large && NarrowCard.isNarrow(maxWidth, high)) {
            // The dots only where all of them fit on the line.
            val dots = items.size > 1 && maxWidth >= (items.size * 10 + 4).dp
            NarrowParts {
                NarrowTop(spec.base.icon, looks.accent, rank = 4)
                count?.let { StackWords(it, type.labelSmall, looks.muted, rank = 2, lines = 1) }
                NarrowSpace()
                val turning = Modifier.turning(flips, turned) { seen.value }
                StackWords(
                    title,
                    type.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.15.em),
                    if (turned) looks.accent else looks.content,
                    rank = 0,
                    lines = 7,
                    modifier = turning,
                    keeps = 3,
                )
                text?.let { StackWords(it, type.bodySmall, looks.muted, rank = 1, lines = 3, modifier = turning) }
                NarrowSpace()
                item.button?.let { DeckButton(it, looks, onTap, Modifier.narrowPart(0, 48.dp).fillMaxWidth().height(48.dp)) }
                if (dots) Box(Modifier.narrowPart(6, 8.dp)) { DeckDots(items.size, at, looks) }
            }
            return@BoxWithConstraints
        }
        val wide = maxWidth >= 220.dp
        val icon = item.icon?.takeIf { !small && wide }
        val centered = small || (large && wide && icon == null)
        Column(Modifier.fillMaxSize()) {
            if (large && high >= 80.dp) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconAndName(spec.base.icon, looks.accent, Modifier.weight(1f))
                count?.let { OneLine(it, type.labelSmall, looks.muted) }
            }
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(
                        Modifier
                            .graphicsLayer { alpha = seen.value.coerceIn(0f, 1f) }
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(looks.tile),
                        contentAlignment = Alignment.Center
                    ) { WidgetIconText(icon, type.titleMedium, item.color?.let { colorOf(it) } ?: looks.accent, 22.dp) }
                    Spacer(Modifier.width(12.dp))
                }
                Column(
                    Modifier
                        .weight(1f)
                        .turning(flips, turned) { seen.value },
                    horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
                ) {
                    val biggest = if (large) (if (wide) 32 else 24) else if (small) 16 else 18
                    Text(
                        title,
                        modifier = Modifier.weight(1f, fill = false),
                        style = (if (large) type.headlineSmall else type.titleMedium).copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.15.em),
                        color = if (turned) looks.accent else looks.content,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = biggest.sp, stepSize = 1.sp),
                        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                        maxLines = if (large) 5 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!small) text?.let { OneLine(it, type.bodySmall, looks.muted, Modifier.padding(top = 2.dp)) }
                }
                if (!small) item.button?.let {
                    Spacer(Modifier.width(8.dp))
                    DeckButton(it, looks, onTap)
                }
                if (!large && !small && wide && count != null) {
                    Spacer(Modifier.width(12.dp))
                    OneLine(count, type.labelSmall, looks.muted)
                }
            }
            if (large && high >= 100.dp && items.size > 1) DeckDots(items.size, at, looks)
        }
    }
}

/** The button of the card that shows, 48 dp: its action goes to [onTap]. With null it is drawn and takes no tap. */
@Composable
private fun DeckButton(
    button: WidgetButton,
    looks: LookColors,
    onTap: ((WidgetTap) -> Unit)?,
    place: Modifier = Modifier.size(48.dp),
) = Box(
    place
        .clip(CircleShape)
        .background(looks.accent.copy(alpha = 0.24f))
        .partTap(onClick = onTap?.let { tap -> { tap(button.tap) } })
        .semantics { button.tap.label?.let { contentDescription = it } },
    contentAlignment = Alignment.Center
) { WidgetIconText(button.icon, MaterialTheme.typography.titleMedium, looks.content, 22.dp) }

/** The words of a card that comes in as [seen] goes from 0 to 1: they fade in, and turn with [flips], to the back when [turned]. */
private fun Modifier.turning(flips: Boolean, turned: Boolean, seen: () -> Float): Modifier = graphicsLayer {
    val p = seen().coerceIn(0f, 1f)
    alpha = p
    if (flips) {
        rotationY = (if (turned) -90f else 90f) * (1f - p)
        cameraDistance = 14f * density
    }
}

/** A dot for each of [count] cards, the one at [at] longer and in the accent. */
@Composable
private fun DeckDots(count: Int, at: Int, looks: LookColors) = Row(
    Modifier.fillMaxWidth().height(8.dp),
    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically
) {
    repeat(count) { i ->
        val width by animateDpAsState(if (i == at) 14.dp else 5.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "dot")
        Box(
            Modifier
                .size(width.coerceAtLeast(0.dp), 5.dp)
                .clip(CircleShape)
                .background(if (i == at) looks.accent else looks.muted.copy(alpha = 0.4f))
        )
    }
}
