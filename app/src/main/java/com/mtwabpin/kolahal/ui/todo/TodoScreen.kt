// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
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
import com.mtwabpin.kolahal.terminal.TodoActions
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.fieldName
import com.mtwabpin.kolahal.ui.onHandle
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.rememberStartPress
import com.mtwabpin.kolahal.ui.startPress
import com.mtwabpin.kolahal.ui.ComposerAdd
import com.mtwabpin.kolahal.ui.FocusWhenAsked
import com.mtwabpin.kolahal.ui.ComposerSearch
import com.mtwabpin.kolahal.ui.DayPickDialog
import com.mtwabpin.kolahal.ui.DragEdgeScroll
import com.mtwabpin.kolahal.ui.keepPlace
import com.mtwabpin.kolahal.ui.DockedComposerBar
import com.mtwabpin.kolahal.ui.composerTextPadding
import com.mtwabpin.kolahal.ui.home.rememberToday
import com.mtwabpin.kolahal.ui.FoldHeader
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.noMatchText
import com.mtwabpin.kolahal.ui.PageWay
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.inComposer
import com.mtwabpin.kolahal.ui.inViewAtOpen
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rememberPageMotion
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.LocalDate

/** What the window reads of the store at once: the todos in the list's order, the sort that made it, and the tag picked ([TodoStore.tag]). */
private data class TodoRead(val todos: List<Todo>, val sort: TodoSort, val tag: String?)

/**
 * Todo (`gui todo`), in its window of its own ([TodoActivity]): the list ([TodoList]), and a todo's own
 * page over it ([TodoPage]) while one is open ([TodoViewModel.opened]). A tap on a row opens its page;
 * Back goes from the page to the list, and from the list it closes the window ([onClose]). The two move
 * as Settings' pages do ([rememberPageMotion]): the page comes in from the side, and Back takes it out.
 * The list is as it was when the page closes: its scroll, search and folded Done group.
 */
@Composable
internal fun TodoScreen(vm: TodoViewModel, onClose: () -> Unit) {
    val opened by vm.opened.collectAsStateWithLifecycle()
    // One for both pages: "Saved todo … Undo" shows on the list the page closed to.
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    // The list's state, kept while a page is open.
    val saved = rememberSaveableStateHolder()
    val motion = rememberPageMotion()
    AnimatedContent(
        targetState = opened,
        contentKey = { it != null },
        transitionSpec = { motion.transform(if (targetState != null) PageWay.FORWARD else PageWay.BACK) },
        label = "todo page",
    ) { id ->
        if (id != null) key(id) { TodoPage(id, vm, snackbar) }
        else saved.SaveableStateProvider("list") { TodoList(vm, snackbar, onClose) }
    }
}

/**
 * The Todo window's list: the todo list in the list's order
 * ([com.mtwabpin.kolahal.productivity.TodoOrder]), with one composer docked at the bottom ([DockedComposerBar]:
 * the tag filter, the text and a round Add in one rounded container), and Search, Sort and the menu in
 * the title row. Back closes the window ([onClose]).
 * - The pinned todos come first, each with a pin; then the others; then Done · 3, folded until a tap opens it.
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
 * - Only a row's checkbox ticks it or unticks it: a tap anywhere else on the row opens the todo's page
 *   ([TodoViewModel.openTodo]). The log ticks a todo by a tap on its line.
 * - A long press on a row opens its menu: Pin to top or Unpin and Set date… while it is open, and
 *   Delete. A screen reader has Move up and Move down on a row that can move (Sort on Custom, no search).
 * - The menu beside Sort has Reorder, while the list can be dragged ([TodoReorder.offered]), and
 *   Delete finished, which deletes the finished todos shown: with a tag picked only that tag's, in a
 *   search only those it found, and its name says so. Reorder shows a handle at the end of each open todo that isn't pinned, and a
 *   drag on a handle moves the todo to its place, the list scrolling while it is held near an edge
 *   ([DragEdgeScroll]); the rows then neither open nor tick, the title says Reorder, the composer is
 *   hidden, and Done in the title row (or Back) ends it. With it off there are no handles and no drag.
 *   It isn't remembered: the window opens without it.
 * - A tick, an untick, leaving a todo's page after a change, Clear in Set date… and the deletes show a snackbar over
 *   the composer with Undo, which puts the todo back as it was
 *   ([com.mtwabpin.kolahal.terminal.TodoActions]). One at a time: the next one replaces it.
 * - The list follows writes made anywhere: the prompt, the widget, a script ([TodoStore.changes]).
 */
