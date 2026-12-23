// LAST_UPDATED: [2026-12-23 Wed 23:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.NoteLinks
import com.mtwabpin.kolahal.productivity.NoteLists
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.NoteText
import com.mtwabpin.kolahal.terminal.NoteActions
import com.mtwabpin.kolahal.terminal.NotesViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.clearOfSides
import com.mtwabpin.kolahal.ui.noMatchText
import com.mtwabpin.kolahal.ui.PageWay
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.closeOut
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.rememberToday
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.openIn
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rememberPageMotion
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import kotlinx.coroutines.launch

/**
 * Notes (`gui notes`), in its window of its own ([NotesActivity]): the list of notes, the pinned ones
 * first, then the most recently edited, with a search, and the editor of one note ([NoteActions]). Back goes from
 * the editor to the list, and from the list it closes the window ([onClose]). The two move as
 * Settings' pages do ([rememberPageMotion]): a note comes in from the side, and Back takes it out.
 */
@Composable
internal fun NotesScreen(vm: NotesViewModel, onClose: () -> Unit) {
    val actions = vm.actions
    val draft by actions.draft.collectAsStateWithLifecycle()
    // One for both pages: "Deleted note … Undo" shows on the list the editor closed to.
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    // Kept here, so the list is where it was when a note closes, its search too.
    val listState = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf("") }
    // Other words typed scroll to the first note found, the latest nearest the field; the list that
    // comes back from a note, or with the window made again, stays where it was.
    val searchedFor = remember { arrayOf(query) }
    LaunchedEffect(query) {
        if (query != searchedFor[0]) {
            searchedFor[0] = query
            if (query.isNotBlank()) listState.scrollToItem(0)
        }
    }
    val motion = rememberPageMotion()
    AnimatedContent(
        targetState = draft,
        contentKey = { it != null },
        transitionSpec = { motion.transform(if (targetState != null) PageWay.FORWARD else PageWay.BACK) },
        label = "notes page",
    ) { open ->
        if (open != null) NoteEditor(open, actions, snackbar)
        else NotesList(actions, snackbar, listState, query, onQuery = { query = it }, onBack = onClose)
    }
}

/** Below the list: the floating New note (56 dp), its 16 dp from the bar, and 8 dp more. */
private val FAB_ROOM = 80.dp

/**
 * The list: plain rows of the note's title, a few lines of the rest ([NotePreview]), and when it was edited
 * ([NoteText.date]). A tap opens one; a long press pins it to the top, or unpins it. With a note
 * pinned, the list is two groups: Pinned, then Others. The search, docked at the bottom, keeps the notes that have
 * every word typed, listed upward from it: the latest nearest the field. New note floats above the
 * search at its end, within reach of a thumb. [query] is the search's words; [onQuery] hears them
 * typed.
 */
@Composable
private fun NotesList(
    actions: NoteActions,
    snackbar: SnackbarHostState,
    listState: LazyListState,
    query: String,
    onQuery: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { NoteStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val notes by produceIo<List<Note>?>(null, changes, what = "Notes") { store.all() }
    val words = SearchWords.of(query)
    val shown = remember(notes, query) { notes?.filter { SearchWords.allIn(words, listOf(it.text)) } }
    val clock24 = rememberClock24()
    // What "Yesterday" and a time of day are seen from: again at each write, and at midnight.
    val today = rememberToday()
    val now = remember(notes, today) { System.currentTimeMillis() }

    // While searching, the notes found go up from the field at the bottom, the latest nearest it.
    val searching = query.isNotBlank()

    CommandScreen(
        title = { Text("Notes") },
        onBack = onBack,
        snackbar = snackbar,
        // The search docks at the bottom. New note floats above it at the end, there before the first
        // note too, so it stays in one place.
        field = {
            SearchField(
                query = query,
                onQuery = onQuery,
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
                modifier = Modifier.testTag("notes-new"),
            )
        },
        fabFloats = true,
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = pageSides().padding(
                top = padding.calculateTopPadding() + 8.dp,
                // Room for New note, so the last note can scroll clear of it.
                bottom = padding.calculateBottomPadding() + FAB_ROOM,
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
                shown.isNullOrEmpty() -> item(key = "none") { NoMatchNote(noMatchText("note", query)) }
                // Laid out from the bottom while searching: the first is the lowest, its shape the last's.
                // The pinned ones come first ([NoteStore.all]): nearest the field.
                searching -> itemsIndexed(shown, key = { _, n -> n.id }) { i, note ->
                    NoteRow(note, shown.size - 1 - i, shown.size, now, clock24, Modifier.animateItem(), actions)
                }
                // With a note pinned: the Pinned group, then Others, each a group of its own.
                shown.any { it.pinned } -> {
                    val (pinned, others) = shown.partition { it.pinned }
                    item(key = "h:pinned") { GroupHeader("Pinned") }
                    itemsIndexed(pinned, key = { _, n -> n.id }) { i, note ->
                        NoteRow(note, i, pinned.size, now, clock24, Modifier.animateItem(), actions)
                    }
                    if (others.isNotEmpty()) item(key = "h:others") { GroupHeader("Others") }
                    itemsIndexed(others, key = { _, n -> n.id }) { i, note ->
                        NoteRow(note, i, others.size, now, clock24, Modifier.animateItem(), actions)
                    }
                }
                else -> itemsIndexed(shown, key = { _, n -> n.id }) { i, note ->
                    NoteRow(note, i, shown.size, now, clock24, Modifier.animateItem(), actions)
                }
            }
        }
    }
}

