// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.smallFloating
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** Fades out while home shows through Settings. It stays visible if it is the setting being changed ([keep]). */
@Composable
internal fun PeekFade(
    peek: TerminalViewModel.Peek?,
    modifier: Modifier = Modifier,
    keep: Boolean = false,
    content: @Composable () -> Unit,
) {
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (peek == null || keep) 1f else 0f, tween(PEEK_FADE_MS), label = "fade",
    )
    Box(modifier.graphicsLayer { this.alpha = alpha }) { content() }
}

/** How long the fade between Settings and home takes when a peek starts or ends. */
internal const val PEEK_FADE_MS = 220

/** A press on the eye shorter than this is a tap. A tap tells the user to hold, instead of flashing home. */
private const val PEEK_HOLD_MS = 150L

/** What a tap on the eye says ([PeekButton]). */
internal const val HOLD_THE_EYE = "Hold the eye to see the home screen"

/**
 * The eye button, at the bottom of the page. Home shows while the user holds it. A tap ([onTap]) says so ([HOLD_THE_EYE]).
 * - A Material icon button in the page's bar, beside its search: it ripples and changes shape while
 *   pressed, and a screen reader hears a button. Its press, read from its interactions, is the hold.
 * - [floating]: a small floating button at the bottom end instead, for a page with no bar (a
 *   Settings page): a bar for the eye alone would be a row for one button.
 * - The tap at the end of a hold does nothing.
 */
@Composable
internal fun PeekButton(onHold: (Boolean) -> Unit, onTap: () -> Unit, modifier: Modifier = Modifier, floating: Boolean = false) {
    val interactions = remember { MutableInteractionSource() }
    val hold by rememberUpdatedState(onHold)
    // True once this press has shown home. A new press sets it back.
    var held by remember { mutableStateOf(false) }
    // True while home shows by this button.
    var showing by remember { mutableStateOf(false) }
    // Leaving the page during a hold (Back) ends the effect below before it is told of the release.
    DisposableEffect(Unit) { onDispose { if (showing) hold(false) } }
    LaunchedEffect(interactions) {
        var wait: Job? = null
        interactions.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> {
                    held = false
                    wait?.cancel()
                    wait = launch {
                        delay(PEEK_HOLD_MS.milliseconds)
                        held = true
                        showing = true
                        hold(true)
                    }
                }

                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    wait?.cancel()
                    showing = false
                    if (held) hold(false)
                }
            }
        }
    }
    if (floating) SmallFloatingActionButton(
        onClick = { if (!held) onTap() },
        interactionSource = interactions,
        modifier = modifier.smallFloating(),
    ) {
        Icon(painterResource(R.drawable.ic_visibility), contentDescription = "Hold to see the home screen")
    } else IconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = { if (!held) onTap() },
        interactionSource = interactions,
        modifier = modifier,
    ) {
        Icon(
            painterResource(R.drawable.ic_visibility),
            contentDescription = "Hold to see the home screen",
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

/** The hint at the top while home shows through Settings: it fades in and out with the page. */
@Composable
internal fun PeekHint(visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(
        visible,
        modifier,
        enter = fadeIn(tween(PEEK_FADE_MS)),
        exit = fadeOut(tween(PEEK_FADE_MS)),
    ) {
        PeekHintText()
    }
}

@Composable
private fun PeekHintText() {
    Text(
        "Release to return",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .statusBarsPadding()
            .padding(top = 8.dp)
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                CircleShape
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}
