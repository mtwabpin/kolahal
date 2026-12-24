// LAST_UPDATED: [2026-12-24 Thu 12:19]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab

/**
 * What the Lab features ([Lab.Feature]) add to the built-in commands while they are on: a command of their own
 * ([catalog]), or a word after a command, its place in `help` and in `help <command>`, and its completion ([spec], [words]). While Lab is off, none of it shows, and the
 * commands are exactly as [CommandCatalog] has them. The command itself answers a word only while its feature is on.
 */
object LabCommands {
    /** `wallpaper picture <name>`: the composer for a still picture of a scene ([Lab.Feature.PICTURE]). */
    const val PICTURE = "picture"

    /** A command that [feature] adds to the catalog, after the command [after] there and in `help`. */
    private class New(val feature: Lab.Feature, val after: String, val spec: CommandSpec)

    private val NEW: List<New> = listOf(
        New(
            Lab.Feature.REPLY, "sms",
            CommandSpec(
                "reply",
                "reply [<who> <text>]",
                "Answer a message through its notification, without opening its app",
                short = "Answer a message",
                args = "<who> <text>",
                uses = listOf(
                    "reply" to "who can be answered: messages whose notification is still there",
                    "reply <who> <text>" to "send the text through the notification's app, once you press Enter",
                ),
                sensitive = true,
            ),
        ),
    )

    /** Whether [command] is `reply`, while Lab has it: the whole line after it is a message, no part of it a command or a filter. */
    fun isReply(command: String): Boolean = command.equals("reply", ignoreCase = true) && Lab.has(Lab.Feature.REPLY)

    /** What a feature changes in the words of [command] ([to]), as the features before it left them. */
    private class Edit(val feature: Lab.Feature, val command: String, val to: CommandSpec.() -> CommandSpec)

    /** The spec with the use shown as [line] saying [says] instead. */
    private fun CommandSpec.says(line: String, says: String) = copy(uses = uses.map { if (it.first == line) line to says else it })

    private val EDITS: List<Edit> = listOf(
        Edit(Lab.Feature.LOG_SEARCH, "log") {
            says("log only <kind>", "only commands, plugins, feeds, notifications, apps, calls, reminders, links or starred lines")
        },
        Edit(Lab.Feature.AGENDA, "gui") { says("gui agenda", "events, reminders and todos of the next 14 days") },
        Edit(Lab.Feature.AGENDA, "agenda") { copy(help = help.replace("calendar events", "calendar events, reminders and todos")) },
    )

    /** The features that change the catalog itself ([catalog]). */
    val CHANGING: Set<Lab.Feature> = NEW.mapTo(HashSet()) { it.feature } + EDITS.map { it.feature }

    /** The catalog's commands ([specs]) with those of the features [on] among them, and the words they change. */
    fun catalog(specs: List<CommandSpec>, on: Set<Lab.Feature>): List<CommandSpec> =
        specs.flatMap { spec -> listOf(edited(spec, on)) + added(spec.name, on) }

    private fun edited(spec: CommandSpec, on: Set<Lab.Feature>): CommandSpec =
        EDITS.filter { it.command == spec.name && it.feature in on }.fold(spec) { now, edit -> edit.to(now) }

    /** The sections of `help` ([sections]) with the commands of the features [on] in them. */
    fun sections(sections: Map<String, List<String>>, on: Set<Lab.Feature>): Map<String, List<String>> =
        sections.mapValues { (_, names) -> names.flatMap { name -> listOf(name) + added(name, on).map { it.name } } }

    private fun added(after: String, on: Set<Lab.Feature>) = NEW.filter { it.after == after && it.feature in on }.map { it.spec }

    /** What a feature adds to [command]: the [word] after it, its [args] in `help`'s list, and its [use] in `help <command>`. */
    private class Adds(val command: String, val word: String, val args: String, val use: Pair<String, String>)

    private fun adds(feature: Lab.Feature): Adds? = when (feature) {
        Lab.Feature.PICTURE -> Adds(
            "wallpaper",
            PICTURE,
            "$PICTURE <name>",
            "wallpaper $PICTURE <name>" to "a still picture of a scene, to save to the gallery or set as your wallpaper (Lab)",
        )
        else -> null
    }

    /** [spec] as `help` shows it while [features] are on: with their words and uses added. */
    fun spec(spec: CommandSpec, features: List<Lab.Feature>): CommandSpec {
        val more = features.mapNotNull(::adds).filter { it.command == spec.name }
        if (more.isEmpty()) return spec
        val uses = spec.uses.ifEmpty { listOf(spec.usage to spec.short) }
        return spec.copy(
            args = (listOf(spec.args).filter { it.isNotEmpty() } + more.map { it.args }).joinToString(" · "),
            uses = uses + more.map { it.use },
        )
    }

    /** The words after [command] that [features] add, for completion: `wallpaper p` offers `picture`. */
    fun words(command: String, features: List<Lab.Feature>): List<String> =
        features.mapNotNull(::adds).filter { it.command == command }.map { it.word }
}
