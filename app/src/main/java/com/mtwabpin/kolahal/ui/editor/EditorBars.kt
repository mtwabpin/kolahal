// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginShare
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DialogBody
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.closeOut
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.openIn
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * A button on the editors' bars: a Material icon button, in the terminal's colors.
 * - [description] is what TalkBack says, what a long press shows, and how tests find the button.
 * - Not [enabled]: it is dimmed and does nothing (undo with nothing to undo).
 */
@Composable
internal fun EditorIconButton(
    @DrawableRes icon: Int,
    description: String,
    tint: Color = Term.fg,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Labeled(description) {
        IconButton(
            shapes = IconButtonDefaults.shapes(),
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(contentColor = tint),
        ) {
            Icon(painterResource(icon), description, tint = if (enabled) tint else Term.dim)
        }
    }
}

/**
 * What an editor's floating button does: [icon] and [label] (what it shows, what TalkBack says, and
 * how tests find it), a tap's [onClick], and a hold's [onLongClick], named [longClickLabel] for TalkBack.
 */
internal class EditorAction(
    @param:DrawableRes val icon: Int,
    val label: String,
    val onLongClick: (() -> Unit)? = null,
    val longClickLabel: String? = null,
    val onClick: () -> Unit,
)

/**
 * The editor's floating button ([action]: the script editor's Run, the other editors' Save), in the
 * GUI theme's colors as the app's other floating buttons. [expanded]: its word shows beside the
 * icon; otherwise the icon alone, which covers less of the code while the keyboard is up.
 *
 * Material's floating button has no long press. So a press that lasts the long-press time does
 * [EditorAction.onLongClick], and the click at its end is ignored.
 */
@Composable
internal fun EditorFab(action: EditorAction, expanded: Boolean, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    var longPressed by remember { mutableStateOf(false) }
    val longClick by rememberUpdatedState(action.onLongClick)
    val haptics = currentHaptics()
    val longPressTime = LocalViewConfiguration.current.longPressTimeoutMillis
    if (action.onLongClick != null) {
        LaunchedEffect(interactions) {
            // A release or a cancel comes as the next interaction, and stops the wait.
            interactions.interactions.collectLatest { i ->
                if (i !is PressInteraction.Press) return@collectLatest
                longPressed = false
                delay(longPressTime)
                longPressed = true
                haptics.play(Haptic.PRESS)
                longClick?.invoke()
            }
        }
    }
    GuiTheme {
        SmallExtendedFloatingActionButton(
            onClick = { if (longPressed) longPressed = false else action.onClick() },
            icon = { Icon(painterResource(action.icon), action.label) },
            text = { Text(action.label) },
            expanded = expanded,
            interactionSource = interactions,
            modifier = modifier
                .testTag("editor-fab")
                .then(if (action.onLongClick == null) Modifier else Modifier.semantics {
                    onLongClick(label = action.longClickLabel) {
                        longClick?.invoke()
                        true
                    }
                }),
        )
    }
}

/** A button with a word on it, for an action that no icon shows clearly. It uses the system font, as Material buttons do. */
@Composable
internal fun EditorTextButton(label: String, onClick: () -> Unit) {
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = Term.prompt)
    ) {
        Text(label)
    }
}

/**
 * The Run with dialog: a long press on the editor's run, or Run with… on a script's sheet. The user can set:
 * - the words to pass as `args`, as when the script runs as a command;
 * - an event to simulate: one of its `@on` events or `@at` times, a run it set for itself
 *   (`@uses schedule`), something shared with it (`@share`), or none. The event gets
 *   made-up values ([com.mtwabpin.kolahal.script.ScriptMeta.sampleEvent]); a notification comes
 *   from the first app its `@on notification` line names.
 *
 * The editor shows it in the terminal's colors and font; with [material], the sheet shows it in Material's.
 */
