// LAST_UPDATED: [2026-12-25 Fri 00:39]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.usage

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.PageWay
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.PageIntro
import com.mtwabpin.kolahal.ui.TitleAndValue
import com.mtwabpin.kolahal.ui.openUsageAccess
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberPageMotion
import com.mtwabpin.kolahal.ui.scripts.ListLoading
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import com.mtwabpin.kolahal.usage.AndroidBucketSource
import com.mtwabpin.kolahal.usage.AndroidBuckets
import com.mtwabpin.kolahal.usage.AndroidBuckets.Bucket
import com.mtwabpin.kolahal.usage.BucketEvents
import com.mtwabpin.kolahal.usage.BucketSource
import com.mtwabpin.kolahal.usage.UsageLevels.Level
import java.util.Locale

/** The line under the title: what the screen shows. */
internal const val USAGE_LINE = "Android's buckets, as Android keeps them. Times in UTC."

/** The lines over the access button: what the screen shows once usage access is allowed. */
internal const val USAGE_ACCESS_LINE =
    "With usage access, this shows your screen time and apps for each day, week, month and year " +
            "as Android records them, with how often you opened each app, its data and its storage."

/** The interval picker's words for each of Android's intervals. */
internal fun intervalLabel(level: Level): String = when (level) {
    Level.DAYS -> "Day"
    Level.WEEKS -> "Week"
    Level.MONTHS -> "Month"
    Level.YEARS -> "Year"
}

/**
 * Usage (`gui usage`), in its window of its own ([UsageActivity]): Android's own usage buckets, as
 * Android keeps them ([AndroidBuckets]), in UTC. Back on the list closes the window ([onClose]).
 * - Day, Week, Month or Year, in the bar at the bottom, picks Android's interval. A chart has a bar for each of its buckets,
 *   the oldest first: its screen-on time. A tap on a bar picks that bucket; the newest is picked first.
 * - Under the chart, the picked bucket: its range, its screen-on time, unlocks, screen-ons and
 *   screen-off time; then its apps by time in front, the [AndroidBuckets.TOP] first, and "All N apps",
 *   which shows the rest in place. Where Android's event log covers the bucket, each app says how
 *   often it was opened, and a Day bucket has a timeline ([BucketEvents]).
 * - A tap on an app opens its page ([AppPage]). Back returns to the list, as it was.
 * - Without usage access, what the screen shows with it, and the button that asks for it.
 * - [source] reads everything: Android's, or a test's ([BucketSource]). The personal profile only.
 *
 * `usage` and the Screen time card count from local midnight instead; this screen doesn't change them.
 */
@Composable
internal fun UsageScreen(onClose: () -> Unit, source: BucketSource? = null) {
    val context = LocalContext.current
    val read = remember(source) { source ?: AndroidBucketSource(context) }
    UsagePages(read, onBack = onClose)
}

/** What was read for one interval: its [buckets], the newest first, and [now], when. */
internal class Shown(val level: Level, val buckets: List<Bucket>, val now: Long)

/** Where Android's event log starts ([at]; null: it has nothing), once that is known. */
private class Oldest(val at: Long?)

