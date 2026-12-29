// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

/** The rule in the open sheet ([RuleDraft]), and the commands its chips write ([RuleCommands]). */
class RuleDraftTest {
    private val rides = RuleApp("com.example.rides", "Rides")

    @Test
    fun aRuleOpensAsItIsAndIsSavedAsItWas() {
        val rule = Rule(7, RuleEvent(RuleKind.NOTIFICATION, rides, "arriving"), "ring normal", Hours(LocalTime.of(22, 0), LocalTime.of(6, 0)))
        assertEquals(rule, RuleDraft.of(rule).rule)
        assertEquals("when notification from rides has \"arriving\" between 22:00 and 06:00: ring normal", RuleDraft.of(rule).typed)
    }

    /** The app and the words stay in the sheet while another event is picked, but aren't part of its rule. */
    @Test
    fun theAppAndTheWordsAreOnlyForWhatHasThem() {
        val draft = RuleDraft(kind = RuleKind.NOTIFICATION, app = rides, words = " arriving ", run = " torch on ")
        assertEquals(RuleEvent(RuleKind.NOTIFICATION, rides, "arriving"), draft.on)
        assertEquals("torch on", draft.rule.run)
        assertEquals(RuleEvent(RuleKind.TODO, null, "arriving"), draft.copy(kind = RuleKind.TODO).on)
        assertEquals(RuleEvent(RuleKind.HEADSET), draft.copy(kind = RuleKind.HEADSET).on)
        assertEquals(RuleEvent(RuleKind.NOTIFICATION, rides), draft.copy(words = "  ").on)
        assertEquals("when headset:", RuleDraft().typed)
    }

    @Test
    fun theSavedStateBringsItBack() {
        val drafts = listOf(
            RuleDraft(),
            RuleDraft(3, RuleKind.CHARGER, run = "dnd on", hours = Hours(LocalTime.of(22, 30))),
            RuleDraft(null, RuleKind.NOTIFICATION, rides, "arr", "tts \"x\"", Hours(LocalTime.of(22, 0), LocalTime.of(6, 5)), "Your driver", next = true),
        )
        for (draft in drafts) assertEquals(draft, RuleDraft.restored(draft.saved()))
        assertNull(RuleDraft.restored(emptyList()))
        assertNull(RuleDraft.restored(RuleDraft().saved().also { it[1] = "GONE" }))
    }

    @Test
    fun aChipFillsAnEmptyFieldAndElseAdds() {
        assertEquals("ring normal", RuleCommands.with("  ", "ring normal"))
        assertEquals("torch on && ring normal", RuleCommands.with("torch on", "ring normal"))
        assertEquals("torch on && ring normal", RuleCommands.with("torch on && ", "ring normal"))
        assertEquals("a second tap adds nothing", "ring normal && torch on", RuleCommands.with("ring normal && torch on", "ring normal"))
    }

    @Test
    fun theChipsOfANotification() {
        val draft = RuleDraft(kind = RuleKind.NOTIFICATION, app = rides, words = "driver", about = "Your driver's arriving")
        assertEquals("tts \"Your driver's arriving\"", RuleCommands.speak(draft))
        assertEquals("remind 10m Your driver's arriving", RuleCommands.remind(draft))
        assertEquals("tts \"driver\"", RuleCommands.speak(draft.copy(about = null)))
        assertEquals("tts \"A notification from Rides\"", RuleCommands.speak(draft.copy(about = null, words = "")))
        assertEquals("tts \"A notification\"", RuleCommands.speak(RuleDraft(kind = RuleKind.NOTIFICATION, about = "\"|\"")))
    }

    /** An app chooses its notification's title: whatever is in it, a chip writes one command, and what is added after stays another. */
    @Test
    fun aTitleNeverStartsACommandOfItsOwn() {
        val titles = listOf(
            "Rides && torch on", "a\" && uninstall maps && \"", "x | grep y", "'quoted && torch on", "&\"& torch on", "a &&& b", "two\nlines && c",
            "' ' && d", "\"'\"' && e", "say \"hi\" 'now' | tac",
        )
        for (title in titles) {
            val draft = RuleDraft(kind = RuleKind.NOTIFICATION, app = rides, about = title)
            for (command in listOf(RuleCommands.speak(draft), RuleCommands.remind(draft))) {
                val line = RuleCommands.with(command, RuleCommands.RING_NORMAL)
                assertEquals("$title: $line", listOf(command, "ring normal"), Chains.split(line))
                assertEquals("$title: $command", 1, Pipes.split(command).size)
            }
        }
    }

    /** `remind` reads the chip's line: in ten minutes, with the title as its words. */
    @Test
    fun remindReadsItsChip() {
        val line = RuleCommands.remind(RuleDraft(kind = RuleKind.NOTIFICATION, app = rides, about = "Your driver is arriving"))
        val now = LocalDateTime.of(2026, 12, 29, 12, 0)
        val nowMs = now.toInstant(ZoneOffset.UTC).toEpochMilli()
        val read = ReminderPhrase.read(line.removePrefix("remind ").split(' '), now, nowMs, ZoneOffset.UTC)
        assertTrue("$read", read is ReminderPhrase.Good)
        read as ReminderPhrase.Good
        assertEquals("Your driver is arriving", read.text)
        assertEquals(nowMs + 600_000, read.due.at)
    }
}
