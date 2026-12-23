// LAST_UPDATED: [2026-12-23 Wed 18:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import android.app.Application
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextDecoration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.storageFull
import com.mtwabpin.kolahal.terminal.NotesViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Notes (`gui notes`): the list and its search, the editor's saves as you type and when you leave,
 * an empty note, Delete with Undo, a note opened by its id, Pin to top and Unpin, and Back closing the window. Notes of
 * the test hold [MARK]. A link the cursor is in opens from a button at the bottom. Lists: the bar's
 * list buttons, Enter in a list, checklist boxes and Reset checklist.
 */
@RunWith(AndroidJUnit4::class)
class NotesScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val store = NoteStore.get(app)
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private lateinit var vm: NotesViewModel

    @Before
    fun setUp() {
        logStart = logs.maxId()
        clean()
    }

    @After
    fun tearDown() {
        clean()
        logs.recent(200).filter { it.id > logStart }.forEach { logs.delete(it.id) }
    }

    private fun clean() = store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }

    private fun mine() = store.all().filter { MARK in it.text }

    private var closed = false

    private fun show() {
        vm = vms.notes(app)
        compose.setContent { NotesScreen(vm, onClose = { closed = true }) }
    }

    /** Taps New note, the floating button at the bottom; its words are inside it (the unmerged tree). */
    private fun newNote() {
        compose.waitFor("New note isn't shown") {
            compose.onAllNodesWithText("New note", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("New note", useUnmergedTree = true).performClick()
    }

    /** The list is shown: its New note button is there. */
    private fun waitForList() = compose.waitFor("the list isn't shown") {
        compose.onAllNodesWithText("New note", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun back() = compose.onNodeWithContentDescription("Back").performClick()

    @Test
    fun theListShowsTheNotesAndTheSearchFiltersThem() {
        store.add("$MARK groceries\noat milk, eggs\nspinach\nrice")
        store.add("$MARK books\nThe Dispossessed")
        store.add("$MARK buy milk")
        show()
        compose.waitForText("$MARK groceries")
        compose.onNodeWithText("$MARK books").assertExists()
        compose.onNodeWithText("$MARK buy milk").assertExists()
        // The rest of a note under its title, a line each.
        listOf("oat milk, eggs", "spinach", "rice").forEach {
            compose.onNodeWithText(it, useUnmergedTree = true).assertExists()
        }

        compose.onNodeWithTag("notes-search").performTextInput("milk $MARK")
        compose.waitFor("only the notes with milk") {
            compose.onAllNodesWithTextCount("$MARK books") == 0
        }
        compose.onNodeWithText("$MARK groceries").assertExists()
        compose.onNodeWithText("$MARK buy milk").assertExists()

        compose.onNodeWithTag("notes-search").performTextReplacement("$MARK nowhere-to-be-found")
        compose.waitForText("No note matches “$MARK nowhere-to-be-found”")

        compose.onNodeWithContentDescription("Clear the search").performClick()
        compose.waitForText("$MARK books")
    }

    /**
     * A note's preview shows its lines a line each: a checklist item with its box, checked ones
     * struck through, a bullet with its dot. Past four lines it ends with an ellipsis.
     */
    @Test
    fun aPreviewShowsListItemsOnLinesOfTheirOwn() {
        store.add("$MARK shop\n- [ ] oat milk\n- [x] eggs\n- [ ] rice")
        store.add("$MARK packing\n\n- socks\n- charger\n- book\n- tickets\n- snacks")
        show()
        compose.waitForText("$MARK shop")
        fun at(words: String) = compose.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("eggs is on the line of oat milk", at("eggs").top >= at("oat milk").bottom)
        assertTrue("rice is on the line of eggs", at("rice").top >= at("eggs").bottom)
        assertEquals(2, compose.onAllNodesWithText("☐", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("☑", useUnmergedTree = true).assertExists()
        fun decoration(words: String): TextDecoration? {
            val layouts = ArrayList<TextLayoutResult>()
            compose.onNodeWithText(words, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.style.textDecoration
        }
        assertEquals(TextDecoration.LineThrough, decoration("eggs"))
        assertNull(decoration("oat milk"))
        // The bullets, the blank line skipped, four lines and the last trimmed.
        assertEquals(4, compose.onAllNodesWithText("•", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("socks", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("tickets…", useUnmergedTree = true).assertExists()
        assertEquals(0, compose.onAllNodesWithText("snacks", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    /**
     * The search is docked at the bottom, with New note floating above it at its end, and the notes
     * it finds go up from them: the latest edited nearest, clear of the button.
     */
    @Test
    fun theSearchIsAtTheBottomAndItsNotesGoUpFromIt() {
        store.add("$MARK groceries\noat milk")
        store.add("$MARK buy milk")
        show()
        compose.waitForText("$MARK groceries")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithTag("notes-search")
        fun field() = search.fetchSemanticsNode().boundsInRoot
        assertTrue("the search ends at ${field().bottom} of ${root.bottom}", field().bottom > root.bottom * 3 / 4)
        fun add() = compose.onNodeWithTag("notes-new").fetchSemanticsNode().boundsInRoot
        assertTrue("New note ends at ${add().bottom}, the search starts at ${field().top}", add().bottom <= field().top)
        assertTrue("New note is at ${add().right}, not at the end of ${root.right}", add().right > root.right * 3 / 4)
        assertTrue("New note is at ${add().top}, far from the search at ${field().top}", add().top > field().top - field().height * 3)

        search.performTextInput("milk $MARK")
        compose.waitForIdle()
        val latest = compose.onNodeWithText("$MARK buy milk").fetchSemanticsNode().boundsInRoot
        val older = compose.onNodeWithText("$MARK groceries").fetchSemanticsNode().boundsInRoot
        assertTrue("the latest ends at ${latest.bottom}, New note starts at ${add().top}", latest.bottom <= add().top)
        assertTrue("the older one is at ${older.top}, the latest at ${latest.top}", older.bottom <= latest.top)
    }

    /** A note opened from a search and closed with Back: the search still has its words and its notes. */
    @Test
    fun aSearchStaysWhileANoteFoundIsOpen() {
        store.add("$MARK groceries\noat milk")
        store.add("$MARK books\nThe Dispossessed")
        store.add("$MARK buy milk")
        show()
        compose.waitForText("$MARK books")
        compose.onNodeWithTag("notes-search").performTextInput("milk $MARK")
        compose.waitFor("only the notes with milk") { compose.onAllNodesWithTextCount("$MARK books") == 0 }

        compose.onNodeWithText("$MARK buy milk").performClick()
        compose.waitForNode(hasContentDescription("Note"))
        compose.waitForIdle()
        back()
        waitForList()
        compose.waitForText("$MARK groceries")
        compose.onNodeWithTag("notes-search").assert(hasText("milk $MARK"))
        compose.onNodeWithText("$MARK buy milk").assertExists()
        assertEquals(0, compose.onAllNodesWithTextCount("$MARK books"))
    }

    @Test
    fun aNewNoteIsSavedWhenTypedAndLeft() {
        show()
        newNote()
        compose.waitForNode(hasContentDescription("Title"))
        compose.onNodeWithTag("note-title").performTextInput("$MARK trip")
        compose.onNodeWithTag("note-body").performTextInput("passport\ntickets")
        back()
        // Back from the editor: the list, with the note on top.
        compose.waitForText("$MARK trip")
        val note = waitForValue("the note is saved") { mine().singleOrNull() }
        assertEquals("$MARK trip\npassport\ntickets", note.text)
        assertEquals(note.id, store.all().first().id)
        // It is one note, however many saves it took.
        assertEquals(1, mine().size)
    }

    /**
     * A note that can't be stored (the phone's storage is full): the page says so, home's process goes
     * on, no edit time shows, and Back opens the editor on it again. With room again, it is saved.
     */
    @Test
    fun aNoteThatCantBeStoredStaysInTheEditor() {
        show()
        newNote()
        compose.waitForNode(hasContentDescription("Title"))
        val typed = "$MARK trip"
        storageFull(app, "notes", MARK) {
            compose.onNodeWithTag("note-title").performTextInput(typed)
            compose.waitForText("Couldn't save the note\nThe phone's storage is full")
            assertNull(vm.actions.draft.value?.edited?.value)
            val draft = vm.actions.draft.value
            back()
            compose.waitFor("the editor is open again") {
                vm.actions.draft.value.let { it != null && it === draft && it.title.text.toString() == typed }
            }
            compose.waitForNode(hasContentDescription("Title"))
            assertTrue(mine().isEmpty())
        }
        back()
        waitForValue("the note is saved") { mine().singleOrNull() }
        waitForList()
    }

    /** The same for a change to a note that is there: it keeps its text until the change can be stored. */
    @Test
    fun aChangeThatCantBeStoredIsTriedAgain() {
        val id = store.add("$MARK books")
        show()
        compose.waitForText("$MARK books")
        compose.onNodeWithText("$MARK books").performClick()
        compose.waitForNode(hasContentDescription("Note"))
        storageFull(app, "notes", MARK) {
            compose.onNodeWithTag("note-body").performTextInput("The Dispossessed")
            compose.waitForText("Couldn't save the note\nThe phone's storage is full")
            assertEquals("$MARK books", store.byId(id)?.text)
        }
        back()
        waitUntil("saved") { store.byId(id)?.text == "$MARK books\nThe Dispossessed" }
    }

    @Test
    fun aNewNoteLeftEmptyIsNotKept() {
        val before = store.all().size
        show()
        newNote()
        compose.waitForNode(hasContentDescription("Title"))
        back()
        waitForList()
        Thread.sleep(1_000)
        assertEquals(before, store.all().size)
        assertNull(vm.actions.draft.value)
    }

    @Test
    fun anEditedNoteIsSavedAndMovesToTheTop() {
        val old = store.add("$MARK old one\nfirst words", System.currentTimeMillis() - 86_400_000L)
        store.add("$MARK newer one")
        show()
        compose.waitForText("$MARK old one")
        compose.onNodeWithText("$MARK old one").performClick()
        compose.waitForNode(hasContentDescription("Note"))
        compose.onNodeWithTag("note-body").performTextReplacement("first words, and more")
        // Saved as it is typed, before the editor closes.
        waitUntil("saved while typed") { store.byId(old)?.text == "$MARK old one\nfirst words, and more" }
        compose.waitForText("Edited", substring = true)
        back()
        compose.waitForText("$MARK newer one")
        val note = store.byId(old)!!
        assertTrue(note.updated > note.created)
        assertEquals(old, store.all().first().id)
    }

    @Test
    fun deleteRemovesTheNoteAndUndoPutsItBack() {
        val id = store.add("$MARK to delete\nbody")
        show()
        compose.waitForText("$MARK to delete")
        compose.onNodeWithText("$MARK to delete").performClick()
        compose.waitForNode(hasContentDescription("More options"))
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Delete")
        compose.onNodeWithText("Delete").performClick()
        waitUntil("deleted") { store.byId(id) == null }
        compose.waitForText("Deleted note")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { store.byId(id)?.text == "$MARK to delete\nbody" }
    }

    @Test
    fun anExistingNoteEmptiedAndLeftIsDeletedWithUndo() {
        val id = store.add("$MARK emptied\nbody")
        show()
        compose.waitForText("$MARK emptied")
        compose.onNodeWithText("$MARK emptied").performClick()
        compose.waitForNode(hasContentDescription("Title"))
        compose.onNodeWithTag("note-title").performTextReplacement("")
        compose.onNodeWithTag("note-body").performTextReplacement("")
        back()
        waitUntil("deleted") { store.byId(id) == null }
        compose.waitForText("Deleted empty note")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { store.byId(id)?.text == "$MARK emptied\nbody" }
    }

    /**
     * A `note` line's tap opens the window on its note ([NoteActions.openById]); one deleted since
     * says so. The tap itself, from home to the window, is in GuiWindowsTest.
     */
    @Test
    fun aNoteOpenedByItsIdShowsInTheEditor() {
        val id = store.add("$MARK by id\nbody")
        show()
        waitForList()
        instrumentation.runOnMainSync { vm.actions.openById(id) }
        compose.waitForNode(hasText("$MARK by id") and hasContentDescription("Title"))
        assertEquals(id, vm.actions.draft.value?.start?.id)
        store.remove(id)
        back()
        waitForList()
        instrumentation.runOnMainSync { vm.actions.openById(id) }
        compose.waitForText("Note not found", substring = true)
        assertNull(vm.actions.draft.value)
        // The window's messages are written in the log, which home shows.
        waitUntil("in the log") {
            logs.recent(50).any { it.id > logStart && it.kind == LogKind.INFO && it.text.startsWith("Note not found") }
        }
    }

    /**
     * While the cursor is in a web address of the note, a button at the bottom shows the address and
     * opens it; when the cursor leaves the address, the button goes. An address written `Https://`,
     * as a keyboard's capital does, opens in lower case. The note's text stays as it is.
     */
    @Test
    fun aButtonOpensTheLinkTheCursorIsIn() {
        val body = "read Https://example.com/page. then"
        val id = store.add("$MARK links\n$body")
        show()
        compose.waitForText("$MARK links")
        compose.onNodeWithText("$MARK links").performClick()
        compose.waitForNode(hasContentDescription("Note"))
        val field = compose.onNodeWithTag("note-body")
        field.performClick()
        fun button() = compose.onAllNodesWithTag("note-open-link").fetchSemanticsNodes()

        // In the middle of the address.
        field.performTextInputSelection(TextRange(12))
        compose.waitFor("the button isn't shown") { button().isNotEmpty() }
        compose.onNodeWithText("Open example.com/page", useUnmergedTree = true).assertExists()
        // Under the note, at the bottom (the cursor's handle is a window of its own, so not onRoot).
        val at = button().single().boundsInRoot
        val note = field.fetchSemanticsNode().boundsInRoot
        assertTrue("the button starts at ${at.top}, the note ends at ${note.bottom}", at.top >= note.bottom)

        // Past the full stop after it, and back at its end.
        field.performTextInputSelection(TextRange(body.indexOf(". then") + 1))
        compose.waitFor("the button stays") { button().isEmpty() }
        field.performTextInputSelection(TextRange(body.indexOf(". then")))
        compose.waitFor("the button isn't shown at the end") { button().isNotEmpty() }

        // A tap opens the address. What it asks Android to open is caught, so no browser opens.
        val opened = ArrayList<Intent>()
        val browser = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                synchronized(opened) { opened += intent }
                return Instrumentation.ActivityResult(0, null)
            }
        }
        instrumentation.addMonitor(browser)
        try {
            compose.onNodeWithTag("note-open-link").performClick()
            waitUntil("the link opened") { synchronized(opened) { opened.isNotEmpty() } }
            assertEquals("https://example.com/page", synchronized(opened) { opened.single() }.dataString)
        } finally {
            instrumentation.removeMonitor(browser)
        }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("No app can open", substring = true).fetchSemanticsNodes().size)

        field.performTextInputSelection(TextRange(0))
        compose.waitFor("the button stays") { button().isEmpty() }

        assertEquals("$MARK links\n$body", store.byId(id)?.text)
    }

    /** Opens the note [text] from the list, in the editor. Its title must hold [MARK]. */
    private fun openNote(text: String): Long {
        val id = store.add(text)
        show()
        val title = text.substringBefore('\n')
        compose.waitForText(title)
        compose.onNodeWithText(title).performClick()
        compose.waitForNode(hasContentDescription("Note"))
        return id
    }

    private fun body() = compose.onNodeWithTag("note-body")

    /** The body typed in, its cursor at [at] (an offset in the note's text after the title). */
    private fun cursorAt(at: Int) {
        body().performClick()
        body().performTextInputSelection(TextRange(at))
        compose.waitForNode(hasTestTag("note-bullets"))
    }

    /** Enter typed in the body, as the keyboard's Enter key types it. */
    private fun enter() = body().performTextInput("\n")

    private fun text(id: Long) = store.byId(id)?.text

    /**
     * The bar's list buttons turn the cursor's line into a bullet or a number, and back. Enter after
     * an item starts the next one, numbers counting on, and Enter on an empty item ends the list.
     */
    @Test
    fun theListButtonsMakeListsThatEnterContinues() {
        val id = openNote("$MARK plan\nmarket")
        cursorAt(3)
        compose.onNodeWithTag("note-bullets").assertIsOff().performClick()
        waitUntil("a bullet") { text(id) == "$MARK plan\n- market" }
        compose.onNodeWithTag("note-bullets").assertIsOn()
        body().performTextInputSelection(TextRange("- market".length))
        enter()
        body().performTextInput("laundry")
        waitUntil("the next bullet") { text(id) == "$MARK plan\n- market\n- laundry" }

        // Both lines selected: they become numbers.
        body().performTextInputSelection(TextRange(0, "- market\n- laundry".length))
        compose.onNodeWithTag("note-numbers").performClick()
        waitUntil("numbered") { text(id) == "$MARK plan\n1. market\n2. laundry" }
        body().performTextInputSelection(TextRange("1. market\n2. laundry".length))
        enter()
        waitUntil("the next number") { text(id) == "$MARK plan\n1. market\n2. laundry\n3. " }
        enter()
        waitUntil("the list ends") { text(id) == "$MARK plan\n1. market\n2. laundry\n" }

        // The same button again: back to plain text.
        body().performTextInputSelection(TextRange(4))
        compose.onNodeWithTag("note-numbers").assertIsOn().performClick()
        waitUntil("plain") { text(id) == "$MARK plan\nmarket\n2. laundry\n" }
    }

    /** Whether the body shows [words] struck through. */
    private fun struck(words: String): Boolean {
        val layouts = ArrayList<TextLayoutResult>()
        body().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val shown = layouts.firstOrNull()?.layoutInput?.text ?: return false
        val at = shown.text.indexOf(words)
        return at >= 0 && shown.spanStyles.any {
            it.item.textDecoration?.contains(TextDecoration.LineThrough) == true && it.start <= at && it.end >= at + words.length
        }
    }

    private fun box(words: String) = compose.onNode(hasTestTag("note-check") and hasContentDescription(words))

    /**
     * A checklist item shows a checkbox. A tap on it checks the item in the note's text, and its
     * words are struck through; another unchecks it. The tap doesn't put the cursor in the note.
     */
    @Test
    fun aTapOnABoxChecksTheItem() {
        val id = openNote("$MARK groceries\n- [ ] oat milk\n- [x] eggs")
        compose.waitForNode(hasTestTag("note-check") and hasContentDescription("oat milk"))
        box("oat milk").assertIsOff()
        box("eggs").assertIsOn()
        assertTrue("eggs isn't struck through", struck("eggs"))
        assertFalse("oat milk is struck through", struck("oat milk"))

        box("oat milk").performClick()
        waitUntil("checked") { text(id) == "$MARK groceries\n- [x] oat milk\n- [x] eggs" }
        compose.waitFor("oat milk struck through") { struck("oat milk") }
        box("oat milk").assertIsOn()
        box("eggs").performClick()
        waitUntil("unchecked") { text(id) == "$MARK groceries\n- [x] oat milk\n- [ ] eggs" }
        compose.waitFor("eggs not struck through") { !struck("eggs") }
        body().assertIsNotFocused()
    }

    /** Enter after a checklist item starts an unchecked one, after a checked one too. */
    @Test
    fun enterAfterAChecklistItemStartsAnUncheckedOne() {
        val id = openNote("$MARK shop\n- [x] eggs")
        cursorAt("- [x] eggs".length)
        enter()
        body().performTextInput("bread")
        waitUntil("an unchecked item") { text(id) == "$MARK shop\n- [x] eggs\n- [ ] bread" }
        compose.waitForNode(hasTestTag("note-check") and hasContentDescription("bread"))
        box("bread").assertIsOff()
    }

    /**
     * Enter on an empty item at the end of the note ends the checklist with an empty last line: the
     * cursor shows on that line, under the item, not at the end of the item's words.
     */
    @Test
    fun theCursorIsOnTheEmptyLineAfterAChecklistEndsTheNote() {
        val id = openNote("$MARK shop\n- [ ] eggs")
        cursorAt("- [ ] eggs".length)
        enter()
        waitUntil("an empty item") { text(id) == "$MARK shop\n- [ ] eggs\n- [ ] " }
        enter()
        waitUntil("the list ends") { text(id) == "$MARK shop\n- [ ] eggs\n" }
        compose.waitForIdle()
        val layouts = ArrayList<TextLayoutResult>()
        body().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        // The selection in the text shown, as the layout has it.
        val cursor = body().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        assertTrue("the cursor is a selection: $cursor", cursor.collapsed)
        val item = layout.getLineForOffset(layout.layoutInput.text.text.indexOf("eggs"))
        val at = layout.getCursorRect(cursor.start)
        assertTrue(
            "the cursor is at ${at.top}, the item's line ends at ${layout.getLineBottom(item)}",
            at.top >= layout.getLineBottom(item) - 1f,
        )
    }

    /** The Checklist button turns the cursor's line into a checklist item, and back. */
    @Test
    fun theChecklistButtonTurnsALineIntoAnItem() {
        val id = openNote("$MARK todo\nbuy milk")
        cursorAt(3)
        compose.onNodeWithTag("note-checklist").assertIsOff().performClick()
        waitUntil("an item") { text(id) == "$MARK todo\n- [ ] buy milk" }
        compose.waitForNode(hasTestTag("note-check") and hasContentDescription("buy milk"))
        compose.onNodeWithTag("note-checklist").assertIsOn().performClick()
        waitUntil("plain again") { text(id) == "$MARK todo\nbuy milk" }
        compose.waitFor("no box") { compose.onAllNodesWithTag("note-check").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * While an item is checked the bar has Reset checklist, without typing in the note. It unchecks
     * every item; Undo checks them again.
     */
    @Test
    fun resetChecklistUnchecksEveryItemAndUndoChecksThemAgain() {
        val id = openNote("$MARK trip\n- [x] passport\n- [ ] tickets\nnotes\n- [X] charger")
        compose.waitForNode(hasTestTag("note-reset-checklist"))
        compose.onNodeWithTag("note-reset-checklist").performClick()
        waitUntil("unchecked") { text(id) == "$MARK trip\n- [ ] passport\n- [ ] tickets\nnotes\n- [ ] charger" }
        compose.waitForText("Checklist reset")
        // Nothing is checked: the button goes.
        compose.waitFor("Reset checklist stays") { compose.onAllNodesWithTag("note-reset-checklist").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Undo").performClick()
        waitUntil("checked again") { text(id) == "$MARK trip\n- [x] passport\n- [ ] tickets\nnotes\n- [x] charger" }
        compose.waitForNode(hasTestTag("note-reset-checklist"))
    }

    /**
     * Undo of Reset checklist does nothing once the note has changed since: a line added above the
     * list moves the items, and Undo would check the wrong ones.
     */
    @Test
    fun undoOfResetChecklistLeavesANoteChangedSince() {
        val id = openNote("$MARK trip\nlist\n- [ ] a\n- [x] b")
        compose.waitForNode(hasTestTag("note-reset-checklist"))
        compose.onNodeWithTag("note-reset-checklist").performClick()
        waitUntil("unchecked") { text(id) == "$MARK trip\nlist\n- [ ] a\n- [ ] b" }
        compose.waitForText("Checklist reset")
        // A line above the list while Undo shows.
        cursorAt(0)
        enter()
        waitUntil("a line above") { text(id) == "$MARK trip\n\nlist\n- [ ] a\n- [ ] b" }
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertEquals("\nlist\n- [ ] a\n- [ ] b", vm.actions.draft.value?.body?.text?.toString())
        assertEquals("$MARK trip\n\nlist\n- [ ] a\n- [ ] b", text(id))
    }

    /**
     * While the body is typed in, the tool row has Bullets, Numbers, Checklist and Reset checklist,
     * equally wide and filling the bar. With the cursor in a link, Open <link> gets a row of its
     * own above it, as wide as the bar's content.
     */
    @Test
    fun theToolRowIsEvenAndTheLinkHasARowAbove() {
        val body = "- read https://example.com/a-rather-long-page-name"
        openNote("$MARK links\n$body\n- [x] done")
        cursorAt(body.indexOf("example"))
        compose.waitForNode(hasTestTag("note-open-link"))
        compose.onNodeWithTag("note-bullets").assertIsOn()
        compose.onNodeWithTag("note-reset-checklist").assertIsEnabled()
        val bar = compose.onNodeWithTag("page-bar").fetchSemanticsNode().boundsInRoot
        fun at(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val tools = listOf("note-bullets", "note-numbers", "note-checklist", "note-reset-checklist").map(::at)
        val link = at("note-open-link")
        for (b in tools + link) {
            assertTrue("$b isn't in the bar $bar", b.top >= bar.top && b.bottom <= bar.bottom)
        }
        // Equal widths, side by side in one row, from the bar's start margin to its end margin.
        val width = tools.first().width
        for (b in tools) assertEquals("the tools' widths", width, b.width, 1.5f)
        for (b in tools) assertEquals("the tools' row", tools.first().top, b.top, 1.5f)
        tools.zipWithNext().forEach { (a, b) -> assertTrue("$a and $b overlap", a.right <= b.left) }
        val margin = tools.first().left - bar.left
        assertEquals("the row's end margin", margin, bar.right - tools.last().right, 1.5f)
        val gaps = tools.zipWithNext().sumOf { (a, b) -> (b.left - a.right).toDouble() }
        assertTrue("the tools leave room: $gaps between them", gaps < width / 2)
        // The link: its own row above, with the same margins.
        assertTrue("the link ends at ${link.bottom}, the tools start at ${tools.first().top}", link.bottom <= tools.first().top)
        assertEquals("the link's start", tools.first().left, link.left, 1.5f)
        assertEquals("the link's end", tools.last().right, link.right, 1.5f)
    }

    /** While nothing is checked, Reset checklist keeps its place in the tool row, dimmed. */
    @Test
    fun resetChecklistIsDimmedWhileNothingIsChecked() {
        openNote("$MARK todo\n- [ ] buy milk")
        cursorAt(8)
        compose.onNodeWithTag("note-reset-checklist").assertIsNotEnabled()
        box("buy milk").performClick()
        compose.waitFor("Reset checklist stays dimmed") {
            compose.onAllNodes(hasTestTag("note-reset-checklist") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * A long press offers Pin to top: the note goes to the Pinned group, above a newer one, with a
     * pin by its date. Unpin in the same menu puts it back in its place by date.
     */
    @Test
    fun aLongPressPinsANoteToTheTopAndUnpinsIt() {
        val now = System.currentTimeMillis()
        val old = store.add("$MARK old", now - 60_000)
        store.add("$MARK new", now)
        show()
        compose.waitForText("$MARK old")
        fun top(words: String) = compose.onNodeWithText(words).fetchSemanticsNode().boundsInRoot.top
        fun pinMark() = compose.onAllNodes(
            hasTestTag("note-pinned") and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("note-$old")),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().size
        assertTrue("the newer note is first", top("$MARK new") < top("$MARK old"))
        assertEquals(0, pinMark())

        compose.onNodeWithTag("note-$old").performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForText("Pin to top")
        compose.onNodeWithText("Pin to top").performClick()
        waitUntil("pinned") { store.byId(old)?.pinned == true }
        compose.waitForText("Pinned")
        compose.onNodeWithText("Others").assertExists()
        compose.waitFor("the pinned note goes first") { top("$MARK old") < top("$MARK new") }
        assertEquals(1, pinMark())

        compose.onNodeWithTag("note-$old").performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForText("Unpin")
        compose.onNodeWithText("Unpin").performClick()
        waitUntil("unpinned") { store.byId(old)?.pinned == false }
        compose.waitFor("it goes back to its place by date") { top("$MARK new") < top("$MARK old") }
        assertEquals(0, pinMark())
        // With no other note pinned, the groups go with the pin.
        if (store.all().none { it.pinned }) compose.waitFor("the Pinned group goes") {
            compose.onAllNodesWithTextCount("Pinned") == 0
        }
    }

    /** A long press offers Delete too: the note goes, Undo on the page puts it back as it was, pin and all. */
    @Test
    fun aLongPressDeletesANoteWithUndo() {
        val id = store.add("$MARK to delete", System.currentTimeMillis())
        store.setPinned(id, true)
        show()
        compose.waitForText("$MARK to delete")
        compose.onNodeWithTag("note-$id").performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForText("Delete")
        compose.onNodeWithTag("note-delete").performClick()
        waitUntil("deleted") { store.byId(id) == null }
        compose.waitFor("gone from the list") { compose.onAllNodesWithTextCount("$MARK to delete") == 0 }
        compose.waitForText("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back") { store.byId(id) != null }
        assertEquals(true, store.byId(id)?.pinned)
        compose.waitForText("$MARK to delete")
    }

    /** Back on the list closes the window. */
    @Test
    fun backOnTheListClosesTheWindow() {
        show()
        waitForList()
        assertFalse(closed)
        back()
        waitUntil("closed") { closed }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(hasText(text)).fetchSemanticsNodes().size

    companion object {
        const val MARK = "nstest"
    }
}
