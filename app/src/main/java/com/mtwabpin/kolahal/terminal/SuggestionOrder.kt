// LAST_UPDATED: [2026-12-24 Thu 12:50]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

/**
 * The order of the suggestions for a first word and for a line that is no command's ([Completer]). What Lab's features add
 * (the apps' shortcuts, what is saved, what a line can be saved as) comes in as empty lists while they are off, and then
 * the order is the one without them. The row that Enter acts on, when there is one, is always the first. Pure.
 *
 * The prompt shows the first `suggestions.max` of these rows, so what is added last is the first to go.
 */
internal object SuggestionOrder {
    /** The most commands among an app's rows for the start of a word. */
    private const val COMMANDS = 3

    /**
     * One word. [whole] is the row of a command typed in full, with its [options]; [commands] start with the word, [apps] match
     * it, and [about] are commands and settings whose description does. With [launches], Enter opens the first app, which
     * then leads. Below the apps are their [shortcuts] and what is saved with the word ([found]). When nothing but [found]
     * is there, [save] has the rows that save the word.
     */
    fun word(
        whole: List<Suggestion>,
        options: List<Suggestion>,
        commands: List<Suggestion>,
        apps: List<Suggestion>,
        launches: Boolean,
        shortcuts: List<Suggestion>,
        found: List<Suggestion>,
        about: List<Suggestion>,
        save: () -> List<Suggestion.Completion>,
    ): List<Suggestion> {
        val some = commands.take(COMMANDS)
        val top = if (launches) apps.take(1) + some + apps.drop(1) else whole + options + some + apps
        val rows = (top + shortcuts + found + about).distinctBy { it.key }
        return if (rows.size == found.size) withSave(save(), found) else rows
    }

    /** Several words that are no command's: the [apps] they name, their [shortcuts], what is saved ([found]) or can be ([save]), then [earlier] lines. */
    fun words(
        apps: List<Suggestion>,
        shortcuts: List<Suggestion>,
        found: List<Suggestion>,
        earlier: List<Suggestion>,
        save: () -> List<Suggestion.Completion>,
    ): List<Suggestion> {
        val shown = if (apps.isEmpty() && shortcuts.isEmpty()) withSave(save(), found) else apps + shortcuts + found
        return (shown + earlier).distinctBy { it.key }
    }

    /** The rows that [save] a line and those [found]. The one that Enter runs stays first; else what is saved already comes before saving more. */
    private fun withSave(save: List<Suggestion.Completion>, found: List<Suggestion>): List<Suggestion> =
        if (save.firstOrNull()?.enter == true) save + found else found + save
}
