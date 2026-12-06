// LAST_UPDATED: [2026-12-04 Fri 19:03]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.NoteText
import com.mtwabpin.kolahal.terminal.NoteActions
import com.mtwabpin.kolahal.terminal.NotesViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24

/**
 * Notes (`gui notes`), in its window of its own ([NotesActivity]): the list of notes, the most
 * recently edited first, with a search, and the editor of one note ([NoteActions]). Back goes from
 * the editor to the list, and from the list it closes the window ([onClose]).
 */
@Composable
internal fun NotesScreen(vm: NotesViewModel, onClose: () -> Unit) {
    val actions = vm.actions
    val draft by actions.draft.collectAsStateWithLifecycle()
    // One for both pages: "Deleted note … Undo" shows on the list the editor closed to.
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    val open = draft
    if (open != null) NoteEditor(open, actions, snackbar)
    else NotesList(actions, snackbar, onBack = onClose)
}

/**
 * The list: plain rows of the note's title, up to two lines of the rest, and when it was edited
 * ([NoteText.date]). A tap opens one. The search, docked at the bottom with New note at its end,
 * keeps the notes that have every word typed, listed upward from it: the latest nearest the field.
 */
@Composable
private fun NotesList(actions: NoteActions, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { NoteStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val notes by produceIo<List<Note>?>(null, changes, what = "Notes") { store.all() }
    var query by rememberSaveable { mutableStateOf("") }
    val words = SearchWords.of(query)
    val shown = notes?.filter { SearchWords.allIn(words, listOf(it.text)) }
    val clock24 = rememberClock24()
    val now = remember(notes) { System.currentTimeMillis() }

    // While searching, the notes found go up from the field at the bottom, the latest nearest it.
    val searching = query.isNotBlank()
    val listState = rememberLazyListState()
    LaunchedEffect(searching, query) { if (searching) listState.scrollToItem(0) }

    CommandScreen(
        title = { Text("Notes") },
        onBack = onBack,
        snackbar = snackbar,
        // The search docks at the bottom, with New note at its end. It is there before the first
        // note too, so New note stays in one place.
        field = {
            SearchField(
                query = query,
                onQuery = { query = it },
                placeholder = "Search notes",
                clear = "Clear the search",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .weight(1f)
                    .testTag("notes-search"),
            )
        },
        floatingActionButton = {
            SmallExtendedFloatingActionButton(
                onClick = actions::openNew,
                icon = { Icon(painterResource(R.drawable.ic_add), "New note") },
                text = { Text("New note") },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + if (searching) 8.dp else 24.dp,
            ),
            reverseLayout = searching,
            verticalArrangement = Arrangement.spacedBy(
                ListItemDefaults.SegmentedGap,
                if (searching) Alignment.Bottom else Alignment.Top,
            ),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("notes-list"),
        ) {
            when {
                notes == null -> Unit // the first read; the rows come within a frame or two
                notes!!.isEmpty() -> item(key = "empty") { EmptyNote("No notes yet") }
                shown.isNullOrEmpty() -> item(key = "none") { NoMatchNote("No notes match “$query”") }
                // Laid out from the bottom while searching: the first is the lowest, its shape the last's.
                searching -> itemsIndexed(shown, key = { _, n -> n.id }) { i, note ->
                    NoteRow(note, shown.size - 1 - i, shown.size, now, clock24, Modifier.animateItem()) { actions.open(note) }
                }
                else -> itemsIndexed(shown, key = { _, n -> n.id }) { i, note ->
                    NoteRow(note, i, shown.size, now, clock24, Modifier.animateItem()) { actions.open(note) }
                }
            }
        }
    }
}

@Composable
private fun NoteRow(
    note: Note,
    index: Int,
    count: Int,
    now: Long,
    clock24: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val title = NoteText.rowTitle(note.text)
    val preview = NoteText.preview(note.text)
    SegmentedListItem(
        onClick = onClick,
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = if (preview.isEmpty()) null else {
            { Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        },
        trailingContent = {
            Text(
                NoteText.date(note.updated, now, clock24 = clock24),
                style = MaterialTheme.typography.labelMedium,
            )
        },
        modifier = modifier.testTag("note-${note.id}"),
    ) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/**
 * The editor: the note's first line as a large title, and the rest in the body font under it. The
 * top bar says when it was last saved, and its menu has Share and Delete. What is typed is saved as
 * it is typed ([NoteActions]); Back closes it.
 */
@Composable
private fun NoteEditor(draft: NoteActions.Draft, actions: NoteActions, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val edited by draft.edited.collectAsStateWithLifecycle()
    val clock24 = rememberClock24()
    var menu by remember { mutableStateOf(false) }
    // A new note starts with the keyboard up, in its title.
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(draft) { if (draft.start == null) titleFocus.requestFocus() }

    CommandScreen(
        title = {
            Text(
                edited?.let { NoteText.edited(it, clock24 = clock24) }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onBack = actions::close,
        large = false,
        snackbar = snackbar,
        titleActions = {
            Box {
                LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { menu = true })
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_share), null) },
                            shape = MenuDefaults.leadingItemShape,
                            onClick = {
                                menu = false
                                val (title, body) = draft.title.text.toString() to draft.body.text.toString()
                                share(context, NoteText.join(title, body))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                            shape = MenuDefaults.trailingItemShape,
                            onClick = {
                                menu = false
                                actions.delete()
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                .padding(horizontal = 4.dp),
        ) {
            TextField(
                state = draft.title,
                textStyle = MaterialTheme.typography.headlineSmall,
                placeholder = { Text("Title", style = MaterialTheme.typography.headlineSmall) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors().bare(),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocus)
                    .semantics { contentDescription = "Title" }
                    .testTag("note-title"),
            )
            TextField(
                state = draft.body,
                textStyle = MaterialTheme.typography.bodyLarge,
                placeholder = { Text("Note") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors().bare(),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .semantics { contentDescription = "Note" }
                    .testTag("note-body"),
            )
        }
    }
}

/** The text fields' colors with no box and no line under the field: the editor's fields are the page. */
private fun TextFieldColors.bare() = copy(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
)

/** Offers [text] to another app through Android's share sheet. Without one that takes it, nothing happens. */
private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}
