// LAST_UPDATED: [2026-12-24 Thu 12:55]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lessons of `help learn` ([Lessons]): their texts, which ones you know, and which comes next. */
class LessonsTest {
    private val all = Lessons.ALL
    private fun lesson(name: String) = all.single { it.command == name }
    private fun known(vararg typed: String, learned: Set<String> = emptySet()) =
        Lessons.known(all, typed.toList(), learned).map { it.command }

    @Test
    fun eachIsForACommandThereIs() {
        assertEquals(all.size, all.map { it.command }.toSet().size)
        val names = CommandCatalog.COMMANDS.map { it.name }.toSet()
        for (lesson in all) {
            assertTrue(lesson.command, lesson.command in names)
            assertTrue(lesson.command, lesson.command in lesson.used)
            // Trying the line, as it is, learns it.
            assertEquals(lesson.command, Lessons.nameOf(lesson.example))
            assertFalse("${lesson.command}: a place to fill in", lesson.example.any { it in "<[" } || lesson.also.second.any { it in "<[" })
            assertTrue(lesson.also.second, Lessons.nameOf(lesson.also.second) in names)
            // `next` and `list` are words of `help learn` itself.
            assertFalse(lesson.command in setOf("next", "list", "ls", LabCommands.LEARN))
        }
    }

    /** Lab's `reply` sends a message to somebody: no lesson has you try it, and none is learned by it. */
    @Test
    fun noLessonSendsAReply() = withLab(*Lab.Feature.entries.toTypedArray()) {
        assertTrue(LabCommands.isReply("reply"))
        for (lesson in all) for (line in listOf(lesson.example, lesson.also.second) + lesson.used) {
            assertFalse(line, Chains.split(line).any { LabCommands.isReply(it.substringBefore(' ')) })
        }
        assertNull(Lessons.named(all, "reply"))
        assertEquals(emptyList<String>(), known("reply Sam todo milk", "reply 1 cal"))
    }

    /** Short enough for one line of a narrow phone, and no sentence after a sentence. */
    @Test
    fun theTextsAreShort() {
        for (lesson in all) {
            assertTrue(lesson.does, lesson.does.length <= 44 && !lesson.does.endsWith(".") && '\n' !in lesson.does)
            val also = "${lesson.also.first}: ${lesson.also.second}"
            assertTrue(also, also.length <= 44)
        }
    }

    @Test
    fun whatYouTypedBeforeIsKnown() {
        assertEquals(emptyList<String>(), known())
        assertEquals(listOf("todo", "note", "="), known("todo milk", "notes", "=2+2"))
        // A synonym is its command, and what was learned here counts without the history.
        assertEquals(listOf("cal", "search"), known("g kolahal", learned = setOf("cal")))
    }

    @Test
    fun theNextIsTheFirstNotKnownAfterThisOne() {
        assertEquals("todo", Lessons.next(all, emptySet())?.command)
        assertEquals("note", Lessons.next(all, setOf(lesson("todo"), lesson("remind")))?.command)
        assertEquals("cal", Lessons.next(all, emptySet(), after = lesson("date"))?.command)
        // After the last, from the start again: what was passed over.
        assertEquals("todo", Lessons.next(all, emptySet(), after = all.last())?.command)
        assertNull(Lessons.next(all, all.toSet()))
        assertNull(Lessons.next(all, all.toSet() - lesson("cal"), after = lesson("cal")))
    }

    @Test
    fun aLessonIsFoundByItsNames() {
        assertEquals("cal", Lessons.named(all, "cal")?.command)
        assertEquals("note", Lessons.named(all, "notes")?.command)
        assertEquals("search", Lessons.named(all, "g")?.command)
        assertNull(Lessons.named(all, "nothing"))
    }
}
