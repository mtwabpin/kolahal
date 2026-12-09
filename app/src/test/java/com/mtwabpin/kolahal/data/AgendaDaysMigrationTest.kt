// LAST_UPDATED: [2026-12-09 Wed 17:38]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** `widgets.agenda-days auto` is gone: stored or imported (both go through [Keys.migrate]), it becomes 14. */
class AgendaDaysMigrationTest {
    private val key = Keys.AGENDA_WIDGET_DAYS.key

    @Test
    fun aStoredAutoBecomes14AndOtherDaysStay() {
        assertEquals(mapOf(key to "14"), Keys.migrate(mapOf(key to "auto")))
        assertEquals(mapOf(key to "14"), Keys.migrate(mapOf(key to "AUTO")))
        assertEquals(mapOf(key to "3"), Keys.migrate(mapOf(key to "3")))
    }

    @Test
    fun theChoicesAre1To14With14ByDefault() {
        assertEquals(listOf("1", "3", "7", "14"), Keys.AGENDA_WIDGET_DAYS.choices)
        assertEquals("14", Keys.AGENDA_WIDGET_DAYS.default)
    }
}
