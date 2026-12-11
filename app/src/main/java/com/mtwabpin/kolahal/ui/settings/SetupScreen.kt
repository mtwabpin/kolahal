// LAST_UPDATED: [2026-12-11 Fri 19:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.FadeText
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.LocalFirstPage
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

/**
 * The setup checklist (`setup`, or Settings → Setup checklist).
 * Each unchecked item opens the matching system page. A done item, or one with nothing to do, takes no tap.
 * The list refreshes when the user comes back.
 */
@Composable
fun SetupScreen(vm: TerminalViewModel) {
    val checks by vm.setupChecks.collectAsStateWithLifecycle()
    // On the pages' window's first page, Back is Android's: it closes the window (LocalFirstPage).
    BackHandler(enabled = !LocalFirstPage.current) { vm.closeScreen() }

    GuiTheme {
        val done = checks.count { it.ok || it.fix == null }
        GuiListPage(
            title = { Text("Setup") },
            // The count and the button's words cross-fade as an item turns done.
            subtitle = { FadeText(if (checks.isEmpty()) "Checking…" else "$done of ${checks.size} done") },
            onBack = vm::closeScreen,
            bottomBar = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = vm::closeScreen
                    ) { FadeText(if (checks.isNotEmpty() && done == checks.size) "Done" else "Continue to terminal") }
                }
            },
            imePadding = false,
            bottom = 16.dp,
        ) {
            animatedItemsIndexed(checks, key = { _, c -> c.title }) { i, c ->
                val fixable = !c.ok && c.fix != null
                val dot: @Composable () -> Unit = { StatusDot(c.ok, c.fix == null) }
                val detail: @Composable () -> Unit = { Text(c.detail) }
                // An item turned done: its Fix button fades and narrows away, and the row takes its new height.
                val fixShown = remember(c.title) { MutableTransitionState(fixable) }
                fixShown.targetState = fixable
                val motion = MaterialTheme.motionScheme
                val fix: (@Composable () -> Unit)? = if (fixable || !fixShown.isIdle) {
                    {
                        AnimatedVisibility(
                            fixShown,
                            enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec()),
                            exit = fadeOut(motion.defaultEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec()),
                        ) {
                            FilledTonalButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = { if (fixable) vm.fixSetup(c) }) { Text("Fix") }
                        }
                    }
                } else null
                val row = Modifier.animateContentSize(motion.defaultSpatialSpec())
                // Only a row with something to fix takes a tap. A done row, or one with nothing to do, is not a button.
                if (fixable) SegmentedListItem(
                    onClick = { vm.fixSetup(c) },
                    shapes = segShapes(i, checks.size),
                    colors = segColors(),
                    leadingContent = dot,
                    supportingContent = detail,
                    trailingContent = fix,
                    modifier = row,
                ) { Text(c.title) }
                else SegmentedListItem(
                    shapes = segShapes(i, checks.size),
                    colors = segColors(),
                    leadingContent = dot,
                    supportingContent = detail,
                    trailingContent = fix,
                    modifier = row,
                ) { Text(c.title) }
            }
        }
    }
}

@Composable
internal fun StatusDot(ok: Boolean, informational: Boolean) {
    val color = when {
        ok -> MaterialTheme.colorScheme.primary
        informational -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.error
    }
    val shown by animateColorAsState(color, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "dot")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .background(shown.copy(alpha = 0.18f), CircleShape),
    ) {
        // A "!" that turns into a tick cross-fades.
        Crossfade(ok, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "status") { done ->
            StatusMark(done, informational, shown)
        }
    }
}

@Composable
private fun StatusMark(ok: Boolean, informational: Boolean, color: Color) {
    Box(contentAlignment = Alignment.Center) {
        if (ok) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = "Done",
                tint = color,
                modifier = Modifier.size(20.dp)
            )
        } else {
            // A screen reader reads the status as words, as it reads the tick as "Done".
            Text(
                if (informational) "–" else "!",
                color = color,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = if (informational) "Nothing to do" else "Not done"
                },
            )
        }
    }
}
