// LAST_UPDATED: [2026-12-17 Thu 14:39]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoOrder
import com.mtwabpin.kolahal.productivity.TodoSort
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.inViewAtOpen
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.LocalDate

/** What the window reads of the store at once: the todos in the list's order, the sort that made it, and the tag picked ([TodoStore.tag]). */
private data class TodoRead(val todos: List<Todo>, val sort: TodoSort, val tag: String?)

/**
 * Todo (`gui todo`), in its window of its own ([TodoActivity]): the todo list in the list's order
 * ([com.mtwabpin.kolahal.productivity.TodoOrder]), with one composer docked at the bottom ([Composer]:
 * the tag filter, the text and a round Add in one rounded container), and Search, Sort and the menu in
 * the title row. Back closes the window ([onClose]).
 * - The pinned todos come first, each with a pin; then the others, each with a handle to drag it
 *   to its place (with Sort on Custom); then Done · 3, folded until a tap opens it.
 * - A row wraps its text, shows its due day as a chip at its end ("Tomorrow", "Today 18:30", in
 *   the error color from Yesterday back, with a bell when it has a reminder), then its tags as
 *   small chips outlined in the accent ([TagChip]), and two lines of its description under it, dimmed.
 * - Tags: a word typed as `#errands` in the field tags the todo and leaves its text ([TodoTags.split]).
 *   While one is typed, the tags that start so show in a row just above the composer ([TagSuggestions]);
 *   a tap completes it. At the composer's left, the tag filter ([TagPicker]): All, or one tag, each with its
 *   open todos; the list then has only that tag's todos, the pinned ones on top, Done after. A todo
 *   added while a tag is picked gets that tag. The pick is remembered ([TodoStore.tag]). With no tags
 *   at all there is no filter, and the text starts at the composer's left.
 * - Sort: Custom, your order, or By due date: the dated ones first, the overdue at the top, then
 *   the others in your order. The pinned ones stay on top in both. It is remembered ([TodoStore.sort]).
 * - Search, in the title row, turns the composer into a search in the same container: it keeps the todos that
 *   have every word typed in their text, description or tags ([SearchWords]), the finished ones shown
 *   too, whatever tag is picked.
 *   Its × closes it, and so does Back, and the composer comes back.
 * - A tap on a row ticks it or unticks it, as the widget and the log do.
 * - A long press on a row opens its menu: Pin to top or Unpin, Set date…, Edit (the sheet,
 *   [EditTodoSheet]), Move up, Move down, and Delete. The menu beside Sort has Delete finished.
 *   Deletes show Undo ([com.mtwabpin.kolahal.terminal.TodoActions]).
 * - The list follows writes made anywhere: the prompt, the widget, a script ([TodoStore.changes]).
 */
