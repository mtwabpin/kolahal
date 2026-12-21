// LAST_UPDATED: [2026-12-21 Mon 15:45]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config

/** Names that a script from a file or from the shared catalog may not take. */
object ScriptNames {
    private val PUNCTUATION = Regex("[^a-z0-9]")

    /**
     * Why [name] is taken (a built-in command or an app's name), or null.
     * A command script runs before an app with the same name would open. So typing `gpay` could run
     * a script instead of the app.
     */
    fun clash(context: Context, name: String): String? {
        if (name in builtIn(context)) return "'$name' is a built-in command"
        return appOf(name, appNames(context))?.let { "'$name' is the name of the app $it" }
    }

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
     * names ([builtIn]). [apps]: the installed apps' names ([appNames]): a plugin runs before an app
     * of its name would open, so typing `gallery` would run it instead of Gallery, as [clash] says
     * for one you get. [taken] tells whether a script already has the name.
     */
    fun invalid(
        name: String,
        reserved: Set<String>,
        apps: Map<String, String> = emptyMap(),
        taken: (String) -> Boolean,
    ): String? = when {
        !NAME.matches(name) -> "Invalid plugin name\nUse lowercase letters, digits, - and _, up to 40"
        name in reserved -> "'$name' is a built-in command\nPick another name"
        appOf(name, apps) != null -> "'$name' is the name of the app ${appOf(name, apps)}\nPick another name"
        taken(name) -> alreadyExists(name)
        else -> null
    }

    /** What [invalid] says when one of your scripts has [name] already. */
    fun alreadyExists(name: String): String = "Plugin '$name' already exists"
}
