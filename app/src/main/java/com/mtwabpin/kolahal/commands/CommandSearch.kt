// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import java.util.concurrent.ConcurrentHashMap
import com.mtwabpin.kolahal.data.Lab

/**
 * Finds a command by what it does, for `help flashlight`, for a line that names no command (`flashlight on`), and for the
 * suggestions. Pure.
 */
object CommandSearch {
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

    /** Descriptions split into words, once each, because typing searches all of them on every key. */
    private val wordsOf = ConcurrentHashMap<String, List<String>>()

    private fun words(text: String): List<String> {
        // Edited plugins leave old descriptions behind. Only a few hundred are in use at once.
        if (wordsOf.size > 2_000) wordsOf.clear()
        return wordsOf.getOrPut(text) { text.split(NOT_WORD) }
    }

    /** Everyday words for what a command does, which its description doesn't use. */
    private val KEYWORDS: Map<String, String> = mapOf(
        "media" to "music song player",
        "volume" to "sound loud quiet",
        "brightness" to "light dim",
        "data" to "mobile cellular",
        "usage" to "screen time month year history",
        "wifi" to "wireless network internet",
        "bt" to "bluetooth headphones",
        "=" to "math sum",
        "date" to "clock",
        "theme" to "colors colours dark light",
        "tty" to "screen matrix clock pipes decode sl top boot screensaver memory",
        "gui" to "screen page notes reader",
        "shader" to "effect agsl glsl crt rain paper glow",
        "matrix" to "screen rain",
        "pipes" to "screen",
        "sl" to "screen train locomotive",
        "allow" to "permission access grant usage notifications accessibility battery exact",
        "toggles" to "quick",
        "tts" to "say read voice",
        "reply" to "respond message chat notification",
    )

    /** More of them, with Lab's Answers ([Lab.Feature.ANSWERS]). */
    private val MORE_KEYWORDS: Map<String, String> = mapOf(
        "media" to "audio",
        "volume" to "louder quieter mute",
        "ring" to "sound mute ringtone",
        "brightness" to "display",
        "screen-timeout" to "sleep display",
        "torch" to "light lamp",
        "=" to "convert currency units percent",
        "date" to "day days until countdown timezone",
        "cal" to "date",
        "todo" to "task tasks",
        "remind" to "reminder",
        "agenda" to "schedule meeting appointments",
        "storage" to "disk space cleanup",
        "fetch" to "version about battery uptime",
        "backup" to "export restore",
        "sms" to "message",
        "lock" to "screen off",
    )

    private val ALL_KEYWORDS: Map<String, String> =
        (KEYWORDS.keys + MORE_KEYWORDS.keys).associateWith { listOfNotNull(KEYWORDS[it], MORE_KEYWORDS[it]).joinToString(" ") }

    /** The everyday words for what each command does now. */
    private fun keywords(): Map<String, String> = if (Lab.has(Lab.Feature.ANSWERS)) ALL_KEYWORDS else KEYWORDS

    /** What people type for a command, and the line that does it: `flashlight on` is `torch on`. */
    private val INSTEAD: Map<String, String> = mapOf(
        "flashlight" to "torch", "flash" to "torch", "light" to "torch", "lamp" to "torch",
        "mute" to "volume mute", "unmute" to "volume unmute", "louder" to "volume up", "quieter" to "volume down",
        "silent" to "ring silent", "silence" to "ring silent", "vibrate" to "ring vibrate",
        "dim" to "brightness down", "brighter" to "brightness up", "wireless" to "wifi", "timeout" to "screen-timeout",
        "music" to "media", "pause" to "media pause", "resume" to "media play", "skip" to "next", "previous" to "prev",
        "man" to "help", "commands" to "help", "calc" to "=", "calculate" to "=", "convert" to "=",
        "task" to "todo", "tasks" to "todo", "todos" to "todo", "memo" to "note", "reminder" to "remind", "countdown" to "timer",
        "events" to "agenda", "schedule" to "agenda", "say" to "tts", "speak" to "tts", "print" to "echo",
        "google" to "search", "find" to "search", "video" to "yt", "wikipedia" to "wiki", "directions" to "maps", "navigate" to "maps",
        "message" to "sms", "msg" to "sms", "phone" to "call", "df" to "storage", "disk" to "storage", "whoami" to "fetch", "uname" to "fetch",
        "version" to "fetch", "permissions" to "allow", "permission" to "allow", "colors" to "theme", "themes" to "theme", "fonts" to "font",
        "wallpapers" to "wallpaper", "notification" to "notifs", "bookmark" to "pin", "favorite" to "pin", "delete" to "uninstall", "remove" to "uninstall",
    )

