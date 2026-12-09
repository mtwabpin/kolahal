// LAST_UPDATED: [2026-12-10 Thu 01:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.Haptic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lab's haptics test ([HapticsLab]): its rows, what the phone says, and the report. */
class HapticsLabTest {
    @Test
    fun theRowsAreTheKindsKolahalUsesThenTheOthers() {
        assertEquals(
            listOf(
                "LONG_PRESS", "DRAG_START", "GESTURE_END", "GESTURE_THRESHOLD_ACTIVATE", "GESTURE_THRESHOLD_DEACTIVATE",
                "CONFIRM", "SEGMENT_TICK", "SEGMENT_FREQUENT_TICK", "KEYBOARD_TAP / KEYBOARD_PRESS",
            ),
            HapticsLab.USED.map { it.name },
        )
        // The kinds Kolahal's moments play, each once, in their order.
        assertEquals(Haptic.entries.map { it.kind }, HapticsLab.USED.map { it.constant })
        assertTrue(HapticsLab.USED.all { !it.use.isNullOrBlank() })
        assertTrue(HapticsLab.OTHERS.all { it.use == null })
        // Each row once, each value once (KEYBOARD_PRESS shares KEYBOARD_TAP's row).
        assertEquals(HapticsLab.ALL.size, HapticsLab.ALL.map { it.name }.toSet().size)
        assertEquals(HapticsLab.ALL.size, HapticsLab.ALL.map { it.constant }.toSet().size)
        assertEquals(19, HapticsLab.ALL.size)
    }

    @Test
    fun eachKindHasItsValueAndAndroid() {
        val byName = HapticsLab.ALL.associateBy { it.name }
        assertEquals(0, byName.getValue("LONG_PRESS").constant)
        assertEquals(26, byName.getValue("SEGMENT_TICK").constant)
        assertEquals(34, byName.getValue("SEGMENT_TICK").since)
        assertEquals(3, byName.getValue("KEYBOARD_TAP / KEYBOARD_PRESS").constant)
        assertEquals(-1, byName.getValue("NO_HAPTICS").constant)
        assertEquals("Since Android 14 (API 34)", HapticsLab.since(byName.getValue("SEGMENT_TICK"), 34))
        assertEquals(
            "Since Android 14 (API 34), not on this phone (API 33)",
            HapticsLab.since(byName.getValue("SEGMENT_TICK"), 33),
        )
        assertTrue(HapticsLab.exists(byName.getValue("CONFIRM"), 30))
        assertFalse(HapticsLab.exists(byName.getValue("CONFIRM"), 29))
        assertEquals("API 99", HapticsLab.android(99))
    }

    @Test
    fun aRowSaysWhatItsCallReturned() {
        assertNull(HapticsLab.result(null))
        assertEquals("performHapticFeedback returned false", HapticsLab.result(false))
    }

    @Test
    fun effectsAndPrimitivesAreAskedOnlyWhereAndroidHasThem() {
        // Android 10: neither query exists, and nothing is asked.
        val effects = HapticsLab.effects(29) { error("asked") }
        assertEquals(listOf("needs Android 11 (API 30)"), effects.answers.map { it.value }.distinct())
        val none = HapticsLab.primitives(29) { error("asked") }
        assertTrue(none.answers.all { it.value.startsWith("needs Android") })

        // Android 11: the effects, and the primitives it has.
        val asked = ArrayList<List<Int>>()
        val effects11 = HapticsLab.effects(30) { ids -> asked += ids.toList(); intArrayOf(1, 2, 0, 1) }
        assertEquals(listOf("yes", "no", "unknown", "yes"), effects11.answers.map { it.value })
        val primitives11 = HapticsLab.primitives(30) { ids -> asked += ids.toList(); BooleanArray(ids.size) { true } }
        assertEquals(
            listOf("yes", "needs Android 12 (API 31)", "yes", "needs Android 12 (API 31)", "needs Android 12 (API 31)", "yes", "yes", "yes"),
            primitives11.answers.map { it.value },
        )
        assertEquals(5, asked[1].size)

        // A short answer is unknown, not a crash.
        assertEquals("unknown", HapticsLab.effects(34) { IntArray(0) }.answers.first().value)
        assertEquals("unknown", HapticsLab.primitives(34) { BooleanArray(0) }.answers.first().value)
    }

    @Test
    fun theVibratorSectionReadsTheSetting() {
        assertEquals(listOf("yes", "no", "on"), HapticsLab.vibrator(true, false, 1).answers.map { it.value })
        assertEquals("off", HapticsLab.vibrator(true, true, 0).answers.last().value)
        assertEquals("can't be read", HapticsLab.vibrator(true, true, null).answers.last().value)
    }

    @Test
    fun theReportHasThePhoneTheAnswersAndEveryRow() {
        val report = HapticsLab.report(
            "samsung SM-M346B",
            "14",
            34,
            "Kolahal 1.0 (1)",
            listOf(HapticsLab.vibrator(true, true, 1)),
            mapOf("LONG_PRESS" to true, "SEGMENT_TICK" to true),
            mapOf("LONG_PRESS" to HapticsLab.Mark.FELT, "SEGMENT_TICK" to HapticsLab.Mark.NOTHING),
        )
        val lines = report.lines()
        assertEquals("Haptics test", lines[0])
        assertEquals("Phone: samsung SM-M346B, Android 14 (API 34)", lines[1])
        assertEquals("Kolahal 1.0 (1)", lines[2])
        assertTrue("  hasVibrator: yes" in lines)
        assertTrue("  LONG_PRESS (0, API 3): returned true, Felt" in lines)
        assertTrue("  SEGMENT_TICK (26, API 34): returned true, Nothing" in lines)
        assertTrue("  CLOCK_TICK (4, API 21): not tried, not marked" in lines)
        assertTrue(lines.indexOf("Used by Kolahal") < lines.indexOf("Other kinds"))
        // Every row is there, once.
        for (k in HapticsLab.ALL) assertEquals(k.name, 1, lines.count { it.startsWith("  ${k.name} (") })
        // On an older phone a newer kind says so.
        val old = HapticsLab.report("x", "13", 33, "k", emptyList(), emptyMap(), emptyMap())
        assertTrue("  SEGMENT_TICK (26, API 34, not on this phone): not tried, not marked" in old.lines())
    }
}
