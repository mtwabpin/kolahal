// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.script.PluginDownloads
import com.mtwabpin.kolahal.terminal.commands.UpdateCommands
import com.mtwabpin.kolahal.ui.DOWNLOAD_SHOWS_MS
import com.mtwabpin.kolahal.ui.rememberLasting
import com.mtwabpin.kolahal.ui.theme.Term
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val MB = 1024 * 1024

/**
 * Shows the download that `update install` is running, if there is one.
 * The progress is read here, so only this line redraws, not all of home.
 */
@Composable
internal fun UpdateProgressLine() {
    val progress by UpdateCommands.progress.collectAsStateWithLifecycle()
    progress?.let { UpdateProgressLine(it) }
}

/** Shows "Downloading update  4 MB / 10 MB  40%" above a progress bar, like [NowPlayingLine]. */
@Composable
internal fun UpdateProgressLine(progress: UpdateCommands.Progress) = ProgressLine(
    "Downloading update",
    "${progress.downloaded / MB} MB / ${progress.total / MB} MB  ${progress.percent}%",
    progress.percent / 100f,
    "update-progress",
)

/** The plugin or shader that you install or update now ([PluginDownloads]), as [UpdateProgressLine] shows an update: "Downloading Learn  12 MB / 28 MB  43%". */
@Composable
internal fun PluginDownloadLine() {
    val progress = rememberFirstDownload() ?: return
    PluginDownloadLine(progress)
}

@Composable
internal fun PluginDownloadLine(progress: PluginDownloads.Progress) =
    ProgressLine("${progress.verb} ${progress.title}", progress.figures, progress.filled, PLUGIN_PROGRESS_TAG)

/** The test tag of the line above the prompt that says how far a plugin's download is, in both styles. */
internal const val PLUGIN_PROGRESS_TAG = "plugin-progress"

/** The first of what you install or update now, once it has lasted a moment. Null for none. */
@Composable
internal fun rememberFirstDownload(): PluginDownloads.Progress? {
    val first by remember { PluginDownloads.all.map { it.values.firstOrNull() }.distinctUntilChanged() }.collectAsStateWithLifecycle(null)
    val lasting = rememberLasting(first != null, DOWNLOAD_SHOWS_MS)
    return first.takeIf { lasting }
}

/** [text] and, at the end of its line, [figures], above a progress bar with the [share] of it that is done. Without one the bar is empty. */
@Composable
private fun ProgressLine(text: String, figures: String, share: Float?, tag: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                text,
                style = Term.small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                figures,
                style = Term.small,
                maxLines = 1
            )
        }
        ProgressTrack(share ?: 0f)
    }
}
