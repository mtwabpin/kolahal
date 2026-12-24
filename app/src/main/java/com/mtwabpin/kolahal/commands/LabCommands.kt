// LAST_UPDATED: [2026-12-25 Fri 00:54]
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

    /** `help learn`: the commands one at a time, each with a line to try ([Lab.Feature.LEARN]). */
    const val LEARN = "learn"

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
        New(
            Lab.Feature.UNDO, "unalias",
            CommandSpec(
                "undo",
                "undo",
                "Take back the last change to a setting, a hidden or renamed app, or an alias. Again, it puts the change back",
                short = "Take back a change",
                sensitive = true,
            ),
        ),
        New(
            Lab.Feature.MUTE_FOR, "notifs",
            CommandSpec(
                "mute",
                "mute [<app> [<time>]]",
                "Keep an app's notifications out of the log, for a while or until you unmute it. Alone, the muted apps",
                short = "Mute an app in the log",
                args = "<app> · <app> <time>",
                uses = listOf(
                    "mute <app> 1h" to "for an hour; also tomorrow, fri 18:00 or any time that remind takes",
                    "mute <app>" to "until you unmute it",
                    "mute" to "the muted apps, and until when",
                ),
                sensitive = true,
            ),
        ),
        New(
            Lab.Feature.MUTE_FOR, "notifs",
            CommandSpec(
                "unmute",
                "unmute <app>",
                "Let a muted app's notifications into the log again",
                short = "End an app's mute",
                args = "<app>",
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

    /** The spec with a [use] more, after the one shown as [line]. */
    private fun CommandSpec.uses(line: String, use: Pair<String, String>) = copy(uses = uses.flatMap { if (it.first == line) listOf(it, use) else listOf(it) })

    /** The words Lab's Answers changes: each command says the ways to type it that the switch adds. */
    private fun answers(command: String, to: CommandSpec.() -> CommandSpec) = Edit(Lab.Feature.ANSWERS, command, to)

    private val EDITS: List<Edit> = listOf(
        answers("help") {
            copy(
                usage = "help [<command>|<words>]",
                args = "<command> · <what it does>",
                uses = listOf(
                    "help" to "every command",
                    "help todo" to "one command in full",
                    "help flashlight" to "the commands about something",
                ),
            )
        },
        answers("volume") { uses("volume <0-100>", "volume +10" to "ten percent more; volume -10 for less") },
        answers("brightness") { uses("brightness <0-100>", "brightness +10" to "ten percent more; brightness -10 for less") },
        answers("data") {
            copy(
                usage = "data [today | yesterday | week | month]",
                help = "Internet / mobile data panel; with today, yesterday, week or month, the data each app used",
                args = "today · yesterday · week · month",
            )
        },
        answers("unlocks") { copy(usage = "unlocks [<days> | yesterday | week | month]", args = "<days> · yesterday · week · month") },
        answers("=") { copy(help = "Calculator · = 15% of 80 · = 5 km in mi · = 5 ft 10 in in cm · = 100 usd in eur") },
        answers("usage") {
            uses("usage", "usage yesterday" to "time per app yesterday").let { spec ->
                spec.copy(uses = spec.uses.map { if (it.first == "usage month <app>") "usage <app> month" to it.second else it })
            }
        },
        answers("date") {
            copy(
                usage = "date [<place>...|<day>|until <day>|since <day>]",
                help = "Current date and time, the time in a city, a zone, utc or an offset, or what day a date is and how far away",
                args = "<place>… · <day> · until <day> · since <day> · <day> to <day>",
                uses = listOf(
                    "date" to "now",
                    "date tokyo london" to "the time in other places",
                    "date 14 march" to "its weekday, and how far away it is",
                    "date until 14 march" to "the days until then",
                    "date 3 dec to 14 march" to "the days between",
                ),
            )
        },
        answers("todo") { says("todo <text> due <when>", "add one due on a day (or by fri, tomorrow)") },
        answers("notes") {
            copy(
                usage = "notes [<text>|rm <n>]",
                args = "<text> · rm <n>",
                uses = uses.map { if (it.first == "notes grep <text>") "notes <text>" to it.second else it },
            )
        },
        answers("remind") {
            copy(help = "Notify later · 10m · in 2 weeks · 18:30 · tonight · tomorrow 9:00 · fri 8am · next fri · dec 3 10:00 · every mon 19:00 · rm <n> · past: the ones that went off · past clear")
        },
        answers("timer") { copy(help = "Start a timer in the clock app: 5m · 1 hour 30 min · 25 · tea 5m (no args: show timers)") },
        answers("alarm") {
            copy(help = "Set an alarm in the clock app · 7am · in 8h · weekdays 6:30 gym · every mon,wed 7:00", args = "[<days>] <HH:MM> [<label>]")
        },
        answers("agenda") {
            copy(
                usage = "agenda [<days>|<day>]",
                help = "$help · tomorrow · fri · 14 march · week · next week",
                args = "<days> · tomorrow · fri · week · next week",
            )
        },
        Edit(Lab.Feature.OPEN_LAST, "open") {
            copy(
                uses = listOf(
                    "open <app>" to "open an app; the start of its name is enough",
                    "open <app>:<shortcut>" to "one of its shortcuts",
                    "open -" to "the app you opened before the last one",
                ),
            )
        },
        Edit(Lab.Feature.MUTE_FOR, "notifs") { uses("notifs mute <app>", "notifs mute <app> 1h" to "for a while: 1h, tomorrow, fri 18:00") },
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
        Lab.Feature.LEARN -> Adds(
            "help",
            LEARN,
            LEARN,
            "help $LEARN [next|list|<command>]" to "one command at a time, with a line to try (Lab)",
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
