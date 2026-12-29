// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.NotificationManager
import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.notifications.NotificationActions
import com.mtwabpin.kolahal.productivity.pickRefs
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleLimits
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.rules.RuleText
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.TriggerDispatcher
import com.mtwabpin.kolahal.terminal.SetupChecks
import com.mtwabpin.kolahal.terminal.TerminalUi

/** The `when` command: your rules ([RuleStore]). [com.mtwabpin.kolahal.terminal.RuleRunner] runs them. */
class WhenCommands(context: Context, private val ui: TerminalUi) : CommandGroup(context) {
    private val rules = RuleStore.get(context)
    private val apps = AppRepository.get(context)
    private val conf = Config.get(context)

    /** [rest]: all after `when`, as typed. The words of its own come first; anything else is a rule. */
    fun run(rest: String) {
        // Only you make rules. launcher.run refuses `when` already, and a rule can't have it.
        if (ScriptScheduler.runningSentCommand) return error("Only you can change your rules")
        val words = CommandParsing.tokenize(rest)
        val refs = words.drop(1)
        when (val sub = words.firstOrNull()?.lowercase()) {
            null, in CommandParsing.LIST -> list()
            "on", "off" -> turn(refs, on = sub == "on")
            in CommandParsing.REMOVE -> remove(refs)
            "run" -> runNow(refs)
            else -> add(rest)
        }
    }

    private fun add(rest: String) {
        val rule = when (val read = RuleText.read(rest, ::appNamed)) {
            is RuleText.Read.Bad -> return error(read.message)
            is RuleText.Read.Ok -> read.rule
        }
        RuleLimits.check(context, rule.run)?.let { return error(it) }
        if (rules.all().any { it.on == rule.on && it.hours == rule.hours && it.run == rule.run }) {
            return info("Already a rule: ${said(rule)}\n'when' lists your rules", LogContext.of(LogContext.COPY to "when"))
        }
        val added = rules.add(rule) ?: return error("${RuleStore.MOST} rules are the most there can be\n'when rm <n>' deletes one")
        info("Rule added: ${said(added)}\n'gui when' shows your rules", LogContext.of(LogContext.RUN to "gui when"))
        needs(added)
    }

    /** Says what [rule] still needs from Android, with a tap that allows it. */
    private fun needs(rule: Rule) {
        val aliases = AppPrefs.get(context).aliases()
        fun has(test: (CommandParsing.Words) -> Boolean) = InstantRun.anyCommand(rule.run, aliases) { command ->
            Pipes.split(command).firstOrNull()?.let { test(CommandParsing.words(it)) } == true
        }
        if (!NotificationActions.isEnabled(context)) {
            if (rule.on.kind == RuleKind.NOTIFICATION) {
                fix("Notification access is off\nThe rule needs it to hear of notifications\nTap to allow it", "allow read-notifications")
            } else if (has { InstantRun.canonical(it.name) in MEDIA }) {
                fix("Notification access is off\nMedia control needs it\nTap to allow it", "allow read-notifications")
            }
        }
        val policy = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        if (!policy && has { setsDnd(InstantRun.canonical(it.name), it.args.firstOrNull()?.lowercase()) }) {
            fix("Do Not Disturb access is off\nThe rule needs it to change the ringer or Do Not Disturb\nTap to allow it", "allow dnd")
        }
        if (!SetupChecks.isDefaultLauncher(context) && has { opensApp(it.name, aliases) }) {
            fix("Opens apps only while Kolahal is your home app\nTap to choose it", "home")
        }
    }

    /** Whether the command [name] with [arg] needs Do Not Disturb access, as [ControlCommands] asks for it. */
    private fun setsDnd(name: String, arg: String?): Boolean =
        name == "dnd" && arg != "status" || name == "ring" && arg in setOf("silent", "off", "mute")

    /** Whether the first word [name] opens an app: `open`, a command that opens a page in one, or an app's name. */
    private fun opensApp(name: String, aliases: Map<String, String>): Boolean =
        InstantRun.canonical(name) in OPENS || name !in TtyCommands.reserved(conf) && name !in aliases && ScriptRepository.get(context).byName(name) == null

