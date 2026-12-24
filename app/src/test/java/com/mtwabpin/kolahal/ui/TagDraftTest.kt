// LAST_UPDATED: [2026-12-24 Thu 13:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.productivity.TodoTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A tag typed and not entered ([TagDraft]): added when its page or sheet closes, once, and only when it is one. */
class TagDraftTest {
    @Test
    fun aTypedTagIsTakenOnce() {
        val draft = TagDraft(open = true, typed = "work")
        assertEquals("work", draft.take(listOf("home")))
        assertEquals("", draft.typed)
        assertNull(draft.take(listOf("home")))
    }

    @Test
    fun whatCantBeAddedIsnt() {
        assertNull(TagDraft(true, "").take(emptyList()))
        assertNull("no tag", TagDraft(true, "4th").take(emptyList()))
        assertNull("it has it", TagDraft(true, "work").take(listOf("work")))
        assertNull("no room", TagDraft(true, "work").take((1..TodoTags.MAX).map { "t$it" }))
        assertNull("Add tag was tapped again: the field was put away", TagDraft(false, "work").take(emptyList()))
    }
}