@Composable
internal fun TodoScreen(vm: TodoViewModel, onClose: () -> Unit) {
    val actions = vm.actions
    val context = LocalContext.current
    val store = remember { TodoStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val read by produceIo<TodoRead?>(null, changes, what = "Todos") { TodoRead(store.all(), store.sort(), store.tag()) }
    val todos = read?.todos
    val sort = read?.sort ?: TodoSort.CUSTOM
    // The tag picked, while a todo has it; the tags for the picker, each with its open todos; the tags, most used first, to complete one typed.
    val tag = todos?.let { TodoTags.shown(it, read?.tag) }
    val tagCounts = remember(todos) { todos?.let(TodoTags::openCounts).orEmpty() }
    val known = remember(todos) { todos?.let(TodoTags::byUse).orEmpty() }
    val clock24 = rememberClock24()
    val today = remember(read) { LocalDate.now() }
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    val field = rememberTextFieldState()
    var menu by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Todo?>(null) }
    var dating by remember { mutableStateOf<Todo?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    // The search, typed in the composer while it is open.
    val search = rememberTextFieldState()
    val query = search.text.toString()
    var doneOpen by rememberSaveable { mutableStateOf(false) }
    val words = SearchWords.of(query)
    // A search looks through every todo; else the list has the tag's, or all of them.
    val shown = if (searching) todos?.filter { SearchWords.allIn(words, listOfNotNull(it.text, it.description) + it.tags) }
    else todos?.let { TodoTags.filter(it, tag) }
    val closeSearch = {
        searching = false
        search.clearText()
    }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching) { if (searching) runCatching { searchFocus.requestFocus() } }
    val canAdd = TodoTags.split(field.text.toString()).text.isNotBlank()
    val addTodo = {
        if (canAdd) {
            actions.add(field.text.toString(), tag)
            field.clearText()
        }
    }
    // The tag being typed at the cursor, while the field has the focus, and the tags it may be.
    var fieldFocused by remember { mutableStateOf(false) }
    val typing = if (searching || !fieldFocused || !field.selection.collapsed) null
    else TodoTags.typing(field.text.toString(), field.selection.end)
    val suggestions = typing?.let { TodoTags.suggested(known, field.text.toString(), it) }.orEmpty()

    // A drag moves the open todos that are not pinned, with Sort on Custom and no search.
    val canDrag = sort == TodoSort.CUSTOM && !searching
    val list = rememberLazyListState()
    // The todo being dragged, its offset from where the list lays it out, and the order the drag
    // has made, kept until the store has it.
    var dragging by remember { mutableStateOf<Long?>(null) }
    val offset = remember { mutableFloatStateOf(0f) }
    var dragOrder by remember { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(read) { if (dragging == null) dragOrder = null }
    val haptics = currentHaptics()

    val pinned = shown.orEmpty().filter { !it.done && it.pinned }
    val stored = shown.orEmpty().filter { !it.done && !it.pinned }
    val others = dragOrder?.let { order ->
        val byId = stored.associateBy { it.id }
        order.mapNotNull { byId[it] } + stored.filter { it.id !in order }
    } ?: stored
    val finished = shown.orEmpty().filter { it.done }
    val othersIds by rememberUpdatedState(others.map { it.id })
    val storedIds by rememberUpdatedState(stored.map { it.id })
    val dragOk by rememberUpdatedState(canDrag)

    // Moves the dragged todo past the row under its middle, once it is past that row's middle.
    fun follow() {
        val key = dragging ?: return
        val order = dragOrder ?: storedIds
        val items = list.layoutInfo.visibleItemsInfo
        val item = items.firstOrNull { it.key == key } ?: return
        val from = order.indexOf(key)
        if (from < 0) return
        val middle = item.offset + offset.floatValue + item.size / 2f
        val under = items.firstOrNull {
            val other = it.key as? Long
            other != null && other != key && other in order && middle >= it.offset && middle < it.offset + it.size
        } ?: return
        val to = order.indexOf(under.key as Long)
        // The list has laid out the last move: its places agree with the order's.
        if (under.index - item.index != to - from) return
        val half = under.offset + under.size / 2f
        if (if (under.index < item.index) middle > half else middle < half) return
        dragOrder = order.toMutableList().apply { add(to, removeAt(from)) }
        offset.floatValue += item.offset - under.offset
        haptics.play(Haptic.STEP)
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    CommandScreen(
        title = { Text("Todo") },
        onBack = if (searching) closeSearch else onClose,
        snackbar = snackbar,
        titleActions = {
            if (!searching) LabeledIconButton(R.drawable.ic_search, "Search todos", onClick = { searching = true })
            Box {
                LabeledIconButton(R.drawable.ic_sort, "Sort", onClick = { sorting = true })
                MenuPopup(expanded = sorting, onDismissRequest = { sorting = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        // The theme's accent, as the Plugins tab's Sort has it.
                        val colors = MenuDefaults.selectableItemColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.onPrimary,
                        )
                        TodoSort.entries.forEachIndexed { i, s ->
                            SelectableDropdownMenuItem(
                                selected = s == sort,
                                onClick = {
                                    sorting = false
                                    actions.sort(s)
                                },
                                text = { Text(s.label) },
                                shapes = MenuDefaults.itemShape(i, TodoSort.entries.size),
                                colors = colors,
                                modifier = Modifier.inViewAtOpen(s == sort).testTag("todo-sort-${s.key}"),
                            )
                        }
                    }
                }
            }
            Box {
                LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { menu = true })
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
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
        // One composer at the bottom, docked like a chat box ([Composer]): the tag filter, the text and
        // Add in one rounded container. Enter or Add adds the item and keeps the keyboard up, with the
        // field right on it, for the next one. It wraps a long todo over up to 4 lines, the container
        // growing with it; a todo has no line breaks, so Enter adds rather than starting a line. While
        // the search is open, the same container holds it.
        bottomBar = {
            Composer {
                if (searching) {
                    TextField(
                        state = search,
                        placeholder = { Text("Search todos", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        shape = TextFieldDefaults.roundedShape,
                        colors = fieldColors().inComposer(),
                        modifier = Modifier.noAutofill()
                            .weight(1f)
                            .focusRequester(searchFocus)
                            .testTag("todo-search"),
                    )
                    LabeledIconButton(
                        R.drawable.ic_close,
                        "Close search",
                        onClick = closeSearch,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .testTag("todo-search-close"),
                    )
                } else {
                    if (tagCounts.isNotEmpty()) TagPicker(
                        tag,
                        tagCounts,
                        open = todos.orEmpty().count { !it.done },
                        onPick = actions::showTag,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                    TextField(
                        state = field,
                        placeholder = { Text("Add a todo", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        inputTransformation = OneLine,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        onKeyboardAction = { addTodo() },
                        shape = TextFieldDefaults.roundedShape,
                        colors = fieldColors().inComposer(),
                        // The text starts at the container's left when there is no filter.
                        contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(
                            start = if (tagCounts.isEmpty()) 20.dp else 8.dp,
                            end = 8.dp,
                        ),
                        modifier = Modifier.noAutofill()
                            .weight(1f)
                            // Enter on a keyboard that sends keys rather than Done.
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                                    addTodo()
                                    true
                                } else false
                            }
                            .onFocusChanged { fieldFocused = it.isFocused }
                            .semantics { contentDescription = "Add a todo" }
                            .testTag("todo-add"),
                    )
                    // Add, as Enter does: round and filled, dimmed while there is nothing to add.
                    Labeled("Add todo", Modifier.padding(end = 4.dp)) {
                        FilledIconButton(
                            onClick = { addTodo() },
                            shapes = IconButtonDefaults.shapes(),
                            enabled = canAdd,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("todo-add-button"),
                        ) { Icon(painterResource(R.drawable.ic_add), contentDescription = "Add todo") }
                    }
                }
            }
        },
        // Over the field, while a tag is typed: the tags it may be.
        aboveBar = if (suggestions.isEmpty()) null else {
            {
                TagSuggestions(suggestions) { picked ->
                    val now = field.text.toString()
                    val at = TodoTags.typing(now, field.selection.end) ?: return@TagSuggestions
                    val (text, cursor) = TodoTags.complete(now, at, picked)
                    field.edit {
                        replace(0, length, text)
                        selection = TextRange(cursor)
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            state = list,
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
                // A drag that starts on a handle (the end of a row) moves the todo; anywhere else, the
                // list scrolls. Tracked on the list, as Page order does: the list stays while the row moves.
                .pointerInput(rtl) {
                    val handleWidth = 64.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        if (!dragOk) return@awaitEachGesture
                        val onHandle =
                            if (rtl) down.position.x < handleWidth else down.position.x >= size.width - handleWidth
                        if (!onHandle) return@awaitEachGesture
                        val info = list.layoutInfo
                        val y = down.position.y + info.viewportStartOffset
                        val item = info.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
                            ?: return@awaitEachGesture
                        val key = item.key as? Long ?: return@awaitEachGesture
                        if (key !in othersIds) return@awaitEachGesture
                        down.consume()
                        dragging = key
                        offset.floatValue = 0f
                        haptics.play(Haptic.LIFT)
                        var last = down.position.y
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    haptics.play(Haptic.DROP)
                                    val moved = dragOrder
                                    if (moved != null && moved != storedIds) actions.reorder(moved)
                                    break
                                }
                                offset.floatValue += change.position.y - last
                                last = change.position.y
                                change.consume()
                                follow()
                            }
                        } finally {
                            dragging = null
                            offset.floatValue = 0f
                        }
                    }
                }
                .testTag("todo-list"),
        ) {
            val row: @Composable (Todo, ListItemShapes, Int, Int, Modifier) -> Unit = { todo, shapes, index, count, modifier ->
                // Moves are within the todo's group, in your order: with Sort on Custom, and no search.
                val movable = canDrag && !todo.done
                TodoRow(
                    todo,
                    shapes,
                    today,
                    clock24,
                    handle = movable && !todo.pinned,
                    showMoves = movable,
                    canMoveUp = movable && index > 0,
                    canMoveDown = movable && index < count - 1,
                    modifier = modifier,
                    onToggle = { actions.toggle(todo) },
                    onPin = { actions.setPinned(todo, it) },
                    onSetDate = { dating = todo },
                    onEdit = { editing = todo },
                    onMove = { by ->
                        // With a tag picked, among the todos shown: the others keep their places.
                        if (tag == null) actions.move(todo, by)
                        else TodoOrder.moved((if (todo.pinned) pinned else others).map { it.id }, todo.id, by)?.let(actions::reorder)
                    },
                    onDelete = { actions.delete(todo) },
                )
            }
            when {
                shown == null -> Unit // the first read; the rows come within a frame or two
                // It fades out as the first todo comes.
                todos.isNullOrEmpty() -> animatedItem(key = "empty") { EmptyNote("No todos yet") }
                shown.isEmpty() -> item(key = "none") { NoMatchNote("No todos match “$query”") }
                else -> {
                    itemsIndexed(pinned, key = { _, t -> t.id }) { i, todo ->
                        row(todo, segShapes(i, pinned.size), i, pinned.size, Modifier.animateItem())
                    }
                    if (pinned.isNotEmpty() && others.isNotEmpty()) item(key = "pinned-gap") {
                        Spacer(Modifier.height(8.dp))
                    }
                    itemsIndexed(others, key = { _, t -> t.id }) { i, todo ->
                        val held = dragging == todo.id
                        row(
                            todo,
                            segShapes(i, others.size),
                            i,
                            others.size,
                            if (held) Modifier
                                .zIndex(1f)
                                .graphicsLayer { translationY = offset.floatValue }
                                .shadow(6.dp, MaterialTheme.shapes.large) else Modifier.animateItem(),
                        )
                    }
                    if (finished.isNotEmpty()) {
                        // Open while searching: a match among the finished ones shows.
                        val open = doneOpen || searching
                        val count = if (open) finished.size + 1 else 1
                        if (pinned.isNotEmpty() || others.isNotEmpty()) item(key = "done-gap") {
                            Spacer(Modifier.height(8.dp))
                        }
                        item(key = "done-head") {
                            DoneHeader(finished.size, open, !searching, segShapes(0, count), Modifier.animateItem()) {
                                doneOpen = !doneOpen
                            }
                        }
                        if (open) itemsIndexed(finished, key = { _, t -> t.id }) { i, todo ->
                            row(todo, segShapes(i + 1, count), i, finished.size, Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }

    // In the window's GUI theme, as the page under them.
    editing?.let { todo ->
        GuiTheme {
            EditTodoSheet(
                todo,
                today,
                clock24,
                known = known,
                onDismiss = { editing = null },
                onSave = { fields -> actions.save(todo, fields) },
            )
        }
    }
    dating?.let { todo ->
        GuiTheme {
            TodoDayPicker(
                day = todo.dueDay,
                today = today,
                clearable = todo.dueDay != null,
                onDismiss = { dating = null },
                onPick = { day ->
                    dating = null
                    actions.setDay(todo, day)
                },
            )
        }
    }
}

/** A todo is one paragraph: a line break typed or pasted into the add field becomes a space. */
internal val OneLine = InputTransformation {
    val now = asCharSequence()
    for (i in now.indices.reversed()) {
        if (now[i] == '\n' || now[i] == '\r') replace(i, i + 1, " ")
    }
}

/**
 * One todo: a checkbox, its text, wrapped, with its due chip at its end ([DueChip]) and its tags after it
 * ([TagChip]), and its description under it, two lines at most, dimmed; struck through and dimmed once it is finished.
 * At its end, the handle to drag it ([handle]), or a pin when it is pinned. A tap ticks or
 * unticks it; a long press opens its menu ([TodoMenu]). A screen reader has Move up and Move down
 * on it too, where it can move.
 */
@Composable
private fun TodoRow(
    todo: Todo,
    shapes: ListItemShapes,
    today: LocalDate,
    clock24: Boolean,
    handle: Boolean,
    showMoves: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    modifier: Modifier,
    onToggle: () -> Unit,
    onPin: (Boolean) -> Unit,
    onSetDate: () -> Unit,
    onEdit: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val day = if (todo.done) null else todo.dueDay
    val due = day?.let { TodoDue.words(it, todo.dueTime, today, clock24) }
    val moves = buildList {
        if (canMoveUp) add(CustomAccessibilityAction("Move up") { onMove(-1); true })
        if (canMoveDown) add(CustomAccessibilityAction("Move down") { onMove(1); true })
    }
    Box(modifier) {
        SegmentedListItem(
            checked = todo.done,
            onCheckedChange = { onToggle() },
            shapes = shapes,
            colors = todoColors(),
            leadingContent = { Checkbox(checked = todo.done, onCheckedChange = null) },
            trailingContent = when {
                handle -> {
                    {
                        Icon(
                            painterResource(R.drawable.ic_drag_handle),
                            contentDescription = "Drag to reorder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("drag-todo-${todo.id}"),
                        )
                    }
                }

                todo.pinned && !todo.done -> {
                    {
                        Icon(
                            painterResource(R.drawable.ic_push_pin),
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .testTag("todo-pinned-${todo.id}"),
                        )
                    }
                }

                else -> null
            },
            supportingContent = todo.description?.let { text ->
                {
                    Text(
                        text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (todo.done) TextDecoration.LineThrough else null,
                    )
                }
            },
            onLongClick = { menu = true },
            onLongClickLabel = "Show the menu",
            modifier = Modifier
                .fillMaxWidth()
                .semantics { customActions = moves }
                .testTag("todo-${todo.id}"),
        ) {
            // The chips follow the text on its last line when there is room, else on a line of their own.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    todo.text,
                    textDecoration = if (todo.done) TextDecoration.LineThrough else null,
                )
                if (day != null && due != null) DueChip(
                    due,
                    overdue = TodoDue.overdue(day, today),
                    bell = todo.remind && todo.dueTime != null,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .testTag("todo-due-${todo.id}"),
                )
                todo.tags.forEach { t ->
                    TagChip(
                        t,
                        dimmed = todo.done,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("todo-tag-${todo.id}-$t"),
                    )
                }
            }
        }
        TodoMenu(
            menu,
            todo,
            showMoves,
            canMoveUp,
            canMoveDown,
            onDismiss = { menu = false },
            onPin = {
                menu = false
                onPin(!todo.pinned)
            },
            onSetDate = {
                menu = false
                onSetDate()
            },
            onEdit = {
                menu = false
                onEdit()
            },
            onMove = { by ->
                menu = false
                onMove(by)
            },
            onDelete = {
                menu = false
                onDelete()
            },
        )
    }
}

/**
 * A todo's long-press menu: Pin to top or Unpin, Set date…, Edit, Move up and Move down (with Sort
 * on Custom: [showMoves]), and Delete last, in the error color. A finished todo has Edit and Delete.
 */
@Composable
private fun TodoMenu(
    expanded: Boolean,
    todo: Todo,
    showMoves: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onPin: () -> Unit,
    onSetDate: () -> Unit,
    onEdit: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val open = !todo.done
    val moves = open && showMoves
    val count = (if (open) 2 else 0) + 1 + (if (moves) 2 else 0) + 1
    MenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            var i = 0
            if (open) {
                DropdownMenuItem(
                    text = { Text(if (todo.pinned) "Unpin" else "Pin to top") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_push_pin), null) },
                    shape = MenuDefaults.itemShape(i++, count).shape,
                    onClick = onPin,
                )
                DropdownMenuItem(
                    text = { Text("Set date…") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_calendar), null) },
                    shape = MenuDefaults.itemShape(i++, count).shape,
                    onClick = onSetDate,
                )
            }
            DropdownMenuItem(
                text = { Text("Edit") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
                shape = MenuDefaults.itemShape(i++, count).shape,
                onClick = onEdit,
            )
            if (moves) {
                DropdownMenuItem(
                    text = { Text("Move up") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_arrow_up), null) },
                    shape = MenuDefaults.itemShape(i++, count).shape,
                    enabled = canMoveUp,
                    onClick = { onMove(-1) },
                )
                DropdownMenuItem(
                    text = { Text("Move down") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_arrow_down), null) },
                    shape = MenuDefaults.itemShape(i++, count).shape,
                    enabled = canMoveDown,
                    onClick = { onMove(1) },
                )
            }
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                shape = MenuDefaults.itemShape(i, count).shape,
                colors = MenuDefaults.itemColors(
                    textColor = MaterialTheme.colorScheme.error,
                    leadingIconColor = MaterialTheme.colorScheme.error,
                ),
                onClick = onDelete,
            )
        }
    }
}

