// LAST_UPDATED: [2026-12-23 Wed 18:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** What a list says when its search or its filters keep nothing ([noMatchText]). */
class NoMatchTextTest {
    @Test
    fun theSearchIsQuotedAsTypedWithoutTheSpacesAroundIt() {
        assertEquals("No setting matches “zzqx”", noMatchText("setting", "zzqx"))
        assertEquals("No app matches “Hacker  News”", noMatchText("app", "  Hacker  News "))
    }

    @Test
    fun theFiltersAreNamedAloneAndAfterTheSearch() {
        assertEquals("No plugin matches the filters", noMatchText("plugin", " ", filtered = true))
        assertEquals("No shader matches “pond” and the filters", noMatchText("shader", "pond", filtered = true))
    }
}
