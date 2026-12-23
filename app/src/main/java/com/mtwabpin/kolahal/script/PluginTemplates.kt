// LAST_UPDATED: [2026-12-23 Wed 21:13]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.ScriptLang

/**
 * What a new plugin can start from: the short, commented plugins in assets/templates (`template-*`), each in Lua and in
 * JavaScript. They come with the app, so they work offline and fit its version. New plugin has a chip for each kind, and
 * `plugin new <name> <kind>` takes it as a word.
 *
 * kolahal-scripts has the same files, to read on GitHub. Get plugins leaves them out ([ScriptCatalog.Entry.isTemplate]).
 */
class PluginTemplates(private val context: Context) {
    /** One kind of template: its word, the name on its chip, and what it is, from its file's `@desc`. */
    data class Kind(val id: String, val label: String, val description: String)

    /** Every kind, in the order the chips have. It reads a file for each, so call it off the main thread. */
    fun kinds(): List<Kind> = KINDS.map { (id, label) ->
        Kind(id, label, ScriptMeta.description(read(id, ScriptLang.LUA)).orEmpty())
    }

    /** The code of a new plugin [name] in [lang] from the template [kind], a word of [KINDS]. */
    fun code(kind: String, lang: ScriptLang, name: String): String =
        named(read(kind, lang), fileName(kind, lang), name)

    private fun read(kind: String, lang: ScriptLang): String =
        context.assets.open("$DIR/${fileName(kind, lang)}.${lang.ext}").use { it.readBytes().toString(Charsets.UTF_8) }

    companion object {
        const val DIR = "templates"

        /** What a template's name starts with. */
        const val PREFIX = "template-"

        /** `plugin new <name> --cmd` starts from this one. */
        const val COMMAND = "command"

        /** This one draws a full screen, which only the TTY style has. */
        const val SCREEN = "screen"

        /** Each kind's word and the name on its chip, the most used first. */
        val KINDS: Map<String, String> = linkedMapOf(
            COMMAND to "Command",
            "fetch" to "Fetch",
            "widget" to "Widget",
            "widget-list" to "Checklist widget",
            "widget-form" to "Widget with forms",
            "page" to "Page",
            "timer" to "Timer",
            "event" to "Event",
            "api-key" to "API key",
            "logs" to "Log lines",
            SCREEN to "Screen",
        )

        /** The name of the file of [kind] in [lang]: `template-widget`, `template-widget-js`. Fetch in JavaScript is `template-js`. */
        internal fun fileName(kind: String, lang: ScriptLang): String = when {
            lang == ScriptLang.LUA -> PREFIX + kind
            kind == "fetch" -> PREFIX + "js"
            else -> "$PREFIX$kind-js"
        }

        private val HEADER = Regex("^(--|//) @(title|author|version|tags)\\b.*")

        /**
         * The [code] of the template called [template], as the plugin [name] of your own:
         * - where it names itself (`gui template-page`), it has the new name;
         * - its title is the name, its version 1.0, and Kolahal is no longer its author.
         */
        internal fun named(code: String, template: String, name: String): String {
            val itself = Regex("(?<![a-z0-9_-])${Regex.escape(template)}(?![a-z0-9_-])")
            return code.lines().mapNotNull { line ->
                val header = HEADER.matchEntire(line) ?: return@mapNotNull itself.replace(line, name)
                val (comment, what) = header.destructured
                when (what) {
                    "title" -> "$comment @title ${titleOf(name)}"
                    "version" -> "$comment @version 1.0"
                    else -> null
                }
            }.joinToString("\n")
        }

        /** The title of a plugin called [name]: `mood-log` is "Mood log". */
        private fun titleOf(name: String): String =
            name.replace('-', ' ').replace('_', ' ').trim().replaceFirstChar { it.uppercase() }.ifEmpty { name }
    }
}