    /** The app that a rule names, never one of the private space: its notifications start nothing. */
    private fun appNamed(name: String): RuleApp? {
        if (apps.apps.value.isEmpty()) apps.awaitLoaded(3_000)
        return apps.named(name).firstOrNull { (app, tier) -> tier <= NAMES && app.profile.kind != ProfileKind.PRIVATE }
            ?.let { (app, _) -> RuleApp(app.pkg, app.label) }
    }

    /** Lists them, each with the number that the other words take. A tap turns one on or off, by its id. */
    private fun list() {
        val all = rules.all()
        if (all.isEmpty()) {
            return info("No rules\nA rule runs a command when something happens\nFor example: ${RuleText.EXAMPLE}", LogContext.of(LogContext.COPY to RuleText.EXAMPLE))
        }
        all.forEachIndexed { i, r ->
            out(
                "${(i + 1).toString().padStart(2)}. ${RuleText.title(r.on, r.hours, ::clock)}${if (r.enabled) "" else " · off"}\n    ${r.run}",
                LogContext.of(
                    LogContext.RUN to "when ${if (r.enabled) "off" else "on"} #${r.id}",
                    LogContext.COPY to "${RuleText.WHEN} ${RuleText.write(r)}",
                ) + LogContext.ALIGNED + LogContext.ITEM,
            )
        }
        info("${all.size} rule${if (all.size == 1) "" else "s"}\nTap one to turn it on or off\n'when rm <n>' deletes one")
    }

    private fun turn(refs: List<String>, on: Boolean) {
        val word = if (on) "on" else "off"
        for (r in picked(refs, "when $word <n> …") ?: return) {
            if (rules.setEnabled(r.id, on)) info("Rule $word: ${said(r)}", LogContext.of(LogContext.RUN to "when ${if (on) "off" else "on"} #${r.id}"))
        }
    }

    private fun remove(refs: List<String>) {
        val gone = (picked(refs, "when rm <n> …") ?: return).mapNotNull { r -> rules.delete(r.id)?.also { info("Removed rule: ${said(r)}") } }
        // The last one first, so that each finds its place again.
        if (gone.isNotEmpty()) ui.offerUndo(if (gone.size == 1) "Deleted rule" else "Deleted ${gone.size} rules") { gone.asReversed().forEach(rules::putBack) }
    }

    private fun runNow(refs: List<String>) {
        val rule = (picked(refs, "when run <n>") ?: return).singleOrNull() ?: return error("Usage: when run <n>")
        TriggerDispatcher.get(context).runNow(rule)
    }

    /** The rules that [refs] name, all of them or none. Null, and it has said so, when one names nothing. */
    private fun picked(refs: List<String>, usage: String): List<Rule>? {
        val found = pickRefs(refs, rules.all()) { it.id }
        if (refs.isNotEmpty() && found.missing == null) return found.items
        val said = if (refs.isEmpty()) "Usage: $usage" else "No rule '${found.missing}'"
        error("$said\n'when' lists them with numbers", LogContext.of(LogContext.COPY to "when"))
        return null
    }

    private fun said(r: Rule) = RuleText.said(r.on, r.hours, ::clock)

    private fun clock(time: java.time.LocalTime): String = TimeFormats.clockFormat(conf[Keys.CLOCK_24H]).format(time)

    companion object {
        /** The words that take a rule's number (`when off 2`): an earlier line of these isn't offered again. */
        val NUMBERED = listOf("on", "off", "run") + CommandParsing.REMOVE

        private val MEDIA = setOf("media", "mp", "next", "prev")

        /** The commands that open another app's page. */
        private val OPENS = setOf(
            "open", "activity", "url", "search", "yt", "wiki", "maps", "play", "system", "timer", "alarm", "alarms", "stopwatch", "wifi", "bt", "nfc", "data",
        )

        /** The worst match for an app's name ([AppRepository.searchRanked]): a word of it starts so. */
        private const val NAMES = 2
    }
}
