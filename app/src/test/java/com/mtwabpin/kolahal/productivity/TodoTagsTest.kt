// LAST_UPDATED: [2026-12-24 Thu 13:53]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Tags on todos: what makes one, typed in the text; how the table keeps them; the filter; the suggestions while typing. */
class TodoTagsTest {
    private fun todo(id: Long, vararg tags: String, done: Boolean = false, pinned: Boolean = false, position: Long = id) =
        Todo(id, "t$id", done, pinned = pinned, position = position, tags = tags.toList())

    /** `#` and a letter at the start of a word makes a tag; the word leaves the text. */
    @Test
    fun aHashWordIsATag() {
        assertEquals(TodoTags.Split("Buy milk", listOf("errands")), TodoTags.split("Buy milk #errands"))
        assertEquals(TodoTags.Split("Buy milk", listOf("errands", "home")), TodoTags.split("#errands Buy milk #home"))
        // Lower case, and once.
        assertEquals(TodoTags.Split("Call", listOf("work")), TodoTags.split("Call #Work #WORK"))
        assertEquals(TodoTags.Split("Plan", listOf("q4-review", "big_one", "café")), TodoTags.split("Plan #q4-review #big_one #Café"))
    }

    /** Only a whole word that is `#` and a tag: a number, a word with `#` inside, punctuation after it stay text. */
    @Test
    fun otherHashesStayText() {
        for (text in listOf("Room #4", "Learn C#", "#1 priority", "Fix #work, then rest", "Tag # alone", "a#b", "##two")) {
            assertEquals(text, TodoTags.Split(text, emptyList()), TodoTags.split(text))
        }
        // Without a tag the text stays as typed, its spaces too.
        assertEquals(TodoTags.Split("two  spaces", emptyList()), TodoTags.split("  two  spaces "))
    }

    /** A tag is at most 24 characters, and a todo has at most 8: a longer word, and a ninth, stay in the text. */
    @Test
    fun theLimits() {
        val longest = "a".repeat(TodoTags.MAX_LENGTH)
        assertEquals(longest, TodoTags.of("#$longest"))
        assertNull(TodoTags.of("#${longest}b"))
        assertEquals(TodoTags.Split("x #${longest}b", emptyList()), TodoTags.split("x #${longest}b"))
        val nine = (1..9).joinToString(" ") { "#t$it" }
        val split = TodoTags.split("Lots $nine")
        assertEquals((1..8).map { "t$it" }, split.tags)
        assertEquals("Lots #t9", split.text)
    }

    /** A tag named without its `#` (`todo tag 3 work`), and what is no tag. */
    @Test
    fun aTagByItsName() {
        assertEquals("work", TodoTags.of("work"))
        assertEquals("work", TodoTags.of("#Work"))
        assertNull(TodoTags.of("4th"))
        assertNull(TodoTags.of("two words"))
        assertNull(TodoTags.of(""))
        assertNull(TodoTags.of("#"))
        assertTrue(TodoTags.isTyped("#home"))
        assertFalse(TodoTags.isTyped("home"))
        assertFalse(TodoTags.isTyped("#12"))
    }

    /** The table's text: a space between; a word that is no tag (a hand-edited backup) is left out. */
    @Test
    fun theTableKeepsThemAsOneText() {
        assertEquals("errands work", TodoTags.write(listOf("errands", "work", "errands")))
        assertNull(TodoTags.write(emptyList()))
        assertEquals(listOf("errands", "work"), TodoTags.read("errands work"))
        assertEquals(listOf("errands", "work"), TodoTags.read(" Errands,  work 9lives #work "))
        assertEquals(emptyList<String>(), TodoTags.read(null))
        assertEquals(TodoTags.MAX, TodoTags.read((1..12).joinToString(" ") { "t$it" }).size)
        assertEquals(listOf("a", "b", "c"), TodoTags.merged(listOf("a", "b"), listOf("b", "c")))
        assertEquals("#home #work", TodoTags.words(listOf("home", "work")))
    }

    /** The filter keeps the list's order: the pinned ones of the tag stay on top, the done ones follow. */
    @Test
    fun theFilterKeepsTheOrder() {
        val rows = listOf(
            todo(1, "work", position = 2),
            todo(2, "home", position = 0),
            todo(3, "work", pinned = true, position = 3),
            todo(4, position = 1),
            todo(5, "work", "home", done = true, position = 4),
        )
        val arranged = TodoOrder.arrange(rows, TodoSort.CUSTOM)
        assertEquals(listOf(3L, 1L, 5L), TodoTags.filter(arranged, "work").map { it.id })
        assertEquals(listOf(2L, 5L), TodoTags.filter(arranged, "home").map { it.id })
        assertEquals(arranged, TodoTags.filter(arranged, null))
        assertEquals(emptyList<Todo>(), TodoTags.filter(arranged, "health"))
    }

    /** The picker's tags: in the order of the alphabet, each with its open todos; a tag on none any more shows all. */
    @Test
    fun thePickersTagsAndCounts() {
        val rows = listOf(todo(1, "work"), todo(2, "work", "home"), todo(3, "old", done = true), todo(4))
        assertEquals(listOf("home", "old", "work"), TodoTags.all(rows))
        assertEquals(listOf("home" to 1, "old" to 0, "work" to 2), TodoTags.openCounts(rows))
        assertEquals("work", TodoTags.shown(rows, "work"))
        assertNull(TodoTags.shown(rows, "gone"))
        assertNull(TodoTags.shown(rows, null))
        assertEquals(listOf("work", "home", "old"), TodoTags.byUse(rows))
    }