/**
 * A note's row. A tap opens it; a long press opens a menu with Pin to top (Unpin for a pinned
 * note) and Delete, with Undo. A pinned note has a small pin before its date.
 */
@Composable
private fun NoteRow(
    note: Note,
    index: Int,
    count: Int,
    now: Long,
    clock24: Boolean,
    modifier: Modifier,
    actions: NoteActions,
) {
    // A checklist item as its title: ☐ and ☑.
    val title = NoteText.rowTitle(NoteLists.withBoxes(note.text))
    val preview = remember(note.text) { NoteText.preview(note.text) }
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        SegmentedListItem(
            onClick = { actions.open(note) },
            shapes = segShapes(index, count),
            colors = segColors(),
            supportingContent = if (preview.lines.isEmpty()) null else {
                { NotePreview(preview) }
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.pinned) {
                        Icon(
                            painterResource(R.drawable.ic_push_pin_fill),
                            "Pinned",
                            Modifier
                                .size(16.dp)
                                .testTag("note-pinned"),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        NoteText.date(note.updated, now, clock24 = clock24),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            },
            onLongClick = { menu = true },
            onLongClickLabel = "Show the menu",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("note-${note.id}"),
        ) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                DropdownMenuItem(
                    text = { Text(if (note.pinned) "Unpin" else "Pin to top") },
                    leadingIcon = { Icon(painterResource(if (note.pinned) R.drawable.ic_push_pin_fill else R.drawable.ic_push_pin), null) },
                    shape = MenuDefaults.leadingItemShape,
                    onClick = {
                        menu = false
                        actions.pin(note, !note.pinned)
                    },
                    modifier = Modifier.testTag("note-pin"),
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                    shape = MenuDefaults.trailingItemShape,
                    onClick = {
                        menu = false
                        actions.remove(note)
                    },
                    modifier = Modifier.testTag("note-delete"),
                )
            }
        }
    }
}

/**
 * A row's preview ([NoteText.preview]): a line each, a list item with its bullet, number or box (☐,
 * ☑) in front, as the editor shows them. A checked item's words are struck through and dimmed.
 */
@Composable
private fun NotePreview(preview: NoteText.Preview) {
    val muted = MaterialTheme.colorScheme.outline
    Column(Modifier.testTag("note-preview")) {
        preview.lines.forEach { line ->
            val mark = when (line.kind) {
                NoteLists.Kind.BULLET -> "•"
                NoteLists.Kind.NUMBER -> "${line.number}."
                NoteLists.Kind.CHECKLIST -> if (line.checked) "☑" else "☐"
                null -> null
            }
            Row {
                if (mark != null) {
                    Text(mark, color = if (line.kind == NoteLists.Kind.CHECKLIST) Color.Unspecified else muted)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    line.words,
                    maxLines = preview.rows,
                    overflow = TextOverflow.Ellipsis,
                    color = if (line.checked) muted else Color.Unspecified,
                    textDecoration = if (line.checked) TextDecoration.LineThrough else null,
                )
            }
        }
    }
}

