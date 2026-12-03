/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.assistant

import org.json.JSONObject

/** The words of a rich answer, read from its A2UI messages as they came: nothing is drawn here. */
object AnswerTexts {
    /**
     * The text of [answer]'s Text components, in the order the answer lists them, one to a line: what
     * Copy gives for a rich answer. A Text bound to the data model (a path, not words) is left out.
     * Empty when the answer has no messages, or no Text with words.
     */
    fun of(answer: String): String {
        val messages = runCatching { Prompts.messages(answer) }.getOrNull() ?: return ""
        return messages.flatMap { m -> texts(m) }.joinToString("\n")
    }

    /** The words of the Text components in one message, in its order. */
    private fun texts(message: String): List<String> {
        val o = runCatching { JSONObject(message) }.getOrNull() ?: return emptyList()
        val list = o.optJSONObject("updateComponents")?.optJSONArray("components") ?: return emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { it.optString("component") == "Text" }
            .mapNotNull { (it.opt("text") as? String)?.takeIf { t -> t.isNotBlank() } }
    }
}
