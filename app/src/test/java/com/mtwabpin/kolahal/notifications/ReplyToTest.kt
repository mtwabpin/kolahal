// LAST_UPDATED: [2026-12-24 Thu 11:47]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import com.mtwabpin.kolahal.notifications.ReplyTo.Read
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Who `reply <who> <text>` means: a whole name that fits one chat, or nobody until you pick. */
class ReplyToTest {
    private fun who(
        name: String,
        app: String = "Messages",
        group: Boolean = false,
        sender: String? = null,
        key: String = "0|$app|$name",
        message: String = "Hello",
    ) = ReplyTarget(key, name, group, app, "com.example.${app.lowercase()}", 0, message, sender)

    private val sam = who("Sam")
    private val samSmith = who("Sam Smith")
    private val samJones = who("Sam Jones")
    private val alex = who("Alex")
    private val family = who("Family", group = true, sender = "Sam")

    @Test
    fun aWholeNameThatFitsOnePersonIsNamed() {
        val all = listOf(sam, alex)
        assertEquals(Read.Named(sam, "Yes, Friday works"), ReplyTo.read("sam Yes, Friday works", all))
        assertEquals(Read.Named(samSmith, "Yes"), ReplyTo.read("  SAM   smith   Yes ", listOf(samSmith, alex)))
        assertEquals(Read.Named(alex, ""), ReplyTo.read("Alex", all))
        // The text stays as typed, two spaces and signs of the prompt's own included.
        assertEquals(Read.Named(alex, "fish && chips  | head"), ReplyTo.read("alex fish && chips  | head", all))
    }

    /** Somebody else was meant, or the name isn't finished: nothing may be sent. */
    @Test
    fun theStartOfANameIsNotEnough() {
        assertEquals(Read.Almost(samSmith, "Yes"), ReplyTo.read("sam Yes", listOf(samSmith, alex)))
        assertEquals(Read.Almost(samJones, "smith Yes"), ReplyTo.read("sam smith Yes", listOf(samJones)))
        // Still typing the name: "smi" is no text.
        assertEquals(Read.Almost(samSmith, ""), ReplyTo.read("sam smi", listOf(samSmith)))
        assertEquals(Read.Nobody, ReplyTo.read("sa Yes", listOf(sam)))
        assertEquals(Read.Nobody, ReplyTo.read("samuel Yes", listOf(sam)))
        assertEquals(Read.Nobody, ReplyTo.read("sam, Yes", listOf(sam)))
        assertEquals(Read.Nobody, ReplyTo.read("sam Yes", emptyList()))
    }

    @Test
    fun severalThatFitAreAsked() {
        assertEquals(Read.Several(listOf(samSmith, samJones), "Yes"), ReplyTo.read("sam Yes", listOf(samSmith, samJones)))
        // Sam is a whole name, and may be what you call Sam Smith.
        assertEquals(Read.Several(listOf(sam, samSmith), "Yes"), ReplyTo.read("sam Yes", listOf(sam, samSmith)))
        assertEquals(Read.Several(listOf(sam, samSmith), "Yes"), ReplyTo.read("sam smith Yes", listOf(sam, samSmith)))
        // The whole of one name isn't the start of another.
        assertEquals(Read.Named(samSmith, "Yes"), ReplyTo.read("sam smith Yes", listOf(samSmith, samJones)))
        val twice = listOf(sam, who("Sam", app = "Chat"))
        assertEquals(Read.Several(twice, "Yes"), ReplyTo.read("sam Yes", twice))
    }

    /** A group is never reached by the start of its name, nor by somebody who wrote in it. */
    @Test
    fun aGroupIsNamedOnlyByItsWholeName() {
        assertEquals(Read.Named(family, "ok"), ReplyTo.read("family ok", listOf(family)))
        assertEquals(Read.Nobody, ReplyTo.read("sam ok", listOf(family)))
        val trip = who("Trip to Goa", group = true, sender = "Alex")
        assertEquals(Read.Nobody, ReplyTo.read("trip ok", listOf(trip)))
        assertEquals(Read.Named(trip, "ok"), ReplyTo.read("trip to goa ok", listOf(trip)))
        assertEquals("Family (group) · Messages", family.shown)
        assertEquals("Messages, group: Sam: Hello", family.help)
        assertEquals("Messages: Hello", sam.help)
    }

