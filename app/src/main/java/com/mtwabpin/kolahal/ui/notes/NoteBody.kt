// LAST_UPDATED: [2026-12-11 Fri 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.productivity.NoteLinks
import com.mtwabpin.kolahal.productivity.NoteLists
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.fieldColors

/*
 * A note's body with its lists ([NoteLists]). The text stays plain; the editor shows it as lists:
 * - The field's text goes through a look ([rememberBodyLook]): a bullet's `-` shows as `•`, numbers
 *   as typed.
 * - Typing ([ListTyping]): Enter continues a list or ends it, Backspace just after a marker removes
 *   it, and the cursor is kept out of markers.
 */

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
    TextField(
        state = state,
        textStyle = MaterialTheme.typography.bodyLarge,
        inputTransformation = ListTyping,
        outputTransformation = look,
        placeholder = { Text("Note") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors().bare(),
        modifier = modifier
            .onFocusChanged { onFocus(it.isFocused) }
            .semantics { contentDescription = "Note" }
            .testTag("note-body"),
    )
}

/**
 * How the body shows its text ([NoteLists.look]): bullets and numbers in [muted], and web addresses
 * underlined in [link] ([NoteLinks]). Only how the text looks: the note keeps it as typed.
 */
@Composable
internal fun rememberBodyLook(link: Color, muted: Color): OutputTransformation =
    remember(link, muted) {
        val linkStyle = SpanStyle(color = link, textDecoration = TextDecoration.Underline)
        val markerStyle = SpanStyle(color = muted)
        OutputTransformation {
            val text = asCharSequence().toString()
            val look = NoteLists.look(text)
            val links = NoteLinks.find(text)
            for (swap in look.swaps.asReversed()) replace(swap.start, swap.end, swap.text)
            look.muted.forEach { addStyle(markerStyle, it.first, it.last + 1) }
            links.forEach { addStyle(linkStyle, it.start, it.end) }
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

/**
 * The bar's list buttons: Bullets and Numbers, the one of the line the cursor is on
 * ([current]) shown on. A tap calls [onKind] with its kind.
 */
@Composable
internal fun RowScope.ListButtons(current: NoteLists.Kind?, onKind: (NoteLists.Kind) -> Unit) {
    ListButton(R.drawable.ic_format_list_bulleted, "Bullets", "note-bullets", current == NoteLists.Kind.BULLET) { onKind(NoteLists.Kind.BULLET) }
    ListButton(R.drawable.ic_format_list_numbered, "Numbers", "note-numbers", current == NoteLists.Kind.NUMBER) { onKind(NoteLists.Kind.NUMBER) }
}

/** A toggle button with [label] under it. */
@Composable
private fun ListButton(@DrawableRes icon: Int, label: String, tag: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Labeled(label) {
            IconToggleButton(
                checked = on,
                onCheckedChange = { onClick() },
                shapes = IconButtonDefaults.toggleableShapes(),
                colors = IconButtonDefaults.iconToggleButtonColors(
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .size(IconButtonDefaults.smallContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide))
                    .testTag(tag),
            ) { Icon(painterResource(icon), label) }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {},
        )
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

