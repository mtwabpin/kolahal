// REVIEWED: no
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

    /**
     * The labels of buttons, as the rich answers [add]ed so far, in their order, left them. An answer is read when a label
     * is asked for after it, and once however many are asked for. [messages] reads one ([Prompts.messages]).
     */
    class Labels(private val messages: (String) -> List<String> = { Prompts.messages(it) }) {
        private val unread = ArrayList<String>()

        /** Each surface's components, by id, in their latest state. */
        private val surfaces = HashMap<String, HashMap<String, JSONObject>>()

        fun add(answer: String) {
            unread += answer
        }

        /**
         * The label of button [componentId] on surface [surfaceId]: the words of its child Text, or of the first Text
         * inside its child, without Markdown's marks. Null when there is no such button, or its label has no words of its own.
         */
        fun of(surfaceId: String, componentId: String): String? {
            unread.forEach { read(it) }
            unread.clear()
            val components = surfaces[surfaceId] ?: return null
            val button = components[componentId] ?: return null
            val words = firstText(components, button.optString("child"), depth = 0) ?: return null
            return MARKS.replace(words, "").trim().ifEmpty { null }
        }

        private fun read(answer: String) {
            for (m in runCatching { messages(answer) }.getOrNull() ?: return) {
                val update = runCatching { JSONObject(m) }.getOrNull()?.optJSONObject("updateComponents") ?: continue
                val list = update.optJSONArray("components") ?: continue
                val components = surfaces.getOrPut(update.optString("surfaceId")) { HashMap() }
                for (i in 0 until list.length()) list.optJSONObject(i)?.let { c -> components[c.optString("id")] = c }
            }
        }
    }

    /** Markdown's marks for bold, italics and code. */
    private val MARKS = Regex("[*`]|__")

    /** The words of component [id], when it is a Text, or of the first Text inside it; a few levels down at most. */
    private fun firstText(components: Map<String, JSONObject>, id: String, depth: Int): String? {
        val c = components[id] ?: return null
        if (c.optString("component") == "Text") return (c.opt("text") as? String)?.takeIf { it.isNotBlank() }
        if (depth >= 3) return null
        val inside = listOfNotNull(c.optString("child").takeIf { it.isNotEmpty() }) +
            (c.optJSONArray("children")?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? String } } ?: emptyList())
        return inside.firstNotNullOfOrNull { firstText(components, it, depth + 1) }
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
