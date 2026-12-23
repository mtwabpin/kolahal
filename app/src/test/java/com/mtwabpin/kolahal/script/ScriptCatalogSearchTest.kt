// LAST_UPDATED: [2026-12-23 Wed 22:13]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** What the search field of Get more finds ([ScriptSources.found]). */
class ScriptCatalogSearchTest {
    private fun shared(
        name: String,
        title: String,
        desc: String,
        author: String,
        vararg tags: String
    ) = ScriptCatalog.Entry(
        name,
        ScriptLang.LUA,
        "scripts/$name/$name.lua",
        title,
        desc,
        author,
        version = "1.0",
        tags = tags.toList(),
        uses = emptyList(),
        on = emptyList(),
        command = false,
        every = null,
        at = emptyList(),
        requires = null,
        sha256 = "0".repeat(64),
    )

    private val tide =
        shared("gstide", "Tide times", "The next high and low tide", "ann", "sea", "weather")
    private val joke = shared("gsjoke", "Joke of the day", "A joke each morning", "bo", "fun")
    private val list = listOf(tide, joke)

    private fun found(query: String) = ScriptSources.found(list, query).map { it.name }

    @Test
    fun aBlankSearchFindsEveryScript() {
        assertEquals(list, ScriptSources.found(list, ""))
        assertEquals(list, ScriptSources.found(list, "  "))
    }

    @Test
    fun aScriptIsFoundByItsNameTitleDescriptionAuthorOrTag() {
        assertEquals(listOf("gstide"), found("gstide"))
        assertEquals(listOf("gsjoke"), found("Joke"))
        assertEquals(listOf("gsjoke"), found("morning"))
        assertEquals(listOf("gstide"), found("ann"))
        assertEquals(listOf("gstide"), found("sea"))
        assertEquals(listOf("gstide", "gsjoke"), found("gs"))
    }

    /** Each word can be in another part, in any case; two words that each find another script find none. */
    @Test
    fun everyWordMustBeFound() {
        assertEquals(listOf("gsjoke"), found("BO  fun"))
        assertEquals(listOf("gstide"), found("gstide weather"))
        assertEquals(emptyList<String>(), found("sea fun"))
        assertEquals(emptyList<String>(), found("zzqx"))
    }

    /** `rain` finds a shader called Rain before one that tells of rain, and both before a gear train. */
    @Test
    fun theBestFitComesFirst() {
        val train = shared("clockwork", "Clockwork", "A gear train", "ann", "watch")
        val pond = shared("pond", "Pond", "Rings of rain on still water", "ann")
        val glass = shared("glass", "Night glass", "Drops on a pane", "ann", "rain")
        val rain = shared("rain", "Rain", "Drops behind the text", "ann")
        val all = listOf(train, pond, glass, rain)
        fun names(query: String) = ScriptSources.found(all, query).map { it.name }
        assertEquals(listOf("rain", "pond", "glass", "clockwork"), names("rain"))
        assertEquals(listOf("rain", "pond", "glass", "clockwork"), names("RAIN"))
        // Each word counts: in both, one is only in the description or a tag, so they stay in their order.
        assertEquals(listOf("glass", "rain"), names("drops rain"))
        assertEquals(all.map { it.name }, names(" "))
    }

    /** The scripts found are the list's own entries, in its order where they fit equally well. */
    @Test
    fun theListKeepsItsEntriesAndItsOrder() {
        assertSame(joke, ScriptSources.found(list, "fun").single())
        assertEquals(listOf("gstide", "gsjoke"), found("i"))
    }
}