@Composable
internal fun RunWithDialog(
    code: String,
    onDismiss: () -> Unit,
    material: Boolean = false,
    onRun: (List<String>, Map<String, Any?>?) -> Unit
) {
    var words by remember { mutableStateOf(TextFieldValue("")) }
    val events = remember(code) {
        com.mtwabpin.kolahal.script.ScriptMeta.events(code).map { it to null } +
                com.mtwabpin.kolahal.script.ScriptMeta.at(code).map { "at" to it } +
                // A run it sets for itself with schedule.at.
                listOfNotNull((PlannedRuns.USES to null).takeIf { EditorLogic.setsRuns(code) }) +
                // Something shared with it, of each kind it takes.
                com.mtwabpin.kolahal.script.ScriptMeta.shares(code).map { PluginShare.EVENT to it }
    }
    var chosen by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val accent = if (material) MaterialTheme.colorScheme.primary else Term.prompt
    val fg = if (material) MaterialTheme.colorScheme.onSurface else Term.fg
    val dim = if (material) MaterialTheme.colorScheme.onSurfaceVariant else Term.dim
    val body = if (material) MaterialTheme.typography.bodyLarge else Term.phoneText
    // Use the GUI theme's full color scheme, as Go to line does. The editor's own scheme sets only a
    // few roles, so the Arguments field drawn with it is dark on a light theme.
    GuiTheme {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                DialogBars()
                Text(
                    "Run with",
                    style = if (material) MaterialTheme.typography.headlineSmall else body.copy(
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                )
            },
            containerColor = if (material) AlertDialogDefaults.containerColor else Term.surface,
            text = {
                DialogBody {
                    TextField(
                        shape = TextFieldDefaults.roundedShape,
                        colors = fieldColors(),
                        value = words,
                        onValueChange = { words = it },
                        singleLine = true,
                        label = { Text("Arguments") },
                        placeholder = { Text("Words after its name", style = body.copy(color = dim)) },
                        textStyle = body.copy(color = fg),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.noAutofill()
                            .fillMaxWidth()
                            .testTag("run-args"),
                    )
                    if (events.isNotEmpty()) {
                        Text(
                            "Simulate event",
                            style = body.copy(color = dim),
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                        )
                        // One choice for a screen reader, which says which is selected.
                        Column(Modifier.selectableGroup()) {
                            (listOf<Pair<String, String?>?>(null) + events).forEach { e ->
                                val selected = e == chosen
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .selectable(
                                            selected = selected,
                                            role = Role.RadioButton,
                                            onClick = { chosen = e }),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        onClick = null,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = accent,
                                            unselectedColor = dim
                                        )
                                    )
                                    Text(
                                        when {
                                            e == null -> "none"
                                            e.first == PluginShare.EVENT -> "share ${e.second}"
                                            e.second != null -> "at ${e.second}"
                                            else -> e.first
                                        },
                                        style = body.copy(color = if (selected) accent else fg),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        val args = com.mtwabpin.kolahal.commands.CommandParsing.tokenize(words.text)
                        onRun(
                            args,
                            chosen?.let {
                                com.mtwabpin.kolahal.script.ScriptMeta.sampleEvent(
                                    it.first,
                                    it.second,
                                    com.mtwabpin.kolahal.script.ScriptMeta.notificationApps(code),
                                    com.mtwabpin.kolahal.script.ScriptMeta.at(code),
                                    share = it.second,
                                )
                            })
                    },
                    modifier = Modifier.testTag("run-with-run")
                ) {
                    if (material) Text("Run") else Text(
                        "Run",
                        style = Term.phoneText.copy(color = Term.prompt)
                    )
                }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onDismiss
                ) {
                    if (material) Text("Cancel") else Text(
                        "Cancel",
                        style = Term.phoneText.copy(color = Term.fg)
                    )
                }
            },
        )
    }
}

@Composable
private fun BarButton(
    label: String,
    color: Color = Term.fg,
    description: String? = null,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        Text(label, style = Term.phoneText.copy(color = color, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun BarField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    imeAction: ImeAction,
    onAction: () -> Unit,
    onKey: (KeyEvent) -> Boolean,
    modifier: Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = Term.phoneText,
        cursorBrush = SolidColor(Term.prompt),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            capitalization = KeyboardCapitalization.None,
            keyboardType = KeyboardType.Text,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onSearch = { onAction() }, onDone = { onAction() }),
        decorationBox = { inner ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                if (value.text.isEmpty()) Text(
                    placeholder,
                    style = Term.phoneText.copy(color = Term.dim)
                )
                inner()
            }
        },
        modifier = modifier.noAutofill()
            // While it is empty, the placeholder says it.
            .then(if (value.text.isEmpty()) Modifier else Modifier.fieldName(placeholder))
            .onPreviewKeyEvent(onKey),
    )
}

