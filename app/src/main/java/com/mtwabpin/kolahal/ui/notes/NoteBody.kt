// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.productivity.NoteLinks
import com.mtwabpin.kolahal.productivity.NoteLists
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * A note's body with its lists ([NoteLists]). The text stays plain; the editor shows it as lists:
 * - The field's text goes through a look ([rememberBodyLook]): a bullet's `-` shows as `•`, numbers
 *   as typed, and a checklist marker as a zero-width space at the start of a paragraph of its own,
 *   48 dp tall and set in, so a checkbox fits before its words.
 * - The checkboxes are Material checkboxes laid over the field ([ChecklistBoxes]), each where the text
 *   layout puts its item's line. A tap on one writes `[x]` or `[ ]` in the text: the field doesn't get
 *   the tap, so the cursor stays and a closed keyboard stays closed.
 * - Typing ([ListTyping]): Enter continues a list or ends it, Backspace just after a marker removes
 *   it, and the cursor is kept out of markers.
 */

/** Where a checklist item's words start, from the field's text edge. */
private val CHECK_INDENT = 36.dp

/** Where a checkbox's middle is, from the field's text edge. */
private val CHECK_CENTER = 12.dp

/** A checklist item's line: tall enough for its checkbox's 48 dp touch target. */
private val CHECK_ROW = 48.dp

/**
 * The editor's body field: [state], with lists shown and typed as lists. [look] is what
 * [rememberBodyLook] gives; [onFocus] hears when the field gains and loses focus.
 */
@Composable
internal fun NoteBody(
    state: TextFieldState,
    look: OutputTransformation,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val layout = remember { LayoutHolder() }
    val padding = TextFieldDefaults.contentPaddingWithoutLabel()
    val boxes by remember(state) { derivedStateOf { NoteLists.look(state.text.toString()).boxes } }
    Box(modifier) {
        TextField(
            state = state,
            textStyle = MaterialTheme.typography.bodyLarge,
            inputTransformation = ListTyping,
            outputTransformation = look,
            placeholder = { Text("Note") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            onTextLayout = { layout.get = it },
            scrollState = scroll,
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors().bare(),
            contentPadding = padding,
            modifier = Modifier.noAutofill()
                .fillMaxSize()
                .onFocusChanged { onFocus(it.isFocused) }
                .fieldName("Note")
                .testTag("note-body"),
        )
        if (boxes.isNotEmpty()) ChecklistBoxes(
            boxes = boxes,
            layout = layout,
            scroll = scroll,
            padding = padding,
            onToggle = { line ->
                NoteLists.toggle(state.text.toString(), line)?.let { text ->
                    val keep = state.selection
                    state.edit { become(text, keep.start, keep.end) }
                }
            },
            modifier = Modifier.matchParentSize(),
        )
    }
}

/** The body field's latest text layout, as the field hands it over. Reading it follows its changes. */
private class LayoutHolder {
    var get: (() -> TextLayoutResult?)? = null
}

/**
 * A checkbox for each checklist item ([boxes]), each before its item's line in the field under it:
 * the field's text starts at [padding] and is scrolled by [scroll]. Ones scrolled out of the field
 * aren't shown. A tap calls [onToggle] with the item's line start.
 */
@Composable
private fun ChecklistBoxes(
    boxes: List<NoteLists.Box>,
    layout: LayoutHolder,
    scroll: ScrollState,
    padding: PaddingValues,
    onToggle: (Int) -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val top = with(density) { padding.calculateTopPadding().toPx() }
    val bottom = with(density) { padding.calculateBottomPadding().toPx() }
    // Not by a box's place in the text: a letter typed over the list moves every one under it.
    val known = remember { NoteLists.BoxKeys() }
    val keys = remember(boxes) { known.of(boxes) }
    Layout(
        content = {
            boxes.forEachIndexed { i, box -> key(keys[i]) {
                Checkbox(
                    checked = box.checked,
                    onCheckedChange = { onToggle(box.line) },
                    modifier = Modifier
                        .semantics { contentDescription = box.words.ifBlank { "Checklist item" } }
                        .testTag("note-check"),
                )
            } }
        },
        // Drawn only over the field's text, as its text is.
        modifier = modifier.drawWithContent { clipRect(top = top, bottom = size.height - bottom) { this@drawWithContent.drawContent() } },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val text = layout.get?.invoke() ?: return@layout
            val start = padding.calculateStartPadding(layoutDirection).toPx() + CHECK_CENTER.toPx()
            val x = if (layoutDirection == LayoutDirection.Ltr) start else constraints.maxWidth - start
            placeables.forEachIndexed { i, box ->
                val at = boxes.getOrNull(i)?.shown ?: return@forEachIndexed
                if (at > text.layoutInput.text.length) return@forEachIndexed
                val line = text.getLineForOffset(at)
                val y = top + (text.getLineTop(line) + text.getLineBottom(line)) / 2 - scroll.value
                if (y < top || y > constraints.maxHeight - bottom) return@forEachIndexed
                box.place((x - box.width / 2f).roundToInt(), (y - box.height / 2f).roundToInt())
            }
        }
    }
}

