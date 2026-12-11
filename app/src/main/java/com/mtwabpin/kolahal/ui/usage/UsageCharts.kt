// LAST_UPDATED: [2026-12-12 Sat 01:52]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.usage

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.ui.arrival
import com.mtwabpin.kolahal.ui.home.AppIcons
import com.mtwabpin.kolahal.ui.widgets.olderBars
import com.mtwabpin.kolahal.usage.AndroidBuckets
import com.mtwabpin.kolahal.usage.BucketEvents
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The widest a bar's slot gets: with few buckets (a year's two) the bars stay bars, not slabs. */
private val SLOT_MAX = 72.dp

/** The widest a bar gets in its slot. */
private val BAR_MAX = 32.dp

/** The card the charts and the timeline sit on: rounded, in the rows' raised color. */
@Composable
internal fun UsageCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)) { content() }
    }
}

/** A chart on its card, with its [caption] over it ([BarChart]). */
@Composable
internal fun ChartCard(
    caption: String,
    bars: List<AndroidBuckets.Bar>,
    picked: Long?,
    label: (AndroidBuckets.Bar) -> String,
    spoken: (AndroidBuckets.Bar) -> String,
    onPick: ((Long) -> Unit)?,
    tag: String,
    barHeight: Dp = 140.dp,
) {
    UsageCard {
        Text(
            caption,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(bottom = 8.dp)
                .testTag("usage-chart-caption"),
        )
        BarChart(bars, picked, label, spoken, onPick, tag, barHeight)
    }
}

/**
 * A bar for each of [bars], the oldest first, on a Canvas: round at the top, square at the baseline.
 * - The [picked] bar is in the primary color, the others lighter. An open bucket's bar is lighter
 *   still, with a dashed edge: Android is still filling it.
 * - One guide line at a round time ([AndroidBuckets.guide]), its time at its left.
 * - Under each bar its [label]. A screen reader hears each bar as [spoken].
 * - With [onPick], each bar is a tab: a tap picks its bucket. Without, the bars only show.
 * - With few bars each keeps a slot of at most [SLOT_MAX], the chart centered.
 */
@Composable
internal fun BarChart(
    bars: List<AndroidBuckets.Bar>,
    picked: Long?,
    label: (AndroidBuckets.Bar) -> String,
    spoken: (AndroidBuckets.Bar) -> String,
    onPick: ((Long) -> Unit)?,
    tag: String,
    barHeight: Dp,
) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = olderBars(primary)
    val hairline = MaterialTheme.colorScheme.outlineVariant
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val guideStyle = MaterialTheme.typography.labelSmall.copy(color = quiet)
    val max = bars.maxOfOrNull { it.value } ?: 0L
    val guide = AndroidBuckets.guide(max)
    val guideText = guide?.let { AndroidBuckets.Words(true, 0L).span(it) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier
                .widthIn(max = SLOT_MAX * bars.size.coerceAtLeast(1))
                .fillMaxWidth()
                .drawBehind {
                    val tall = barHeight.toPx()
                    val line = 1.dp.toPx()
                    if (guide != null && max > 0 && guideText != null) {
                        val y = tall * (1f - guide.toFloat() / max)
                        drawLine(
                            hairline,
                            Offset(0f, y),
                            Offset(size.width, y),
                            strokeWidth = line,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                        )
                        val text = measurer.measure(guideText, guideStyle)
                        drawText(text, topLeft = Offset(0f, (y - text.size.height - 2.dp.toPx()).coerceAtLeast(0f)))
                    }
                    drawLine(hairline, Offset(0f, tall), Offset(size.width, tall), strokeWidth = line)
                },
        ) {
            bars.forEach { bar ->
                val selected = bar.start == picked
                // The picked bar and its label take their color on, and the one before gives it back.
                val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
                val color by animateColorAsState(if (selected) primary else muted, spec, label = "bar")
                val labelColor by animateColorAsState(if (selected) primary else quiet, spec, label = "bar label")
                val pick = onPick?.let { Modifier.selectable(selected, role = Role.Tab, onClick = { it(bar.start) }) }
                    ?: Modifier
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .then(pick)
                        .semantics(mergeDescendants = true) { contentDescription = spoken(bar) }
                        .testTag("$tag${bar.start}"),
                ) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                    ) {
                        val wide = minOf(size.width * 0.6f, BAR_MAX.toPx())
                        val left = (size.width - wide) / 2
                        val high = if (bar.value > 0) maxOf(bar.height * size.height, 2.dp.toPx()) else 0f
                        if (high > 0f) {
                            val round = CornerRadius(minOf(8.dp.toPx(), wide / 2, high))
                            val path = Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        Rect(left, size.height - high, left + wide, size.height),
                                        topLeft = round,
                                        topRight = round,
                                    )
                                )
                            }
                            if (bar.open) {
                                drawPath(path, color.copy(alpha = color.alpha * 0.4f))
                                drawPath(
                                    path,
                                    color,
                                    style = Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                                    ),
                                )
                            } else drawPath(path, color)
                        }
                    }
                    Text(
                        label(bar),
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Clip,
                        // The bar's description says it in full.
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}

