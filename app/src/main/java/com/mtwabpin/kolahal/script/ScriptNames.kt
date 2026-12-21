// LAST_UPDATED: [2026-12-21 Mon 16:11]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config

/** The names a plugin may take, and what typing a name that an app has too does. */
object ScriptNames {
    private val PUNCTUATION = Regex("[^a-z0-9]")

    /**
     * Why [name] is taken, or null: a built-in command has it. An app's name isn't taken: typed alone,
     * such a plugin's name opens the app, and with words it runs the plugin ([opensApp]).
     */
    fun clash(context: Context, name: String): String? =
        if (name in builtIn(context)) "'$name' is a built-in command" else null

    /** The label of the installed app whose name [name] reads as ([appNames]), or null. */
    fun appNamed(context: Context, name: String): String? = appOf(name, appNames(context))

    /**
     * The app a typed plugin [name] opens instead of running, or null: one of [apps] ([appNames]) of
     * that name, when nothing follows the name ([rest] blank). `gemini` alone opens the Gemini app;
     * `gemini what is a lunar eclipse` runs the plugin, as `maps` and `play` do; `plugin run gemini`
     * runs it without words.
     */
    fun opensApp(name: String, rest: String, apps: Map<String, String>): String? =
        if (rest.isBlank()) appOf(name, apps) else null

    /**
     * What a line that installs or makes plugin [name] adds when an app has that name too ([appLabel]):
     * how to open each by typing.
     */
    fun sharedWithApp(name: String, appLabel: String): String =
        "'$name' alone opens the app $appLabel\nWith words, or as 'plugin run $name', it runs the plugin"

    /**
     * The installed apps' names as a plugin's name is matched against them, to each app's label: in
     * lowercase, letters and digits only, so "Google Pay" is `googlepay` (and `google-pay` matches it).
     */
    fun appNames(context: Context): Map<String, String> =
        AppRepository.get(context).apps.value.associate { it.label.lowercase().replace(PUNCTUATION, "") to it.label }

    /** The label of the app in [apps] ([appNames]) that [name] reads as, or null. */
    private fun appOf(name: String, apps: Map<String, String>): String? =
        name.replace(PUNCTUATION, "").takeIf { it.isNotEmpty() }?.let { apps[it] }

    /**
     * The names a new or renamed script can't take now: the built-in commands of the home style
     * ([TtyCommands.reserved]). `clock` is one in the tty style only, and `t` only once it is on.
     */
    fun builtIn(context: Context): Set<String> =
        TtyCommands.reserved(Config.get(context))

    /** The allowed form of a script name. */
    val NAME = Regex("^[a-z0-9_-]{1,40}$")

    /**
     * Why [name] can't be the name of your script, or null: what the New plugin and Rename dialogs,
     * `plugin new`, `plugin mv` and the plugin screens' actions all say. [reserved]: the built-in
     * names ([builtIn]). [taken] tells whether a script already has the name. An app's name is
     * allowed ([opensApp]).
     */
    fun invalid(
        name: String,
        reserved: Set<String>,
        taken: (String) -> Boolean,
    ): String? = when {
        !NAME.matches(name) -> "Invalid plugin name\nUse lowercase letters, digits, - and _, up to 40"
        name in reserved -> "'$name' is a built-in command\nPick another name"
        taken(name) -> alreadyExists(name)
        else -> null
    }

    /** What [invalid] says when one of your scripts has [name] already. */
    fun alreadyExists(name: String): String = "Plugin '$name' already exists"
}
