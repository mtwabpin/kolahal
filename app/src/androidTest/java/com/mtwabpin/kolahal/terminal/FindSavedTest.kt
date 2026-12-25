// LAST_UPDATED: [2026-12-25 Fri 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.contacts.Contact
import com.mtwabpin.kolahal.contacts.ContactsRepository
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.withLab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Find what you saved: the suggestions with todos, notes and contacts in them, what their lines do, and without them while it is off. */
@RunWith(AndroidJUnit4::class)
class FindSavedTest {
    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = Config.get(context)
    private val contacts = ContactsRepository.get(context)

    /** A word that no app, command or setting has. */
    private val word = "zqfern"
    private val anna = Contact(0, "Zqfern Anna", "+15550122", "mobile", false, Uri.parse("content://com.android.contacts/contacts/lookup/fs-1"))

    private var todos = listOf(Todo(7, "Water the $word", false), Todo(8, "Old $word", true))
    private var notes = listOf(Note(3, "Plants\n$word likes shade", 0), Note(4, "Eggs", 0))
    private val completer = Completer(context, object : Completer.Data {
        override val history = emptyList<String>()
        override val scripts = emptyList<Script>()
        override val commandNames = emptyList<String>()
        override val scriptUsages = emptyMap<String, String>()
        override val statusNames = emptySet<String>()
        override val feeds = emptyList<com.mtwabpin.kolahal.feeds.FeedInfo>()
        override val todos get() = this@FindSavedTest.todos
        override val notes get() = this@FindSavedTest.notes
        override val reminders = emptyList<com.mtwabpin.kolahal.productivity.Reminder>()
    })

    @Before
    fun setUp() {
        // The picked contacts, as the Play build has them: the phone's own aren't touched.
        contacts.picker = true
        contacts.remember(listOf(anna))
        waitUntil("the contact") { contacts.search(word).isNotEmpty() }
        AppRepository.get(context).let { apps -> waitUntil("the apps") { apps.apps.value.isNotEmpty() } }
    }

    @After
    fun tearDown() {
        contacts.forget(anna.name)
        contacts.picker = !com.mtwabpin.kolahal.BuildConfig.CONTACTS
    }

    private fun turnOn() {
        config.set(Keys.LAB_ON, "on")
        config.set(Lab.Feature.FIND_SAVED.switch!!.key, "on")
        // Its rows that save the word stand under what is found.
        config.set(Keys.SUGGESTIONS_SAVE_LINE, "on")
    }

    /** The rows of [text] once its notes have been searched, which is done off this thread. */
    private fun rows(text: String): List<Suggestion.Completion> {
        fun now() = completer.suggestions(text).filterIsInstance<Suggestion.Completion>()
        val typed = text.substringAfterLast("&& ").trim()
        val has = notes.any { SavedSearch.has(it, typed) } && SavedSearch.looksFor(typed) && Lab.has(config, Lab.Feature.FIND_SAVED) &&
            "notes" !in config[Keys.COMMANDS_OFF]
        if (has) waitUntil("the notes with $typed") { now().any { it.replacement.endsWith("notes grep $typed") } }
        return now()
    }

    private fun lines(text: String) = rows(text).map { it.replacement }

    private val found = listOf("gui todo #7", "notes grep $word", "call Zqfern Anna")

    @Test
    fun aWordFindsWhatHoldsIt() {
        turnOn()
        val rows = rows(word)
        assertEquals(found, rows.map { it.replacement }.take(3))
        assertEquals(listOf("Water the $word", "$word likes shade", "Zqfern Anna"), rows.take(3).map { it.label })
        assertEquals(listOf("todo", "note", "contact"), rows.take(3).map { it.help })
        // The user's own words, so `scramble` hides them; and a tap on a name dials nobody.
        assertTrue(rows.take(3).all { it.ownFrom == 0 && it.icon != null && !it.enter })
        assertEquals(listOf(true, true, false), rows.take(3).map { it.runs })
        // Saving the word is still offered, below.
        assertTrue("todo add $word" in lines(word).drop(3))

        // The start of the word is enough.
        assertEquals(listOf("gui todo #7", "notes grep zqf", "call Zqfern Anna"), lines("zqf").take(3))
        assertTrue("two letters", lines("zq").none { it.startsWith("gui todo #") || it.startsWith("call ") })
        // Several words, and the same ones after a `&&`, where a tap puts the line in the prompt.
        assertEquals("notes grep $word likes", lines("$word likes").first())
        assertFalse(rows("echo a && $word").first().runs)
    }