/**
 * The editor: the note's first line as a large title, wrapped to three lines at most ([TITLE_LINES]),
 * a longer one scrolling inside them, and the rest in the body font under it. The top bar says when
 * it was last saved, and its menu has Share and Delete. What is typed is saved as it is typed
 * ([NoteActions]); Back closes it. Web addresses are underlined, and while the cursor is in one a
 * button at the bottom opens it, fading in ([NoteLinks]). The body has lists ([NoteBody]): while it
 * is typed in, the bar at the bottom has a row of Bullets, Numbers, Checklist and Reset checklist;
 * without typing, Reset checklist while an item is checked. A link the cursor is in gets a row above.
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
    // The link the cursor is in, in the field being typed in: a button at the bottom opens it.
    var inTitle by remember { mutableStateOf(false) }
    var inBody by remember { mutableStateOf(false) }
    val link by remember(draft) {
        derivedStateOf {
            when {
                inTitle -> linkAtCursor(draft.title)
                inBody -> linkAtCursor(draft.body)
                else -> null
            }
        }
    }
    val links = rememberLinkUnderline(MaterialTheme.colorScheme.primary)
    val bodyLook = rememberBodyLook(
        link = MaterialTheme.colorScheme.primary,
        muted = MaterialTheme.colorScheme.onSurfaceVariant,
        lineHeight = MaterialTheme.typography.bodyLarge.lineHeight,
    )
    val scope = rememberCoroutineScope()
    val body = draft.body
    // The kind of list the cursor's lines are, while the body is typed in: its button shows on.
    val kind by remember(draft) {
        derivedStateOf { if (inBody) NoteLists.kindAt(body.text, body.selection.min, body.selection.max) else null }
    }
    // The tool row shows while the body is typed in, and without typing while an item is checked.
    val checked by remember(draft) { derivedStateOf { NoteLists.hasChecked(body.text) } }
    val tools = inBody || checked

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
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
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
        // Two rows of their own: the link the cursor is in, across the bar, and under it the tool
        // row, whose places share the width evenly ([ToolRow]).
        actions = if (!tools && link == null) null else {
            {
                Column(Modifier.weight(1f)) {
                    // The link's row opens above the tools as the cursor goes into a link, and closes as it leaves.
                    AnimatedContent(
                        targetState = link,
                        contentKey = { it != null },
                        transitionSpec = fadeSwap(),
                        label = "link row",
                    ) { open ->
                        if (open != null) Column {
                            Button(
                                onClick = {
                                    if (!openLink(context, open.url)) scope.launch { snackbar.showSnackbar("No app can open ${open.url}") }
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("note-open-link"),
                            ) {
                                Icon(painterResource(R.drawable.ic_open_in_new), null, Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                Text("Open ${NoteLinks.label(open.url)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (tools) Spacer(Modifier.height(8.dp))
                        }
                    }
                    AnimatedVisibility(visible = tools, enter = openIn(), exit = closeOut(), label = "tool row") {
                        ToolRow(
                            lists = inBody,
                            current = kind,
                            canReset = checked,
                            onKind = { convertLines(body, it) },
                            onReset = { resetChecklist(body, scope, snackbar) },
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
                .clearOfSides()
                .padding(horizontal = 4.dp),
        ) {
            TextField(
                state = draft.title,
                textStyle = MaterialTheme.typography.headlineSmall,
                outputTransformation = links,
                // One paragraph that wraps, three lines at most so the body keeps its room; a longer one scrolls
                // inside them. A line break typed or pasted becomes a space.
                inputTransformation = OneParagraph,
                placeholder = { Text("Title", style = MaterialTheme.typography.headlineSmall) },
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = TITLE_LINES),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors().bare(),
                modifier = Modifier.noAutofill()
                    .fillMaxWidth()
                    .focusRequester(titleFocus)
                    .onFocusChanged { inTitle = it.isFocused }
                    .semantics { contentDescription = "Title" }
                    .testTag("note-title"),
            )
            NoteBody(
                state = draft.body,
                look = bodyLook,
                onFocus = { inBody = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

/** How many lines the note's title takes at most, on its page: a longer one scrolls inside them. */
private const val TITLE_LINES = 3

/** A note's title is one paragraph: each line break typed or pasted becomes a space. */
private val OneParagraph = InputTransformation {
    for (i in 0 until length) if (charAt(i) == '\n' || charAt(i) == '\r') replace(i, i + 1, " ")
}

/** Offers [text] to another app through Android's share sheet. Without one that takes it, nothing happens. */
private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** The link [field]'s cursor is in or just after ([NoteLinks.at]); none while text is selected. */
private fun linkAtCursor(field: TextFieldState): NoteLinks.Link? {
    val selection = field.selection
    return if (selection.collapsed) NoteLinks.at(field.text, selection.start) else null
}

/** Underlines the links in a field's words, in [color]. Only how the words look: the note's text stays as typed. */
@Composable
private fun rememberLinkUnderline(color: Color): OutputTransformation = remember(color) {
    val style = SpanStyle(color = color, textDecoration = TextDecoration.Underline)
    OutputTransformation { NoteLinks.find(asCharSequence()).forEach { addStyle(style, it.start, it.end) } }
}

/** Opens [url] in the browser (or in the app that handles it). False when no app can open it. */
private fun openLink(context: Context, url: String): Boolean =
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.isSuccess
