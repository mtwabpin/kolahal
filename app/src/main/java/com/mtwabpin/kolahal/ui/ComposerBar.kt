// LAST_UPDATED: [2026-12-24 Thu 16:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R

/** The composer's shape: fully rounded ends at its one-line height (56 dp), kept as it grows. */
private val ComposerShape = RoundedCornerShape(28.dp)

/**
 * A page's composer, as Todo's and Reminders' bars at the bottom are: one rounded container, at
 * least a field's height (56 dp), holding [content] in a row: a chip at its left if the page has
 * one (Todo's tag filter), the text, and Add at its right end ([ComposerAdd]); or an open search
 * with its × ([ComposerSearch]). The text in it has no box of its own ([inComposer]); the
 * container is the box.
 * - [error]: its edge in the error color, while what was typed can't be added.
 * - [tag]: the container's test tag.
 */
@Composable
internal fun ComposerBar(
    tag: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TextFieldDefaults.MinHeight)
            .clip(ComposerShape)
            .background(colors.surfaceContainerHigh)
            .border(1.dp, if (error) colors.error else colors.surfaceContainerHighest, ComposerShape)
            .testTag(tag),
        content = content,
    )
}

/**
 * A [ComposerBar] docked at the bottom of a page like a chat box: on the page's color, above the
 * navigation bar, and right on the keyboard while it is up.
 */
@Composable
internal fun DockedComposerBar(tag: String, content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        ComposerBar(
            tag,
            Modifier
                .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            content = content,
        )
    }
}

/** A field's colors inside a [ComposerBar]: no container and no underline of its own. */
internal fun TextFieldColors.inComposer() = copy(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    errorContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
)

/** Where the words of a [ComposerBar] without a chip start, from its left end: a line under the bar starts there too. */
internal val COMPOSER_TEXT_START = 20.dp

/**
 * The padding of the text in a [ComposerBar]: it starts in from the container's rounded left end,
 * or close to the chip there when there is one ([chip]).
 */
internal fun composerTextPadding(chip: Boolean): PaddingValues =
    TextFieldDefaults.contentPaddingWithoutLabel(start = if (chip) 8.dp else COMPOSER_TEXT_START, end = 8.dp)

/**
 * Add, at a [ComposerBar]'s right end, as Enter does: round and filled in the accent, the + in
 * the accent's on-color. [label] is what TalkBack says and the bubble on a long-press.
 * - [enabled]: it takes a tap.
 * - [ready]: it looks ready; dimmed while not, as while it is off. Reminders' stays on while it is
 *   dimmed, so a tap can say why it can't set the reminder yet.
 * - [icon]: what it shows in place of the + (the Assistant's Ask: the send icon).
 * - [tonal]: filled in the tonal container and its on-color rather than the accent, for a second
 *   action in the same place (the Assistant's Stop while an answer comes).
 */
@Composable
internal fun ComposerAdd(
    label: String,
    onClick: () -> Unit,
    tag: String,
    enabled: Boolean = true,
    ready: Boolean = enabled,
    @DrawableRes icon: Int = R.drawable.ic_add,
    tonal: Boolean = false,
) {
    val dimContainer = MaterialTheme.colorScheme.surfaceContainerHighest
    val dimContent = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    // From the theme's colors with only the dimmed ones changed: filledIconButtonColors(…) or
    // filledTonalIconButtonColors(…) given only some arguments takes the icon's color from the text
    // around (contentColorFor of no color), not the fill's on-color.
    val theme = if (tonal) IconButtonDefaults.filledTonalIconButtonColors() else IconButtonDefaults.filledIconButtonColors()
    val colors = if (ready) theme.copy(
        disabledContainerColor = dimContainer,
        disabledContentColor = dimContent,
    ) else theme.copy(
        containerColor = dimContainer,
        contentColor = dimContent,
        disabledContainerColor = dimContainer,
        disabledContentColor = dimContent,
    )
    val modifier = Modifier
        .size(48.dp)
        .testTag(tag)
    val content: @Composable () -> Unit = { Icon(painterResource(icon), contentDescription = label) }
    val end = Modifier.padding(end = 4.dp)
    if (tonal) Labeled(label, end) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            enabled = enabled,
            colors = colors,
            modifier = modifier,
            content = content,
        )
    } else Labeled(label, end) {
        FilledIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            enabled = enabled,
            colors = colors,
            modifier = modifier,
            content = content,
        )
    }
}

/**
 * An open search in a [ComposerBar], in the place of its text and Add: one line after the search
 * icon, [placeholder] while it is empty, and × at the end, which closes it ([onClose]). Tags:
 * [tag], and `<tag>-close` for ×.
 */
@Composable
internal fun RowScope.ComposerSearch(
    state: TextFieldState,
    placeholder: String,
    onClose: () -> Unit,
    tag: String,
    focus: FocusRequester? = null,
) {
    TextField(
        state = state,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors().inComposer(),
        modifier = Modifier.noAutofill()
            .weight(1f)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .testTag(tag),
    )
    LabeledIconButton(
        R.drawable.ic_close,
        "Close search",
        onClick = onClose,
        modifier = Modifier
            .padding(end = 4.dp)
            .testTag("$tag-close"),
    )
}

/**
 * While [asked], gives [focus] (a composer's field) the focus and brings the keyboard up, then
 * calls [done]: a window opened to type a new item, as an empty Todos or Reminders card's Add todo
 * and Add reminder open it. The composer is in the page's bottom bar, laid out after the page, so it
 * waits a frame or two for the field to be there.
 */
@Composable
internal fun FocusWhenAsked(asked: Boolean, focus: FocusRequester, done: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(asked) {
        if (!asked) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { focus.requestFocus() }
        keyboard?.show()
        done()
    }
}
