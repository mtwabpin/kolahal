// REVIEWED: no
package com.mtwabpin.kolahal.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

/** What Copy gives for a rich answer: the words of its Text components, in the answer's order, one to a line. */
class AnswerTextsTest {
    private val answer = """
[
{"version":"v0.9","createSurface":{"surfaceId":"s1","catalogId":"c","sendDataModel":true}},
{"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
{"id":"root","component":"Column","children":["title","card","name"]},
{"id":"title","component":"Text","text":"Train or car","variant":"h2"},
{"id":"card","component":"Card","child":"price"},
{"id":"price","component":"Text","text":"€38"},
{"id":"name","component":"Text","text":{"path":"/name"}},
{"id":"blank","component":"Text","text":" "},
{"id":"go","component":"Button","child":"go_t","action":{"event":{"name":"more"}}},
{"id":"go_t","component":"Text","text":"Show **more**"}
]}},
{"version":"v0.9","updateDataModel":{"surfaceId":"s1","path":"/name","value":"Ada"}}
]"""

    @Test
    fun theWordsOfItsTexts() {
        // A Text bound to the data model has no words of its own; Markdown stays as it came.
        assertEquals("Train or car\n€38\nShow **more**", AnswerTexts.of(answer))
    }

    @Test
    fun anAnswerInACodeFenceOrWordsAroundIt() {
        assertEquals("Train or car\n€38\nShow **more**", AnswerTexts.of("Here it is:\n```json\n$answer\n```"))
    }

    /** The label of button [componentId] on [surfaceId] after [answers]. */
    private fun label(answers: List<String>, surfaceId: String, componentId: String): String? {
        val labels = AnswerTexts.Labels()
        answers.forEach { labels.add(it) }
        return labels.of(surfaceId, componentId)
    }

    /** The button "go" relabelled: an icon and words inside a row. */
    private val relabel = """[{"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
{"id":"go","component":"Button","child":"go_r","action":{"event":{"name":"more"}}},
{"id":"go_r","component":"Row","children":["go_i","go_w"]},
{"id":"go_i","component":"Icon","name":"add"},
{"id":"go_w","component":"Text","text":"Show three more"}
]}}]"""

    /** A tap is called by its button's label, without Markdown's marks, as the latest answer left it. */
    @Test
    fun aButtonsLabel() {
        assertEquals("Show more", label(listOf(answer), "s1", "go"))
        assertEquals("Show three more", label(listOf(answer, relabel), "s1", "go"))
    }

    /** A conversation opened again asks for a label at each tap: each is the one its button had then, and no answer is read twice. */
    @Test
    fun labelsAlongAConversationReadEachAnswerOnce() {
        val read = ArrayList<String>()
        val labels = AnswerTexts.Labels { read += it; Prompts.messages(it) }
        assertEquals(null, labels.of("s1", "go"))
        labels.add(answer)
        assertEquals(emptyList<String>(), read)
        repeat(30) { assertEquals("Show more", labels.of("s1", "go")) }
        labels.add("Sorry, no JSON")
        labels.add(relabel)
        repeat(30) { assertEquals("Show three more", labels.of("s1", "go")) }
        assertEquals(listOf(answer, "Sorry, no JSON", relabel), read)
    }

    /** No label to read: another surface, no such button, or a label bound to the data model. */
    @Test
    fun noLabelWithoutWords() {
        assertEquals(null, label(listOf(answer), "s2", "go"))
        assertEquals(null, label(listOf(answer), "s1", "stop"))
        val bound = """[{"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
{"id":"go","component":"Button","child":"go_t","action":{"event":{"name":"more"}}},
{"id":"go_t","component":"Text","text":{"path":"/label"}}
]}}]"""
        assertEquals(null, label(listOf(bound), "s1", "go"))
        assertEquals(null, label(listOf("[not json"), "s1", "go"))
    }

    @Test
    fun nothingToCopyFromAnswersWithoutTexts() {
        assertEquals("", AnswerTexts.of("Sorry, I can only answer in words."))
        assertEquals("", AnswerTexts.of("""[{"version":"v0.9","deleteSurface":{"surfaceId":"s1"}}]"""))
        assertEquals("", AnswerTexts.of("[not json"))
    }
}
