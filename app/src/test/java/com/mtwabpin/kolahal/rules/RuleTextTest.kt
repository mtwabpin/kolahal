// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.script.ScriptMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class RuleTextTest {
    private val rides = RuleApp("com.rides", "Rides")
    private val apps = listOf(rides, RuleApp("com.after", "After Dark"), RuleApp("com.food", "Joe's: Food"))
    private fun app(name: String) = apps.firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun ok(line: String) = (RuleText.read(line, ::app) as RuleText.Read.Ok).rule
    private fun bad(line: String) = (RuleText.read(line, ::app) as RuleText.Read.Bad).message

    @Test
    fun aRuleIsWhatHappensAColonAndACommand() {
        assertEquals(Rule(on = RuleEvent(RuleKind.HEADSET), run = "open music && media play"), ok("headset: open music && media play"))
        assertEquals(RuleKind.BATTERY_LOW, ok("Battery Low:brightness 20").on.kind)
        // Everything after the first colon is the command.
        assertEquals("url https://x.test | head 1", ok("wifi: url https://x.test | head 1").run)
    }

    /** A whole line as typed: where the command after the colon starts. */
    @Test
    fun theCommandOfALine() {
        assertEquals("open music && mp", RuleText.commandOf("when headset: open music && mp"))
        assertEquals("dnd on", RuleText.commandOf("When charger after 22:00: dnd on"))
        assertEquals("", RuleText.commandOf("when headset:"))
        assertEquals(null, RuleText.commandOf("when headset"))
        assertEquals(null, RuleText.commandOf("whenever: x"))
        assertEquals(null, RuleText.commandOf("todo when: x"))
        assertEquals(13, RuleText.commandStart("when headset: op"))
    }

    /** After an import: the rules that the file brought and that are on. */
    @Test
    fun theReviewListsWhatTheFileBrought() {
        val mine = ok("headset: open music").copy(id = 1)
        val off = ok("wifi: feed fetch").copy(id = 2, enabled = false)
        val new = ok("charger after 22:00: dnd on").copy(id = 3)
        assertEquals(listOf("when charger after 22:00: dnd on"), RuleStore.review(listOf(mine), listOf(mine.copy(id = 7), off, new)))
        assertEquals(emptyList<String>(), RuleStore.review(listOf(mine), listOf(mine)))
        val long = RuleStore.review(emptyList(), listOf(mine.copy(run = "echo " + "a".repeat(300)))).single()
        assertTrue(long, long.startsWith("when headset: echo aaa") && long.endsWith("…") && long.length == 114)
        // A long event never hides the command.
        val hides = RuleStore.review(emptyList(), listOf(ok("notification has \"${"a".repeat(200)}\": url https://example.com"))).single()
        assertTrue(hides, hides.endsWith("…: url https://example.com"))
        // Another app of the same name is another rule.
        val named = Rule(1, RuleEvent(RuleKind.NOTIFICATION, RuleApp("com.a", "Rides")), "torch on")
        assertEquals(1, RuleStore.review(listOf(named), listOf(named.copy(on = RuleEvent(RuleKind.NOTIFICATION, RuleApp("com.b", "Rides"))))).size)
    }

    @Test
    fun aTimeKeepsItsColon() {
        assertEquals(Hours(LocalTime.of(22, 0)), ok("charger after 22:00: dnd on").hours)
        assertEquals("dnd on", ok("charger after 22:00:dnd on").run)
        assertEquals(Hours(LocalTime.of(22, 0), LocalTime.of(6, 30)), ok("charger between 10pm and 6:30am: dnd on").hours)
        assertEquals(Hours(LocalTime.of(22, 0), LocalTime.of(6, 0)), ok("charger between 22 and 6: dnd on").hours)
    }

    @Test
    fun aNotificationNamesItsAppAndItsWords() {
        val rule = ok("notification from rides has \"arriving\": ring normal && tts \"Your ride is here\"")
        assertEquals(RuleEvent(RuleKind.NOTIFICATION, rides, "arriving"), rule.on)
        assertEquals("ring normal && tts \"Your ride is here\"", rule.run)
        assertEquals("two words", ok("notification has two words: torch on").on.words)
        assertEquals("after dark", ok("notification from rides has \"after dark\": torch on").on.words)
        assertEquals("com.after", ok("notification from \"after dark\": torch on").on.app?.pkg)
        assertEquals("time: now", ok("reminder has \"time: now\": torch on").on.words)
    }

    @Test
    fun whatIsWrongSaysHowItIsWritten() {
        assertTrue(bad("headset open music").startsWith("A rule needs a colon"))
        assertTrue(bad("headset:  ").startsWith("What should it run?"))
        assertTrue(bad(": open music").startsWith("When what?"))
        assertEquals("'dnd' needs one more word\ndnd on or dnd off", bad("dnd: torch on"))
        assertTrue(bad("hedset: open music"), "Did you mean 'headset'?" in bad("hedset: open music"))
        assertTrue(bad("notification from nothing: torch on").startsWith("No app called 'nothing'"))
        assertTrue(bad("headset from rides: torch on").startsWith("Only a notification"))
        assertTrue(bad("wifi has words: torch on").startsWith("'wifi' has no text"))
        assertTrue(bad("wifi after noonish: torch on").startsWith("'noonish' is not a time"))
        assertTrue(bad("wifi between 22:00: torch on").startsWith("Between which times?"))
        assertTrue(bad("wifi between 6 and 6: torch on").startsWith("The two times are the same"))
    }

    @Test
    fun aRuleReadsBackAsItIsWritten() {
        for (kind in RuleKind.entries) for (hours in listOf(null, Hours(LocalTime.of(22, 0)), Hours(LocalTime.of(22, 0), LocalTime.of(6, 5)))) {
            val apps = if (kind.hasApp) apps + null else listOf(null)
            for (app in apps) for (words in if (kind.hasText) listOf(null, "arriving", "it's \"in\"", "say \"hi\"") else listOf(null)) {
                val rule = Rule(id = 3, on = RuleEvent(kind, app, words), run = "tts \"a: b\" && torch on", hours = hours, enabled = false)
                // Typed again, but for a text with both kinds of quotes.
                if (words != "it's \"in\"") assertEquals(rule.copy(id = 0, enabled = true), ok(RuleText.write(rule)))
                assertEquals(listOf(rule), RuleStore.fromJson(RuleStore.toJson(listOf(rule))))
            }
        }
    }

    @Test
    fun whatCannotBeReadIsLeftOut() {
        val good = Rule(id = 1, on = RuleEvent(RuleKind.WIFI), run = "torch on")
        val text = RuleStore.toJson(listOf(good)).removeSuffix("]") + """,{"id":2,"line":"teleport: torch on"},{"id":3},7]"""
        assertEquals(listOf(good), RuleStore.fromJson(text))
        assertEquals(emptyList<Rule>(), RuleStore.fromJson("{"))
        assertEquals(emptyList<Rule>(), RuleStore.fromJson(null))
    }

    /** They are of a newer Kolahal, maybe: a change to another rule must not lose them. */
    @Test
    fun whatCannotBeReadIsWrittenBack() {
        val good = Rule(id = 1, on = RuleEvent(RuleKind.WIFI), run = "torch on")
        val text = """[{"id":2,"line":"teleport: torch on","warp":9}]"""
        var unread = emptyList<Map<*, *>>()
        assertEquals(emptyList<Rule>(), RuleStore.fromJson(text) { unread = it })
        val after = RuleStore.toJson(listOf(good), unread)
        assertEquals(listOf(good), RuleStore.fromJson(after))
        assertTrue(after, "teleport: torch on" in after && "warp" in after)
    }

    /** What a page could make and no line can say: such a rule would be gone after the next start, so [RuleStore] refuses it. */
    @Test
    fun aRuleThatDoesNotReadBack() {
        val ten = LocalTime.of(22, 0)
        val odd = listOf(
            Rule(id = 1, on = RuleEvent(RuleKind.CHARGER), run = "torch on", hours = Hours(ten, ten)),
            Rule(id = 1, on = RuleEvent(RuleKind.CHARGER, words = "hi"), run = "torch on"),
            Rule(id = 1, on = RuleEvent(RuleKind.CHARGER), run = ""),
        )
        for (rule in odd) assertEquals("$rule", emptyList<Rule>(), RuleStore.fromJson(RuleStore.toJson(listOf(rule))))
    }

    @Test
    fun aRuleInWords() {
        fun title(line: String) = ok(line).let { RuleText.title(it.on, it.hours) { t -> t.toString() } }
        assertEquals("The phone starts charging, after 22:00", title("charger after 22:00: dnd on"))
        assertEquals("The phone starts charging, 22:00 to 06:00", title("charger between 22:00 and 6:00: dnd on"))
        assertEquals("A notification from Rides with \"arriving\"", title("notification from rides has arriving: torch on"))
    }

    @Test
    fun anEventFitsBySideAppAndWords() {
        assertTrue(RuleEvent(RuleKind.BATTERY_LOW).fits(mapOf("low" to true, "level" to 15)))
        assertFalse(RuleEvent(RuleKind.BATTERY_LOW).fits(mapOf("low" to false, "level" to 40)))
        val on = RuleEvent(RuleKind.NOTIFICATION, rides, "arriving")
        assertTrue(on.fits(mapOf("pkg" to "com.rides", "title" to "Your driver is Arriving", "text" to null)))
        assertTrue(on.fits(mapOf("pkg" to "com.rides", "title" to null, "text" to "arriving now")))
        assertFalse(on.fits(mapOf("pkg" to "com.rides", "title" to "Rate your ride", "text" to "")))
        assertFalse(on.fits(mapOf("pkg" to "com.other", "title" to "arriving")))
        assertTrue(RuleEvent(RuleKind.TODO, words = "milk").fits(mapOf("text" to "Buy milk")))
    }

    @Test
    fun hoursMayGoOverMidnight() {
        val night = Hours(LocalTime.of(22, 0), LocalTime.of(6, 0))
        assertTrue(night.has(LocalTime.of(23, 0)) && night.has(LocalTime.of(22, 0)) && night.has(LocalTime.of(5, 59)))
        assertFalse(night.has(LocalTime.of(6, 0)) || night.has(LocalTime.NOON))
        val day = Hours(LocalTime.of(9, 0), LocalTime.of(17, 0))
        assertTrue(day.has(LocalTime.NOON))
        assertFalse(day.has(LocalTime.of(17, 0)) || day.has(LocalTime.of(8, 59)))
        val late = Hours(LocalTime.of(22, 0))
        assertTrue(late.has(LocalTime.of(23, 59)))
        assertFalse(late.has(LocalTime.MIDNIGHT))
    }

    /** Each event of a rule is one of Kolahal's, and its side is a value that event has. */
    @Test
    fun everyEventIsKolahals() {
        for (kind in RuleKind.entries) assertTrue(kind.words, kind.event in ScriptMeta.EVENTS)
        assertEquals(RuleKind.entries.size, RuleKind.entries.map { it.words }.toSet().size)
        for (kind in RuleKind.entries) assertEquals(kind, ok("${kind.words}: torch on").on.kind)
    }
}