    /** A line that Enter saves as a reminder stays first: Enter, the highlight and the first row agree. */
    @Test
    fun theRowEnterRunsStaysFirst() {
        turnOn()
        todos = listOf(Todo(9, "$word tomorrow 10:30 at the shop", false))
        val rows = rows("$word tomorrow 10:30")
        assertTrue(rows.toString(), rows.first().enter && rows.first().replacement.startsWith("remind "))
        assertTrue("gui todo #9" in rows.map { it.replacement })
        assertEquals(rows.first().replacement, completer.enterLine("$word tomorrow 10:30"))
    }

    @Test
    fun aCommandTurnedOffHasNoRows() {
        turnOn()
        config.set(Keys.COMMANDS_OFF, "notes, call")
        assertEquals(listOf("gui todo #7"), lines(word).filter { it in found })
        config.set(Keys.COMMANDS_OFF, "todo")
        assertEquals(found.drop(1), lines(word).filter { it in found })
    }

    /** A word that is a command's name too: Enter runs the command, and what is saved shows below it. */
    @Test
    fun aCommandsNameFindsWhatHoldsIt() {
        turnOn()
        todos = listOf(Todo(7, "feed the cat", false))
        notes = listOf(Note(3, "what to feed it", 0))
        val rows = rows("feed")
        assertTrue(rows.toString(), rows.first().enter && rows.first().replacement == "feed ")
        assertTrue(rows.toString(), rows.map { it.replacement }.containsAll(listOf("gui todo #7", "notes grep feed")))
        assertEquals(1, rows.count { it.enter })
        // Its arguments are its own.
        assertTrue(lines("feed the").none { it.startsWith("gui todo #") })
    }

    @Test
    fun wordsApartFindIt() {
        turnOn()
        todos = listOf(Todo(7, "$word, eggs and bread", false))
        notes = listOf(Note(3, "bread\nand $word", 0))
        assertEquals(listOf("gui todo #7", "notes grep $word bre"), lines("$word bre").take(2))
    }

    /** The rows' lines do what they say: one opens the todo's page, the other lists the notes with the word. */
    @Test
    fun theLinesOpenWhatTheyShow() {
        val todoStore = TodoStore.get(context)
        val noteStore = NoteStore.get(context)
        var opened = -1L
        val runner = CommandRunner(context, object : TerminalUiStub() {
            override fun openTodo(id: Long) {
                opened = id
            }
        })
        runner.lines("todo add $word water")
        runner.lines("note $word likes shade")
        val todo = todoStore.all().first { it.text == "$word water" }
        val note = noteStore.all().first { it.text == "$word likes shade" }
        try {
            turnOn()
            todos = listOf(todo)
            notes = listOf(note)
            val (open, list) = lines(word)
            runner.lines(open)
            assertEquals(todo.id, opened)
            assertTrue(runner.lines(list).any { "$word likes shade" in it.text })
            assertTrue(runner.lines("notes grep shade $word").any { "$word likes shade" in it.text })
        } finally {
            todoStore.remove(todo.id)
            noteStore.remove(note.id)
        }
    }

    /** What is found has no need of the other switches: alone, a word has its rows and nothing that saves it. */
    @Test
    fun aloneItOnlyFinds(): Unit = withLab(Lab.Feature.FIND_SAVED) {
        assertEquals(found, lines(word))
        assertEquals(listOf("notes grep $word likes"), lines("$word likes"))
        assertEquals("Enter runs the line as typed", null, completer.enterLine("$word likes"))
    }

    /** With every switch and Save a typed line on the order is the same, and only the first row is ever the one that Enter runs. */
    @Test
    fun withEveryFeatureOn(): Unit = withLab(*Lab.Feature.entries.toTypedArray()) {
        config.set(Keys.SUGGESTIONS_SAVE_LINE, "on")
        assertEquals(found + listOf("todo add $word", "note $word", "search $word"), lines(word))
        for (typed in listOf(word, "$word likes", "$word tomorrow 10:30", "to", "torch", "set", "not")) {
            val all = completer.suggestions(typed)
            assertTrue(all.toString(), all.drop(1).none { it.enter })
        }
    }

    /** Off, the suggestions are those without the feature: with Save a typed line its rows alone, and with Lab off none. */
    @Test
    fun withTheSwitchOffNothingIsFound() {
        assertEquals(emptyList<String>(), lines(word))
        // The switch alone does nothing: Lab is off.
        config.set(Lab.Feature.FIND_SAVED.switch!!.key, "on")
        assertEquals(emptyList<String>(), lines(word))
        config.set(Lab.Feature.FIND_SAVED.switch!!.key, "off")
        config.set(Keys.LAB_ON, "on")
        assertEquals(emptyList<String>(), lines(word))
        config.set(Keys.SUGGESTIONS_SAVE_LINE, "on")
        assertEquals(listOf("todo add $word", "note $word", "search $word"), lines(word))
    }
}
