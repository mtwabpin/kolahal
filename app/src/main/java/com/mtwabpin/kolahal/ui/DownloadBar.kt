// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.script.ComingData
import com.mtwabpin.kolahal.script.PluginDownloads
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The test tag of a bar that shows a download ([DownloadBar]). */
internal const val DOWNLOAD_BAR_TAG = "download-bar"

/** A download that is over sooner than this never shows a bar. */
internal const val DOWNLOAD_SHOWS_MS = 400L

/** How far the install or the update of the one with [key] is ([PluginDownloads]), once it has lasted a moment. Null for none. */
@Composable
internal fun rememberDownload(key: String?): PluginDownloads.Progress? {
    if (key == null) return null
    val now by remember(key) { PluginDownloads.all.map { it[key] }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(PluginDownloads.all.value[key])
    val lasting = rememberLasting(now != null, DOWNLOAD_SHOWS_MS)
    return now.takeIf { lasting }
}

/** [DownloadBar] of a plugin that is installed or updated, for the row, card or sheet of it. */
@Composable
internal fun DownloadBar(progress: PluginDownloads.Progress, modifier: Modifier = Modifier, words: Color = LocalContentColor.current, accent: Color = MaterialTheme.colorScheme.primary) =
    DownloadBar(progress.verb, progress.amount, progress.filled, modifier, words, accent)

/**
 * A download where it was asked for: [text] and, at the end of its line, how much is here ([amount], "" for nothing to say), over
 * the app's wavy progress. That runs along while [share] (0 to 1) is null. In [words] and [accent], for a tinted card.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadBar(
    text: String,
    amount: String,
    share: Float?,
    modifier: Modifier = Modifier,
    words: Color = LocalContentColor.current,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    Column(modifier.fillMaxWidth().testTag(DOWNLOAD_BAR_TAG).semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, Modifier.weight(1f), words, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Digits of one width: the words beside them stand still.
            if (amount.isNotEmpty()) Text(amount, color = words, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        val wide = Modifier.fillMaxWidth()
        if (share == null) LinearWavyProgressIndicator(wide, color = accent)
        else {
            val drawn by animateFloatAsState(share, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "share")
            LinearWavyProgressIndicator(progress = { drawn }, modifier = wide, color = accent)
        }
    }
}

/**
 * Where the next data of a plugin is ([ComingData]): a [DownloadBar] while it comes, and why it doesn't with the button that
 * starts it at once ([onStart]) otherwise. A screen reader says the words as they change, not the numbers.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComingBar(data: ComingData, modifier: Modifier = Modifier, onStart: () -> Unit) {
    val button = data.button
    if (button == null) return DownloadBar(data.text, data.amount, data.share, modifier.semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.colorScheme.onSurfaceVariant)
    val size = ButtonDefaults.ExtraSmallContainerHeight
    Row(
        modifier.fillMaxWidth().testTag(DOWNLOAD_BAR_TAG),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.text,
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        FilledTonalButton(
            onStart,
            shapes = ButtonDefaults.shapesFor(size),
            contentPadding = ButtonDefaults.contentPaddingFor(size),
            modifier = Modifier.heightIn(min = size),
        ) { Text(button, style = ButtonDefaults.textStyleFor(size)) }
    }
}
