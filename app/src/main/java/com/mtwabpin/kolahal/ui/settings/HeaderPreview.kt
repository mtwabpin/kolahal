// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.data.HomeScramble
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.Scramble
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.Header
import com.mtwabpin.kolahal.ui.home.LocalScramble
import com.mtwabpin.kolahal.ui.home.PinnedHeader
import com.mtwabpin.kolahal.ui.home.scrambledMedia
import com.mtwabpin.kolahal.ui.home.scrambledPins
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.tty.TtyHeader
import com.mtwabpin.kolahal.ui.tty.TtyPinned
import com.mtwabpin.kolahal.ui.tty.TtyPreviewFrame

/**
 * A preview of the top of home with the Header page's settings. It shows while the header is on.
 * - It draws the header and the pinned header with the same code and live status as home,
 *   in the terminal's colors; in the tty style, as the grid draws them ([TtyHeader], [TtyPinned])
 *   at the preview's width.
 * - It updates when a setting changes. With `header.pinned` off it has no pinned header, as home.
 * - While home is scrambled (`scramble`), it is too: the pinned lines and what is playing show as
 *   home shows them.
 * - It only shows. Taps and swipes on it do nothing.
 */
@Composable
internal fun HeaderPreview(vm: TerminalViewModel) {
    val config = vm.config
    val version by config.version.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val unlocks by vm.unlocksToday.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val todoCount by vm.todoCount.collectAsStateWithLifecycle()
    // As home reads them (TerminalScreen): scrambled while home is.
    val scrambleSeed by HomeScramble.get(LocalContext.current).seed.collectAsStateWithLifecycle()
    val scramble = remember(scrambleSeed) { scrambleSeed?.let(::Scramble) }
    val showPinned = remember(version) { config[Keys.HEADER_PINNED] }
    val pinned = if (showPinned) vm.pinned.collectAsStateWithLifecycle().value else emptyList()
    val pinnedLines = remember(pinned, scramble) { scramble?.let { scrambledPins(pinned, it) } ?: pinned }
    val playing = if (showPinned) vm.nowPlaying.collectAsStateWithLifecycle().value else null
    val nowPlaying = remember(playing, scramble) { playing?.let { np -> scramble?.let { scrambledMedia(np, it) } ?: np } }
    val tty = remember(version) { HomeStyles.ttyNow(config) }
    val shape = RoundedCornerShape(12.dp)
    val noteStyle = Term.small.copy(color = Term.dim)

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(shape)
            .background(Term.bg)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            // One description for screen readers and a tag for tests. The semantics inside are cleared.
            .clearAndSetSemantics {
                contentDescription = "Preview of the top of home"
                testTag = "header-preview"
            },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            val media = nowPlaying
            val empty = pinnedLines.isEmpty() && media?.showInHeader() != true
            // On home, an empty pinned header takes no space. Here we show a note instead, unless it is off.
            val nothing = @Composable {
                if (showPinned) Text(
                    "Nothing playing or pinned",
                    style = noteStyle,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
            // The header says that home is scrambled, as on home.
            if (tty) CompositionLocalProvider(LocalScramble provides scramble) {
                TtyPreviewFrame {
                    TtyHeader(
                        status = status,
                        unlocks = unlocks,
                        profiles = profiles,
                        todoCount = todoCount,
                        config = config,
                        version = version,
                        onTarget = {},
                        onProfileTap = {},
                        onSwipeDown = {},
                        preview = true,
                    )
                    if (!empty) TtyPinned(
                        nowPlaying = media,
                        lines = pinnedLines,
                        config = config,
                        version = version,
                        onMediaToggle = {},
                        onMediaNext = {},
                        onPinTap = {},
                        onPinLongPress = {},
                        onRefresh = {},
                        onMediaLongPress = {},
                    )
                }
                if (empty) nothing()
            } else {
                CompositionLocalProvider(LocalScramble provides scramble) {
                    Header(
                        status = status,
                        unlocks = unlocks,
                        profiles = profiles,
                        todoCount = todoCount,
                        config = config,
                        version = version,
                        onTarget = {},
                        onProfileTap = {},
                        onSwipeDown = {},
                        preview = true,
                    )
                }
                if (empty) nothing() else PinnedHeader(
                    nowPlaying = media,
                    lines = pinnedLines,
                    config = config,
                    version = version,
                    onMediaToggle = {},
                    onMediaNext = {},
                    onPinTap = {},
                    onPinLongPress = {},
                )
            }
        }
        // This layer sits on top, so touches reach it and not the parts below. It consumes nothing,
        // so the page can still scroll from here.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        )
    }
}
