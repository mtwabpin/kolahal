// LAST_UPDATED: [2026-12-11 Fri 16:34]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.scripts.SheetAction
import com.mtwabpin.kolahal.ui.scripts.SheetActions
import com.mtwabpin.kolahal.ui.shaders.OnSettled
import com.mtwabpin.kolahal.ui.shaders.SheetPager
import com.mtwabpin.kolahal.ui.shaders.SheetPlace
import com.mtwabpin.kolahal.ui.shaders.placeOf

/** The preview sheet's summary. */
internal const val PREVIEW_SUMMARY_TAG = "feed-preview-summary"

/** The preview sheet's pager: a swipe on it shows the next item or the one before. */
internal const val PREVIEW_PAGER_TAG = "feed-preview-pager"

/**
 * A feed item's preview, from a long press on its row on the feed page: its picture when it has one,
 * its grey line (its feed, author, age and comments, with its star when saved) with where the item is
 * in the list at its end ("3 of 40", or "3 of 100+" while the list has [more] items than were read
 * so far), its title and the summary the feed gave (up to 1,000 characters,
 * [com.mtwabpin.kolahal.script.RssParser]).
 * - A swipe left shows the next of [items], a swipe right the one before, also in a right-to-left
 *   layout, as on a shader's sheet ([SheetPager]). [items] are the page's rows as it shows them now. The item shown stays by its id
 *   when they change, and the next and the one before are its neighbors in them then. [onShow] gets
 *   the item each swipe comes to rest on. Previewing marks nothing read.
 * - Its foot, within reach of the thumb, acts on the item shown: Open (the sheet slides down, then
 *   as a tap on the row: the browser, and marked read), Share (Android's share sheet, with the title
 *   and the link, [shareIntent]), Mark read or Mark unread, and Save or Unsave. [items] are as the list has them
 *   now, so the buttons say what they would do.
 * - [shown] is the id of the item it opens on, one of [items]. [feeds] names each item's feed.
 * - The sheet is always as tall as it can be, whatever the item: its height doesn't change when a
 *   swipe brings a longer or a shorter one. A short item leaves room between it and the foot.
 */
@Composable
internal fun FeedItemSheet(
    items: List<FeedItem>,
    shown: Long,
    feeds: Map<Long, FeedInfo>,
    now: Long,
    more: Boolean,
    onShow: (FeedItem) -> Unit,
    onDismiss: () -> Unit,
    onOpen: (FeedItem) -> Unit,
    onToggleRead: (FeedItem) -> Unit,
    onToggleSaved: (FeedItem) -> Unit,
) {
    val context = LocalContext.current
    // The pager's count, its keys and its pages all read this one state. The sheet is composed apart
    // from the page that passes [items], sometimes before it in a frame: read as plain values, the
    // count could be the new list's while the keys were still the old one's.
    val current by rememberUpdatedState(items)
    // Not saved: when Android builds the window again, [shown] (the page keeps it by id) says where
    // to open. A saved page number would open on whatever item is at that place in the list then.
    val pager = remember { PagerState(currentPage = items.indexOfFirst { it.id == shown }.coerceAtLeast(0)) { current.size } }
    // The newest by identity: two references to one function are equal, yet each holds the caller's
    // values of its time.
    val show = remember { mutableStateOf(onShow, referentialEqualityPolicy()) }.apply { value = onShow }
    // The item the pager is on, by its key, as the pager last laid it out: while the list changes,
    // the page's number may name another item for a frame, its key never.
    val onKey by remember(pager) { derivedStateOf { pager.keyOf(pager.currentPage) } }
    GuiSheet(onDismiss, sides = 0.dp, foot = { sheet ->
        (items.firstOrNull { it.id == onKey } ?: items.getOrNull(pager.currentPage))?.let { item ->
            SheetActions(
                listOf(
                    SheetAction("Open", R.drawable.ic_open_in_new, filled = true) { sheet.close { onOpen(item) } },
                    SheetAction("Share", R.drawable.ic_share) { share(context, item) },
                    if (item.read) SheetAction("Mark unread", R.drawable.ic_mail) { onToggleRead(item) }
                    else SheetAction("Mark read", R.drawable.ic_done_all) { onToggleRead(item) },
                    if (item.saved) SheetAction("Unsave", R.drawable.ic_star) { onToggleSaved(item) }
                    else SheetAction("Save", R.drawable.ic_star_border) { onToggleSaved(item) },
                )
            )
        }
    }) {
        OnSettled(pager) { page -> current.getOrNull(page)?.let { show.value(it) } }
        SheetPager(
            pager,
            key = { current[it].id },
            // All the room the sheet has, whatever the item: the sheet is as tall when a swipe brings a
            // longer or a shorter one, so it doesn't change its size under the finger.
            modifier = Modifier
                .fillMaxHeight()
                .testTag(PREVIEW_PAGER_TAG),
        ) { page ->
            current.getOrNull(page)?.let { item -> ItemPreview(item, feeds[item.feedId], now, placeOf(page, current.size, more)) }
        }
    }
}

/** The key of [page] as the pager last laid it out, or null before it has been. */
private fun PagerState.keyOf(page: Int): Any? = layoutInfo.visiblePagesInfo.firstOrNull { it.index == page }?.key

/** One item's page of the preview: it scrolls on its own when it is taller than the sheet. */
@Composable
private fun ItemPreview(item: FeedItem, feed: FeedInfo?, now: Long, place: String) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        item.image?.let { url ->
            // The sheet's width: the window's, less its sides.
            val across = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } - 48.dp
            val picture = rememberFeedPicture(url, across, HERO)
            if (picture?.isFailure != true) LeadPicture(picture?.getOrNull(), item.durationS)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemDetails(
                feed,
                item.author,
                listOfNotNull(ageOf(item, now), item.durationS?.takeIf { item.image == null }?.let(FeedWords::clock)).joinToString(" · "),
                item.comments,
                item.read,
                item.saved,
                modifier = Modifier.weight(1f),
            )
            // At the end of the grey line, so the title and the summary stay where they were. Its line
            // is the grey line's height, so the line is no taller.
            SheetPlace(
                place,
                Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.labelLarge.copy(lineHeight = MaterialTheme.typography.bodySmall.lineHeight),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(item.title, style = MaterialTheme.typography.titleLarge)
        item.summary?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(12.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(PREVIEW_SUMMARY_TAG),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * The items the preview goes through: the page's [rows], in their order. When [shown] is no longer
 * among them (read elsewhere, with Unread), it is put back at [at], where it last was, so the preview
 * keeps showing it with the same neighbors.
 */
internal fun previewItems(rows: List<FeedItem>, shown: FeedItem, at: Int): List<FeedItem> =
    if (rows.any { it.id == shown.id }) rows
    else rows.toMutableList().apply { add(at.coerceIn(0, size), shown) }

/** Android's share sheet for [item]: its title and its link, or its title alone when it has none. */
internal fun shareIntent(item: FeedItem): Intent {
    val text = listOfNotNull(item.title, item.link?.takeIf { it.isNotBlank() }).joinToString("\n")
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, item.title)
        .putExtra(Intent.EXTRA_TEXT, text)
    return Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

private fun share(context: Context, item: FeedItem) {
    runCatching { context.startActivity(shareIntent(item)) }
}
