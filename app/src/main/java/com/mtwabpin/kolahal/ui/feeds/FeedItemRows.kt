/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.feeds

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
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
 * One feed item: its unread dot, its title, and a line with its author, its age and its comment
 * count; its picture, when it has one, as a thumbnail with the length of an episode or a video.
 * - [large]: a card with its picture across the row, [HERO] high, over its title and line. While
 *   the picture loads its place stays empty; when it can't be loaded, the card has none.
 * - [feed]: its line starts with that feed's icon and name, for a list of several feeds' items. A
 *   screen reader then reads the title, the feed and the age.
 * - The age is at [now] ([TimeFormats.age]): from when it was published, or else the feed's own
 *   date text when it can't be read, or else from when it was fetched.
 * - With no picture to show, the length is on the line instead.
 * - A tap opens it; a long press, [onLongClick], previews it ([FeedItemSheet]).
 * - A swipe to the left (end to start) marks it read, or unread if it is already read; one to the
 *   right saves it for later, or no longer if it is saved ([onToggleSaved]). These follow a log
 *   line's swipes, left to delete and right to keep a copy: the left one clears an item away, the
 *   right one keeps it. While the row moves, a strip under it says what releasing does. The row
 *   moves back when released.
 * - A saved item has a star on its grey line.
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
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleSaved: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val date = ageOf(item, now)
    val across = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val picture = item.image?.let {
        if (large) rememberFeedPicture(it, across, HERO) else rememberFeedPicture(it, THUMBNAIL)
    }
    val lengthOnLine = item.durationS?.takeIf { item.image == null || picture?.isFailure == true }
    val shapes = segShapes(index, count)
    val swipe = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val label = if (item.read) "Mark unread" else "Mark read"
    val saveLabel = if (item.saved) "Unsave" else "Save"
    // Keep one callback for the whole life of the row. The box runs the callback again each time it
    // changes while the row is still swiped out, and each run would toggle the item again.
    val toggle by rememberUpdatedState(onToggleRead)
    val toggleSaved by rememberUpdatedState(onToggleSaved)
    val dismissed = remember(swipe, scope) {
        { value: SwipeToDismissBoxValue ->
            if (value == SwipeToDismissBoxValue.StartToEnd) toggleSaved() else toggle()
            scope.launch { swipe.reset() }
            Unit
        }
    }
    SwipeToDismissBox(
        state = swipe,
        backgroundContent = {
            // Shows what releasing the row does, on the side it was pulled from: a strip in its own color.
            // At rest nothing is drawn, as under a log line: a pressed row's rounder corners show no
            // color, and a screen reader doesn't read the strip's word with the row.
            if (swipe.dismissDirection != SwipeToDismissBoxValue.Settled) {
                val saving = swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                val colors = MaterialTheme.colorScheme
                val (strip, color) = if (saving) colors.tertiaryContainer to colors.onTertiaryContainer
                else colors.secondaryContainer to colors.onSecondaryContainer
                Row(
                    horizontalArrangement = if (saving) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shapes.shape)
                        .background(strip)
                        .padding(horizontal = 24.dp)
                        .testTag(SWIPE_STRIP_TAG),
                ) {
                    val icon = when {
                        saving -> if (item.saved) R.drawable.ic_star_border else R.drawable.ic_star
                        item.read -> R.drawable.ic_mail
                        else -> R.drawable.ic_done_all
                    }
                    val says = when {
                        saving -> if (item.saved) "Unsaved" else "Saved"
                        item.read -> "Unread"
                        else -> "Read"
                    }
                    Icon(painterResource(icon), null, tint = color)
                    Spacer(Modifier.width(8.dp))
                    Text(says, style = MaterialTheme.typography.labelLarge, color = color)
                }
            }
        },
        onDismiss = dismissed,
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(label) { onToggleRead(); true },
                CustomAccessibilityAction(saveLabel) { onToggleSaved(); true },
            )
        },
    ) {
        SegmentedListItem(
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = if (onLongClick != null) "Preview" else null,
            shapes = shapes,
            colors = segColors(),
            // The larger card's picture spans the row: it has no dot. Read on the page, it stays the
            // larger card, and its title shows it is read, as a read row's does. When its picture
            // can't be loaded, it has the dot, so its title lines up with the rows under it.
            leadingContent = if (large && picture?.isFailure != true) null else {
                {
                    // Unread dot. Its slot has a fixed size, so titles stay aligned when the dot is hidden.
                    Box(
                        Modifier
                            .size(10.dp)
                            .then(
                                if (!item.read) Modifier.background(
                                    MaterialTheme.colorScheme.primary,
                                    CircleShape
                                ) else Modifier
                            )
                    )
                }
            },
            overlineContent = if (large && picture?.isFailure != true) {
                { LeadPicture(picture?.getOrNull(), item.durationS) }
            } else null,
            supportingContent = {
                ItemDetails(
                    feed,
                    item.author,
                    listOfNotNull(date, lengthOnLine?.let(FeedWords::clock)).joinToString(" · "),
                    item.comments,
                    item.read,
                    item.saved,
                )
            },
            trailingContent = if (item.image == null || large) null else {
                { ItemThumbnail(picture?.getOrNull(), item.durationS) }
            },
        ) {
            Text(
                item.title,
                fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                color = if (item.read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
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
 * Gives a one-line row a single baseline, its first. A list item takes a first and a last baseline
 * that differ for two lines of text, and then keeps the row three lines tall with its content at the
 * top. The feed icon's letter is smaller than the line's text, so its baseline differs, and every
 * row of the feed page had an empty band below its line.
 */
private fun Modifier.oneBaseline() = layout { measurable, constraints ->
    val line = measurable.measure(constraints)
    val baseline = line[FirstBaseline]
    val lines: Map<AlignmentLine, Int> = if (baseline == AlignmentLine.Unspecified) emptyMap()
    else mapOf(FirstBaseline to baseline, LastBaseline to baseline)
    layout(line.width, line.height, lines) { line.place(0, 0) }
}

/**
 * An item's grey line:`Jane Doe · 2 h · 214 comments`. With [feed], the feed's icon and name lead
 * it: `The Verge · Jane Doe · 2 h`. A long name or author is cut, never the time; the comment count
 * is in color while the item is unread.
 */
@Composable
internal fun ItemDetails(feed: FeedInfo?, author: String?, time: String, comments: Int?, read: Boolean, saved: Boolean = false) {
    val style = MaterialTheme.typography.bodySmall
    val grey = MaterialTheme.colorScheme.outline
    val who = listOfNotNull(feed?.displayTitle(), author).joinToString(" · ").ifEmpty { null }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.oneBaseline()) {
        if (feed != null) {
            FeedIcon(feed.icon, feed.displayTitle(), 16.dp)
            Spacer(Modifier.width(6.dp))
        }
        if (who != null) Text(
            who,
            style = style,
            color = grey,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            if (who != null) " · $time" else time,
            style = style,
            color = grey,
            maxLines = 1,
        )
        if (comments != null) Text(
            " · " + FeedWords.comments(comments),
            style = style,
            color = if (read) grey else MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
        )
        if (saved) {
            Spacer(Modifier.width(6.dp))
            Icon(
                painterResource(R.drawable.ic_star),
                "Saved",
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier
                    .size(14.dp)
                    .testTag(SAVED_MARK_TAG),
            )
        }
    }
}
