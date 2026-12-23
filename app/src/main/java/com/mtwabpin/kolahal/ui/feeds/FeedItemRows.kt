// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.terminal.SHORT_SWIPE_DP
import com.mtwabpin.kolahal.ui.growIn
import com.mtwabpin.kolahal.ui.home.detectLineSwipe
import com.mtwabpin.kolahal.ui.home.markMatches
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.shrinkAway
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.net.URI

/*
 * What the Feeds tab and the Feeds window share: a feed's name, and an item's row (design A) with
 * what a tap on it does.
 */

/** The host of [url], without `www.`: a feed's name before its first fetch. */
internal fun hostOf(url: String): String =
    runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url

/** The feed's title, or its address's host while it has none. */
internal fun FeedInfo.displayTitle(): String = title?.takeIf { it.isNotBlank() } ?: hostOf(url)

/** The strip under a row while it is swiped: what releasing it does. */
internal const val SWIPE_STRIP_TAG = "feed-swipe-strip"

/** The star on a saved item's grey line. */
internal const val SAVED_MARK_TAG = "feed-saved-mark"

/**
 * The item that leads [items] as the larger card: the one with id [held], the lead shown so far, while
 * it is still in [items]; otherwise the newest unread one with a picture, or null. Holding the lead
 * keeps it first once it is read or unsaved on the page, so the next one doesn't jump to the top.
 */
internal fun leadOf(items: List<FeedItem>, held: Long? = null): FeedItem? =
    held?.let { id -> items.firstOrNull { it.id == id } } ?: items.firstOrNull { !it.read && it.image != null }

/**
 * Opens [item] in the browser. True if it is to be marked read: it was opened, or it has no link.
 * False if no app could open its link.
 */
internal fun openItem(
    context: Context,
    scope: CoroutineScope,
    item: FeedItem,
    snackbar: SnackbarHostState
): Boolean {
    val link = item.link
    if (link.isNullOrBlank()) {
        scope.launch { snackbar.showSnackbar("This item has no link") }
    } else {
        try {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    link.toUri()
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            // No app can handle it, the link is malformed, or the target activity threw a SecurityException.
            scope.launch { snackbar.showSnackbar("No app can open $link") }
            return false
        }
    }
    return true
}

/**
 * One feed item: its title, and a line with its author, its age and its comment count; its
 * picture, when it has one, as a thumbnail with the length of an episode or a video.
 * - An unread item has a bar down its card's start edge ([unreadBar]) and its title in semi-bold;
 *   a read one has no bar and a dimmer title. Every title starts at the card's padding.
 * - [large]: a card with its picture across the row, [HERO] high, over its title and line. While
 *   the picture loads its place stays empty; when it can't be loaded, the card has none.
 * - [feed]: its line starts with that feed's name, for a list of several feeds' items. A
 *   screen reader then reads the title, the feed and the age.
 * - The age is at [now] ([TimeFormats.age]): from when it was published, or else the feed's own
 *   date text when it can't be read, or else from when it was fetched.
 * - With no picture to show, the length is on the line instead.
 * - A tap opens it; a long press, [onLongClick], previews it ([FeedItemSheet]).
 * - A swipe to the right marks it read, or unread if it is already read ([onSetRead]); one to the
 *   left saves it for later, or no longer if it is saved ([onSetSaved]). Right and left are the
 *   screen's, as the finger moves, also in a right-to-left layout, as a log line's swipes are. While
 *   the row moves, a strip under it says what releasing does. Released past a short way
 *   ([SHORT_SWIPE_DP]) the row springs back: it never slides away. The item changes as the finger
 *   lifts, to what is decided then, so a tap on the row while it moves back doesn't turn it round;
 *   the strip and the row show what was swiped until the row is in its place.
 * - A saved item has a star on its grey line.
 * - [marks]: words a search found, marked in the title where they appear, ignoring case ([markMatches]).
 * - Screen readers get both toggles as actions.
 */