/** The list, or the page of the app tapped on it. */
@Composable
private fun UsagePages(source: BucketSource, onBack: () -> Unit) {
    val context = LocalContext.current
    // Asked again when the screen comes back, as from Android's page where usage access is allowed.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val granted = remember(lifecycle, source) { source.granted() }
    // Counts the window's starts: it stays in Recents, so each return (from Recents, or `gui usage`) reads again.
    var starts by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { starts++ }
    var level by rememberSaveable { mutableStateOf(Level.DAYS) }
    // The picked bucket, by its start; null: the newest.
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    // Whether the picked bucket shows all its apps.
    var expanded by rememberSaveable { mutableStateOf(false) }
    // The app whose page is open, by its package; null: the list.
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept here, so the list is where it was when an app's page closes.
    val listState = rememberLazyListState()

    // One read of the interval: every bucket's numbers come from it.
    val read by produceIo<Shown?>(null, source, level, granted, starts, what = "Usage buckets") {
        if (!granted) null
        else {
            val now = System.currentTimeMillis()
            Shown(level, AndroidBuckets.buckets(source.read(level), source::name), now)
        }
    }
    val oldest by produceIo<Oldest?>(null, source, granted, starts, what = "Usage event log") {
        if (!granted) null else Oldest(source.oldestEvent())
    }
    // The last read stays while the next one runs, also when another interval is picked: the rows then move to
    // their places in the new one rather than going and coming back. What shows follows its own interval.
    val shown = read?.takeIf { granted }
    val bucket = shown?.buckets?.let { list -> list.firstOrNull { it.start == picked } ?: list.firstOrNull() }
    val covered = bucket != null && oldest != null && BucketEvents.covers(oldest?.at, bucket)
    // The events of the picked bucket alone, and only where the log covers it.
    val use by produceIo<BucketEvents.Use?>(null, source, bucket, covered, starts, what = "Usage events") {
        if (bucket == null || !covered) null
        else BucketEvents.use(source.events(BucketEvents.readFrom(bucket), bucket.end), bucket)
    }
    val bucketUse = use?.takeIf { covered && it.start == bucket?.start }

    val clock24 = rememberClock24()
    val words = remember(clock24, shown?.now) {
        AndroidBuckets.Words(clock24, shown?.now ?: System.currentTimeMillis(), Locale.getDefault())
    }

    val app = page?.let { pkg -> bucket?.apps?.firstOrNull { it.pkg == pkg } }
    // The bucket read now doesn't have the app (a new day began meanwhile): the list shows, and the page is closed,
    // or it would open by itself with the next bucket that has the app.
    LaunchedEffect(bucket, app) { if (bucket != null && app == null) page = null }
    // The same OpenApp while what it holds is the same: a new one at each recomposition would be a new target
    // for the page's motion, and one during the slide drops the list going out.
    val open = remember(app, bucket, shown) { if (app != null && bucket != null && shown != null) OpenApp(app, bucket, shown) else null }
    // An app's page comes in from the side as Settings' pages do, and Back takes it out.
    val motion = rememberPageMotion()
    AnimatedContent(
        targetState = open,
        contentKey = { it != null },
        transitionSpec = { motion.transform(if (targetState != null) PageWay.FORWARD else PageWay.BACK) },
        label = "usage page",
    ) { opened ->
        if (opened != null) AppPage(
            source = source,
            app = opened.app,
            bucket = opened.bucket,
            buckets = opened.shown.buckets,
            level = opened.shown.level,
            words = words,
            use = bucketUse,
            starts = starts,
            onBack = { page = null },
        )
        else UsageList(
            granted = granted,
            level = level,
            shown = shown,
            bucket = bucket,
            use = bucketUse,
            // Said only once the log is known, and the bucket isn't covered.
            eventsNote = if (bucket != null && oldest != null && !covered) words.eventsNote(oldest?.at) else null,
            expanded = expanded,
            words = words,
            listState = listState,
            onLevel = {
                level = it
                picked = null
                expanded = false
            },
            onPick = {
                picked = it
                expanded = false
            },
            onExpand = { expanded = true },
            onApp = { page = it.pkg },
            onAsk = { openUsageAccess(context) },
            onBack = onBack,
        )
    }
}

/** The app whose page is open, with the [bucket] and the read ([shown]) it is in. */
private class OpenApp(val app: AndroidBuckets.App, val bucket: Bucket, val shown: Shown)

/**
 * The list: the line under the title, the chart of [shown]'s buckets, then the
 * picked [bucket]: its numbers, its apps ([use] has their opens) and, for a day, its timeline. The
 * interval picker is in the bar at the bottom: [level] is the one picked there, while [shown] can be the
 * interval before it until the new one is read. Without
 * usage access ([granted]) what the screen shows with it, and the button that asks for it ([onAsk]).
 */
