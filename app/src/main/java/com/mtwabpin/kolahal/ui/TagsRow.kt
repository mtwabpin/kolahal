// LAST_UPDATED: [2026-12-24 Thu 13:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.productivity.TodoTags

/** The most tags [TagsRow] offers at once: typing narrows them. */
private const val OFFERED = 8

/** What is typed in the field of a [TagsRow] and not entered yet ([typed]), and whether the field shows ([open]). */
@Stable
internal class TagDraft(open: Boolean, typed: String) {
    var open by mutableStateOf(open)
    var typed by mutableStateOf(typed)

    /** The tag typed, for a thing that has [tags]: null when it is no tag, one of them, or one too many. It is taken once. */
    fun take(tags: List<String>): String? {
        val tag = if (open) TodoTags.of(typed) else null
        typed = ""
        return tag?.takeIf { it !in tags && tags.size < TodoTags.MAX }
    }
}

private val TagDraftSaver = listSaver<TagDraft, Any>({ listOf(it.open, it.typed) }, { TagDraft(it[0] as Boolean, it[1] as String) })

/** The [TagDraft] of a [TagsRow], kept over a rotation. [open]: its field shows from the start. */
@Composable
internal fun rememberTagDraft(open: Boolean = false): TagDraft = rememberSaveable(saver = TagDraftSaver) { TagDraft(open, "") }

/**
 * The tags of one thing, to change: a todo's on its page, a feed's on its sheet. A chip for each of
 * [tags], whose tap (or its ×) takes it away, and a small field that adds one while there is room
 * ([TodoTags.MAX]): under it the tags of [known] that start with what is typed, a tap adding one, and
 * New tag “…” for a word that is none of them yet; Enter adds what is typed. The field keeps only what
 * a tag may hold, in lower case ([TodoTags.of]). Each change goes to [onChange], with all the tags.
 * - On a todo's page the chips are outlined in the accent, and Add tag, a chip after them, opens the field.
 * - With [fieldOpen] (a feed's sheet) the field and the tags to pick are always there, so there is no
 *   Add tag, and the tags are written as the Feeds window's picker has them, `#tech`: the feed's own
 *   filled in the accent, the others not.
 *
 * What is typed and not entered yet is in [draft], kept over a rotation. When the page or the sheet closes, it is added
 * if it is a tag; a page that saves as it closes takes it first ([TagDraft.take]).
 *
 * [id] starts the test tags: `<id>-tags`, with `-<tag>` a chip; `<id>-add-tag`; `<id>-new-tag` the
 * field, with `-<tag>` a tag to pick and `-new` a new one.
 */
@Composable
internal fun TagsRow(
    tags: List<String>,
    known: List<String>,
    id: String,
    fieldOpen: Boolean = false,
    draft: TagDraft = rememberTagDraft(fieldOpen),
    onChange: (List<String>) -> Unit,
) {
    val typed = draft.typed
    val focus = remember { FocusRequester() }
    val activity = LocalActivity.current
    val leave by rememberUpdatedState { draft.take(tags)?.let { onChange(TodoTags.merged(tags, listOf(it))) } }
    // The window closing: there is time to save, which there isn't once the page has gone with it.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (activity?.isFinishing == true) leave() }
    DisposableEffect(draft) { onDispose { if (activity?.isChangingConfigurations != true) leave() } }
    val add: (String) -> Unit = { tag ->
        onChange(TodoTags.merged(tags, listOf(tag)))
        draft.typed = ""
        draft.open = fieldOpen
    }
    val room = tags.size < TodoTags.MAX
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.secondary
    val tagColors = if (fieldOpen) InputChipDefaults.inputChipColors(
        containerColor = scheme.primary,
        labelColor = scheme.onPrimary,
        trailingIconColor = scheme.onPrimary,
    ) else InputChipDefaults.inputChipColors(
        labelColor = accent,
        trailingIconColor = accent,
    )
    val tagBorder = if (fieldOpen) null
    else InputChipDefaults.inputChipBorder(enabled = true, selected = false, borderColor = accent.copy(alpha = 0.6f))
    if (tags.isNotEmpty() || !fieldOpen) FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("$id-tags"),
    ) {
        tags.forEach { tag ->
            InputChip(
                selected = false,
                onClick = { onChange(tags - tag) },
                label = { Text(if (fieldOpen) "#$tag" else tag) },
                trailingIcon = {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = "Remove $tag",
                        modifier = Modifier.size(InputChipDefaults.IconSize),
                    )
                },
                shapes = InputChipDefaults.shapes(),
                colors = tagColors,
                border = tagBorder,
                modifier = Modifier.testTag("$id-tags-$tag"),
            )
        }
        if (!fieldOpen) InputChip(
            selected = draft.open,
            onClick = { draft.open = !draft.open },
            label = { Text("Add tag") },
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(InputChipDefaults.IconSize))
            },
            enabled = room,
            shapes = InputChipDefaults.shapes(),
            modifier = Modifier.testTag("$id-add-tag"),
        )
    }
    val shown = if (fieldOpen) room else draft.open
    if (!shown) return
    val wanted = TodoTags.of(typed)
    val offered = known.filter { it !in tags && it.startsWith(typed) }.take(OFFERED)
    if (tags.isNotEmpty() || !fieldOpen) Spacer(Modifier.height(8.dp))
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = typed,
        // Only what a tag may hold, in lower case: a `#` typed first goes.
        onValueChange = { draft.typed = TodoTags.field(it) },
        label = { Text(if (fieldOpen) "Add a tag" else "Tag") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
        // With nothing typed, Enter puts the keyboard away.
        keyboardActions = KeyboardActions(onDone = {
            if (wanted != null) add(wanted) else if (typed.isEmpty()) defaultKeyboardAction(ImeAction.Done)
        }),
        modifier = Modifier.noAutofill()
            .fillMaxWidth()
            .focusRequester(focus)
            .testTag("$id-new-tag"),
    )
    // Opened by Add tag, the field takes the focus; one that is always there waits for a tap.
    if (!fieldOpen) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    if (offered.isEmpty() && (wanted == null || wanted in tags)) return
    Spacer(Modifier.height(8.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        offered.forEach { tag ->
            InputChip(
                selected = false,
                onClick = { add(tag) },
                label = {
                    if (fieldOpen) Text("#$tag", Modifier.semantics { contentDescription = "Add tag $tag" }) else Text(tag)
                },
                shapes = InputChipDefaults.shapes(),
                colors = if (fieldOpen) InputChipDefaults.inputChipColors(
                    containerColor = scheme.surfaceContainerHighest,
                    labelColor = accent,
                ) else InputChipDefaults.tonalInputChipColors(),
                border = if (fieldOpen) null else InputChipDefaults.inputChipBorder(enabled = true, selected = false),
                modifier = Modifier.testTag("$id-new-tag-$tag"),
            )
        }
        if (wanted != null && wanted !in tags && wanted !in known) InputChip(
            selected = false,
            onClick = { add(wanted) },
            label = { Text("New tag “$wanted”") },
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(InputChipDefaults.IconSize))
            },
            shapes = InputChipDefaults.shapes(),
            colors = InputChipDefaults.inputChipColors(
                labelColor = scheme.primary,
                leadingIconColor = scheme.primary,
            ),
            modifier = Modifier.testTag("$id-new-tag-new"),
        )
    }
}