@Composable
private fun TodoList(vm: TodoViewModel, snackbar: SnackbarHostState, onClose: () -> Unit) {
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
    // Moves at midnight, as the window can stay open in Recents from one day to the next.
    val today = rememberToday()
    val field = rememberTextFieldState()
    var menu by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    // Reorder, from the menu: not remembered, so the window opens without it.
    var reorderMode by remember { mutableStateOf(false) }
    var dating by remember { mutableStateOf<Todo?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    // The search, typed in the composer while it is open.
    val search = rememberTextFieldState()
    val query = search.text.toString()
    var doneOpen by rememberSaveable { mutableStateOf(false) }
    // A search looks through every todo; else the list has the tag's, or all of them.
    val shown = remember(todos, searching, query, tag) {
        val words = SearchWords.of(query)
        if (searching) todos?.filter { SearchWords.allIn(words, listOfNotNull(it.text, it.description) + it.tags) }
        else todos?.let { TodoTags.filter(it, tag) }
    }
    val closeSearch = {
        searching = false
        search.clearText()
    }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching) { if (searching) runCatching { searchFocus.requestFocus() } }
    // An empty Todos card's Add todo ([TodoViewModel.compose]): the composer takes the focus, out of the
    // search and Reorder, which hide it.
    val addFocus = remember { FocusRequester() }
    val composing by vm.composing.collectAsStateWithLifecycle()
    LaunchedEffect(composing) {
        if (composing) {
            if (searching) closeSearch()
            reorderMode = false
        }
    }
    FocusWhenAsked(composing && !searching && !reorderMode, addFocus, vm::composed)
    // The field is read only through derived state: a key typed recomposes the list only when Add
    // turns on or off, or the tags offered change, not each row at each key.
    val canAdd by remember { derivedStateOf { TodoTags.split(field.text.toString()).text.isNotBlank() } }
    val addTodo = {
        if (canAdd) {
            val typed = field.text.toString()
            // One that can't be stored comes back to the field, unless the next one is being typed.
            actions.add(typed, tag) { if (field.text.isEmpty()) field.setTextAndPlaceCursorAtEnd(typed) }
            field.clearText()
        }
    }
    // The tag being typed at the cursor, while the field has the focus, and the tags it may be.
    var fieldFocused by remember { mutableStateOf(false) }
    val suggestions by remember(known) {
        derivedStateOf {
            val typing = if (searching || !fieldFocused || !field.selection.collapsed) null
            else TodoTags.typing(field.text.toString(), field.selection.end)
            typing?.let { TodoTags.suggested(known, field.text.toString(), it) }.orEmpty()
        }
    }

    // Moves are in your order: with Sort on Custom, and no search.
    val canDrag = sort == TodoSort.CUSTOM && !searching
    val list = rememberLazyListState()
    // The todo being dragged, its offset from where the list lays it out, and the order the drag
    // has made, kept until the store has it.
    var dragging by remember { mutableStateOf<Long?>(null) }
    val offset = remember { mutableFloatStateOf(0f) }
    var dragOrder by remember { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(read) { if (dragging == null) dragOrder = null }
    val haptics = currentHaptics()

    // Made again only when the list or the drag changes, so the rows' lambdas stay the same between.
    val pinned = remember(shown) { shown.orEmpty().filter { !it.done && it.pinned } }
    val stored = remember(shown) { shown.orEmpty().filter { !it.done && !it.pinned } }
    val others = remember(stored, dragOrder) {
        dragOrder?.let { order ->
            val byId = stored.associateBy { it.id }
            order.mapNotNull { byId[it] } + stored.filter { it.id !in order }
        } ?: stored
    }
    val finished = remember(shown) { shown.orEmpty().filter { it.done } }
    val othersIds by rememberUpdatedState(others.map { it.id })
    val storedIds by rememberUpdatedState(stored.map { it.id })
    // A drag moves the open todos that are not pinned, and only in Reorder, which ends by itself when
    // the list can't be dragged any more.
    val reordering = reorderMode && TodoReorder.offered(sort, searching, stored.size)
    val dragOk by rememberUpdatedState(reordering)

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
        list.keepPlace(item.index, under.index)
        dragOrder = order.toMutableList().apply { add(to, removeAt(from)) }
        offset.floatValue += item.offset - under.offset
        haptics.play(Haptic.STEP)
    }

    // While a todo is held near the top or bottom of the list, the list scrolls, so it can go past the rows on screen.
    DragEdgeScroll(list, { dragging }, offset) { follow() }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    CommandScreen(
        title = { Text(if (reordering) "Reorder" else "Todo") },
        onBack = when {
            reordering -> ({ reorderMode = false })
            searching -> closeSearch
            else -> onClose
        },
        snackbar = snackbar,
        titleActions = {
            // Reorder: Done alone ends it.
            if (reordering) {
                TextButton(
                    onClick = { reorderMode = false },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.testTag("todo-reorder-done"),
                ) { Text("Done") }
            } else {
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
                            // Reorder only while the list can be dragged: left out, not greyed, else.
                            val canReorder = TodoReorder.offered(sort, searching, stored.size)
                            val count = if (canReorder) 2 else 1
                            if (canReorder) DropdownMenuItem(
                                text = { Text("Reorder") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_drag_handle), null) },
                                shape = MenuDefaults.itemShape(0, count).shape,
                                onClick = {
                                    menu = false
                                    reorderMode = true
                                },
                                modifier = Modifier.testTag("todo-reorder"),
                            )
                            // Only the finished todos shown go: a search's while there is one, else the picked tag's.
                            val found = searching && query.isNotBlank()
                            val ofTag = tag.takeIf { !searching }
                            DropdownMenuItem(
                                // One line: a long tag is cut.
                                text = { Text(TodoActions.deleteFinishedLabel(ofTag, found), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_clear_all), null) },
                                shape = MenuDefaults.itemShape(count - 1, count).shape,
                                onClick = {
                                    menu = false
                                    actions.deleteFinished(finished.map { it.id }.takeIf { found || ofTag != null }, ofTag)
                                },
                            )
                        }
                    }
                }
            }
        },
        // One composer at the bottom, docked like a chat box ([DockedComposerBar]): the tag filter, the
        // text and Add in one rounded container. Enter or Add adds the item and keeps the keyboard up,
        // with the field right on it, for the next one. It wraps a long todo over up to 4 lines, the
        // container growing with it; a todo has no line breaks, so Enter adds rather than starting a
        // line. While the search is open, the same container holds it.
        // Hidden in Reorder, where nothing is added.
        bottomBar = if (reordering) null else {
            {
                DockedComposerBar("todo-composer") {
                    if (searching) {
                        ComposerSearch(search, "Search todos", onClose = closeSearch, tag = "todo-search", focus = searchFocus)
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
                            contentPadding = composerTextPadding(chip = tagCounts.isNotEmpty()),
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
                                .focusRequester(addFocus)
                                .fieldName("Add a todo")
                                .testTag("todo-add"),
                        )
                        // Add, as Enter does: dimmed and off while there is nothing to add.
                        ComposerAdd("Add todo", onClick = { addTodo() }, tag = "todo-add-button", enabled = canAdd)
                    }
                }
            }
        },
        // Over the field, while a tag is typed: the tags it may be.
        aboveBar = if (suggestions.isEmpty() || reordering) null else {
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
        val sides = pageSides()
        LazyColumn(
            state = list,
            contentPadding = sides.padding(
                top = padding.calculateTopPadding() + LIST_TOP,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                // In Reorder, a drag that starts on a handle (the end of a row) moves the todo; anywhere
                // else, and always outside Reorder, the list scrolls. Tracked on the list, as Page order does: the list stays while the row moves.
                .pointerInput(rtl, sides) {
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        if (!dragOk) return@awaitEachGesture
                        if (!onHandle(down.position.x, sides, reach = 64.dp, rtl = rtl)) return@awaitEachGesture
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
                                    if (moved != null && moved != storedIds) actions.reorder(moved, lost = {
                                        // A drag begun since goes on, and is stored as it ends.
                                        if (dragging == null && dragOrder == moved) dragOrder = null
                                    })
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
                    handle = reordering && !todo.done && !todo.pinned,
                    reordering = reordering,
                    canMoveUp = movable && index > 0,
                    canMoveDown = movable && index < count - 1,
                    modifier = modifier,
                    onOpen = { vm.openTodo(todo.id) },
                    onToggle = { actions.toggle(todo) },
                    onPin = { actions.setPinned(todo, it) },
                    onSetDate = { dating = todo },
                    onMove = { by ->
                        // With a tag picked, among the todos shown: the others keep their places.
                        if (tag == null) actions.move(todo, by)
                        else TodoOrder.moved((if (todo.pinned) pinned else others).map { it.id }, todo.id, by)?.let { actions.reorder(it) }
                    },
                    onDelete = { actions.delete(todo) },
                )
            }
            when {
                shown == null -> Unit // the first read; the rows come within a frame or two
                // It fades out as the first todo comes.
                todos.isNullOrEmpty() -> animatedItem(key = "empty") { EmptyPage(EmptyPicture.TODO, "No todos yet", "Add one below") }
                shown.isEmpty() -> item(key = "none") { NoMatchNote(noMatchText("todo", query)) }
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
                            FoldHeader(
                                "Done · ${finished.size}",
                                open,
                                segShapes(0, count),
                                tag = "todo-done-head",
                                modifier = Modifier.animateItem(),
                                enabled = !searching,
                            ) { doneOpen = !doneOpen }
                        }
                        if (open) itemsIndexed(finished, key = { _, t -> t.id }) { i, todo ->
                            row(todo, segShapes(i + 1, count), i, finished.size, Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }

    // In the window's GUI theme, as the page under it.
    dating?.let { todo ->
        GuiTheme {
            DayPickDialog(
                title = "Due date",
                day = todo.dueDay,
                opens = todo.dueDay ?: today,
                clearable = todo.dueDay != null,
                confirmTag = "todo-day-ok",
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
 * How far a tap on a todo's row is its checkbox's, from the row's start: up to where the text begins,
 * the row's padding (16 dp), the box (24 dp) and the space after it (12 dp), as Material's list item
 * lays them out. Material counts that padding as the box's reach; the row's own tap would take it.
 */
internal val CHECK_REACH = 52.dp

/**
 * One todo: a checkbox, its text, wrapped, with its due chip at its end ([DueChip]) and its tags after it
 * ([TagChip]), and its description under it, two lines at most, dimmed; struck through and dimmed once it is finished.
 * At its end, the handle to drag it in Reorder ([handle]), or a pin when it is pinned.
 * - In Reorder ([reordering]) the row neither opens nor ticks, and has no menu: its checkbox only shows
 *   whether it is done.
 * - The checkbox is the one control that ticks or unticks it ([onToggle]), and its own item for a screen
 *   reader, named by the todo ("Mark Buy milk done", [checkWords]). A tap anywhere left of the text
 *   ([CHECK_REACH]), the row's padding beside the box included, is the checkbox's
 *   ([com.mtwabpin.kolahal.ui.StartPress]).
 * - A tap anywhere else on the row opens the todo ([onOpen]); a screen reader says the row opens it.
 * - A long press opens its menu ([TodoMenu]). A screen reader has Move up and Move down on it too,
 *   where it can move.
 */
@Composable
private fun TodoRow(
    todo: Todo,
    shapes: ListItemShapes,
    today: LocalDate,
    clock24: Boolean,
    handle: Boolean,
    reordering: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onPin: (Boolean) -> Unit,
    onSetDate: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    // Where a press went down: left of the text, it ticks (StartPress).
    val press = rememberStartPress()
    var menu by remember { mutableStateOf(false) }
    val day = if (todo.done) null else todo.dueDay
    val due = day?.let { TodoDue.words(it, todo.dueTime, today, clock24) }
    val moves = buildList {
        if (canMoveUp) add(CustomAccessibilityAction("Move up") { onMove(-1); true })
        if (canMoveDown) add(CustomAccessibilityAction("Move down") { onMove(1); true })
    }
    // In Reorder the checkbox only shows the state: the row ticks nothing there.
    val leading: @Composable () -> Unit = {
        // Its own item for a screen reader, apart from the row, which opens the todo.
        Checkbox(
            checked = todo.done,
            onCheckedChange = if (reordering) null else { _: Boolean -> onToggle() },
            modifier = Modifier
                .onFirstLine()
                .semantics { contentDescription = checkWords(todo) }
                .testTag("todo-check-${todo.id}"),
        )
    }
    val trailing: (@Composable () -> Unit)? = when {
        handle -> {
            {
                Icon(
                    painterResource(R.drawable.ic_drag_handle),
                    contentDescription = "Drag to reorder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.onFirstLine().testTag("drag-todo-${todo.id}"),
                )
            }
        }

        todo.pinned && !todo.done -> {
            {
                Icon(
                    painterResource(R.drawable.ic_push_pin_fill),
                    contentDescription = "Pinned",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .onFirstLine()
                        .size(18.dp)
                        .testTag("todo-pinned-${todo.id}"),
                )
            }
        }

        else -> null
    }
    val supporting: (@Composable () -> Unit)? = todo.description?.let { text ->
        {
            Text(
                text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (todo.done) TextDecoration.LineThrough else null,
            )
        }
    }
    // The text, then its due chip and its tags.
    val words: @Composable () -> Unit = {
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
    Box(modifier) {
        if (reordering) SegmentedListItem(
            shapes = shapes,
            colors = todoColors(todo.done),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { customActions = moves }
                .testTag("todo-${todo.id}"),
            content = words,
        ) else SegmentedListItem(
            // A tap left of the text, the row's padding beside the checkbox included, is the checkbox's.
            onClick = { if (press.take()) onToggle() else onOpen() },
            shapes = shapes,
            colors = todoColors(todo.done),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            onLongClick = { menu = true },
            onLongClickLabel = "Show the menu",
            modifier = Modifier
                .startPress(press, CHECK_REACH)
                .fillMaxWidth()
                .semantics {
                    // Outside the item's own click, so this label is the one a screen reader says.
                    onClick(label = "Open") {
                        onOpen()
                        true
                    }
                    customActions = moves
                }
                .testTag("todo-${todo.id}"),
            content = words,
        )
        TodoMenu(
            menu && !reordering,
            todo,
            onDismiss = { menu = false },
            onPin = {
                menu = false
                onPin(!todo.pinned)
            },
            onSetDate = {
                menu = false
                onSetDate()
            },
            onDelete = {
                menu = false
                onDelete()
            },
        )
    }
}

/** What a screen reader calls a todo's checkbox: "Mark Buy milk done", or "Mark Buy milk not done" once it is finished. */
internal fun checkWords(todo: Todo): String = "Mark ${todo.text} " + if (todo.done) "not done" else "done"

/**
 * A todo's long-press menu: Pin to top or Unpin and Set date… while it is open, and Delete last, in
 * the error color. A finished todo has Delete alone. A tap on the row opens the todo, so the menu has
 * no Edit; a screen reader has Move up and Move down on the row itself.
 */
@Composable
private fun TodoMenu(
    expanded: Boolean,
    todo: Todo,
    onDismiss: () -> Unit,
    onPin: () -> Unit,
    onSetDate: () -> Unit,
    onDelete: () -> Unit,
) {
    val open = !todo.done
    val count = (if (open) 2 else 0) + 1
    MenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            var i = 0
            if (open) {
                DropdownMenuItem(
                    text = { Text(if (todo.pinned) "Unpin" else "Pin to top") },
                    leadingIcon = { Icon(painterResource(if (todo.pinned) R.drawable.ic_push_pin_fill else R.drawable.ic_push_pin), null) },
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
    val color = chipWords().let { if (overdue) it.error else it.grey }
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

/** The word colors on a row's chips ([DueChip], [TagChip]). */
@Composable
private fun chipWords() = rememberWordsOn(MaterialTheme.colorScheme.surfaceContainerHighest)

/**
 * The rows' colors: those of the app's other grouped rows ([segColors]), and a finished todo ([done])
 * on the same container, its words dimmed.
 */
@Composable
private fun todoColors(done: Boolean): ListItemColors {
    if (!done) return segColors()
    val dim = rowWords().grey
    return ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = dim,
        leadingContentColor = dim,
        supportingContentColor = dim,
    )
}

/**
 * A todo's tag as a small chip after its text, filled as the due chip is ([DueChip]), so the row's chips
 * share one look: `#work` in the accent's second color, which tells a tag from a date; dimmed on a
 * finished todo ([dimmed]).
 */
@Composable
internal fun TagChip(tag: String, dimmed: Boolean = false, modifier: Modifier = Modifier) {
    val color = if (dimmed) chipWords().grey else MaterialTheme.colorScheme.secondary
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