/**
 * A todo's due day as a small chip at the end of its text: [words] ("Tomorrow", "Today 18:30"), in
 * the error color when it is [overdue], with a bell first when it has a reminder ([bell]).
 */
@Composable
private fun DueChip(words: String, overdue: Boolean, bell: Boolean, modifier: Modifier = Modifier) {
    val color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        if (bell) Icon(
            painterResource(R.drawable.ic_notifications),
            contentDescription = "Reminder",
            tint = color,
            modifier = Modifier
                .padding(end = 4.dp)
                .size(14.dp),
        )
        Text(words, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/**
 * The head of the finished todos: "Done · 3", and a chevron that turns as a tap opens or folds them
 * ([open]). It is the first row of their group. Off while searching ([enabled]), when they show anyway.
 */
@Composable
private fun DoneHeader(
    count: Int,
    open: Boolean,
    enabled: Boolean,
    shapes: ListItemShapes,
    modifier: Modifier,
    onToggle: () -> Unit,
) {
    SegmentedListItem(
        onClick = onToggle,
        shapes = shapes,
        enabled = enabled,
        colors = todoColors(),
        trailingContent = {
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(if (open) 180f else 0f),
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .testTag("todo-done-head"),
    ) { Text("Done · $count", color = MaterialTheme.colorScheme.onSurfaceVariant) }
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

/**
 * A todo's tag as a small chip after its text, filled as the due chip is ([DueChip]), so the row's chips
 * share one look: `#work` in the accent's second color, which tells a tag from a date; dimmed on a
 * finished todo ([dimmed]).
 */
@Composable
internal fun TagChip(tag: String, dimmed: Boolean = false, modifier: Modifier = Modifier) {
    val color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary
    Text(
        "#$tag",
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = "Tag $tag" },
    )
}

/** The composer's shape: fully rounded ends at its one-line height (56 dp), kept as it grows. */
private val ComposerShape = RoundedCornerShape(28.dp)

/**
 * Todo's bar at the bottom: one rounded container on the page's color, at least a field's height
 * (56 dp), holding [content] in a row: the tag filter, the text and Add, or the open search with its
 * ×. The text in it has no box of its own ([inComposer]); the container is the box.
 */
@Composable
private fun Composer(content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .heightIn(min = TextFieldDefaults.MinHeight)
                .clip(ComposerShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.surfaceContainerHighest, ComposerShape)
                .testTag("todo-composer"),
            content = content,
        )
    }
}

/** A field's colors inside the [Composer]: no container and no underline of its own. */
private fun TextFieldColors.inComposer() = copy(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    errorContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
)

/**
 * The tag filter, at the composer's left: a compact chip with the tag picked ([tag]) as `#work`, or
 * All, and a chevron. A tap opens its menu: All tags with the [open] todos, then each tag of [counts]
 * with its open todos. A pick shows only that tag's todos ([onPick]; null for all of them).
 */
@Composable
private fun TagPicker(
    tag: String?,
    counts: List<Pair<String, Int>>,
    open: Int,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Button(
            onClick = { expanded = true },
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            contentPadding = PaddingValues(start = 12.dp, end = 8.dp),
            modifier = Modifier
                .widthIn(max = 144.dp)
                .semantics { contentDescription = "Tag filter: " + (tag ?: "All") }
                .testTag("todo-tag-picker"),
        ) {
            Text(
                tag?.let { "#$it" } ?: "All",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(18.dp),
            )
        }
        MenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                // The theme's accent, as Sort has it.
                val colors = MenuDefaults.selectableItemColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimary,
                )
                val choices = listOf<Pair<String?, Int>>(null to open) + counts
                choices.forEachIndexed { i, (choice, count) ->
                    SelectableDropdownMenuItem(
                        selected = choice == tag,
                        onClick = {
                            expanded = false
                            if (choice != tag) onPick(choice)
                        },
                        text = { Text(choice ?: "All tags", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { Text(count.toString(), style = MaterialTheme.typography.labelMedium) },
                        shapes = MenuDefaults.itemShape(i, choices.size),
                        colors = colors,
                        modifier = Modifier.inViewAtOpen(choice == tag).testTag("todo-tag-menu-" + (choice ?: "all")),
                    )
                }
            }
        }
    }
}

/**
 * Just above the composer while a tag is typed: the tags it may be ([TodoTags.suggested]), as chips in a
 * row that scrolls sideways, on the page's color and filled as the filter chip is, so they sit with the
 * composer. A tap completes the word to the tag ([onPick]), and the keyboard stays.
 */
@Composable
private fun TagSuggestions(tags: List<String>, onPick: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                .testTag("todo-tag-suggestions"),
        ) {
            tags.forEach { t ->
                InputChip(
                    selected = false,
                    onClick = { onPick(t) },
                    label = { Text("#$t") },
                    shapes = InputChipDefaults.shapes(),
                    colors = InputChipDefaults.inputChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        labelColor = MaterialTheme.colorScheme.secondary,
                    ),
                    border = null,
                    modifier = Modifier.testTag("todo-tag-suggestion-$t"),
                )
            }
        }
    }
}