    /** Whether [word] is an everyday word for what one of the [offered] commands does, so that `help <word>` lists it: with Lab's Answers. */
    fun knows(word: String, offered: Collection<String>): Boolean =
        Lab.has(Lab.Feature.ANSWERS) && keywords().any { (name, said) -> name in offered && words(said).any { it.equals(word, ignoreCase = true) } }

    /** Whether [text] has a word that starts with [word]. */
    fun says(text: String, word: String): Boolean = words(text).any { it.startsWith(word, ignoreCase = true) }

    /**
     * Whether what [spec] does has a word that starts with [word]. The options in its usage line count too
     * (`ring … silent`), but not short ones such as `on`.
     */
    fun says(spec: CommandSpec, word: String): Boolean =
        says(spec.help, word) || says(keywords()[spec.name].orEmpty(), word) || optionSays(spec, word)

    private fun optionSays(spec: CommandSpec, word: String): Boolean =
        words(spec.usage).asSequence().drop(1).any { it.length >= 4 && it.startsWith(word, ignoreCase = true) }

    /**
     * The line that does what [line] asks for in another word: `flashlight on` is `torch on`, `man todo` is `help todo`.
     * Null when its first word stands for none of the [offered] commands, and without Lab's Answers.
     */
    fun instead(line: String, offered: Collection<String>): String? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return null
        val instead = INSTEAD[line.substringBefore(' ').lowercase()] ?: return null
        if (instead.substringBefore(' ') !in offered) return null
        // `silent mode`: the line is whole without the words after it.
        return if (' ' in instead) instead else "$instead ${line.substringAfter(' ', "")}".trim()
    }

    /** Words that say nothing about which command: `how do i turn off the sound`. */
    private val SMALL_WORDS = setOf(
        "a", "an", "the", "to", "my", "me", "i", "do", "does", "how", "what", "is", "it", "of", "for", "in", "on", "off", "and", "or", "with",
        "turn", "set", "show", "get", "change", "make", "see", "use", "can", "all", "phone", "command",
    )

    /**
     * The commands of [specs] that do what [query] says, best first, at most [limit]: those that the most of its words are
     * about. A word counts most as the name of a command or another word for it, less in what the command does, least among its options.
     */
    fun find(specs: Collection<CommandSpec>, query: String, limit: Int = 6): List<CommandSpec> {
        val typed = words(query.lowercase()).filter { it.isNotEmpty() }
        val asked = typed.filterNot { it in SMALL_WORDS }.ifEmpty { typed }
            .map { if (it.length > 4 && it.endsWith("s")) it.dropLast(1) else it }.filter { it.length >= 2 }.distinct()
        if (asked.isEmpty()) return emptyList()
        fun score(spec: CommandSpec, word: String): Int {
            val long = word.length >= 3
            return when {
                INSTEAD[word]?.substringBefore(' ') == spec.name || INSTEAD[word + "s"]?.substringBefore(' ') == spec.name -> 5
                long && (spec.aka + spec.name).any { it.startsWith(word) } -> 5
                words(keywords()[spec.name].orEmpty()).any { it == word || it == word + "s" } -> 4
                long && says(spec.short, word) -> 3
                long && says(spec.help, word) || !long && words(spec.help).any { it.equals(word, ignoreCase = true) } -> 2
                long && (says(keywords()[spec.name].orEmpty(), word) || optionSays(spec, word) || spec.uses.any { says(it.second, word) }) -> 1
                else -> 0
            }
        }
        val scored = specs.distinctBy { it.name }.map { spec -> spec to asked.map { score(spec, it) } }.filter { (_, s) -> s.any { it > 0 } }
        val most = scored.maxOfOrNull { (_, s) -> s.count { it > 0 } } ?: return emptyList()
        return scored.filter { (_, s) -> s.count { it > 0 } == most }.sortedByDescending { (_, s) -> s.sum() }.take(limit).map { it.first }
    }
}
