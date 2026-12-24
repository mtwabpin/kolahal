// LAST_UPDATED: [2026-12-25 Fri 00:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

/** An answer's Markdown as the page shows it: the words, without the marks. */
class AnswerTextTest {
    private fun shown(text: String) = answerText(text, block = true, code = Color.Red)

    /** A heading is a bold line, also when its words, or some of them, are bold already. */
    @Test
    fun aHeadingWithBoldWords() {
        for ((line, words) in listOf("### **Step 1**" to "Step 1", "## The **main** part" to "The main part", "# `a ** b`" to "a ** b", "## In *short*" to "In short")) {
            val text = shown(line)
            assertEquals(words, text.text)
            assertEquals(line, listOf(FontWeight.SemiBold), text.spanStyles.map { it.item.fontWeight }.distinct())
        }
    }

    /** Code between two or three marks a side is code, as between one. */
    @Test
    fun codeBetweenMoreMarks() {
        val text = shown("Run ```npm install``` or ``npm i``, then `npm test`.")
        assertEquals("Run npm install or npm i, then npm test.", text.text)
        assertEquals(
            listOf("npm install", "npm i", "npm test"),
            text.spanStyles.filter { it.item.color == Color.Red }.map { text.text.substring(it.start, it.end) },
        )
    }
}
