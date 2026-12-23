// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `todos.add`, `notes.add` and `reminders.add` on the phone, in both languages, and from the `:script`
 * process: the item is stored, and home hears of it. [PluginItemsTest] has what they refuse.
 *
 * Every row has [mark] in its text, and is taken away again.
 */
@RunWith(AndroidJUnit4::class)
class PluginItemsRunTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val todos = TodoStore.get(context)
    private val notes = NoteStore.get(context)
    private val reminders = ReminderStore.get(context)
    private val mark = "pi" + System.nanoTime() % 100_000_000

    private fun myTodos() = todos.all().filter { mark in it.text }
    private fun myNotes() = notes.all().filter { mark in it.text }
    private fun myReminders() = reminders.all().filter { mark in it.text }

    @After
    fun tearDown() {
        scripts.all().filter { it.name.startsWith(SCRIPTS) }.forEach {
            ScriptScheduler.cancel(context, it.id)
            scripts.delete(it.id)
        }
        myTodos().forEach { todos.remove(it.id) }
        myNotes().forEach { notes.remove(it.id) }
        myReminders().forEach {
            ReminderScheduler.cancel(context, it.id)
            reminders.remove(it.id)
        }
    }

    private fun host(vararg declared: String, on: Boolean = true) = HostApi(
        context, "pitest", scriptId = null, notifyEnabled = false,
        grants = ScriptAccess.Grants(declared.toSet(), declared.associateWith { on }),
    )

    private fun lua(code: String, host: HostApi = host("add")): String? = runBlocking { LuaEngine().run(code, "t", host, 10_000, true) }
    private fun js(code: String, host: HostApi = host("add")): String? = runBlocking { JsEngine().run(code, "t", host, 10_000, true) }
    private fun error(run: () -> Any?): String = runCatching(run).exceptionOrNull()?.let { it.message ?: it.toString() } ?: "no error"

    /** Each call stores its item and gives the id the stores have, a plain whole number in both languages. */
    @Test
    fun eachCallAddsOneAndGivesItsId() {
        val at = System.currentTimeMillis() / 1000 + 7200
        assertEquals("${lua("todos.add('$mark lua #home', { due = $at, description = 'more', pinned = true, tags = { 'bills' } })")}", "${myTodos().single().id}")
        val todo = myTodos().single()
        assertEquals("$mark lua", todo.text)
        assertEquals("more", todo.description)
        assertEquals(listOf("bills", "home"), todo.tags)
        assertTrue(todo.pinned)
        assertFalse(todo.done)
        assertEquals("number true", js("(() => { const id = todos.add('$mark js'); return typeof id + ' ' + Number.isInteger(id) })()"))
        assertEquals("true", lua("math.type(notes.add('$mark a', { title = 'T' })) == 'integer'"))
        assertEquals("number", js("typeof notes.add('$mark b', { pinned: true })"))
        assertEquals(listOf("$mark b" to true, "T\n$mark a" to false), myNotes().map { it.text to it.pinned })
        assertEquals("true", lua("math.type(reminders.add('$mark once', $at)) == 'integer'"))
        assertEquals("number", js("typeof reminders.add('$mark daily', $at + 0.5, { repeats: 'every day' })"))
        assertEquals(at * 1000, myReminders().single { it.text == "$mark once" }.at)
        assertEquals("day", myReminders().single { it.text == "$mark daily" }.repeat)
    }

    /** `@uses add` lets a plugin read nothing, and the items that read let it add nothing. */
    @Test
    fun addingAndReadingAreApart() {
        for (call in listOf("todos.add('$mark')", "notes.add('$mark')", "reminders.add('$mark', 1)")) {
            val readers = { host("todos", "notes", "reminders") }
            assertTrue(call, "needs a `-- @uses add` line" in error { lua(call, readers()) })
            assertTrue(call, "needs a `// @uses add` line" in error { js(call, readers()) })
            // Switched off, the run stops: a plugin must not believe that it added something.
            assertTrue(call, PluginItems.OFF in error { lua(call, host("add", on = false)) })
            assertTrue(call, PluginItems.OFF in error { js(call, host("add", on = false)) })
        }
        for (ns in listOf("todos", "notes", "reminders")) assertTrue(ns, "needs a `-- @uses $ns` line" in error { lua("$ns.list()") })
        assertEquals(0, myTodos().size + myNotes().size + myReminders().size)
    }

    /** All three together count, and one that was refused doesn't. */
    @Test
    fun aRunAddsFiftyAtMost() {
        val code = """
            pcall(todos.add, "")
            for i = 1, 25 do todos.add("$mark " .. i) notes.add("$mark " .. i) end
            notes.add("$mark one more")
        """.trimIndent()
        assertTrue("this run has added 50 already" in error { lua(code) })
        assertEquals(25, myTodos().size)
        assertEquals(25, myNotes().size)
    }

    /** Real runs, in the `:script` process: home's counts of writes rise, so its pages and widgets read the lists again. */
    @Test
    fun homeHearsOfWhatARunAdds() {
        val calls = listOf(
            Triple("todos.add('$mark')", todos.changes) { myTodos().size },
            Triple("notes.add('$mark')", notes.changes) { myNotes().size },
            Triple("reminders.add('$mark', os.time() + 7200)", reminders.changes) { myReminders().size },
        )
        for ((call, changes, count) in calls) {
            val before = changes.value
            val s = scripts.create(SCRIPTS + call.substringBefore('.'), ScriptLang.LUA, "-- @uses add\n$call")
            ScriptScheduler.runNow(context, s)
            waitUntil("home didn't hear of $call", 30_000) { changes.value > before }
            assertEquals(call, 1, count())
        }
    }

    private companion object {
        /** Every script of this class has a name that starts so. */
        const val SCRIPTS = "pitest"
    }
}
