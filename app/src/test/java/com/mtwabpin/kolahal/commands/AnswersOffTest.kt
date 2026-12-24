// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.control.ControlArgs
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.ClockWords
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.terminal.commands.UsageWords
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Without Lab's Answers ([Lab.Feature.ANSWERS]) none of what it adds is read: each line means what it meant before. */
class AnswersOffTest {
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 14, 10, 0)

    private fun <T> on(block: () -> T): T = withLab(Lab.Feature.ANSWERS, block = block)

    @Test
    fun noLineIsAnsweredWithoutACommand() {
        for (line in listOf("5 km in mi", "20% off 80", "2+2", "100 usd in inr", "days until 14 march", "2026-12-20", "+91 98765 43210")) {
            assertNotNull(line, on { Answers.of(line, now.toLocalDate()) })
            assertNull(line, Answers.of(line, now.toLocalDate()))
        }
    }

    @Test
    fun theCalculatorReadsUnitsAndArithmeticAlone() {
        assertEquals("3.1069 mi", CalcLine.read("5 km in mi")?.value)
        assertEquals("12", CalcLine.read("15% of 80")?.value)
        for (line in listOf("5 ft 10 in in cm", "5 km", "a mile in km", "20% off 80", "255 in hex", "3 bar in psi", "9:30 + 45 min")) {
            assertNotNull(line, on { CalcLine.read(line) })
            assertNull(line, CalcLine.read(line))
        }
        assertNull(Money.read("$100", "INR"))
        // A unit it doesn't know may be a currency's code, as before.
        assertNull(Units.convert(1.0, "bar", "psi"))
    }

    @Test
    fun aPipeHasItsOldFilters() {
        for (line in listOf("help | copy", "help | tac", "notes | share")) {
            assertEquals(line, listOf(line), Pipes.split(line))
            assertNull(line, Pipes.offers("$line | "))
            assertFalse(line, InstantRun.isSensitive(line) && !InstantRun.isSensitive(line.substringBefore(' ')))
        }
        assertEquals(listOf("grep", "head", "tail", "sort", "uniq", "count"), Pipes.SHOWN)
    }

    @Test
    fun timesAreReadAsBefore() {
        for (line in listOf("next fri", "tonight", "noon", "in 2 weeks", "in half an hour", "the 1st", "6 pm", "14/3")) {
            val words = line.split(' ')
            assertNotNull(line, on { TimeSpec.parseWhen(words, now) })
            assertNull(line, TimeSpec.parseWhen(words, now))
        }
        assertEquals(listOf("me", "to", "call"), ReminderPhrase.withoutMe(listOf("me", "to", "call")))
        assertEquals("call mom tomorrow" to null, TodoDue.split("call mom tomorrow", now))
        assertEquals("pay rent by fri" to null, TodoDue.split("pay rent by fri", now))
        assertNull(ClockWords.timer(listOf("tea", "5m")))
        assertEquals(ClockWords.Timer(300, "min tea"), ClockWords.timer(listOf("5", "min", "tea")))
        assertNull(ClockWords.alarm(listOf("weekdays", "7:00"), now))
        assertEquals(ClockWords.Alarm.At(LocalTime.of(7, 0), null, "every day"), ClockWords.alarm(listOf("7am", "every", "day"), now))
    }

    @Test
    fun theWordsAfterACommandAreThoseItHad() {
        val today: LocalDate = now.toLocalDate()
        assertEquals(today to 14, Agenda.daysOf(listOf("tomorrow"), today, 14))
        assertEquals(today to 3, Agenda.daysOf(listOf("3", "days"), today, 14))
        assertEquals(UsageWords.Asked.App(listOf("yesterday")), UsageWords.of(listOf("yesterday")))
        assertEquals(UsageWords.Asked.App(listOf("youtube", "month")), UsageWords.of(listOf("youtube", "month")))
        assertEquals(ControlArgs.Level.Percent(10), ControlArgs.volume("+10"))
        assertNull(ControlArgs.volume("-10"))
        assertNull(ControlArgs.duration("5minutes"))
        assertNull(CommandSearch.instead("flashlight on", setOf("torch")))
        assertFalse(CommandSearch.knows("sound", setOf("volume")))
    }

    /** The words of the commands themselves: `help` says nothing of it either. */
    @Test
    fun theCatalogSaysNothingOfIt() {
        fun text() = CommandCatalog.COMMANDS.joinToString("\n") { "$it" }
        for (word in listOf("yesterday", "tonight", "until <day>", "flashlight", "+10", "5 ft 10 in", "next week", "by fri")) {
            assertFalse(word, word in text())
        }
        assertNotEquals(text(), on { text() })
    }
}
