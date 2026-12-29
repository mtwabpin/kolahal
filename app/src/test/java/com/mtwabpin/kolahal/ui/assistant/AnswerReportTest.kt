// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import com.mtwabpin.kolahal.assistant.Anthropic
import com.mtwabpin.kolahal.assistant.Google
import com.mtwabpin.kolahal.assistant.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A report: what is kept on the phone, and the email the user may send too, which holds what the dialog says and nothing more. */
class AnswerReportTest {
    @Test
    fun aPlainAnswersReport() {
        assertEquals(
            """
            Reason: Offensive or harmful
            Note: It insults the reader
            Service: Claude
            Model: Sonnet (claude-sonnet-5-5)

            Question:
            Tell me a joke

            Answer:
            Here is **one**

            --
            Kolahal 1.0 (1)
            """.trimIndent(),
            AnswerReport.body(
                AnswerReport.REASONS[0], "  It insults the reader ", Anthropic, "claude-sonnet-5-5",
                "Tell me a joke", Kind.PLAIN, "Here is **one**", "Kolahal 1.0 (1)",
            ),
        )
    }

    /** A rich answer goes as its words, then as it came, cut when long; no note, no line for one. A model typed by name shows as typed. */
    @Test
    fun aRichAnswersReport() {
        val answer = """[{"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[""" +
            """{"id":"root","component":"Text","text":"Hello"}]}}]""" + " ".repeat(AnswerReport.RAW_MAX)
        val body = AnswerReport.body("Other", "", Google, "gemini-9", "You tapped more", Kind.RICH, answer, "Kolahal 1.0 (1)")
        assertFalse("Note:" in body)
        assertTrue(body, "Model: gemini-9\n" in body)
        assertTrue(body, "Question:\nYou tapped more\n\nAnswer:\nHello\n\nThe answer as it came:\n[{" in body)
        assertTrue(body, "(cut at ${AnswerReport.RAW_MAX} characters)" in body)
        assertTrue(body.endsWith("--\nKolahal 1.0 (1)"))
    }

    /** A long text pasted as the question is cut: Android refuses a draft of several hundred KB. */
    @Test
    fun aLongQuestionIsCut() {
        val body = AnswerReport.body("Other", "", Google, "gemini-9", "q".repeat(500_000), Kind.PLAIN, "Yes", "Kolahal 1.0 (1)")
        assertTrue("${body.length} characters", body.length < AnswerReport.QUESTION_MAX + 500)
        assertTrue("q\n(cut at ${AnswerReport.QUESTION_MAX} characters)\n\nAnswer:\nYes" in body)
    }

    /** The dialog's line names everything the email holds. */
    @Test
    fun theDialogSaysWhatIsSent() {
        assertEquals(
            "The question, this answer, the service and model, and the app version. Your API key and other conversations are never included.",
            AnswerReport.SENT,
        )
        assertEquals(listOf("Offensive or harmful", "Wrong or misleading", "Other"), AnswerReport.REASONS)
    }

    /**
     * Report is done in the app, and the dialog says so: nothing leaves the phone unless the email's switch is
     * turned on. What is kept is the reason, and the note after it when there is one.
     */
    @Test
    fun reportIsKeptInTheApp() {
        assertEquals("Marks the answer Reported in this conversation. Nothing leaves your phone unless you email it.", AnswerReport.KEPT)
        assertEquals("Email it to the developer too", AnswerReport.EMAIL)
        assertEquals("Offensive or harmful", AnswerReport.kept("Offensive or harmful", "  "))
        assertEquals("Other: It insults the reader", AnswerReport.kept("Other", " It insults the reader "))
    }
}
