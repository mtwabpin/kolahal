// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.terminal.LogAction
import com.mtwabpin.kolahal.terminal.MenuLayout
import com.mtwabpin.kolahal.terminal.tty.CellBuffer
import com.mtwabpin.kolahal.terminal.tty.CellStyle
import com.mtwabpin.kolahal.terminal.tty.HomeCells
import com.mtwabpin.kolahal.terminal.tty.SheetCells
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.DialogBars

/** An action's row is at least this tall, so it is easy to hit (the GUI's sheet has 48 dp rows). */
private val ACTION_HEIGHT = 48.dp

/** The most rows a paragraph of a box takes. The box scrolls, so what it says is whole with the largest text too. */
private const val TEXT_ROWS = 60

/**
 * A long-press menu on the grid ([SheetCells]): a box at the bottom of the screen with the line in
 * its top border, where it came from and its link under that, then its actions, the destructive
 * ones last in the error color. It renders the same [ActionMenu] as the GUI's sheet, so it has the
 * same actions: a tap runs one and closes the sheet.
 *
 * It is a dialog, so Back, focus and TalkBack treat it as one. A tap outside it closes it. Keys:
 * ↑ and ↓ move between the actions (the one focused is inverse), Enter runs it, Esc closes.
 *
 * A line's or an app's actions come in the GUI sheet's order ([MenuLayout.listed]): the things the
 * line names first, then what every line (or app) has, the most used, near the thumb. Such a box
 * and the quick actions ([ActionMenu.quick]) keep the top border, with the title, and the line's
 * details in place, and open showing the end of the box, where the most used actions are; ↑ with
 * none focused starts there.
 */
@Composable
internal fun TtySheet(menu: ActionMenu, onDismiss: () -> Unit) {
    var focused by remember(menu) { mutableIntStateOf(-1) }
    val layout = remember(menu.actions) { MenuLayout.of(menu.actions) }
    val actions = remember(layout) { layout.listed }
    val fromEnd = menu.quick || layout.row != null
    TtyDialog(onDismiss, onKey = { key ->
        val n = actions.size
        when (key) {
            Key.DirectionDown -> focused = if (n == 0) -1 else (focused + 1).coerceAtMost(n - 1)
            Key.DirectionUp -> focused = when {
                n == 0 -> -1
                fromEnd && focused < 0 -> n - 1
                else -> (focused - 1).coerceAtLeast(0)
            }
            Key.Enter, Key.NumPadEnter -> actions.getOrNull(focused)?.let { onDismiss(); it.run() } ?: return@TtyDialog false
            else -> return@TtyDialog false
        }
        true
    }, pinned = { frame ->
        // The top border, where the line came from and its link stay above the rows that scroll.
        if (fromEnd) {
            val all = rememberSheetRows(menu, actions, frame, focused)
            SheetRows(menu, actions, all, all.take(SheetCells.headRows(all)), frame, onDismiss)
        }
    }, fromBottom = fromEnd) { frame ->
        val all = rememberSheetRows(menu, actions, frame, focused)
        SheetRows(menu, actions, all, if (fromEnd) all.drop(SheetCells.headRows(all)) else all, frame, onDismiss)
    }
}

/** The box's rows for [menu] with its [actions] in their order ([SheetCells.sheet]). */
@Composable
private fun rememberSheetRows(menu: ActionMenu, actions: List<LogAction>, frame: TtyFrame, focused: Int) =
    remember(menu, actions, frame, focused) {
        SheetCells.sheet(menu.title, menu.detail, menu.url, actions.map { it.label to it.destructive }, frame.cols, focused)
    }

/** The [rows] of the box (some of [all]), each as the grid draws it; an action's row runs [actions]' one. */
@Composable
private fun SheetRows(
    menu: ActionMenu,
    actions: List<LogAction>,
    all: List<SheetCells.Row>,
    rows: List<SheetCells.Row>,
    frame: TtyFrame,
    onDismiss: () -> Unit,
) {
    val actionHeight = with(LocalDensity.current) { ACTION_HEIGHT.roundToPx() }
    // The first text is where the line came from; the GUI's tag for it is menu-detail.
    val detailRow = all.firstOrNull { it.kind == SheetCells.Kind.TEXT }?.takeIf { !menu.detail.isNullOrBlank() }
    for (row in rows) when (row.kind) {
        SheetCells.Kind.ACTION -> {
            val action = actions[row.action]
            TtyBand(row.cells, actionHeight) {
                SpotAction(onClick = { onDismiss(); action.run() }, text = action.label)
            }
        }

        SheetCells.Kind.TEXT -> {
            val isDetail = row === detailRow
            val words = if (isDetail) menu.detail.orEmpty() else menu.url.orEmpty()
            TtyBand(
                row.cells, row.cells.rows * frame.cellH,
                Modifier
                    .then(if (isDetail) Modifier.testTag("menu-detail") else Modifier)
                    .semantics { text = AnnotatedString(words) },
            )
        }

        SheetCells.Kind.BORDER -> if (row === all.first()) TitleBorder(menu.title, frame)
        else TtyBand(row.cells, frame.cellH)
    }
}

