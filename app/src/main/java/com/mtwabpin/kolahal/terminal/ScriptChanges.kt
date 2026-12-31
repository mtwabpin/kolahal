// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginTemplates
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptTemplates
import com.mtwabpin.kolahal.script.ServiceNotice

/**
 * Script changes that both the `script` command ([com.mtwabpin.kolahal.terminal.commands.ScriptCommands]) and the script screens
 * ([ScriptActions]) make. They are written once here, together with what each change also
 * switches on, asks for and schedules.
 *
 * These functions run on the caller's thread. The caller decides what to tell the user.
 */
internal class ScriptChanges(private val context: Context) {
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    /**
     * Sets the script's timer to [minutes], or turns it off with 0. Android's minimum is 15 minutes.
     * A timer switches the script on, but it does not grant any access the script asks for.
     * The user grants that with a tap. A script whose About this service is unread stays off
     * ([switchOn]). Returns the interval in minutes. A script with a screen of its own has no timer
     * ([ScriptMeta.isScreen]): 0.
     */
    fun interval(s: Script, minutes: Int): Int {
        val every = if (minutes > 0 && !ScriptMeta.isScreen(s.code)) minutes.coerceAtLeast(ScriptScheduler.MIN_INTERVAL_MIN) else 0
        scripts.setInterval(s.id, every)
        if (every > 0) switchOn(s)
        sync(s)
        return every
    }

    /**
     * Sets the script's daily times ("HH:mm", as [com.mtwabpin.kolahal.commands.CommandParsing.dailyTimes] reads them). Like a timer,
     * times switch the script on, unless [on] is false. A script with a screen of its own has none.
     */
    fun times(s: Script, times: List<String>, on: Boolean = true) {
        scripts.setAtTimes(s.id, times)
        if (on && times.isNotEmpty() && !ScriptMeta.isScreen(s.code)) switchOn(s)
        sync(s)
    }

    /**
     * The user switches the script on or off. Switching it on also grants the access the script
     * declares that the user has not allowed or denied yet.
     */
    fun enabled(s: Script, on: Boolean) {
        scripts.setEnabled(s.id, on, grant = on)
        sync(s)
    }

    /**
     * For a plugin that was just switched on or installed, which allows what it declares: its files are never
     * allowed without a folder. That switch is off until the user turns it on and picks one.
     */
    fun noFilesWithoutFolder(id: Long) {
        val allowed = scripts.byId(id)?.grants?.allows(PluginFolders.USES) == true
        if (allowed && PluginFolders.of(context, id) == null) scripts.setAccess(id, PluginFolders.USES, false)
    }

    /** Sets one access switch. Pinning or unpinning updates the top of home at once. */
    fun access(s: Script, item: String, on: Boolean) {
        scripts.setAccess(s.id, item, on)
        if (item == ScriptAccess.HEADER) logs.onStatusChanged()
        // The runs it set for itself go with the switch.
        if (item == PlannedRuns.USES) sync(s)
        // A card that a switch stopped is filled again at once.
        if (on) ScriptActions.accessAllowed(context, s.name)
    }

    /** Renames [s] to [to]. If [to] is not a valid name, returns the reason instead. */
    fun rename(s: Script, to: String): String? {
        ScriptNames.invalid(to, ScriptNames.builtIn(context)) { scripts.byName(it) != null }?.let { return it }
        scripts.rename(s.id, to)
        logs.onStatusChanged()
        return null
    }

    /**
     * Deletes [s] with everything it has. What to tell the user, which begins with [said], and what brings it back ([undelete]):
     * null when nothing can, as when a run of it has its database open for long. The words say so then, as no Undo shows.
     */
    fun delete(s: Script, said: String = "Deleted"): Pair<String, ScriptRepository.Deleted?> {
        var inUse = false
        var rules = 0
        val deleted = scripts.deleteForUndo(s.id, rulesOff = { rules = it }) { inUse = true }
        return listOfNotNull(
            "$said ${s.name}",
            rulesOff(rules),
            if (inUse) "It can't come back: its database was in use" else null,
        ).joinToString("\n") to deleted
    }

