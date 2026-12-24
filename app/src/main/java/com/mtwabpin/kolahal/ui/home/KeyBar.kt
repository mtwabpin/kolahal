// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.terminal.KeyBarKey
import com.mtwabpin.kolahal.ui.theme.Term

/**
 * Drawn icons for the symbol keys. ESC and TAB stay as words.
 * As text, ⇤ ⏎ ⌫ and similar symbols come from fallback fonts and look uneven.
 * ⇤ is drawn as ⇥ mirrored.
 * The cursor goes left in every language, so its arrow is not Back's (ic_arrow_back), which turns round right to left.
 */
private fun KeyBarKey.icon(): Int? = when (this) {
    KeyBarKey.UP -> R.drawable.ic_arrow_up
    KeyBarKey.DOWN -> R.drawable.ic_arrow_down
    KeyBarKey.LEFT -> R.drawable.ic_cursor_left
    KeyBarKey.RIGHT -> R.drawable.ic_arrow_forward
    KeyBarKey.HOME, KeyBarKey.END -> R.drawable.ic_keyboard_tab
    KeyBarKey.ENTER -> R.drawable.ic_keyboard_return
    KeyBarKey.KBD -> R.drawable.ic_keyboard
    KeyBarKey.SPACE -> R.drawable.ic_space_bar
    KeyBarKey.BKSP -> R.drawable.ic_backspace
    KeyBarKey.ESC, KeyBarKey.TAB -> null
}

/** Marks a canceled key press. It is different from the null that the timeout returns. */
private object CANCELED

/** Keys that repeat while held. */
private val REPEATING =
    setOf(KeyBarKey.UP, KeyBarKey.DOWN, KeyBarKey.LEFT, KeyBarKey.RIGHT, KeyBarKey.BKSP)

/**
 * On-screen keys that touch keyboards don't have: history, cursor movement and a few symbols.
 * - The keys share the width while each gets at least [SHARED_KEY_MIN]. With more keys, the row
 *   scrolls, and a fade at its end shows while more keys are hidden there.
 * - Arrows and backspace repeat while held.
 * - Dragging sideways across a row that is not scrolling moves the cursor.
 */
@Composable
internal fun KeyBar(
    specs: List<String>,
    rowHeight: Dp,
    onKey: (KeyBarKey) -> Unit,
    onText: (String) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Term.surface),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        specs.filter { it.isNotBlank() }.forEach { KeyRow(it, rowHeight, onKey, onText) }
    }
}

@Composable
private fun KeyRow(
    spec: String,
    rowHeight: Dp,
    onKey: (KeyBarKey) -> Unit,
    onText: (String) -> Unit
) {
    val keys = remember(spec) {
        spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            .map { token -> KeyBarKey.of(token) to token }
    }
    val haptics = currentHaptics()
    // Read the callbacks through updated state. A key's gesture handler below lives longer than the
    // composition that created it.
    val currentOnKey by rememberUpdatedState(onKey)
    val currentOnText by rememberUpdatedState(onText)
    val press: (KeyBarKey?, String) -> Unit = { named, token ->
        haptics.play(Haptic.KEY)
        if (named != null) currentOnKey(named) else currentOnText(token)
    }
    val bar = Modifier
        .fillMaxWidth()
        .height(rowHeight)
        .testTag("keybar")
        .background(Term.surface)

    @Composable
    fun Key(named: KeyBarKey?, token: String, modifier: Modifier) {
        // A key shows the ripple the prompt's buttons show while it is held.
        val source = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxHeight()
                .indication(source, LocalIndication.current)
                // A service that lists what can be pressed (Switch Access, Voice Access) finds the key; its press is a tap.
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick { press(named, token); true }
                }
                .pointerInput(named, token) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val pressed = PressInteraction.Press(down.position)
                        source.tryEmit(pressed)
                        var released = false
                        try {
                            if (named !in REPEATING) {
                                // Plain keys act on release, so a drag or scroll that starts on ⏎ does nothing.
                                if (waitForUpOrCancellation() != null) {
                                    released = true
                                    press(named, token)
                                }
                                return@awaitEachGesture
                            }
                            // Hold to repeat: act now, then after 400ms, then every 50ms. A drag or scroll
                            // consumes the pointer (waitForUpOrCancellation returns null), and that must
                            // stop the repeat.
                            press(named, token)
                            var delayMs = 400L
                            while (true) {
                                val outcome = withTimeoutOrNull(delayMs) {
                                    waitForUpOrCancellation() ?: CANCELED
                                }
                                if (outcome != null) { // released or canceled; null means still held
                                    released = outcome !== CANCELED
                                    break
                                }
                                press(named, token)
                                delayMs = 50L
                            }
                        } finally {
                            source.tryEmit(
                                if (released) PressInteraction.Release(pressed) else PressInteraction.Cancel(pressed)
                            )
                        }
                    }
                },
        ) {
            // The padding is inside the touch area (after pointerInput), so the whole key can be tapped.
            val icon = named?.icon()
            if (icon != null) {
                Image(
                    painterResource(icon),
                    contentDescription = named.name.lowercase(),
                    colorFilter = ColorFilter.tint(Term.fg),
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .size((Term.fontSize + 4).dp)
                        .then(if (named == KeyBarKey.HOME) Modifier.scale(-1f, 1f) else Modifier),
                )
            } else {
                Text(
                    named?.label ?: token,
                    style = Term.text.copy(color = Term.fg, fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth / keys.size >= SHARED_KEY_MIN) {
            Row(
                bar.pointerInput(Unit) {
                    var acc = 0f
                    val step = 14.dp.toPx()
                    detectHorizontalDragGestures(onDragStart = { acc = 0f }) { change, dx ->
                        change.consume()
                        acc += dx
                        while (acc >= step) {
                            currentOnKey(KeyBarKey.RIGHT); acc -= step
                        }
                        while (acc <= -step) {
                            currentOnKey(KeyBarKey.LEFT); acc += step
                        }
                    }
                }
            ) {
                keys.forEach { (named, token) -> Key(named, token, Modifier.weight(1f)) }
            }
        } else {
            Box(bar) {
                val row = rememberLazyListState()
                LazyRow(Modifier.fillMaxSize(), state = row) {
                    itemsIndexed(keys) { _, (named, token) ->
                        Key(named, token, Modifier.widthIn(min = 48.dp))
                    }
                }
                // A fade at the row's end (the left in a right-to-left layout) shows that more keys are
                // available by scrolling. With the last key in sight it goes, or it would cover half of it.
                val more by remember(row) { derivedStateOf { row.canScrollForward } }
                if (more) {
                    val fade = listOf(Color.Transparent, Term.surface)
                    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(24.dp)
                            .testTag("keybar-fade")
                            .background(Brush.horizontalGradient(if (rtl) fade.reversed() else fade))
                    )
                }
            }
        }
    }
}

/**
 * The narrowest a key gets while the keys share the row: about a keyboard key's width. On a 360 dp
 * screen, 10 keys fit; the default row has 9.
 */
private val SHARED_KEY_MIN = 36.dp
