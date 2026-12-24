// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.control

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.control.ControlArgs.Level
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** What `ControlArgs` reads with Lab's Answers ([Lab.Feature.ANSWERS]). ControlArgsTest has what it reads without. */
class ControlArgsAnswersTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    @Test
    fun volume() {
        assertEquals(Level.Percent(40), ControlArgs.volume("40"))
        assertEquals(Level.Percent(40), ControlArgs.volume("40%"))
        assertEquals(Level.Percent(0), ControlArgs.volume("0"))
        assertEquals(Level.Percent(100), ControlArgs.volume("100"))
        assertEquals(Level.Up, ControlArgs.volume("up"))
        assertEquals(Level.Down, ControlArgs.volume("-"))
        assertEquals(Level.Mute, ControlArgs.volume("MUTE"))
        assertEquals(Level.Unmute, ControlArgs.volume("unmute"))
        assertNull(ControlArgs.volume(null))
        assertNull(ControlArgs.volume("101"))
        assertEquals("ten more, not ten", Level.By(10), ControlArgs.volume("+10"))
        assertEquals(Level.By(-5), ControlArgs.volume("-5%"))
        assertEquals(Level.Percent(50), ControlArgs.volume("50 %"))
        assertNull(ControlArgs.volume("+-5"))
        assertNull(ControlArgs.volume("40 now"))
        assertNull(ControlArgs.volume("loud"))
    }

    @Test
    fun changes() {
        assertEquals(9, ControlArgs.changed(7, 10, 15))
        assertEquals("a small change is a step", 6, ControlArgs.changed(7, -1, 15))
        assertEquals(15, ControlArgs.changed(14, 50, 15))
        assertEquals(0, ControlArgs.changed(3, -100, 15))
        assertEquals(7, ControlArgs.changed(7, 0, 15))
    }

    @Test
    fun duration() {
        assertEquals(30_000L, ControlArgs.duration("30s"))
        assertEquals(60_000L, ControlArgs.duration("1m"))
        assertEquals(120_000L, ControlArgs.duration("2min"))
        assertEquals(300_000L, ControlArgs.duration("5 min"))
        assertEquals(600_000L, ControlArgs.duration("10 minutes"))
        assertNull(ControlArgs.duration("5 apples"))
        assertEquals(3_600_000L, ControlArgs.duration("1h"))
        assertEquals(90_000L, ControlArgs.duration("90"))
        assertNull(ControlArgs.duration("0s"))
        assertNull(ControlArgs.duration("soon"))
        assertNull(ControlArgs.duration(null))
    }
}
