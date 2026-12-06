// LAST_UPDATED: [2026-12-03 Thu 23:57]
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

    /** A tap is called by its button's label, without Markdown's marks, as the latest answer left it. */
    @Test
    fun aButtonsLabel() {
        assertEquals("Show more", AnswerTexts.label(listOf(answer), "s1", "go"))
        // Relabelled by a later answer; an icon and words inside a row.
        val relabel = """[{"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
{"id":"go","component":"Button","child":"go_r","action":{"event":{"name":"more"}}},
{"id":"go_r","component":"Row","children":["go_i","go_w"]},
{"id":"go_i","component":"Icon","name":"add"},
{"id":"go_w","component":"Text","text":"Show three more"}
]}}]"""
        assertEquals("Show three more", AnswerTexts.label(listOf(answer, relabel), "s1", "go"))
    }

    /** No label to read: another surface, no such button, or a label bound to the data model. */
    @Test
    fun noLabelWithoutWords() {
        assertEquals(null, AnswerTexts.label(listOf(answer), "s2", "go"))
        assertEquals(null, AnswerTexts.label(listOf(answer), "s1", "stop"))
        val bound = """[{"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
{"id":"go","component":"Button","child":"go_t","action":{"event":{"name":"more"}}},
{"id":"go_t","component":"Text","text":{"path":"/label"}}
]}}]"""
        assertEquals(null, AnswerTexts.label(listOf(bound), "s1", "go"))
        assertEquals(null, AnswerTexts.label(listOf("[not json"), "s1", "go"))
    }

    @Test
    fun nothingToCopyFromAnswersWithoutTexts() {
        assertEquals("", AnswerTexts.of("Sorry, I can only answer in words."))
        assertEquals("", AnswerTexts.of("""[{"version":"v0.9","deleteSurface":{"surfaceId":"s1"}}]"""))
        assertEquals("", AnswerTexts.of("[not json"))
    }
}