private fun KeyEvent.isEnter() = key == Key.Enter || key == Key.NumPadEnter

@Composable
internal fun FindBar(
    query: TextFieldValue,
    onQuery: (TextFieldValue) -> Unit,
    replacement: TextFieldValue,
    onReplacement: (TextFieldValue) -> Unit,
    replaceOpen: Boolean,
    onToggleReplace: () -> Unit,
    ignoreCase: Boolean,
    onToggleCase: () -> Unit,
    count: String,
    noMatch: Boolean,
    focusRequester: FocusRequester,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Term.surface.copy(alpha = 0.7f))
            .testTag("findbar")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarButton(
                "Aa",
                if (ignoreCase) Term.dim else Term.prompt,
                if (ignoreCase) "Match case" else "Ignore case",
                onToggleCase
            )
            BarField(
                value = query,
                onValueChange = onQuery,
                placeholder = "Find",
                imeAction = ImeAction.Search,
                onAction = onNext,
                onKey = { e ->
                    if (e.type == KeyEventType.KeyDown && e.isEnter()) {
                        if (e.isShiftPressed) onPrev() else onNext()
                        true
                    } else e.isEnter() // swallow Enter key-ups too
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .testTag("find"),
            )
            Text(
                count,
                style = Term.phoneText.copy(color = if (noMatch) Term.error else Term.dim),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            EditorIconButton(R.drawable.ic_arrow_up, "Previous match", onClick = onPrev)
            EditorIconButton(R.drawable.ic_arrow_down, "Next match", onClick = onNext)
            EditorIconButton(
                R.drawable.ic_find_replace,
                "Replace",
                tint = if (replaceOpen) Term.prompt else Term.fg,
                onClick = onToggleReplace
            )
            EditorIconButton(R.drawable.ic_close, "Close find", onClick = onClose)
        }
        AnimatedVisibility(visible = replaceOpen, enter = openIn(Alignment.Bottom), exit = closeOut(Alignment.Bottom), label = "replace row") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarField(
                    value = replacement,
                    onValueChange = onReplacement,
                    placeholder = "Replace with",
                    imeAction = ImeAction.Done,
                    onAction = onReplace,
                    onKey = { e ->
                        if (e.type == KeyEventType.KeyDown && e.isEnter()) {
                            onReplace()
                            true
                        } else e.isEnter()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                        .testTag("replace"),
                )
                // No icon says "replace all" clearly, so these two are words.
                EditorTextButton("Replace", onClick = onReplace)
                EditorTextButton("Replace all", onClick = onReplaceAll)
            }
        }
    }
}

@Composable
internal fun GotoLineDialog(lineCount: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val line = text.trim().toIntOrNull()?.takeIf { it in 1..lineCount }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Use the GUI theme's full color scheme. The editor's own scheme sets only a few roles, so a
    // dialog drawn with it is unreadable on a light theme.
    GuiTheme {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { DialogBars(); Text("Go to line") },
            text = {
                DialogBody {
                    TextField(
                        shape = TextFieldDefaults.roundedShape,
                        colors = fieldColors(),
                        value = text,
                        onValueChange = { text = it.filter(Char::isDigit).take(9) },
                        label = { Text("Line (1–$lineCount)") },
                        singleLine = true,
                        isError = text.isNotEmpty() && line == null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { line?.let(onGo) }),
                        modifier = Modifier.noAutofill()
                            .focusRequester(focus)
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.isEnter()) {
                                    line?.let(onGo)
                                    true
                                } else false
                            },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { line?.let(onGo) },
                    enabled = line != null
                ) { Text("Go") }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onDismiss
                ) { Text("Cancel") }
            },
        )
    }
}

