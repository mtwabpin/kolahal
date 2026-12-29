// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.productivity.NoteLinks.Link
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The links in a note: which words are one, the one under the cursor, and how a button shows it. */
class NoteLinksTest {
    @Test
    fun theCursorIsInALinkFromItsStartToJustAfterItsEnd() {
        val text = "see https://example.com/a for it"
        val link = Link(4, 25, "https://example.com/a")
        assertEquals(link, NoteLinks.at(text, 4))
        assertEquals(link, NoteLinks.at(text, 14))
        assertEquals(link, NoteLinks.at(text, 25))
        assertNull(NoteLinks.at(text, 3))
        assertNull(NoteLinks.at(text, 26))
        assertNull(NoteLinks.at(text, 0))
    }

    @Test
    fun punctuationAfterALinkIsNotPartOfIt() {
        assertEquals(listOf("https://example.com"), urls("Go to https://example.com."))
        assertEquals(listOf("https://example.com/x"), urls("(see https://example.com/x), then"))
        assertEquals(listOf("http://a.org/b"), urls("http://a.org/b, http"))
        assertEquals(listOf("https://a.org"), urls("\"https://a.org\"!"))
        // A bracket the link opened is its own.
        assertEquals(
            listOf("https://en.wikipedia.org/wiki/Mercury_(planet)"),
            urls("https://en.wikipedia.org/wiki/Mercury_(planet)."),
        )
        // Before the full stop the cursor is at the link's end; after it, out.
        val text = "Go to https://example.com. Then"
        assertEquals("https://example.com", NoteLinks.at(text, 25)?.url)
        assertNull(NoteLinks.at(text, 26))
    }

    /** Brackets after a link are taken off in one go: the editor looks for links at each key, on the main thread. */
    @Test(timeout = 5_000)
    fun aLinkWithThousandsOfBracketsAfterItIsFoundAtOnce() {
        assertEquals(listOf("http://a.b"), urls("http://a.b" + ")".repeat(149_900)))
        assertEquals(listOf("http://a.b/(c)"), urls("http://a.b/(c)" + ").".repeat(70_000)))
        assertEquals(listOf("http://a.b/((c))"), urls("http://a.b/((c)))"))
    }

    @Test
    fun twoLinksInOneLineAreTwo() {
        val text = "https://one.org and https://two.org/x"
        assertEquals(listOf(Link(0, 15, "https://one.org"), Link(20, 37, "https://two.org/x")), NoteLinks.find(text))
        assertEquals("https://one.org", NoteLinks.at(text, 15)?.url)
        assertNull(NoteLinks.at(text, 17))
        assertEquals("https://two.org/x", NoteLinks.at(text, 20)?.url)
    }

    @Test
    fun aLinkAtTheEndOfTheNoteEndsWithIt() {
        val text = "list\nmore at https://example.com/end"
        val link = NoteLinks.find(text).single()
        assertEquals(text.length, link.end)
        assertEquals(link, NoteLinks.at(text, text.length))
    }

    @Test
    fun wwwOpensOverHttpsAndBareNamesAreNotLinks() {
        assertEquals(listOf("https://www.example.com"), urls("at www.example.com"))
        assertEquals(emptyList<String>(), urls("example.com and https:// and www. and http://localhost"))
        assertEquals(emptyList<String>(), urls(""))
    }

    /** A keyboard's capital at the start of a line: the link is where it is, and opens in lower case. */
    @Test
    fun aSchemeInCapitalsOpensInLowerCase() {
        val text = "Https://example.com/page"
        assertEquals(listOf(Link(0, text.length, "https://example.com/page")), NoteLinks.find(text))
        assertEquals(listOf("https://Example.com"), urls("HTTPS://Example.com"))
        assertEquals(listOf("http://a.org/B"), urls("see Http://a.org/B."))
        assertEquals("example.com/page", NoteLinks.label(NoteLinks.find(text).single().url))
    }

    @Test
    fun aButtonShowsTheAddressShort() {
        assertEquals("example.com", NoteLinks.label("https://www.example.com/"))
        assertEquals("example.com/a?b=c", NoteLinks.label("http://example.com/a?b=c"))
        val long = NoteLinks.label("https://example.com/a-very-long-path/that-goes-on")
        assertEquals(32, long.length)
        assertEquals("example.com/a-very-long-path/th…", long)
    }

    private fun urls(text: String) = NoteLinks.find(text).map { it.url }
}