/** A sheet's top border with its [title] ([SheetCells.top]), read as the sheet's heading. */
@Composable
private fun TitleBorder(title: String, frame: TtyFrame) {
    val top = remember(title, frame) { SheetCells.top(title, frame.cols) }
    TtyBand(top, frame.cellH, Modifier.semantics {
        heading()
        text = AnnotatedString(title)
    })
}

/**
 * The box `script secret` opens on the grid, as the GUI's dialog: the secret's name and script, what
 * it is for, where it is sent, and a field for its value that shows `•` for each character until
 * Show. Save keeps it (at least [SecretStore.MIN_LENGTH] characters), Clear removes one that is
 * set, Cancel closes. The field's tag is the GUI's, `secret-value`. The window is secure, as the GUI's
 * dialog is: a value that Show made readable is in no screenshot or recording.
 */
@Composable
internal fun TtySecretSheet(
    script: String,
    secret: ScriptMeta.Secret,
    isSet: Boolean,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue("")) }
    var visible by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val canSave = value.text.trim().length >= SecretStore.MIN_LENGTH
    TtyDialog(onDismiss, onKey = { false }, secure = true) { frame ->
        val title = "${secret.name} for $script"
        val top = remember(title, frame) { SheetCells.top(title, frame.cols) }
        TtyBand(top, frame.cellH, Modifier.semantics {
            heading()
            text = AnnotatedString(title)
        })
        val texts = buildList {
            if (secret.desc.isNotBlank()) add(secret.desc to CellStyle.of(Ink.FG))
            add("Sent only to ${secret.hosts.joinToString()}. Kept encrypted on this phone: never in the plugin, its backups or the log." to CellStyle.of(Ink.DIM))
            // In place of the hint while what is typed is too short: Save is off then.
            val hint = SecretStore.tooShort(value.text) ?: if (isSet) "Set · type a new one to replace it" else "Paste the value"
            add(hint to CellStyle.of(Ink.DIM))
        }
        for ((text, style) in texts) {
            val cells = remember(text, frame) { SheetCells.text(text, style, frame.cols, TEXT_ROWS) }
            TtyBand(cells, cells.rows * frame.cellH, Modifier.semantics { this.text = AnnotatedString(text) })
        }
        // The field's row: the box's sides, and the field between them.
        val sides = remember(frame) { SheetCells.boxed(HomeCells(CellBuffer(1, 1)), frame.cols) }
        val fieldHeight = with(LocalDensity.current) { ACTION_HEIGHT.roundToPx() }
        Box {
            TtyBand(sides, fieldHeight)
            TtyField(
                name = "Value",
                value = value,
                onValueChange = { value = it },
                masked = !visible,
                focus = focus,
                frame = frame,
                x = frame.originX + 2 * frame.cellW,
                cols = SheetCells.inner(frame.cols),
                height = fieldHeight,
                prompt = "›",
                tag = "secret-value",
                onSubmit = { if (canSave) onSave(value.text.trim()) },
                onEscape = onDismiss,
            )
        }
        val labels = buildList {
            add((if (visible) "Hide it" else "Show it") to true)
            if (isSet) add("Clear" to true)
            add("Cancel" to true)
            add("Save" to canSave)
        }
        SheetButtons(labels, frame, fieldHeight) { i ->
            val label = labels[i].first
            SpotAction(
                onClick = {
                    when (label) {
                        "Save" -> onSave(value.text.trim())
                        "Clear" -> onSave(null)
                        "Cancel" -> onDismiss()
                        else -> visible = !visible
                    }
                },
                text = label,
            )
        }
        val bottom = remember(frame) { SheetCells.rule(frame.cols, bottom = true) }
        TtyBand(bottom, frame.cellH)
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}

/**
 * A sheet's buttons, each row [height] tall, on as many rows as they need ([SheetCells.buttonRows]). [labels]: each
 * button's word and whether it can be used now. [action] gets a button's index in them.
 */
@Composable
private fun SheetButtons(labels: List<Pair<String, Boolean>>, frame: TtyFrame, height: Int, action: (Int) -> SpotAction) {
    val rows = remember(labels, frame) {
        SheetCells.buttonRows(labels.map { it.first }, frame.cols)
            .map { it.first to SheetCells.buttons(labels.slice(it), frame.cols) }
    }
    for ((first, cells) in rows) TtyBand(cells, height) { spot -> action(first + spot.id) }
}

/**
 * About this service on the grid ([ServiceNotice]): the GUI's page as a box, with its title in the
 * top border, what the script uses, a line for each thing to know, the terms' address with a
 * button that opens it, and Cancel and I understand at the bottom. A tap outside, Back or Esc is
 * [onCancel]; Enter is I understand. TalkBack reads it top to bottom, the title as a heading. The
 * buttons have the GUI's tags.
 */
