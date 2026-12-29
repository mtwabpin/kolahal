// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import com.mtwabpin.kolahal.assistant.AnswerTexts
import com.mtwabpin.kolahal.assistant.Kind
import com.mtwabpin.kolahal.assistant.Service
import com.mtwabpin.kolahal.data.takeWhole

/**
 * Reporting an answer: the words of the dialog, and the email the user can choose to send too. Report itself
 * stays in the app: the answer says Reported, and the report is kept with it on the phone ([KEPT]). The email
 * is an extra, off until turned on in the dialog: a draft the user reads and sends from their mail app, as
 * crash reports are sent. Only what the dialog says goes in it.
 */
internal object AnswerReport {
    const val SUBJECT = "Assistant answer report"

    /** The reasons, one tap each: the first is chosen at first. */
    val REASONS = listOf("Offensive or harmful", "Wrong or misleading", "Other")

    /** What Report does without the email. */
    const val KEPT = "Marks the answer Reported in this conversation. Nothing leaves your phone unless you email it."

    /** The switch that sends the report to the developer too. */
    const val EMAIL = "Email it to the developer too"

    /** What the dialog says the email has: everything [body] holds. */
    const val SENT = "The question, this answer, the service and model, and the app version. " +
        "Your API key and other conversations are never included."

    /** What is kept with the answer on the phone: [reason], and the [note] after it when there is one. */
    fun kept(reason: String, note: String): String = if (note.isBlank()) reason else "$reason: ${note.trim()}"

    /** How much of a rich answer's JSON goes in, after its words. */
    const val RAW_MAX = 4000

    /** How much of the question goes in: a pasted text can be longer than Android hands to another app. */
    const val QUESTION_MAX = 20_000

    /**
     * The email's text: [reason], [note] when there is one, the [service] and [model] that answered,
     * the [question] (or tap), cut at [QUESTION_MAX] characters, and the answer, then [version]. A [Kind.RICH] answer goes as its words,
     * then as it came, cut at [RAW_MAX] characters.
     */
    fun body(
        reason: String,
        note: String,
        service: Service,
        model: String,
        question: String,
        kind: Kind,
        answer: String,
        version: String,
    ): String = buildString {
        append("Reason: ").append(reason).append('\n')
        if (note.isNotBlank()) append("Note: ").append(note.trim()).append('\n')
        append("Service: ").append(service.name).append('\n')
        val name = service.modelName(model)
        append("Model: ").append(if (name == model) model else "$name ($model)").append("\n\n")
        append("Question:\n").append(question.takeWhole(QUESTION_MAX))
        if (question.length > QUESTION_MAX) append("\n(cut at $QUESTION_MAX characters)")
        append("\n\n")
        if (kind == Kind.RICH) {
            append("Answer:\n").append(AnswerTexts.of(answer)).append("\n\n")
            append("The answer as it came:\n").append(answer.takeWhole(RAW_MAX))
            if (answer.length > RAW_MAX) append("\n(cut at $RAW_MAX characters)")
            append("\n\n")
        } else {
            append("Answer:\n").append(answer).append("\n\n")
        }
        append("--\n").append(version)
    }
}
