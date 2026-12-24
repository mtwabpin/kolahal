// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.terminal.SaveLine.Kind
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** What a typed line that is no command and no app can be saved as, and when Enter saves it. */
class SaveLineTest {
    private val zone = ZoneId.of("UTC")

    // Wednesday 23 Dec 2026, 10:38
    private val now = SaveLine.Moment(
        LocalDateTime.of(2026, 12, 23, 10, 38).atZone(zone).toInstant().toEpochMilli(), zone, clock24 = true, Locale.UK,
    )

    private fun offers(typed: String, off: Set<String> = emptySet()) = SaveLine.offers(typed, off, now)
    private fun offer(typed: String, kind: Kind) = offers(typed).singleOrNull { it.kind == kind }

    @Test
    fun aLineWithATimeIsAReminderFirst() {
        val rows = offers("dentist mon 10:30")
        assertEquals(listOf(Kind.REMIND, Kind.TODO, Kind.NOTE, Kind.SEARCH), rows.map { it.kind })
        assertEquals(
            listOf("remind dentist mon 10:30", "todo add dentist due mon 10:30", "note dentist mon 10:30", "search dentist mon 10:30"),
            rows.map { it.line },
        )
        assertEquals(
            listOf("dentist, Mon 28 Dec 10:30", "dentist, due Mon 28 Dec 10:30", "dentist mon 10:30", "dentist mon 10:30"),
            rows.map { it.says },
        )
        assertEquals("Mon 28 Dec 10:30", rows[0].due)
    }

    @Test
    fun aLineWithoutATimeIsNoReminder() {
        assertEquals(listOf("todo add milk", "note milk", "search milk"), offers("milk").map { it.line })
        // A day's name alone at the end is a word, as `remind` reads it.
        assertNull(offer("pack for sat", Kind.REMIND))
        // A time alone has nothing to remind of.
        assertNull(offer("tomorrow 9:00", Kind.REMIND))
        assertTrue(offers("mi").isEmpty())
        assertTrue(offers("  ").isEmpty())
    }

    /** The time may come first, and may repeat: a todo can't be due every Monday, so it keeps the words. */
    @Test
    fun otherTimes() {
        assertEquals("call mom, Tomorrow 09:00", offer("tomorrow 9:00 call mom", Kind.REMIND)?.says)
        assertEquals("todo add call mom due tomorrow 9:00", offer("tomorrow 9:00 call mom", Kind.TODO)?.line)
        assertEquals("bins, Mon 28 Dec 19:00, then every Mon", offer("bins every mon 19:00", Kind.REMIND)?.says)
        assertEquals("todo add bins every mon 19:00", offer("bins every mon 19:00", Kind.TODO)?.line)
        assertEquals("tea, 10:58", offer("tea in 20 min", Kind.REMIND)?.says)
    }

    /** A first word that is a subcommand of `remind` or `todo` stays the text's: nothing is canceled or removed. */
    @Test
    fun aSubcommandsWordIsText() {
        val cancel = offer("cancel netflix tomorrow 9:00", Kind.REMIND)!!
        assertEquals("remind tomorrow 9:00 cancel netflix", cancel.line)
        val read = ReminderPhrase.read(ReminderPhrase.words(cancel.line.removePrefix("remind ")), now.local, now.ms, zone)
        assertEquals("cancel netflix", (read as ReminderPhrase.Good).text)
        assertEquals("todo add remove the old tyres", offer("remove the old tyres", Kind.TODO)?.line)
    }

    /** `todo` reads its own `due` and tags in the line. */
    @Test
    fun aTodosOwnWords() {
        val rent = offer("rent #home due fri", Kind.TODO)!!
        assertEquals("todo add rent #home due fri", rent.line)
        assertEquals("rent, due " + TodoDue.words(now.local.toLocalDate().plusDays(2), null, now.local.toLocalDate(), true, Locale.UK), rent.says)
        assertNull(offer("#home", Kind.TODO))
    }

    @Test
    fun commandsTurnedOffAreLeftOut() {
        assertEquals(listOf(Kind.TODO, Kind.SEARCH), offers("dentist mon 10:30", setOf("remind", "note")).map { it.kind })
    }

    /** A line that would run as something else than one command with these words gets no rows. */
    @Test
    fun aLineWithAFilterIsLeftOut() {
        assertTrue(offers("hepl | grep app").isEmpty())
        assertTrue(offers("milk && eggs").isEmpty())
    }