@Composable
private fun UsageList(
    granted: Boolean,
    level: Level,
    shown: Shown?,
    bucket: Bucket?,
    use: BucketEvents.Use?,
    eventsNote: String?,
    expanded: Boolean,
    words: AndroidBuckets.Words,
    listState: LazyListState,
    onLevel: (Level) -> Unit,
    onPick: (Long) -> Unit,
    onExpand: () -> Unit,
    onApp: (AndroidBuckets.App) -> Unit,
    onAsk: () -> Unit,
    onBack: () -> Unit,
) {
    CommandScreen(
        title = { Text("Usage") },
        onBack = onBack,
        // Day, Week, Month and Year, at the bottom within reach. Without usage access there is nothing to pick.
        actions = if (granted) {
            {
                ConnectedChoices(
                    Level.entries.map { it.name },
                    level.name,
                    tagPrefix = "usage-interval ",
                    label = { intervalLabel(Level.valueOf(it)) },
                ) { onLevel(Level.valueOf(it)) }
            }
        } else null,
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = pageSides().padding(
                top = padding.calculateTopPadding() + LIST_TOP,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("usage-list"),
        ) {
            item(key = "line") { PageIntro(USAGE_LINE) }
            if (!granted) {
                item(key = "what") { PageIntro(USAGE_ACCESS_LINE, Modifier.testTag("usage-no-access-line")) }
                item(key = "access") {
                    AccessNeeded(Accesses.USAGE, { onAsk() }, Modifier.padding(horizontal = 16.dp))
                }
                return@LazyColumn
            }
            when {
                shown == null -> animatedItem(key = "loading") { ListLoading() }
                shown.buckets.isEmpty() || bucket == null -> animatedItem(key = "empty") {
                    EmptyPage(EmptyPicture.USAGE, "No usage data", "Android has nothing recorded yet")
                }
                else -> {
                    animatedItem(key = "chart") {
                        ChartCard(
                            caption = words.caption(shown.buckets),
                            bars = AndroidBuckets.bars(shown.buckets),
                            picked = bucket.start,
                            label = { words.barLabel(it.start, shown.level) },
                            spoken = words::barSpoken,
                            onPick = onPick,
                            tag = "usage-bar-",
                        )
                    }
                    animatedItem(key = "picked") { Picked(bucket, words) }
                    apps(bucket, use, expanded, words, onExpand, onApp)
                    if (eventsNote != null) animatedItem(key = "events-note") { PageHint(eventsNote, top = 8.dp) }
                    if (shown.level == Level.DAYS && use != null && use.sessions.isNotEmpty()) {
                        animatedItem(key = "timeline-header") { GroupHeader("Timeline") }
                        animatedItem(key = "timeline") {
                            val timeline = remember(use, bucket) {
                                BucketEvents.timeline(use, bucket.apps.map { it.pkg }, bucket.start)
                            }
                            TimelineCard(timeline, names = bucket.apps.associate { it.pkg to it.name }, words = words)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The picked bucket under the chart: its range (a heading), its screen-on time large, and beside it
 * the phone's numbers Android gives for it. Picking another bucket cross-fades the two.
 */
@Composable
private fun Picked(picked: Bucket, words: AndroidBuckets.Words) {
    // Another bucket's numbers cross-fade with these.
    AnimatedContent(
        targetState = picked,
        contentKey = { it.start },
        transitionSpec = fadeSwap(),
        label = "picked bucket",
    ) { b -> PickedNumbers(b, words) }
}

/** The numbers of [Picked]'s bucket [b]. */
@Composable
private fun PickedNumbers(b: Bucket, words: AndroidBuckets.Words) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
        Text(
            words.header(b),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .semantics { heading() }
                .testTag("usage-bucket-header"),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            // One node: "Screen on, 6h 12m".
            Column(
                Modifier
                    .alignBy(LastBaseline)
                    .semantics(mergeDescendants = true) {}
                    .testTag("usage-screen-time")
            ) {
                Text(
                    words.screenLabel(b),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    words.span(b.screenTime),
                    style = MaterialTheme.typography.headlineLarge,
                )
            }
            // The last line of each on one baseline.
            Column(Modifier.weight(1f).alignBy(LastBaseline), horizontalAlignment = Alignment.End) {
                words.facts(b).forEach {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * An app's row in the list, by its package alone: the same app has the same row in every bucket and
 * interval, so picking another bar moves the rows to their new places rather than drawing new ones.
 */
internal fun appKey(app: AndroidBuckets.App): String = "app:" + app.pkg

/**
 * The picked bucket's apps in one group, by time in front: each with its icon, its time, the line
 * under it and its share of the bucket's time in front. The [AndroidBuckets.TOP] first, then "All N
 * apps", which shows the rest in place ([onExpand]); with [expanded], every app. A tap on an app
 * opens its page ([onApp]).
 */
private fun LazyListScope.apps(
    b: Bucket,
    use: BucketEvents.Use?,
    expanded: Boolean,
    words: AndroidBuckets.Words,
    onExpand: () -> Unit,
    onApp: (AndroidBuckets.App) -> Unit,
) {
    if (b.apps.isEmpty()) {
        animatedItem(key = "no-apps") {
            SegmentedListItem(
                shapes = segShapes(0, 1),
                colors = segColors(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("No apps", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        return
    }
    val rows = if (expanded) b.apps else b.top
    val more = !expanded && b.apps.size > rows.size
    val count = rows.size + if (more) 1 else 0
    animatedItemsIndexed(rows, key = { _, a -> appKey(a) }) { i, app ->
        // Opens are known only where the event log covers the bucket ([use]); 0 there is none.
        val opens = use?.let { it.opens[app.pkg] ?: 0 }
        SegmentedListItem(
            onClick = { onApp(app) },
            shapes = segShapes(i, count),
            colors = segColors(),
            leadingContent = { PackageIcon(app.pkg, 40.dp) },
            supportingContent = {
                Column {
                    Text(words.summary(b, app, opens), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    ShareBar(AndroidBuckets.share(app, b), Modifier.padding(top = 6.dp))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("usage-app-${app.pkg}"),
        ) {
            TitleAndValue(
                title = { Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                value = {
                    Text(
                        words.span(app.inFront),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
    if (more) animatedItem(key = "all") {
        SegmentedListItem(
            onClick = onExpand,
            shapes = segShapes(count - 1, count),
            colors = segColors(),
            trailingContent = {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("usage-all"),
        ) { Text(words.all(b), color = MaterialTheme.colorScheme.primary) }
    }
}
