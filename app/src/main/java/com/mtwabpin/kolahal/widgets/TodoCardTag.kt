// LAST_UPDATED: [2026-12-17 Thu 10:44]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.productivity.TodoTags

/**
 * Tag: the Todos card's choice, on its settings page, of the tag whose todos it shows
 * ([PlacedWidget.tag]): All (null, the default), or one tag ([TodoTags]). Its title then says it:
 * "Todos · work". It is kept with the card, in its stored line and in a backup's entry, so each
 * Todos card has its own; only when one is chosen.
 * - A tag no todo has any more stays chosen: the card shows none until a todo has it again.
 */
object TodoCardTag {
    /** Its key in a backup's entry, there only when a tag is chosen. */
    const val BACKUP = "tag"

    /** Whether the settings page offers the choice: for the built-in Todos card ([builtin]) only. */
    fun offered(builtin: String?): Boolean = builtin == WidgetSource.TODOS

    /** The tag a stored line's field or a backup's entry holds ([write]): null for none, or for a word that is no tag. */
    fun read(raw: Any?): String? = raw?.toString()?.takeIf { it.isNotBlank() }?.let(TodoTags::of)

    /** The stored line's field for [tag]: empty for none. */
    fun write(tag: String?): String = tag?.let(TodoTags::of).orEmpty()

    /** The card's title with [tag]: "Todos · work"; "Todos" for all of them. */
    fun title(tag: String?): String {
        val title = WidgetSource.builtinTitle(WidgetSource.TODOS).orEmpty()
        return if (tag == null) title else "$title · $tag"
    }
}