/**
 * How the body shows its text ([NoteLists.look]): bullets and numbers in [muted], checklist items as
 * paragraphs set in for their checkboxes, checked items' words struck through in [muted], and web
 * addresses underlined in [link] ([NoteLinks]). Only how the text looks: the note keeps it as typed.
 * [lineHeight] is the body's own; a checklist line is at least that tall.
 */
@Composable
internal fun rememberBodyLook(link: Color, muted: Color, lineHeight: TextUnit): OutputTransformation {
    val density = LocalDensity.current
    return remember(link, muted, lineHeight, density) {
        val linkStyle = SpanStyle(color = link, textDecoration = TextDecoration.Underline)
        val markerStyle = SpanStyle(color = muted)
        val doneStyle = SpanStyle(color = muted, textDecoration = TextDecoration.LineThrough)
        val itemStyle = with(density) {
            val row = CHECK_ROW.toSp()
            ParagraphStyle(
                lineHeight = if (lineHeight.isSp && lineHeight.value > row.value) lineHeight else row,
                textIndent = TextIndent(CHECK_INDENT.toSp(), CHECK_INDENT.toSp()),
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
        }
        OutputTransformation {
            val text = asCharSequence().toString()
            val look = NoteLists.look(text)
            val links = NoteLinks.find(text)
            for (swap in look.swaps.asReversed()) replace(swap.start, swap.end, swap.text)
            look.paragraphs.forEach { addStyle(itemStyle, it.first, it.last + 1) }
            look.muted.forEach { addStyle(markerStyle, it.first, it.last + 1) }
            links.forEach { addStyle(linkStyle, look.shown(it.start), look.shown(it.end)) }
            look.done.forEach { addStyle(doneStyle, it.first, it.last + 1) }
        }
    }
}

/**
 * Typing in a list ([NoteLists]): Enter after an item starts the next one, or on an empty item ends
 * the list; Backspace just after a marker removes the marker; and a cursor put in a marker, or
 * before it, goes after it. Pasted text is left as it is.
 */
internal val ListTyping = InputTransformation {
    val before = originalText
    val now = asCharSequence()
    val at = selection
    val was = originalSelection
    if (at.collapsed && at.start > 0 && now.length == before.length + 1 && now[at.start - 1] == '\n' && oneMore(now, before, at.start - 1)) {
        NoteLists.enter(now.toString(), at.start - 1)?.let { become(it.text, it.start, it.end) }
    } else if (was.collapsed && at.collapsed && at.start == was.start - 1 && now.length == before.length - 1 && oneMore(before, now, at.start)) {
        NoteLists.backspace(before.toString(), was.start)?.let {
            revertAllChanges()
            become(it.text, it.start, it.end)
        }
    } else if (changes.changeCount == 0 && at.collapsed) {
        NoteLists.snap(now, at.start, was.start.takeIf { was.collapsed })?.let { selection = TextRange(it) }
    }
}

/** Whether [longer] is [shorter] with one more character, at [at]. */
private fun oneMore(longer: CharSequence, shorter: CharSequence, at: Int): Boolean =
    longer.regionMatches(0, shorter, 0, at) && longer.regionMatches(at + 1, shorter, at, shorter.length - at)

/** Makes the text [text], replacing only the part that differs, and selects [start] to [end]. */
internal fun TextFieldBuffer.become(text: String, start: Int, end: Int = start) {
    val now = asCharSequence()
    val n = now.length
    var head = 0
    while (head < n && head < text.length && now[head] == text[head]) head++
    var tail = 0
    while (tail < n - head && tail < text.length - head && now[n - 1 - tail] == text[text.length - 1 - tail]) tail++
    if (head < n - tail || head < text.length - tail) replace(head, n - tail, text.substring(head, text.length - tail))
    selection = TextRange(start, end)
}

/** Turns the selected lines of [state] into a list of [kind], or back into plain lines ([NoteLists.convert]). */
internal fun convertLines(state: TextFieldState, kind: NoteLists.Kind) {
    val edit = NoteLists.convert(state.text.toString(), state.selection.min, state.selection.max, kind)
    state.edit { become(edit.text, edit.start, edit.end) }
}

/** The height of the editor's bar: one row, as tall as a touch target. */
private val BAR_HEIGHT = 48.dp

/** The width of a list button. */
private val TOOL_WIDTH = 56.dp

/**
 * The editor's bar at the bottom, one row that never grows, so the text over it stays where it is:
 * - Bullets, Numbers and Checklist while the body is typed in ([lists]), the kind of the cursor's
 *   lines ([current]) shown on. A long press says a button's name.
 * - At its end, the button that opens [link], the one the cursor is in, fading in and out. It shows
 *   the address, shortened to the room there is.
 *
 * In the bottom bars' color, over the navigation bar, as [com.mtwabpin.kolahal.ui.PageBar].
 */
@Composable
internal fun NoteBar(
    lists: Boolean,
    current: NoteLists.Kind?,
    link: String?,
    onKind: (NoteLists.Kind) -> Unit,
    onOpen: (String) -> Unit,
) {
    Surface(color = BottomAppBarDefaults.containerColor, modifier = Modifier.fillMaxWidth().navigationBarScrim()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .padding(horizontal = 8.dp)
                .testTag("note-bar"),
        ) {
            if (lists) {
                Tool(R.drawable.ic_format_list_bulleted, "Bullets", "note-bullets", current == NoteLists.Kind.BULLET) { onKind(NoteLists.Kind.BULLET) }
                Tool(R.drawable.ic_format_list_numbered, "Numbers", "note-numbers", current == NoteLists.Kind.NUMBER) { onKind(NoteLists.Kind.NUMBER) }
                Tool(R.drawable.ic_checklist, "Checklist", "note-checklist", current == NoteLists.Kind.CHECKLIST) { onKind(NoteLists.Kind.CHECKLIST) }
            }
            AnimatedContent(
                targetState = link,
                contentKey = { it != null },
                transitionSpec = fadeSwap(),
                contentAlignment = Alignment.CenterEnd,
                label = "note link",
                modifier = Modifier.weight(1f),
            ) { url ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    if (url != null) LinkButton(url) { onOpen(url) }
                }
            }
        }
    }
}