    /**
     * Undo of a delete: brings [deleted] back with everything it had ([ScriptRepository.undelete]), its timers set and its
     * cards filled. What to tell the user, and whether that is an error: it isn't back, or what it stored isn't.
     */
    fun undelete(deleted: ScriptRepository.Deleted): Pair<String, Boolean> {
        val s = deleted.script
        val file = "${s.name}.${s.lang.ext}"
        val lost = try {
            if (!scripts.undelete(deleted)) return "$file can't come back\nAnother plugin has its name" to true
            null
        } catch (e: java.io.IOException) {
            e.message
        }
        val back = scripts.byId(s.id) ?: return "$file can't come back\n$lost" to true
        sync(back)
        logs.onStatusChanged()
        // Its cards show what they showed. Those that said it was removed meanwhile are filled again.
        ScriptActions.accessAllowed(context, s.name)
        val folder = "Pick its folder again to turn its files on".takeIf { s.access[PluginFolders.USES] == true }
        return listOfNotNull(if (lost == null) "$file is as it was" else "$file is back", folder, lost).joinToString("\n") to (lost != null)
    }

    /** The code of a new plugin [name] in [lang]: that of the [template], a word of [PluginTemplates.KINDS], or without one [ScriptTemplates]'. */
    fun starterCode(name: String, lang: ScriptLang, template: String?): String =
        if (template == null) ScriptTemplates.forLang(lang, name) else PluginTemplates(context).code(template, lang, name)

    /**
     * Creates a new plugin [name] of your own, on, with [code] from [starterCode]. It gets the timers the code suggests. For
     * each of its keys, a line asks for the value. The caller must check the name first.
     * [serviceSeen]: the fingerprint of the service lines read in About this service, if they were.
     */
    fun create(name: String, lang: ScriptLang, code: String, serviceSeen: String? = null): Script {
        val s = scripts.create(name, lang, code, serviceSeen = serviceSeen)
        scripts.applySuggested(s.id, code)
        noFilesWithoutFolder(s.id)
        sync(s)
        return (scripts.byId(s.id) ?: s).also { ScriptAccess.askForSecrets(context, it) }
    }

    /**
     * Switches [s] on for a timer. A script whose About this service is due ([ServiceNotice.due])
     * stays off, with a line that shows the notice and turns it on: the timer starts then.
     */
    private fun switchOn(s: Script) {
        val now = scripts.byId(s.id) ?: return
        if (now.enabled) return
        if (ServiceNotice.due(now.code, now.serviceSeen)) {
            ScriptAccess.askToReadServiceFirst(context, now.name)
            return
        }
        scripts.setEnabled(s.id, true)
        scripts.byId(s.id)?.let { ScriptAccess.askForNew(context, it) }
    }

    private fun sync(s: Script) {
        scripts.byId(s.id)?.let { ScriptScheduler.sync(context, it) }
    }

    companion object {
        /** What a delete says of the [count] rules that ran the plugin and are off with it. Null for none. */
        fun rulesOff(count: Int): String? = when (count) {
            0 -> null
            1 -> "1 rule that ran it is off"
            else -> "$count rules that ran it are off"
        }
    }
}

/** What tells the user that the script [name] was started for them: "Running name…". */
internal fun runningText(name: String) = "Running $name…"

/**
 * Starts [script] now, with [args] and as [event] when given, and returns [runningText] for it.
 * For a run the user asked for and is told about: `script run`, Run on the Scripts screen and in
 * the editor, a tap on a pinned line. It runs on the caller's thread, and the caller logs the text
 * or shows it.
 */
internal fun runNowWithText(
    context: Context,
    script: Script,
    args: List<String> = emptyList(),
    event: Map<String, Any?>? = null
): String {
    ScriptScheduler.runNow(context, script, args, event = event)
    return runningText(script.name)
}