@Composable
internal fun ItemRow(
    item: FeedItem,
    index: Int,
    count: Int,
    now: Long,
    large: Boolean = false,
    feed: FeedInfo? = null,
    marks: List<String> = emptyList(),
    onClick: () -> Unit,
    onSetRead: (read: Boolean) -> Unit,
    onSetSaved: (saved: Boolean) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val date = ageOf(item, now)
    val across = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val picture = item.image?.let {
        if (large) rememberFeedPicture(it, across, HERO) else rememberFeedPicture(it, THUMBNAIL)
    }
    val lengthOnLine = item.durationS?.takeIf { item.image == null || picture?.isFailure == true }
    val shapes = segShapes(index, count)
    // Both swipes are taken back by swiping again, so a short one is enough: as a log line's copy.
    val short = with(LocalDensity.current) { SHORT_SWIPE_DP.dp.toPx() }
    // How far the row is pulled, in the screen's pixels as the finger moves: more than 0 to the right.
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = currentHaptics()
    // While the row moves back after a swipe: the item as the row showed it as the finger lifted. The
    // change is asked for then, and the list may have it before the row is back; the strip and the row
    // go on showing what was swiped until the row is in its place. A tap on the row in that time (it
    // opens the item and marks it read) lets the row show the item as it is.
    var held by remember { mutableStateOf<Held?>(null) }
    val look = held?.item?.takeIf { it.id == item.id }?.let { item.copy(read = it.read, saved = it.saved) } ?: item
    val label = if (look.read) "Mark unread" else "Mark read"
    val saveLabel = if (look.saved) "Unsave" else "Save"
    // The newest of each: the gesture is kept for the whole life of the row.
    val shown by rememberUpdatedState(look)
    val setRead by rememberUpdatedState(onSetRead)
    val setSaved by rememberUpdatedState(onSetSaved)
    // The way the row is pulled, or 0: what is under the row changes with it, not with every pixel.
    val pulled by remember { derivedStateOf { sign(pull.value) } }
    Box {
        // Shows what releasing the row does, on the side it was pulled from: a strip in its own color.
        // At rest nothing is drawn, as under a log line: a pressed row's rounder corners show no
        // color, and a screen reader doesn't read the strip's word with the row.
        if (pulled != 0f) {
            // To the right it marks the item read or unread; to the left it saves it or no longer.
            // The strip's words are on the side the row left uncovered, in either layout direction.
            val saving = pulled < 0f
            val colors = MaterialTheme.colorScheme
            val (strip, color) = if (saving) colors.tertiaryContainer to colors.onTertiaryContainer
            else colors.secondaryContainer to colors.onSecondaryContainer
            Row(
                horizontalArrangement = if (saving) Arrangement.Absolute.Right else Arrangement.Absolute.Left,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .matchParentSize()
                    .clip(shapes.shape)
                    .background(strip)
                    .padding(horizontal = 24.dp)
                    .testTag(SWIPE_STRIP_TAG),
            ) {
                val icon = when {
                    saving -> if (look.saved) R.drawable.ic_star else R.drawable.ic_star_fill
                    look.read -> R.drawable.ic_mail
                    else -> R.drawable.ic_done_all
                }
                val says = when {
                    saving -> if (look.saved) "Unsaved" else "Saved"
                    look.read -> "Unread"
                    else -> "Read"
                }
                Icon(painterResource(icon), null, tint = color)
                Spacer(Modifier.width(8.dp))
                Text(says, style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
        SegmentedListItem(
            onClick = {
                held = null
                onClick()
            },
            onLongClick = onLongClick,
            onLongClickLabel = if (onLongClick != null) "Preview" else null,
            shapes = shapes,
            colors = segColors(),
            modifier = Modifier
                // On the list item's own node, the one a screen reader moves to: the item merges its
                // content there and is clickable there, and a node offers only its own actions.
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(label) { onSetRead(!look.read); true },
                        CustomAccessibilityAction(saveLabel) { onSetSaved(!look.saved); true },
                    )
                }
                // The pull is in the screen's pixels, as the finger moves: not mirrored in a right-to-left layout.
                .absoluteOffset { IntOffset(pull.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    // Whether letting go now acts: a threshold as the row passes the short way, and back under it.
                    var armed = false
                    detectLineSwipe(
                        takes = { true },
                        onDragEnd = {
                            scope.launch {
                                armed = false
                                val p = pull.value
                                // Past the short way it acts, and the row springs back: it never slides away.
                                val acts = abs(p) >= short
                                // What it sets, and for which item, is decided now, from the item as the row
                                // shows it as the finger lifts: a tap, Mark all read or the list read again
                                // while the row moves back can't turn it round. And it is asked for now, not
                                // once the row is back: the spring waits while the window is stopped (the
                                // screen off, another app on top), and a window closed first would lose it.
                                val saving = p < 0f
                                val hold = if (acts) Held(shown) else null
                                if (hold != null) {
                                    haptics.play(Haptic.DONE)
                                    held = hold
                                    if (saving) setSaved(!hold.item.saved) else setRead(!hold.item.read)
                                }
                                try {
                                    pull.animateTo(0f)
                                } finally {
                                    // The row shows the item as it is once it is back in its place, or pulled again,
                                    // until then what was swiped, not the new state under a row that still moves.
                                    // Only this swipe's: a later one holds its own.
                                    if (held === hold) held = null
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                armed = false
                                pull.animateTo(0f)
                            }
                        },
                    ) { dx ->
                        scope.launch {
                            pull.snapTo(pull.value + dx)
                            armed = haptics.cross(armed, abs(pull.value) >= short)
                        }
                    }
                },
            // The larger card's picture spans the row. Read on the page, it stays the larger card, and
            // its title shows it is read, as a read row's does.
            overlineContent = if (large && picture?.isFailure != true) {
                { LeadPicture(picture?.getOrNull(), item.durationS) }
            } else null,
            supportingContent = {
                ItemDetails(
                    feed,
                    item.author,
                    listOfNotNull(date, lengthOnLine?.let(FeedWords::clock)).joinToString(" · "),
                    item.comments,
                    look.read,
                    look.saved,
                    // A little room between the title and its line.
                    modifier = Modifier.padding(top = 4.dp),
                )
            },
            trailingContent = if (item.image == null || large) null else {
                { ItemThumbnail(picture?.getOrNull(), item.durationS) }
            },
        ) {
            // Read or unread, the title's color and the bar fade to their new look; the weight changes at once.
            val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
            // The theme's quiet accent: the accent mixed toward the background.
            val accent = MaterialTheme.colorScheme.inversePrimary
            val bar by animateColorAsState(if (look.read) accent.copy(alpha = 0f) else accent, fade, label = "unread bar")
            val titleColor by animateColorAsState(
                if (look.read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                fade,
                label = "title",
            )
            Text(
                if (marks.isEmpty()) AnnotatedString(item.title) else markMatches(AnnotatedString(item.title), marks),
                fontWeight = if (look.read) FontWeight.Normal else FontWeight.SemiBold,
                color = titleColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.unreadBar { bar },
            )
        }
    }
}

/** How wide an unread item's bar is. */
internal val UNREAD_BAR = 3.dp

/** A list item's padding before its text: how far a title starts from its card's edge. */
private val ITEM_START_PADDING = 16.dp

/** Far more than any card's height, in pixels. */
private const val PAST_THE_CARD = 8000f

/** An item as a row showed it as a swipe's finger lifted ([ItemRow]): one of its own for each swipe. */
private class Held(val item: FeedItem)

/**
 * An unread item's bar, drawn from the item's title: [UNREAD_BAR] wide in [color], down the card's
 * start edge ([ITEM_START_PADDING] before the title), and far taller than the card. The card cuts
 * what is in it to its shape, so the bar shows as tall as the card and follows its corners, also
 * while a press rounds them.
 */
private fun Modifier.unreadBar(color: () -> Color) = drawBehind {
    // Read while drawing: the bar's fade redraws it and nothing else.
    val color = color()
    if (color.alpha == 0f) return@drawBehind
    val width = UNREAD_BAR.toPx()
    val edge = ITEM_START_PADDING.toPx()
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width + edge - width else -edge
    drawRect(color, topLeft = Offset(x, -PAST_THE_CARD), size = Size(width, size.height + 2 * PAST_THE_CARD))
}

/**
 * An item's age at [now]: from when it was published, or else the feed's own date text when it can't
 * be read, or else from when it was fetched.
 */
internal fun ageOf(item: FeedItem, now: Long): String =
    item.published?.let { TimeFormats.age(it, now) }
        ?: item.publishedText?.takeIf { it.isNotBlank() }
        ?: TimeFormats.age(item.fetchedAt, now)

/**
 * An item's grey line:`Jane Doe · 2 h · 214 comments`. With [feed], the feed's name leads it:
 * `The Verge · Jane Doe · 2 h`. A long name or author is cut, never the time; the comment count
 * is in color while the item is unread. Its texts share one style, so the line has one baseline:
 * a list item with two would keep the row three lines tall. With large text the name has a line of its own, and the
 * rest wraps under it.
 */
@Composable
internal fun ItemDetails(
    feed: FeedInfo?,
    author: String?,
    time: String,
    comments: Int?,
    read: Boolean,
    saved: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.bodySmall
    val grey = MaterialTheme.colorScheme.outline
    val who = listOfNotNull(feed?.displayTitle(), author).joinToString(" · ").ifEmpty { null }
    val large = largeText()
    val rest = @Composable {
        Text(
            if (who != null && !large) " · $time" else time,
            style = style,
            color = grey,
            maxLines = 1,
        )
        val commentsColor by animateColorAsState(
            if (read) grey else MaterialTheme.colorScheme.tertiary,
            MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "comments",
        )
        if (comments != null) Text(
            " · " + FeedWords.comments(comments),
            style = style,
            color = commentsColor,
            maxLines = 1,
        )
        // The star grows in as the item is saved, and shrinks away as it is taken out.
        AnimatedVisibility(
            visible = saved,
            enter = growIn(),
            exit = shrinkAway(),
            label = "saved star",
        ) {
            Row {
                Spacer(Modifier.width(6.dp))
                Icon(
                    painterResource(R.drawable.ic_star_fill),
                    "Saved",
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .size(14.dp)
                        .testTag(SAVED_MARK_TAG),
                )
            }
        }
    }
    val name = @Composable { place: Modifier ->
        if (who != null) Text(
            who,
            style = style,
            color = grey,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = place,
        )
    }
    if (large) Column(modifier) {
        name(Modifier)
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically) { rest() }
    } else Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        name(Modifier.weight(1f, fill = false))
        rest()
    }
}
