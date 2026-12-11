// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.TodoActions
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segShapes

/**
 * Todo (`gui todo`), in its window of its own ([TodoActivity]): the todo list, open items first and
 * finished ones after, in the store's order within each ([TodoStore.all]), with a field to add one
 * docked at the bottom, and Search and the menu beside it. Back closes the window ([onClose]).
 * - Search turns the field into a search, as Notes' list has ([SearchField]): it keeps the todos that
 *   have every word typed ([SearchWords]), open and finished in their places. Its × closes it, and
 *   so does Back, and the add field comes back.
 * - A tap on a row ticks it or unticks it, as the widget and the log do.
 * - A long press on a row offers Edit and Delete; the menu beside the field has Delete finished. Deletes
 *   show Undo ([TodoActions]).
 * - The list follows writes made anywhere: the prompt, the widget, a script ([TodoStore.changes]).
 */
@Composable
internal fun TodoScreen(vm: TodoViewModel, onClose: () -> Unit) {
    val actions = vm.actions
    val context = LocalContext.current
    val store = remember { TodoStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val todos by produceIo<List<Todo>?>(null, changes, what = "Todos") { store.all() }
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    val field = rememberTextFieldState()
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Todo?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val words = SearchWords.of(query)
    val shown = todos?.filter { SearchWords.allIn(words, listOf(it.text)) }
    val closeSearch = {
        searching = false
        query = ""
    }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching) { if (searching) runCatching { searchFocus.requestFocus() } }

    CommandScreen(
        title = { Text("Todo") },
        onBack = if (searching) closeSearch else onClose,
        snackbar = snackbar,
        // Docked at the bottom like a chat box: Enter adds the item and keeps the keyboard up, with the
        // field right on it, for the next one. The search takes its place while it is open.
        field = {
            if (searching) SearchField(
                query = query,
                onQuery = { query = it },
                placeholder = "Search todos",
                clear = "Close the search",
                onClear = closeSearch,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(searchFocus)
                    .testTag("todo-search"),
            ) else TextField(
                state = field,
                placeholder = { Text("Add a todo") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_add), null) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = {
                    actions.add(field.text.toString())
                    field.clearText()
                },
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                modifier = Modifier.noAutofill()
                    .weight(1f)
                    .semantics { contentDescription = "Add a todo" }
                    .testTag("todo-add"),
            )
        },
        actions = {
            if (!searching) LabeledIconButton(R.drawable.ic_search, "Search todos", onClick = { searching = true })
            Box {
                LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { menu = true })
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text("Delete finished") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_clear_all), null) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            onClick = {
                                menu = false
                                actions.deleteFinished()
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("todo-list"),
        ) {
            val list = shown
            when {
                list == null -> Unit // the first read; the rows come within a frame or two
                // It fades out as the first todo comes.
                todos!!.isEmpty() -> animatedItem(key = "empty") { EmptyNote("No todos yet") }
                list.isEmpty() -> item(key = "none") { NoMatchNote("No todos match “$query”") }
                else -> itemsIndexed(list, key = { _, t -> t.id }) { i, todo ->
                    TodoRow(
                        todo,
                        i,
                        list.size,
                        Modifier.animateItem(),
                        onToggle = { actions.toggle(todo) },
                        onEdit = { editing = todo },
                        onDelete = { actions.delete(todo) },
                    )
                }
            }
        }
    }

    editing?.let { todo ->
        EditTodoDialog(
            todo,
            onDismiss = { editing = null },
            onSave = {
                editing = null
                actions.edit(todo, it)
            },
        )
    }
}

/**
 * One todo: a checkbox and its text, struck through and dimmed once it is finished. A tap ticks or
 * unticks it; a long press opens a menu with Edit and Delete.
 */
@Composable
private fun TodoRow(
    todo: Todo,
    index: Int,
    count: Int,
    modifier: Modifier,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        SegmentedListItem(
            checked = todo.done,
            onCheckedChange = { onToggle() },
            shapes = segShapes(index, count),
            colors = todoColors(),
            leadingContent = { Checkbox(checked = todo.done, onCheckedChange = null) },
            onLongClick = { menu = true },
            onLongClickLabel = "Edit or delete",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("todo-${todo.id}"),
        ) {
            Text(
                todo.text,
                textDecoration = if (todo.done) TextDecoration.LineThrough else null,
            )
        }
        DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                DropdownMenuItem(
                    text = { Text("Edit") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
                    shape = MenuDefaults.leadingItemShape,
                    onClick = {
                        menu = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                    shape = MenuDefaults.trailingItemShape,
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/**
 * The rows' colors: those of the app's other grouped rows ([com.mtwabpin.kolahal.ui.theme.segColors]),
 * and a finished todo (a checked row) on the same container, its text and checkbox dimmed.
 */
@Composable
private fun todoColors() = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    selectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedLeadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** The box to change a todo's text in: Save, or Enter, keeps it; Cancel leaves it. Empty text can't be saved. */
@Composable
private fun EditTodoDialog(todo: Todo, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(todo.id) { mutableStateOf(TextFieldValue(todo.text, TextRange(todo.text.length))) }
    val ok = text.text.isNotBlank()
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text("Edit todo") },
        text = {
            TextField(
                shape = TextFieldDefaults.roundedShape,
                colors = fieldColors(),
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (ok) onSave(text.text) }),
                modifier = Modifier.noAutofill()
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .testTag("todo-edit"),
            )
            // In the dialog's own window, once the box is there: the keyboard opens with it.
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = ok,
                onClick = { onSave(text.text) },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}