@Composable
internal fun TtyServiceSheet(notice: ServiceNotice, onCancel: () -> Unit, onAgree: () -> Unit) {
    val uri = LocalUriHandler.current
    TtyDialog(onCancel, onKey = { key ->
        if (key == Key.Enter || key == Key.NumPadEnter) {
            onAgree()
            true
        } else false
    }) { frame ->
        val top = remember(frame) { SheetCells.top(ServiceNotice.TITLE, frame.cols) }
        TtyBand(top, frame.cellH, Modifier.semantics {
            heading()
            text = AnnotatedString(ServiceNotice.TITLE)
        })
        val texts = buildList {
            add(notice.subtitle to CellStyle.of(Ink.DIM))
            notice.lines.forEach { add(it.text to CellStyle.of(Ink.FG)) }
            notice.termsShown?.let { add("${notice.termsLabel}: $it" to CellStyle.of(Ink.DIM)) }
        }
        for ((text, style) in texts) {
            val cells = remember(text, frame) { SheetCells.text(text, style, frame.cols, TEXT_ROWS) }
            TtyBand(cells, cells.rows * frame.cellH, Modifier.semantics { this.text = AnnotatedString(text) })
        }
        val buttonHeight = with(LocalDensity.current) { ACTION_HEIGHT.roundToPx() }
        notice.terms?.let { terms ->
            val open = "Open the terms"
            SheetButtons(listOf(open to true), frame, buttonHeight) {
                SpotAction(onClick = { runCatching { uri.openUri(terms) } }, text = open)
            }
        }
        val labels = listOf(ServiceNotice.CANCEL to true, ServiceNotice.AGREE to true)
        SheetButtons(labels, frame, buttonHeight) { i ->
            val agree = i == 1
            SpotAction(
                onClick = { if (agree) onAgree() else onCancel() },
                text = labels[i].first,
                tag = if (agree) "service-notice-agree" else "service-notice-cancel",
            )
        }
        val bottom = remember(frame) { SheetCells.rule(frame.cols, bottom = true) }
        TtyBand(bottom, frame.cellH)
    }
}

/**
 * A dialog of the grid's parts at the bottom of the screen, on the theme's background, at most 90 %
 * of the screen tall (its rows scroll past that). A tap outside it, Back or Esc closes it; [onKey]
 * gets the other keys first and says whether it used them. It hides the bars that home hides ([DialogBars]).
 * It opens and closes at once, as a terminal draws a box.
 * [pinned] stays at the top of the box while the rest scrolls; with [fromBottom] the rest opens
 * showing its end. [secure]: the window is in no screenshot, recording or picture in Recents.
 */
@Composable
private fun TtyDialog(
    onDismiss: () -> Unit,
    onKey: (Key) -> Boolean,
    pinned: @Composable ColumnScope.(TtyFrame) -> Unit = {},
    fromBottom: Boolean = false,
    secure: Boolean = false,
    content: @Composable ColumnScope.(TtyFrame) -> Unit,
) {
    val grid = rememberTtyGrid()
    val keyFocus = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
            usePlatformDefaultWidth = false,
        ),
    ) {
        DialogBars()
        // A terminal's box appears and goes at once: its window gets none of Android's dialog animations.
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setWindowAnimations(0)
            onDispose { }
        }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                // Tells it from the GUI's sheets, which have no tag (`tty.quick-actions`, `tty.menu`).
                .testTag("tty-sheet"),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // The screen behind the box: a tap there closes it. Beside the box, not around it: around it, a screen
            // reader takes all of the box's words as this one button's. It comes after the box there.
            Box(
                Modifier
                    .matchParentSize()
                    .semantics {
                        contentDescription = "Close"
                        traversalIndex = 1f
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "close", onClick = onDismiss),
            )
            val margin = with(LocalDensity.current) { GRID_MARGIN.roundToPx() }
            val frame = remember(grid, constraints.maxWidth) { TtyFrame.of(grid, constraints.maxWidth, margin) }
            CompositionLocalProvider(LocalTtyFrame provides frame) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight * 0.9f)
                        .background(Color(grid.palette.background))
                        // Taps on the box that no row takes stay in the box: they don't close it.
                        // The touch's down is enough for that: the tap outside starts only from
                        // a down nobody took. The moves and the up must stay as they are. A row
                        // gives up its tap when anything takes a move, and a finger always moves
                        // a little between down and up; the scroll needs the moves too.
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { if (it.changedToDownIgnoreConsumed()) it.consume() }
                                }
                            }
                        }
                        .focusRequester(keyFocus)
                        .onKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                            if (e.key == Key.Escape) {
                                onDismiss()
                                true
                            } else onKey(e.key)
                        }
                        .focusable(),
                ) {
                    pinned(frame)
                    // The rows under [pinned] scroll; with [fromBottom] they open showing their end.
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState(), reverseScrolling = fromBottom),
                    ) {
                        content(frame)
                    }
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
    }
}
