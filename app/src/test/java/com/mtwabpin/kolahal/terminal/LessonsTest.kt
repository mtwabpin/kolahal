// LAST_UPDATED: [2026-12-24 Thu 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CalcLine
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.control.ControlArgs
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.ClockWords
import com.mtwabpin.kolahal.productivity.DayPhrase
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.terminal.commands.UsageWords
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The lessons of `help learn` ([Lessons]): their texts, which ones you know, and which comes next. */
class LessonsTest {
    private val all get() = Lessons.ALL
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

    /**
     * Each line a lesson gives does what the lesson says with what Lab has on: none needs a way to write a time that
     * comes with Answers, or a plan that comes with the agenda's switch, while that is off.
     */
    @Test
    fun everyLineIsReadAsItsLessonSays() {
        for (on in listOf(emptyList(), listOf(Lab.Feature.ANSWERS), listOf(Lab.Feature.AGENDA), listOf(Lab.Feature.ANSWERS, Lab.Feature.AGENDA))) {
            withLab(Lab.Feature.LEARN, *on.toTypedArray()) {
                for (lesson in all) for (line in listOf(lesson.example, lesson.also.second)) assertTrue("$on: $line", reads(line))
                assertEquals("$on", Lab.Feature.AGENDA in on, "todos" in lesson("agenda").does)
            }
        }
    }

    private val now = LocalDateTime.of(2026, 12, 24, 14, 20)

    /** Whether the parser of [line]'s command takes every word after it as the lesson means it. */
    private fun reads(line: String): Boolean {
        val w = line.split(' ').drop(1)
        val name = Lessons.nameOf(line)
        if (w.isEmpty()) return true
        return when (name) {
            "=" -> CalcLine.read(line.drop(1).trim()) != null
            "todo" -> " due " !in line || TodoDue.split(w.joinToString(" "), now).let { (text, due) -> due != null && "due" !in text }
            "remind" -> (ReminderPhrase.read(w, now, 0, ZoneId.of("UTC")) as? ReminderPhrase.Good)?.text in setOf("tea", "gym")
            "timer" -> ClockWords.timer(w)?.label in setOf("", "tea")
            "alarm" -> (ClockWords.alarm(w, now) as? ClockWords.Alarm.At)?.let { it.label in setOf("", "gym") && (it.rule != null) == ("weekdays" in w) } == true
            "agenda" -> Agenda.daysOf(w, now.toLocalDate(), 14)?.second == 7
            "date" -> WorldClock.parse(w) != null || Lab.has(Lab.Feature.ANSWERS) && DayPhrase.date(w, now.toLocalDate()) != null
            "usage" -> UsageWords.of(w).let { it is UsageWords.Asked.Yesterday || it is UsageWords.Asked.Days }
            "volume" -> when (ControlArgs.volume(w.joinToString(" "))) {
                is ControlArgs.Level.Percent -> line == "volume 30"
                ControlArgs.Level.Up, is ControlArgs.Level.By -> true
                else -> false
            }
            "log" -> w == listOf("all") || w[0] == "only" && LogFilter.parse(w[1]) is LogFilter.OfKind
            "theme" -> w[0] in Keys.BUILT_IN_THEMES
            // Words of their own, not a time or a number.
            "note", "search", "wiki", "alias", "tts", "cal", "apps", "history", "font" -> true
            else -> CommandCatalog.COMMANDS.single { it.name == name }.let { spec -> w.all { it in spec.usage || it in spec.args } }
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
