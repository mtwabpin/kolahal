// LAST_UPDATED: [2026-12-23 Wed 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.terminal.LivePreview
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.theme.Term

/**
 * Tells the user that home shows a preview of the typed line, not the settings in use.
 * It sits right above the prompt, where the user is looking, in the theme's solid color.
 * Its text size stays fixed while a font size is being previewed.
 */
@Composable
internal fun LivePreviewBand(live: LivePreview?) {
    // Keep the last text while the band slides away.
    val shown = lastShown(live)
    PromptBand(live != null, "Preview: ${shown?.label}  ·  Enter to apply", "live-preview")
}

/**
 * Whether home shows the band that asks to make Kolahal the home app ([DefaultHomeBand], [com.mtwabpin.kolahal.ui.tty.TtyDefaultHomeBand]):
 * while it isn't ([isHome]), and only where this user can choose it ([canBeHome]). A work profile, a private space
 * or a clone can't: Android chooses the home app in the personal profile. With `home.ask-default` off ([ask]),
 * never.
 */
internal fun showsHomeBand(isHome: Boolean, canBeHome: Boolean, ask: Boolean = true): Boolean =
    ask && !isHome && canBeHome

/**
 * Tells the user that Kolahal is not the phone's home app, in the same kind of band.
 * A tap ([onClick]) asks Android to make Kolahal the home app. The band goes away once it is.
 * "Tap to make it" is joined by no-break spaces, so on a narrow screen it goes to a second line whole.
 */
@Composable
internal fun DefaultHomeBand(visible: Boolean, onClick: () -> Unit) =
    PromptBand(
        visible,
        "Kolahal isn't your home app  ·  Tap to make it",
        "default-home",
        onClick,
        "make Kolahal the home app"
    )

/**
 * A band right above the prompt, in the theme's solid color, that slides in and out. One that
 * takes a tap ([onClick]) is at least 48 dp tall and wraps onto two lines when it must.
 */
@Composable
private fun PromptBand(
    visible: Boolean,
    text: String,
    tag: String,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(expandFrom = Alignment.Bottom),
        exit = shrinkVertically(shrinkTowards = Alignment.Bottom),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.heightIn(min = 48.dp) else Modifier)
                .background(Term.prompt)
                .then(
                    if (onClick != null) Modifier.clickable(
                        onClickLabel = clickLabel,
                        role = Role.Button,
                        onClick = onClick
                    ) else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag(tag)
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                color = Term.bg,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                textAlign = if (onClick != null) TextAlign.Center else TextAlign.Unspecified,
                maxLines = if (onClick != null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
