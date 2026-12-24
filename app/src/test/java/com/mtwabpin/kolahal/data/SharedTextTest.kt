// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The name a long text has as a file, and that no share of a text goes past the helper ([SharedText]). */
class SharedTextTest {
    @Test
    fun aFileIsNamedAfterTheFirstLine() {
        assertEquals("Trip plan.txt", SharedText.fileName("Trip plan\nPack the tent"))
        assertEquals("Trip plan.txt", SharedText.fileName("\n\n  Trip plan  \nPack"))
        // What a file's name can't hold on a phone or a computer.
        assertEquals("notes 24 12 a b.txt", SharedText.fileName("notes: 24/12 \"a|b\"?"))
        assertEquals("tmp.txt", SharedText.fileName("../tmp"))
        // Nothing left for a name.
        assertEquals("Kolahal.txt", SharedText.fileName(""))
        assertEquals("Kolahal.txt", SharedText.fileName("???"))
    }

    @Test
    fun aLongNameIsCutBetweenCharacters() {
        assertEquals("x".repeat(60) + ".txt", SharedText.fileName("x".repeat(200)))
        assertEquals("x".repeat(59) + ".txt", SharedText.fileName("x".repeat(59) + "😀 more"))
    }

    /**
     * Every text of any length is shared through [SharedText]: a share of its own fails without a word once it is too
     * long for Android. The ones named here send a line or a link, or a mail draft.
     */
    @Test
    fun nothingElseSharesATextOfAnyLength() {
        val short = setOf("FeedItemSheet.kt", "About.kt", "LogLineActions.kt", "SharedText.kt")
        val own = sourceFile("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .filter { f -> f.readText().let { "Intent.ACTION_SEND)" in it && "putExtra(Intent.EXTRA_TEXT" in it } }
            .map { it.name }.toSet()
        assertTrue("shares a text by itself: ${own - short}", (own - short).isEmpty())
    }
}