/** An app's share of its bucket's time in front, from 0 to 1: a thin bar under its row's words. */
@Composable
internal fun ShareBar(share: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        if (share > 0f) Box(
            Modifier
                .fillMaxWidth(share.coerceIn(0.01f, 1f))
                .height(4.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

/**
 * A Day bucket's timeline on its card ([BucketEvents.timeline]): a strip of the bucket's 24 hours,
 * a colored stretch for each session of its top apps, "Other" for the rest, nothing while the screen
 * was off; the hours under it in UTC, and the key. [names] are the apps' names by package.
 */
@Composable
internal fun TimelineCard(timeline: BucketEvents.Timeline, names: Map<String, String>, words: AndroidBuckets.Words) {
    val scheme = MaterialTheme.colorScheme
    val inks = listOf(scheme.primary, scheme.secondary, scheme.tertiary, scheme.onSurface, scheme.onSurfaceVariant)
    val other = scheme.outlineVariant
    val track = scheme.surfaceContainerHighest
    fun ink(pkg: String?): Color = pkg?.let { inks.getOrNull(timeline.apps.indexOf(it)) } ?: other
    val first = timeline.ticks.firstOrNull()?.hour
    UsageCard(Modifier.testTag("usage-timeline")) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .semantics {
                    contentDescription = "Timeline of the apps' sessions in this bucket, " +
                            "from ${first?.let(words::hour) ?: ""} UTC, a day long"
                }
        ) {
            drawRect(track)
            val least = 1.dp.toPx()
            timeline.segments.forEach { s ->
                val x = s.from * size.width
                val wide = maxOf((s.to - s.from) * size.width, least)
                drawRect(ink(s.pkg), topLeft = Offset(x, 0f), size = Size(wide, size.height))
            }
            timeline.ticks.forEach { t ->
                drawLine(
                    scheme.surfaceContainerHigh,
                    Offset(t.at * size.width, 0f),
                    Offset(t.at * size.width, size.height),
                    strokeWidth = least,
                )
            }
        }
        // Each hour centred on its tick, kept inside the card: the last tick sits near the right edge.
        Layout(
            content = {
                timeline.ticks.forEach { t ->
                    Text(
                        words.hour(t.hour),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        ) { measurables, constraints ->
            val labels = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
            val width = constraints.maxWidth
            layout(width, labels.maxOfOrNull { it.height } ?: 0) {
                labels.forEachIndexed { i, label ->
                    val x = (timeline.ticks[i].at * width - label.width / 2f).roundToInt()
                    label.placeRelative(x.coerceIn(0, maxOf(0, width - label.width)), 0)
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            timeline.apps.forEach { pkg -> Key(ink(pkg), names[pkg] ?: pkg) }
            if (timeline.other) Key(other, "Other")
        }
    }
}

/** One entry of the timeline's key: its color, and the name. */
@Composable
private fun Key(color: Color, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Icons of packages, by package and size: an app without a launcher entry (a system app) has none in [AppIcons]. */
private val packageIcons = LruCache<String, ImageBitmap>(64)

/**
 * The icon of the package [pkg] at [size]: the app list's icon ([AppIcons]) where the app has one,
 * else Android's icon for the package, else Android's default app icon. An empty space of the same
 * size while it loads. It loads off the main thread, and then fades in.
 */
@Composable
internal fun PackageIcon(pkg: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val icon by produceState<ImageBitmap?>(packageIcons.get("$pkg@$px"), pkg, px) {
        if (value == null) value = withContext(Dispatchers.IO) { loadIcon(context.applicationContext, pkg, px) }
    }
    val bitmap = icon
    // An icon read from its file fades in; one from the cache shows at once.
    val arrival = Modifier.arrival(bitmap != null)
    if (bitmap == null) Box(modifier.size(size)) else Image(bitmap, contentDescription = null, modifier = modifier.size(size).then(arrival))
}

private fun loadIcon(context: Context, pkg: String, px: Int): ImageBitmap? {
    val key = "$pkg@$px"
    packageIcons.get(key)?.let { return it }
    val icon = installedIcon(context, pkg, px)
        // A package Kolahal can't see (no launcher entry, hidden by package visibility): Android's default icon.
        ?: runCatching { context.packageManager.defaultActivityIcon.toBitmap(px, px).asImageBitmap() }.getOrNull()
    if (icon != null) packageIcons.put(key, icon)
    return icon
}

/**
 * The icon of the package [pkg] at [px] pixels where Kolahal sees it installed, as [PackageIcon]
 * draws it: the app list's icon ([AppIcons], with a work or private space app's badge), the
 * personal app's where several profiles have it ([AppRepository.byPackage]), else Android's icon
 * for the package. Null for a package that isn't installed, or that Kolahal can't see (an app of a
 * locked private space, one hidden by package visibility). It blocks: call it off the main thread.
 */
internal fun installedIcon(context: Context, pkg: String, px: Int): ImageBitmap? {
    val entry = runCatching { AppRepository.get(context).byPackage()[pkg] }.getOrNull()
    return entry?.let { AppIcons.load(context, it, px) }
        ?: runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap() }.getOrNull()
}
