// LAST_UPDATED: [2026-12-25 Fri 00:32]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** An answer's Markdown as the page shows it: the words, without the marks. */
class AnswerTextTest {
    private fun shown(text: String) = answerText(text, block = true, code = Color.Red)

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
