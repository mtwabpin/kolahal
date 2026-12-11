// LAST_UPDATED: [2026-12-11 Fri 19:11]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * A plugin's widget and its page, each with a switch of its own: on the plugin's sheet, and
 * `plugin widget|page <name> on|off`. Both are on unless you switch them off.
 * - Widget off: Add widget doesn't offer the plugin's widget, and one already placed stays on the
 *   page and says it is off, as for a plugin that is off.
 * - Page off: `gui <name>` doesn't offer or open it, and `page.show` returns false, so the plugin
 *   writes to the log as it would without pages. A widget's tap with `page = "plugin"` only runs it.
 *
 * They are kept with the plugin's access ([com.mtwabpin.kolahal.data.Script.access]) under [WIDGET]
 * and [PAGE], and only while off. So they stay through an update of its code (what you switched off
 * stays off), a rename, and an undo. They are no access: no `@uses` line has their names, and the
 * access switches and lists leave them out. A backup and the folder carry them as `widget` and `page`.
 */
object PluginParts {
    const val WIDGET = "show:widget"
    const val PAGE = "show:page"

    /** Both keys. */
    val KEYS = setOf(WIDGET, PAGE)

    /** Whether the plugin's widget is on, from its [access]. */
    fun widgetOn(access: Map<String, Boolean>): Boolean = access[WIDGET] != false

    /** Whether the plugin's page is on, from its [access]. */
    fun pageOn(access: Map<String, Boolean>): Boolean = access[PAGE] != false

    /** [access] with [key] switched [on]: on leaves no entry, as for a plugin that never had it off. */
    fun set(access: Map<String, Boolean>, key: String, on: Boolean): Map<String, Boolean> =
        if (on) access - key else access + (key to false)

    /** The key of a `plugin <word>` subcommand: `widget` or `page`. Null for another word. */
    fun key(word: String): String? = when (word) {
        "widget" -> WIDGET
        "page" -> PAGE
        else -> null
    }

    /** Whether the plugin with [code] has a widget: a `@widget` line. Its sheet then has the Widget switch. */
    fun hasWidget(code: String): Boolean = ScriptMeta.parse(code).widget != null

    /** Whether the plugin with [code] has a page: a `@page` line, or a call of `page.show`. Its sheet then has the Page switch. */
    fun hasPage(code: String): Boolean = ScriptMeta.parse(code).hasPage

    /** The line under the Widget switch. */
    const val WIDGET_HELP = "When off, Add widget doesn't offer it, and a placed one says it's off"

    /** The line under the Page switch of the plugin [name]. */
    fun pageHelp(name: String): String = "When off, gui $name doesn't open it, and it writes to the log"
}