/** Opens [url]: its icon and its address. A screen reader says "Open" before the address. */
@Composable
private fun LinkButton(url: String, onClick: () -> Unit) {
    val address = NoteLinks.label(url)
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier
            .semantics { contentDescription = "Open $address" }
            .testTag("note-open-link"),
    ) {
        Icon(painterResource(R.drawable.ic_open_in_new), null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(address, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One of the bar's list buttons, shown on while [on]. [name] is what a screen reader and the long-press bubble say. */
@Composable
private fun Tool(@DrawableRes icon: Int, name: String, tag: String, on: Boolean, onClick: () -> Unit) {
    Labeled(name) {
        IconToggleButton(
            checked = on,
            onCheckedChange = { onClick() },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .width(TOOL_WIDTH)
                .testTag(tag),
        ) { Icon(painterResource(icon), name) }
    }
}

/** The text fields' colors with no box and no line under the field: the editor's fields are the page. */
internal fun TextFieldColors.bare() = copy(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
)

/**
 * Reset checklist: unchecks every item of [state] ([NoteLists.reset]) and says so on [snackbar],
 * whose Undo checks them again while the body is as the reset left it ([NoteLists.undo]).
 */
internal fun resetChecklist(state: TextFieldState, scope: CoroutineScope, snackbar: SnackbarHostState) {
    val reset = NoteLists.reset(state.text.toString())
    val keep = state.selection
    state.edit { become(reset.text, keep.start, keep.end) }
    scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar("Checklist reset", actionLabel = "Undo", duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) state.edit {
            val now = selection
            NoteLists.undo(asCharSequence().toString(), reset)?.let { become(it, now.start, now.end) }
        }
    }
}
