/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.feeds

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/** The preview sheet's summary. */
internal const val PREVIEW_SUMMARY_TAG = "feed-preview-summary"

/**
 * A feed item's preview, from a long press on its row on the feed page: its picture when it has one,
 * its grey line (its feed, author, age and comments, with its star when saved), its title and the
 * summary the feed gave (up to 1,000 characters, [com.mtwabpin.kolahal.script.RssParser]).
 * - Its foot, within reach of the thumb: Open (as a tap on the row: the browser, and marked read),
 *   Share (Android's share sheet, with the title and the link, [shareIntent]), Mark read or Mark
 *   unread, and Save or Unsave.
 * - [item] is as the list has it now, so the buttons say what they would do.
 */
@Composable
internal fun FeedItemSheet(
    item: FeedItem,
    feed: FeedInfo?,
    now: Long,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleSaved: () -> Unit,
) {
    val context = LocalContext.current
    GuiSheet(onDismiss, scroll = true, foot = {
        SheetActions(
            listOf(
                SheetAction("Open", R.drawable.ic_open_in_new, filled = true, run = onOpen),
                SheetAction("Share", R.drawable.ic_share) { share(context, item) },
                if (item.read) SheetAction("Mark unread", R.drawable.ic_mail, run = onToggleRead)
                else SheetAction("Mark read", R.drawable.ic_done_all, run = onToggleRead),
                if (item.saved) SheetAction("Unsave", R.drawable.ic_star, run = onToggleSaved)
                else SheetAction("Save", R.drawable.ic_star_border, run = onToggleSaved),
            )
        )
    }) {
        item.image?.let { url ->
            // The sheet's width: the window's, less its sides.
            val across = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } - 48.dp
            val picture = rememberFeedPicture(url, across, HERO)
            if (picture?.isFailure != true) LeadPicture(picture?.getOrNull(), item.durationS)
        }
        ItemDetails(
            feed,
            item.author,
            listOfNotNull(ageOf(item, now), item.durationS?.takeIf { item.image == null }?.let(FeedWords::clock)).joinToString(" · "),
            item.comments,
            item.read,
            item.saved,
        )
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
