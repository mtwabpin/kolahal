/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.usage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.openUsageAccess
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.scripts.ListLoading
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import com.mtwabpin.kolahal.usage.AndroidBucketSource
import com.mtwabpin.kolahal.usage.AndroidBuckets
import com.mtwabpin.kolahal.usage.AndroidBuckets.Bucket
import com.mtwabpin.kolahal.usage.BucketSource
import com.mtwabpin.kolahal.usage.UsageLevels.Level
import java.util.Locale

/** The line under the title: what the screen shows. */
internal const val USAGE_LINE = "Android's buckets, as Android keeps them. Times in UTC."

/** The interval picker's words for each of Android's intervals. */
internal fun intervalLabel(level: Level): String = when (level) {
    Level.DAYS -> "Day"
    Level.WEEKS -> "Week"
    Level.MONTHS -> "Month"
    Level.YEARS -> "Year"
}

/**
 * Usage (`gui usage`): Android's own usage buckets, as Android keeps them ([AndroidBuckets]), in UTC.
 * - Day, Week, Month or Year picks Android's interval; each bucket of it, the newest first, shows
 *   the phone's screen time and unlocks, and its [AndroidBuckets.TOP] apps most in front.
 * - "All N apps" opens the bucket's page: every app with every field Android gives. Back returns.
 * - Without usage access, the line and button that ask for it.
 * - [source] reads the rows: Android's, or a test's ([BucketSource]). The personal profile only.
 *
 * `usage` and the Screen time card count from local midnight instead; this screen doesn't change them.
 */
@Composable
internal fun UsageScreen(vm: TerminalViewModel, source: BucketSource? = null) {
    val context = LocalContext.current
    val read = remember(source) { source ?: AndroidBucketSource(context) }
    UsagePages(read, onBack = vm::closeScreen)
}

/** What was read for one interval: its [buckets], and [now], when. */
private class Shown(val level: Level, val buckets: List<Bucket>, val now: Long)

/** The list, or the page of the bucket whose All N apps was tapped. */
@Composable
private fun UsagePages(source: BucketSource, onBack: () -> Unit) {
    val context = LocalContext.current
    // Asked again when the screen comes back, as from Android's page where usage access is allowed.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val granted = remember(lifecycle, source) { source.granted() }
    var level by rememberSaveable { mutableStateOf(Level.DAYS) }
    // The bucket whose page is open, by its start; null: the list.
    var detail by rememberSaveable { mutableStateOf<Long?>(null) }
    val read by produceIo<Shown?>(null, source, level, granted, what = "Usage buckets") {
        if (!granted) null
        else {
            val now = System.currentTimeMillis()
            Shown(level, AndroidBuckets.buckets(source.read(level), source::name), now)
        }
    }
    // The last read stays while the next one runs: one of another interval isn't shown as this one.
    val shown = read?.takeIf { it.level == level && granted }
    val clock24 = rememberClock24()
    val words = remember(clock24, shown?.now) {
        AndroidBuckets.Words(clock24, shown?.now ?: System.currentTimeMillis(), Locale.getDefault())
    }

    val open = detail?.let { start -> shown?.buckets?.firstOrNull { it.start == start } }
    if (open != null) BucketPage(open, words, onBack = { detail = null })
    else BucketList(
        granted,
        level,
        shown,
        words,
        onLevel = { level = it },
        onAll = { detail = it.start },
        onAsk = { openUsageAccess(context) },
        onBack = onBack,
    )
}

/**
 * The list: the line under the title, then the interval picker and [shown]'s buckets, or without
 * usage access ([granted]) the line and button that ask for it ([onAsk]).
 */