    private fun enters(typed: String, own: Set<String> = emptySet()): Boolean {
        val names = listOf("remind", "todo", "timer", "pins", "play", "torch", "note") + own
        return SaveLine.takesEnter(offers(typed).first(), typed.substringBefore(' '), names) { it in own }
    }

    /** Enter saves only a reminder, and a slip of a command that may hold a time keeps its "Did you mean". */
    @Test
    fun enterTakesAReminder() {
        assertTrue(enters("dentist mon 10:30"))
        assertFalse(enters("dentist"))
        assertFalse(enters("remnd call mom at 18:30"))
        assertFalse(enters("todoo pay rent at 18:30"))
        // `pay` and `bins` are words here, though `play` and `pins` are commands that hold no time.
        assertTrue(enters("pay rent at 18:30"))
        assertTrue(enters("bins every mon 19:00"))
        // One of the user's own: an alias or a plugin may take a time.
        assertFalse(enters("fastt stop at 18:30", own = setOf("fast")))
        // A line that starts with its time has no command's slip in front.
        assertTrue(enters("in 20 min call mom", own = setOf("gin")))
    }

    /** A clock time, or `in` and a span, at the start or the end of the line. */
    @Test
    fun enterTakesAClockTimeOrASpan() {
        for (line in listOf(
            "dentist mon 10:30", "call mom 6pm", "tea in 10 min", "in 20 min call mom", "18:30 dinner with asha", "fri 8am gym",
            "tomorrow 9:00 call mom", "bins every mon 19:00", "every day 8:00 vitamins", "lunch at 12", "flight dec 28 at 14:15",
            "train sat 9.15", "wake up 5:30am", "pizza out of the oven in 1h30m", "call mom in 2 hours",
        )) assertTrue(line, enters(line))
    }

    /** Only a day, or words that are as often something else: the row shows, and waits for a tap. */
    @Test
    fun aDayAloneWaitsForATap() {
        for (line in listOf(
            "sunday roast recipe", "pay rent friday", "sat nav", "sun cream", "may 4 star wars", "march 8 quotes",
            "tomorrow never dies", "new shoes tomorrow", "every day is like sunday", "12 monkeys friday", "fri 2 tickets",
            "3d printer", "24h pharmacy", "90s music", "around the world in 80 days", "ubuntu 22.04", "john 3:16",
        )) {
            assertEquals(line, Kind.REMIND, offers(line).first().kind)
            assertFalse(line, enters(line))
        }
        assertEquals("roast recipe, Sun 27 Dec 09:00", offer("sunday roast recipe", Kind.REMIND)?.says)
        // `remind` reads a day's name first, so the line has it there, with its hour.
        val rent = offer("pay rent friday", Kind.REMIND)!!
        assertEquals("remind friday 09:00 pay rent", rent.line)
        assertEquals("pay rent, Fri 25 Dec 09:00", rent.says)
        assertEquals("12 monkeys, Fri 25 Dec 09:00", offer("12 monkeys friday", Kind.REMIND)?.says)
    }

    /** Words that are also days or times, and a time in the middle of a sentence: no reminder at all. */
    @Test
    fun aWordOrATimeInTheMiddleIsNoReminder() {
        for (line in listOf(
            "may", "friday", "march madness", "march 2027 calendar", "second hand shop", "in 5 easy steps recipe", "24 season 2",
            "7 up", "the 10:30 train to london", "meet at 6pm in the pub", "look at 3 houses", "every breath you take",
            "pack for sat", "pack for saturday", "party next friday",
        )) {
            assertNull(line, offer(line, Kind.REMIND))
            assertFalse(line, enters(line))
        }
    }

    /** With Lab's Answers on as well, what `remind` and `todo` read then is what the rows say, and Enter still waits for an exact time. */
    @Test
    fun withAnswersOnToo(): Unit = withLab(Lab.Feature.ANSWERS) {
        assertEquals("todo add dentist mon 10:30", offer("dentist mon 10:30", Kind.TODO)?.line)
        assertEquals("dentist, due Mon 28 Dec 10:30", offer("dentist mon 10:30", Kind.TODO)?.says)
        assertEquals("party, Fri 1 Jan 2027 09:00", offer("party next friday", Kind.REMIND)?.says)
        assertFalse(enters("party next friday"))
        assertNull(offer("pack for sat", Kind.REMIND))
        assertTrue(enters("dentist mon 10:30"))
    }
}