    /** A name from elsewhere, a folder in another feed reader's file, made a tag; null when no tag can say it. */
    @Test
    fun aNameMadeATag() {
        assertEquals("tech-news", TodoTags.named("Tech News"))
        assertEquals("news-politics", TodoTags.named(" News & Politics! "))
        assertEquals("todays-reads", TodoTags.named("Today's reads"))
        assertEquals("linux_kernel", TodoTags.named("linux_kernel"))
        // An accent written as a sign of its own is made one letter.
        assertEquals("caf\u00e9", TodoTags.named("Cafe\u0301"))
        assertEquals("a".repeat(TodoTags.MAX_LENGTH), TodoTags.named("a".repeat(40)))
        // Cut where a space was: no sign is left at the end.
        assertEquals("a".repeat(23), TodoTags.named("a".repeat(23) + " bcd"))
        for (none in listOf("", "  ", "2024", "3D Printing", "&", "\u093f")) assertNull(none, TodoTags.named(none))
    }

    /** Letters with marks of their own, such as Hindi's vowel signs, wherever a tag is typed, kept, read or matched. */
    @Test
    fun lettersWithMarks() {
        val hindi = "\u0939\u093f\u0928\u094d\u0926\u0940"
        assertEquals(hindi, TodoTags.of("#$hindi"))
        assertEquals(TodoTags.Split("Read", listOf(hindi)), TodoTags.split("Read #$hindi"))
        assertEquals(listOf(hindi, "work"), TodoTags.read(TodoTags.write(listOf(hindi, "work"))))
        assertEquals("$hindi-news", TodoTags.named("$hindi News"))
        assertEquals(hindi, TodoTags.field("#$hindi"))
        val typed = "Read #" + hindi.take(2)
        assertEquals(listOf(hindi), TodoTags.suggested(listOf("work", hindi), typed, TodoTags.typing(typed, typed.length)!!))
        // One tag, whichever way its accent is written.
        assertEquals("caf\u00e9", TodoTags.of("Cafe\u0301"))
        assertEquals(TodoTags.of("caf\u00e9"), TodoTags.of("CAF\u00c9"))
        // A small letter for Turkish's capital with a dot.
        assertEquals("istanbul", TodoTags.of("\u0130stanbul"))
        assertEquals("istanbul", TodoTags.field("\u0130stanbul"))
        val turkish = "#\u0130st"
        assertEquals(TodoTags.Typing(0, 4, "ist"), TodoTags.typing(turkish, 4))
        // A mark goes with a letter, and counts as a character.
        assertNull(TodoTags.of("\u093f"))
        assertNull(TodoTags.of("a-\u093f"))
        assertNull(TodoTags.of("\u0939\u093f".repeat(13)))
    }

    /** What the field of a tag keeps of what is typed: what a tag may hold, in lower case. */
    @Test
    fun theFieldKeepsWhatATagHolds() {
        assertEquals("q4-review", TodoTags.field("#Q4-Review!"))
        assertEquals("twowords_x", TodoTags.field("two words_x"))
        assertEquals("a".repeat(TodoTags.MAX_LENGTH), TodoTags.field("a".repeat(40)))
        assertEquals("", TodoTags.field("# "))
    }

    /** The tags of several things, whatever they are on: by the alphabet, and most used first. */
    @Test
    fun theTagsOfSeveralThings() {
        val lists = listOf(listOf("work", "home"), emptyList(), listOf("work"), listOf("art"))
        assertEquals(listOf("art", "home", "work"), TodoTags.inOrder(lists))
        assertEquals(listOf("work", "art", "home"), TodoTags.mostUsed(lists))
    }

    /** While `#` is typed, the tags that start with what follows it; a tap completes the word and puts a space after it. */
    @Test
    fun theSuggestionsWhileTyping() {
        val known = listOf("errands", "work", "home", "health")
        val text = "Buy milk #"
        val typing = TodoTags.typing(text, text.length)!!
        assertEquals(TodoTags.Typing(9, 10, ""), typing)
        assertEquals(known, TodoTags.suggested(known, text, typing))
        val he = "Buy milk #He"
        val heTyping = TodoTags.typing(he, he.length)!!
        assertEquals(listOf("health"), TodoTags.suggested(known, he, heTyping))
        assertEquals("Buy milk #health " to 17, TodoTags.complete(he, heTyping, "health"))
        // In the middle, with a space after: the space is kept, the cursor goes past it.
        val mid = "Buy #er milk"
        val midTyping = TodoTags.typing(mid, 7)!!
        assertEquals("Buy #errands milk" to 13, TodoTags.complete(mid, midTyping, "errands"))
        // A tag typed already is not offered again.
        val again = "Call #work #"
        assertEquals(listOf("errands", "home", "health"), TodoTags.suggested(known, again, TodoTags.typing(again, again.length)!!))
        // Not a tag being typed: no word with `#`, the cursor inside a word, a number.
        assertNull(TodoTags.typing("Buy milk", 8))
        assertNull(TodoTags.typing("Buy #milk", 6))
        assertNull(TodoTags.typing("Room #4", 7))
        assertNull(TodoTags.typing("x", 5))
    }

    /** `todo add Pay rent #home due fri`: the tags come out first, then the day. */
    @Test
    fun tagsAndADueDay() {
        val now = LocalDateTime.of(2026, 12, 14, 9, 0)
        val tagged = TodoTags.split("Pay rent #home due fri")
        assertEquals(listOf("home"), tagged.tags)
        val (text, due) = TodoDue.split(tagged.text, now)
        assertEquals("Pay rent", text)
        assertEquals(LocalDate.of(2026, 12, 18), due?.day)
        val after = TodoTags.split("Pay rent due fri #home")
        assertEquals("Pay rent" to LocalDate.of(2026, 12, 18), TodoDue.split(after.text, now).let { it.first to it.second?.day })
    }
}
