// LAST_UPDATED: [2026-12-24 Thu 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles

/**
 * What a whole page says when it has nothing to list: its [picture], the [title], at most one [line] under it, and
 * [actions] (a button) under that, centered. Every such page uses it. A part of a page with
 * nothing in it says so with a line ([EmptyNote]), and so does a search that finds nothing ([NoMatchNote]).
 * - The picture is left out in a short window and in the TTY style ([EmptyPicture.shows]).
 * - [bottom] is the room under it, before what the page has there.
 */
@Composable
internal fun EmptyPage(
    picture: EmptyPicture,
    title: String,
    line: String?,
    modifier: Modifier = Modifier,
    bottom: Dp = 24.dp,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val pictured = showsEmptyPicture()
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = if (pictured) 48.dp else 24.dp, bottom = bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (pictured) {
            EmptyPictureArt(picture, Modifier.testTag(EMPTY_PICTURE_TAG))
            Spacer(Modifier.height(20.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (line != null) Text(
            line,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 6.dp)
                .widthIn(max = 280.dp),
        )
        if (actions != null) {
            Spacer(Modifier.height(20.dp))
            actions()
        }
    }
}

/** The test tag of an empty page's picture. */
internal const val EMPTY_PICTURE_TAG = "empty-picture"

/** Whether an empty page here has its picture ([EmptyPicture.shows]). The window's size is without the keyboard. */
@Composable
private fun showsEmptyPicture(): Boolean {
    val context = LocalContext.current
    val tty = remember { HomeStyles.ttyNow(Config.get(context)) }
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return EmptyPicture.shows(window.value, tty)
}