    /** Picking a row always names that one: the line it fills reads back as it, whoever else there is. */
    @Test
    fun theLineAPickFillsNamesItAlone() {
        val chat = who("Sam", app = "Chat")
        val club = who("Sam and friends", group = true)
        for (all in listOf(
            listOf(sam), listOf(sam, alex), listOf(sam, chat), listOf(sam, samSmith, samJones), listOf(sam, club), listOf(family, sam, chat, samSmith),
        )) for (one in all) {
            val rest = ReplyTo.line(one, all, "and friends, hi").removePrefix("reply ")
            assertEquals("${one.name} of ${all.map { it.name }}", Read.Named(one, "and friends, hi"), ReplyTo.read(rest, all))
        }
        assertEquals("reply Alex ", ReplyTo.line(alex, listOf(sam, alex)))
        assertEquals("reply Sam Smith Yes", ReplyTo.line(samSmith, listOf(samSmith, samJones), "Yes"))
        assertEquals("reply Sam#${sam.code} ", ReplyTo.line(sam, listOf(sam, chat)))
        assertNotEquals(sam.code, chat.code)
    }

    /** A line from the history with a number reaches that chat or nobody, never one that came in its place. */
    @Test
    fun aNumberOfAChatThatIsGoneReachesNobody() {
        val chat = who("Sam", app = "Chat")
        assertEquals(4, sam.code.length)
        assertEquals(Read.Nobody, ReplyTo.read("Sam#${sam.code} Yes", listOf(chat)))
        assertEquals(Read.Nobody, ReplyTo.read("Alex#${sam.code} Yes", listOf(sam, chat)))
        assertEquals(Read.Named(sam, "Yes"), ReplyTo.read("sam#${sam.code} Yes", listOf(sam)))
    }

    @Test
    fun theSuggestionsNarrowAsYouType() {
        val all = listOf(alex, samSmith, samJones, family)
        assertEquals(all, ReplyTo.offered("", all).map { it.first })
        assertEquals(listOf(samSmith, samJones, family), ReplyTo.offered("sa", all).map { it.first })
        assertEquals(listOf(samSmith), ReplyTo.offered("smi", all).map { it.first })
        assertEquals(listOf(samSmith to "", samJones to ""), ReplyTo.offered("sam ", all))
        // The text typed stays when one is picked.
        assertEquals(listOf(samSmith to "Yes", samJones to "Yes"), ReplyTo.offered("sam Yes", all))
        assertEquals(listOf(alex to "on my way"), ReplyTo.offered("alex on my way", all))
        assertEquals(emptyList<Any>(), ReplyTo.offered("nobody", all))
    }

    @Test
    fun aChatsNameIsWhoTheAnswerGoesTo() {
        assertEquals("Sam" to false, ReplyTo.chat("Sam", null, false, listOf("Sam")))
        assertEquals("Sam" to false, ReplyTo.chat("Sam (3 messages)", "Sam (3 messages)", false, listOf("Sam", "Sam")))
        assertEquals("Priya" to false, ReplyTo.chat("Priya", null, null, emptyList()))
        assertEquals("Family" to true, ReplyTo.chat("Family: Sam", "Family", true, listOf("Sam")))
        // An app that says "not a group" for every chat: its title isn't Sam's name.
        assertEquals("Family" to true, ReplyTo.chat("Family: Sam", "Family", false, listOf("Sam")))
        assertEquals("Alex, Sam" to true, ReplyTo.chat("Alex, Sam", null, false, listOf("Alex", "Sam")))
        assertNull(ReplyTo.chat(" ", null, null, emptyList()))
    }
}
