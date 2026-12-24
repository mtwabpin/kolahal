// LAST_UPDATED: [2026-12-24 Thu 11:49]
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

    /** Sam Smith's message goes while you type to him: "Smith hi" isn't sent to Sam. */
    @Test
    fun theRestOfANameThatIsGoneIsNoText() {
        val gone = listOf("Sam Smith")
        assertEquals(Read.Almost(sam, "Smith hi", coded = true), ReplyTo.read("sam smith hi", listOf(sam), gone))
        // Also with his number, without knowing that he was there: after a restart, or from the history.
        assertEquals(Read.Almost(sam, "Smith#1234 hi", coded = true), ReplyTo.read("Sam Smith#1234 hi", listOf(sam)))
        val line = ReplyTo.line(sam, listOf(sam), "Smith hi", gone = gone, coded = true)
        assertEquals("reply Sam#${sam.code} Smith hi", line)
        assertEquals(Read.Named(sam, "Smith hi"), ReplyTo.read(line.removePrefix("reply "), listOf(sam), gone))
        assertEquals(Read.Named(sam, "hi"), ReplyTo.read("sam hi", listOf(sam), gone))
        assertEquals("Sam#${sam.code}", ReplyTo.handle(sam, listOf(sam), gone))
        assertEquals("Alex", ReplyTo.handle(alex, listOf(alex), gone))
    }

    /** A sender picks their own name: one that looks like another's, or like a name with its number. */
    @Test
    fun aNameThatLooksLikeAnotherIsNotTakenForIt() {
        assertEquals("Sam", ReplyTo.visible("\u202ESam\u200B\u2069"))
        // A family is one picture, and an ordinary name stays as it is.
        val pictures = "Zo\u00EB \uD83D\uDC68\u200D\uD83D\uDC67"
        assertEquals(pictures, ReplyTo.visible(pictures))
        // Same to the eye: a joiner in the name, and an accent of its own.
        val twin = who("Sa\u200Dm", app = "Chat")
        assertEquals(Read.Several(listOf(sam, twin), "Yes"), ReplyTo.read("sam Yes", listOf(sam, twin)))
        assertEquals("Sam#${sam.code}", ReplyTo.handle(sam, listOf(sam, twin)))
        val zoe = who("Zo\u00EB")
        assertEquals(Read.Named(zoe, "Yes"), ReplyTo.read("zoe\u0308 Yes", listOf(zoe)))
        // "Sam#4170" as a name isn't Sam's number.
        val fake = who("Sam#${sam.code}", app = "Chat")
        assertEquals(Read.Named(sam, "Yes"), ReplyTo.read("Sam#${sam.code} Yes", listOf(sam, fake)))
        assertEquals(Read.Almost(fake, "Yes", coded = true), ReplyTo.read("Sam#${sam.code} Yes", listOf(fake)))
        assertEquals("${fake.name}#${fake.code}", ReplyTo.handle(fake, listOf(fake)))
    }

    /** The chat a line named first stays the one meant, until the name in it changes. */
    @Test
    fun anotherChatOfTheNameIsNotTheOneMeant() {
        val chat = who("Sam", app = "Chat")
        val first = ReplyTo.meant("sam", listOf(sam), emptyList(), null)
        assertEquals(ReplyTo.Meant("sam", sam.key), first)
        assertEquals(first, ReplyTo.meant("sam Yes", listOf(chat), listOf("Sam"), first))
        assertEquals(first, ReplyTo.meant("sam Yes", emptyList(), listOf("Sam"), first))
        assertEquals(alex.key, ReplyTo.meant("alex Yes", listOf(chat, alex), emptyList(), first)?.key)
        assertEquals(chat.key, ReplyTo.meant("Sam#${chat.code} Yes", listOf(sam, chat), emptyList(), first)?.key)
        assertNull(ReplyTo.meant("sam Yes", listOf(sam, chat), emptyList(), null))
        assertNull(ReplyTo.meant("samu", listOf(sam), emptyList(), first))
    }

    @Test
    fun aLineIsOfTheChatItBeginsWith() {
        for (line in listOf("Sam", "Sam — Friday?", "Sam: Sam — Friday?", "Sam (2 messages) — Friday?", "Sam · Messages\nFriday?")) {
            assertEquals(line, true, ReplyTo.isOf(line, "Sam"))
        }
        for (line in listOf("Sam Smith — Friday?", "Samantha — Friday?", "Alex — ask Sam", "")) assertEquals(line, false, ReplyTo.isOf(line, "Sam"))
        assertEquals(true, ReplyTo.isOf("Family: Sam — Friday?", "Family"))
        assertEquals(false, ReplyTo.isOf("Family: Sam — Friday?", "Sam"))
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
