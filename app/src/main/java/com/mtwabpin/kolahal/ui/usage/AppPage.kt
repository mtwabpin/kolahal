// LAST_UPDATED: [2026-12-24 Thu 16:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.usage

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.PageIntro
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.scripts.ListLoading
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.usage.AndroidBuckets
import com.mtwabpin.kolahal.usage.AndroidBuckets.Bucket
import com.mtwabpin.kolahal.usage.BucketEvents
import com.mtwabpin.kolahal.usage.BucketSource
import com.mtwabpin.kolahal.usage.DataUsage
import com.mtwabpin.kolahal.usage.StorageUsage
import com.mtwabpin.kolahal.usage.UsageLevels.Level

/** What an app's page reads when it opens, for [pkg] in the bucket from [start]: its data, storage and whether it is inactive. */
private class Extras(
    val pkg: String,
    val start: Long,
    val data: DataUsage.Used,
    val storage: StorageUsage.AppSize?,
    val inactive: Boolean?,
)

/**
 * One app's page on the Usage screen, from the [bucket] it was tapped in: its icon and name on top,
 * the bucket under them, then
 * - every field Android gives for it in the bucket, and its opens and longest session where the
 *   event log covers the bucket ([use]);
 * - its time in front in each of the interval's [buckets], as a small chart, the bucket it came
 *   from picked;
 * - the data it used in the bucket's range, on Wi-Fi and mobile (mobile says why when Android 9
 *   doesn't tell);
 * - its storage now, and whether Android marks it inactive now.
 *
 * The data, storage and state are read here, off the main thread, and again when [starts] changes
 * (the window came back). Back returns to the list.
 */
@Composable
internal fun AppPage(
    source: BucketSource,
    app: AndroidBuckets.App,
    bucket: Bucket,
    buckets: List<Bucket>,
    level: Level,
    words: AndroidBuckets.Words,
    use: BucketEvents.Use?,
    starts: Int,
    onBack: () -> Unit,
) {
    val read by produceIo<Extras?>(null, source, app.pkg, bucket.start, bucket.end, starts, what = "Usage app page") {
        Extras(
            app.pkg,
            bucket.start,
            source.data(app.pkg, bucket.start, bucket.end),
            source.storage(app.pkg),
            source.inactive(app.pkg),
        )
    }
    val extras = read?.takeIf { it.pkg == app.pkg && it.start == bucket.start }
    CommandScreen(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PackageIcon(app.pkg, 36.dp, Modifier.padding(end = 12.dp))
                Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        onBack = onBack,
    ) { padding ->
        LazyColumn(
            contentPadding = pageSides().padding(
                top = padding.calculateTopPadding() + LIST_TOP,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("usage-app-page"),
        ) {
            item(key = "line") { PageIntro(words.header(bucket), Modifier.testTag("usage-app-bucket")) }
            item(key = "fields") {
                UsageCard(Modifier.padding(bottom = 12.dp).testTag("usage-app-fields")) { Fields(words.fields(bucket, app, use)) }
            }
            item(key = "chart") {
                ChartCard(
                    caption = "Time in front, per bucket",
                    bars = AndroidBuckets.appBars(buckets, app.pkg),
                    picked = bucket.start,
                    label = { words.barLabel(it.start, level) },
                    spoken = words::barSpoken,
                    onPick = null,
                    tag = "usage-app-bar-",
                    barHeight = 96.dp,
                )
            }
            if (extras == null) item(key = "loading") { ListLoading() }
            else {
                item(key = "data-header") { GroupHeader("Data used in this bucket") }
                rows(
                    "data",
                    listOf(
                        Fact("Wi-Fi", words.wifi(extras.data.wifi), tag = "usage-data-wifi"),
                        Fact("Mobile", words.mobile(extras.data.mobile, Build.VERSION.SDK_INT), tag = "usage-data-mobile"),
                    ),
                )
                item(key = "now-header") { GroupHeader("Now") }
                val size = extras.storage
                rows(
                    "now",
                    listOf(
                        Fact("App size", words.bytes(size?.app), tag = "usage-storage-app"),
                        Fact("User data", words.bytes(size?.data), "Includes the cache", "usage-storage-data"),
                        Fact("Cache", words.bytes(size?.cache), tag = "usage-storage-cache"),
                        Fact(
                            "Inactive",
                            when (extras.inactive) {
                                true -> "Yes"
                                false -> "No"
                                null -> AndroidBuckets.NONE
                            },
                            "Android marks an app inactive when it hasn't been used for a while",
                            "usage-inactive",
                        ),
                    ),
                )
            }
        }
    }
}

/** One row of a page's group: its [name], its [value] at the end, and a [note] under the name. */
private class Fact(val name: String, val value: String, val note: String? = null, val tag: String)

/** [list] as one segmented group, each row's value at its end. */
private fun LazyListScope.rows(key: String, list: List<Fact>) {
    list.forEachIndexed { i, r ->
        item(key = "$key-$i") {
            SegmentedListItem(
                shapes = segShapes(i, list.size),
                colors = segColors(),
                supportingContent = r.note?.let { { Text(it) } },
                trailingContent = { Text(r.value, style = MaterialTheme.typography.bodyMedium) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(r.tag),
            ) { Text(r.name) }
        }
    }
}

/** An app's fields in rows of three: each name small, its value under it. */
@Composable
private fun Fields(fields: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                // A short last row keeps the columns where the rows above have them.
                repeat(3 - row.size) { Column(Modifier.weight(1f)) {} }
            }
        }
    }
}
