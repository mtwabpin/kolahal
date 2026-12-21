// LAST_UPDATED: [2026-12-21 Mon 22:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where Shape's line of a detail and the card's name breaks ([DotJoin]). */
class DotJoinTest {
    private fun texts(lines: List<AnnotatedString>) = lines.map { it.text }

    @Test
    fun bothOnOneLineWhereTheyFit() {
        assertEquals(listOf("Sunny · Tokyo"), texts(DotJoin.lines(AnnotatedString("Sunny"), "Tokyo") { true }))
    }

    /** "7 days · / Steps" was the wrap: now the name has its own line and no line has the dot. */
    @Test
    fun theDetailOverTheNameWhereTheyDont() {
        assertEquals(listOf("7 days", "Steps"), texts(DotJoin.lines(AnnotatedString("7 days"), "Steps") { false }))
    }

    @Test
    fun eitherAloneIsTheLine() {
        assertEquals(listOf("Sunny"), texts(DotJoin.lines(AnnotatedString("Sunny"), null) { false }))
        assertEquals(listOf("Tokyo"), texts(DotJoin.lines(null, "Tokyo") { false }))
        assertEquals(emptyList<String>(), texts(DotJoin.lines(null, null) { true }))
    }

    @Test
    fun itMeasuresTheJoinedLine() {
        var measured: String? = null
        DotJoin.lines(AnnotatedString("to 27 January"), "27 Jan 2027") { measured = it.text; true }
        assertEquals("to 27 January · 27 Jan 2027", measured)
    }
}
