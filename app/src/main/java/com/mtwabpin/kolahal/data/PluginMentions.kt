// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.PluginWords
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.gesture.Gestures
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames

/**
 * What names [plugin] from outside, in a command of yours: the rules of `when`, aliases, gestures and header taps
 * ([PluginWords] reads their lines), and the screensaver. [plugin] is as it was before the rename or the delete.
 * - A rename writes its new name in all of them ([renamed]).
 * - A delete turns off the rules that ran it ([turnOffRules]), as those run by themselves. The others stay: they wait for a
 *   touch of yours, and run it again when a plugin of the name is installed.
 *
 * The buttons of the Shortcuts widget aren't among them: only the Widgets screen writes those ([com.mtwabpin.kolahal.widgets.Shortcuts]).
 * In the main process only, as [RuleStore], [AppPrefs] and [Config] are. Not on the main thread.
 */
internal class PluginMentions(private val context: Context, private val plugin: Script) {
    private val rules get() = RuleStore.get(context)
    private val config get() = Config.get(context)
    private val aliases = AppPrefs.get(context).aliases()

    /** Read only when a line needs it. Just after a start the apps may not be read yet. */
    private val appNames by lazy {
        val repo = AppRepository.get(context)
        if (repo.apps.value.isEmpty()) repo.awaitLoaded(APPS_MS)
        ScriptNames.appNames(context)
    }

    private val words = PluginWords(
        plugin.name,
        ScriptMeta.isCommand(plugin.code),
        aliases,
        TtyCommands.reserved(config),
        opensApp = { ScriptNames.opensApp(it, "", appNames) != null },
    )

    /** The plugin is called [to] now: writes that wherever its old name stood for it. */
    fun renamed(to: String) {
        rules.rewrite(rules.all().map { it.run }.distinct().associateWith { words.renamed(it, to) })
        AppPrefs.get(context).rewriteAliases(aliases, aliases.keys.associateWith { words.renamedIn(it, to) })
        for (key in Keys.YOUR_COMMANDS) {
            val now = config.stored(key) ?: continue
            // `quick` and the like are the gesture's own, also when a plugin has the name.
            val winning = if (key in Keys.HEADER_TAPS.values) aliases.keys else aliases.keys + Gestures.BUILT_IN
            val next = words.renamed(now, to, winning)
            if (next != now) config.set(key, next)
        }
        if (config.stored(Keys.SCREEN_SAVER) == plugin.name) config.set(Keys.SCREEN_SAVER, to)
    }

    /** The plugin is deleted: turns off the rules that ran it, themselves or through an alias. Returns their ids. */
    fun turnOffRules(): List<Long> {
        val ran = rules.all().filter { it.enabled && words.isIn(it.run) }.map { it.id }
        return if (ran.isEmpty()) emptyList() else rules.setEnabled(ran, on = false)
    }

    private companion object {
        const val APPS_MS = 3_000L
    }
}
