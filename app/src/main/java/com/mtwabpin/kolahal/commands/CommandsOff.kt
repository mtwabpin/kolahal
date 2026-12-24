// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys

/**
 * `commands.off`: built-in commands turned off. Some people don't use a command, or want its name
 * to open an app instead (`maps` for Maps, `wiki` for a Wikipedia app).
 *
 * A command that is off works as if it didn't exist:
 * - Its name, or another name for it (`youtube` for `yt`), opens the app it matches.
 * - It isn't suggested, listed in `help`, or run by instant launch.
 * - Scripts and gestures can't run it either, nor a tap on a command line you typed.
 *
 * Kolahal's own buttons and tap-to-run lines still run it (a header tap, a quick action, a setup
 * fix, "tap to allow"): they need the command, whatever its name opens (`CommandProcessor.run`, in terminal).
 *
 * [ALWAYS_ON] can't be turned off, so there is always a way to turn the others back on.
 *
 * `commands.on`: the commands that are off until you turn them on ([UNTIL_ON]), turned on. `t` runs shell
 * code in Termux, and its one letter would take a name from everyone who doesn't use Termux, so it starts
 * off. While it is off its name isn't even a command's: an alias or a plugin of yours called `t` works.
 * `commands.off` keeps the meaning it always had: a name in it is off, in `commands.on` or not.
 * [off] reads both.
 */
object CommandsOff {
    /** `help` finds commands; `config` and `settings` turn them back on. */
    val ALWAYS_ON = setOf("help", "config", "settings")

    /** The commands that are off until `commands.on` turns them on. */
    val UNTIL_ON = setOf("t")

    /**
     * The commands that can be turned off, in the catalog's order. The calculator (`=`) isn't a word, so it stays on.
     * A command of Lab's isn't one: its switch on the Lab page is the way, and a stored value stays right without it.
     */
    val CHOICES: List<String> by lazy { CommandCatalog.PLAIN_OFFERED.filter { it !in ALWAYS_ON && it != "=" } }

    /**
     * The value to store for [raw]: command names separated by commas or spaces, or `none`.
     * Another name for a command counts as that command (`youtube` is `yt`). Null when a name
     * isn't a command that can be turned off.
     */
    fun parse(raw: String): String? {
        val names = raw.split(',', ' ').map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it != "none" }.map(InstantRun::canonical)
        if (names.any { it !in CHOICES }) return null
        return CHOICES.filter { it in names }.joinToString(",")
    }

    /**
     * [value], saved by another version or build, without the names that are no command here: a command that is gone, or one
     * only the full build has (`calls`). [parse] refuses a value with such a name, and all the other commands in it
     * would be on again. A value with no command of this build's stays as it is.
     */
    fun known(value: String): String {
        val names = names(value)
        return CHOICES.filter { it in names }.joinToString(",").ifEmpty { value }
    }

    /** The value to store in `commands.on` for [raw]: names of [UNTIL_ON], or `none`. Null when a name is another. */
    fun parseOn(raw: String): String? {
        val names = raw.split(',', ' ').map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it != "none" }.map(InstantRun::canonical)
        if (names.any { it !in UNTIL_ON }) return null
        return CHOICES.filter { it in names && it in UNTIL_ON }.joinToString(",")
    }

    /** The commands in a stored value. A name stored before its command took another counts as that command (`script` is `plugin`). */
    fun names(value: String): Set<String> =
        value.split(',').map { InstantRun.canonical(it.trim()) }.filterTo(HashSet()) { it.isNotEmpty() }

    /** The commands that are off: those in `commands.off` ([offValue]), and those of [UNTIL_ON] not in `commands.on` ([onValue]). */
    fun off(offValue: String, onValue: String): Set<String> =
        names(offValue) + (UNTIL_ON - names(onValue))

    /** The commands that are off now, by `commands.off` and `commands.on` in [config]. */
    fun off(config: Config): Set<String> = off(config[Keys.COMMANDS_OFF], config[Keys.COMMANDS_ON])

    /** The commands of [UNTIL_ON] that are on in [config]: their names are built-in now ([TtyCommands.reserved]). */
    fun turnedOn(config: Config): Set<String> = UNTIL_ON - off(config)

    /** Whether [word] (a command's name, or another name for it) names a command in [off]. */
    fun isOff(word: String, off: Set<String>): Boolean =
        off.isNotEmpty() && InstantRun.canonical(word) in off

    /** [value] with [name] turned off ([off] true) or on again. */
    fun toggled(value: String, name: String, off: Boolean): String {
        val now = names(value)
        return CHOICES.filter { if (it == name) off else it in now }.joinToString(",")
    }

    /**
     * The two values after a switch turns [name] [on] or off, from `commands.off` ([offValue]) and
     * `commands.on` ([onValue]): a command of [UNTIL_ON] is turned on in `commands.on`, and taken out of
     * `commands.off` when it is in there; any other is turned off in `commands.off`.
     */
    fun switched(offValue: String, onValue: String, name: String, on: Boolean): Pair<String, String> {
        if (name !in UNTIL_ON) return toggled(offValue, name, off = !on) to onValue
        val nowOn = names(onValue)
        val onNext = CHOICES.filter { it in UNTIL_ON && if (it == name) on else it in nowOn }.joinToString(",")
        val offNext = if (on && name in names(offValue)) toggled(offValue, name, off = false) else offValue
        return offNext to onNext
    }
}