@Composable
private fun BucketList(
    granted: Boolean,
    level: Level,
    shown: Shown?,
    words: AndroidBuckets.Words,
    onLevel: (Level) -> Unit,
    onAll: (Bucket) -> Unit,
    onAsk: () -> Unit,
    onBack: () -> Unit,
) {
    CommandScreen(title = { Text("Usage") }, onBack = onBack) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("usage-list"),
        ) {
            item(key = "line") { Line(USAGE_LINE) }
            if (!granted) {
                item(key = "access") {
                    AccessNeeded(Accesses.USAGE, { onAsk() }, Modifier.padding(horizontal = 16.dp))
                }
                return@LazyColumn
            }
            item(key = "interval") {
                Column(Modifier.padding(bottom = 8.dp)) {
                    ConnectedChoices(
                        Level.entries.map { it.name },
                        level.name,
                        tagPrefix = "usage-interval ",
                        label = { intervalLabel(Level.valueOf(it)) },
                    ) { onLevel(Level.valueOf(it)) }
                }
            }
            when {
                shown == null -> item(key = "loading") { ListLoading() }
                shown.buckets.isEmpty() -> item(key = "empty") { EmptyNote("No usage data") }
                else -> shown.buckets.forEach { b -> bucket(b, words) { onAll(b) } }
            }
        }
    }
}

/** One line of words under the title, in the rows' margin. */
@Composable
private fun Line(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )
}

/**
 * One bucket on the list: its header, then one group of rows: the phone (when Android has
 * EventStats for it), its top apps, and "All N apps", which calls [onAll].
 */
private fun LazyListScope.bucket(b: Bucket, words: AndroidBuckets.Words, onAll: () -> Unit) {
    val phone = words.phone(b)
    val apps = b.top
    // The group's rows: the phone, the apps, and All N apps (or the line that there are none).
    val count = (if (phone != null) 1 else 0) + apps.size + 1
    val first = if (phone != null) 1 else 0
    item(key = "h${b.start}") {
        // One node with its words, a heading to a screen reader.
        Column(
            Modifier
                .semantics(mergeDescendants = true) { heading() }
                .testTag("usage-bucket-${b.start}")
        ) { GroupHeader(words.header(b)) }
    }
    if (phone != null) item(key = "p${b.start}") {
        SegmentedListItem(
            shapes = segShapes(0, count),
            colors = segColors(),
            supportingContent = { Text(phone) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("usage-phone-${b.start}"),
        ) { Text("Phone") }
    }
    itemsIndexed(apps, key = { _, a -> "a${b.start}:${a.pkg}" }) { i, app ->
        SegmentedListItem(
            shapes = segShapes(first + i, count),
            colors = segColors(),
            supportingContent = { Text(words.summary(b, app)) },
            trailingContent = { Text(words.span(app.inFront), style = MaterialTheme.typography.bodyMedium) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("usage-app-${b.start}-${app.pkg}"),
        ) { Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    item(key = "all${b.start}") {
        if (b.apps.isEmpty()) SegmentedListItem(
            shapes = segShapes(count - 1, count),
            colors = segColors(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("No apps", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else SegmentedListItem(
            onClick = onAll,
            shapes = segShapes(count - 1, count),
            colors = segColors(),
            trailingContent = {
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("usage-all-${b.start}"),
        ) { Text(words.all(b), color = MaterialTheme.colorScheme.primary) }
    }
}

/**
 * A bucket's page: its header, then every app in it with every field Android gives, in two rows of
 * three ([AndroidBuckets.Words.fields]). Back, the bar's or the phone's, returns to the list.
 */
@Composable
private fun BucketPage(b: Bucket, words: AndroidBuckets.Words, onBack: () -> Unit) {
    CommandScreen(title = { Text(words.all(b)) }, onBack = onBack) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("usage-detail"),
        ) {
            item(key = "line") { Line(words.header(b)) }
            itemsIndexed(b.apps, key = { _, a -> a.pkg }) { i, app ->
                SegmentedListItem(
                    shapes = segShapes(i, b.apps.size),
                    colors = segColors(),
                    supportingContent = { Fields(words.fields(b, app)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usage-detail-${app.pkg}"),
                ) { Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** An app's fields in rows of three: each name small, its value under it. */
@Composable
private fun Fields(fields: List<Pair<String, String>>) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        fields.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (name, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
