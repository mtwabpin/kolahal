// LAST_UPDATED: [2026-12-26 Sat 09:54]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

/**
 * The device and media commands (`torch`, `dnd`, `media`, …): their specs, names, which
 * change its state, and their argument completions. [com.mtwabpin.kolahal.terminal.commands.ControlCommands] runs them.
 */
object ControlSpecs {
    val SPECS = listOf(
        CommandSpec(
            "media",
            "media [play|pause|toggle|next|prev|stop]",
            "Now playing, or control it (needs notification access)",
            short = "Now playing",
            args = "play · pause · toggle · next · prev · stop",
            uses = listOf(
                "media" to "what is playing now",
                "media play" to "play",
                "media pause" to "pause",
                "media toggle" to "play or pause",
                "media next" to "the next track",
                "media prev" to "the previous track",
                "media stop" to "stop",
            ),
            sensitive = true,
        ),
        CommandSpec("mp", "mp", "Play / pause media", short = "Play or pause", sensitive = true),
        CommandSpec("next", "next", "Next track", short = "Next track", sensitive = true),
        CommandSpec("prev", "prev", "Previous track", short = "Previous track", sensitive = true),
        CommandSpec(
            "torch",
            "torch [on|off]",
            "Flashlight (no args toggles)",
            short = "Flashlight",
            args = "on · off",
            sensitive = true
        ),
        CommandSpec(
            "volume", "volume [0-100|up|down|mute|unmute]", "Media volume",
            short = "Media volume", args = "0–100 · up · down · mute · unmute",
            uses = listOf(
                "volume" to "the media volume now",
                "volume <0-100>" to "set it, in percent",
                "volume +10" to "ten percent more; volume -10 for less",
                "volume up" to "one step louder",
                "volume down" to "one step quieter",
                "volume mute" to "mute it",
                "volume unmute" to "unmute it",
            ),
            aka = listOf("vol"),
            sensitive = true,
        ),
        CommandSpec(
            "ring",
            "ring [normal|vibrate|silent]",
            "Ringer mode (silent needs DND access)",
            short = "Ringer mode",
            args = "normal · vibrate · silent",
            sensitive = true
        ),
        CommandSpec(
            "dnd", "dnd [on|off|alarms|none|status]", "Do Not Disturb (no args toggles; needs allow dnd)",
            short = "Do Not Disturb", args = "on · off · alarms · none · status",
            uses = listOf(
                "dnd" to "turn it on or off",
                "dnd on" to "priority only",
                "dnd alarms" to "alarms only",
                "dnd none" to "total silence",
                "dnd off" to "turn it off",
                "dnd status" to "whether it is on",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "brightness",
            "brightness [0-100|up|down|auto]",
            "Screen brightness (needs modify system settings: allow settings)",
            short = "Screen brightness",
            args = "0–100 · up · down · auto",
            uses = listOf(
                "brightness" to "the brightness now",
                "brightness <0-100>" to "set it, in percent",
                "brightness +10" to "ten percent more; brightness -10 for less",
                "brightness up" to "about 10% brighter",
                "brightness down" to "about 10% darker",
                "brightness auto" to "adaptive brightness",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "rotate",
            "rotate [on|off|status]",
            "Auto-rotate (no args toggles)",
            short = "Auto-rotate",
            args = "on · off · status",
            sensitive = true
        ),
        CommandSpec(
            "screen-timeout",
            "screen-timeout [15s|30s|1m|2m|5m|10m|30m]",
            "Screen timeout",
            short = "Screen timeout",
            args = "15s · 30s · 1m · 2m · 5m · 10m · 30m",
            sensitive = true
        ),
        CommandSpec("wifi", "wifi", "Wi-Fi panel", short = "Wi-Fi panel", sensitive = true),
        CommandSpec(
            "bt",
            "bt",
            "Bluetooth settings",
            short = "Bluetooth settings",
            aka = listOf("bluetooth"),
            sensitive = true
        ),
        CommandSpec("nfc", "nfc", "NFC panel", short = "NFC panel", sensitive = true),
        CommandSpec(
            "data",
            "data [today | yesterday | week | month]",
            "Internet / mobile data panel; with today, yesterday, week or month, the data each app used",
            short = "Mobile data panel",
            args = "today · yesterday · week · month",
            sensitive = true
        ),
        CommandSpec(
            "toggles",
            "toggles",
            "Status of every toggle (tap one to change it)",
            short = "Every toggle at a glance",
            sensitive = false
        ),
    )

    /** Command names this class handles, including aliases that help doesn't list. */
    val NAMES = SPECS.map { it.name }.toSet() + setOf("vol", "bluetooth")

    /**
     * Commands that change device or media state. Each is sensitive in its spec, so a prefix never
     * runs it. Unlike other sensitive commands, a whole line, such as `torch on`, runs without
     * Enter (InstantRun).
     */
    val WHOLE_LINE_OK = setOf(
        "media",
        "mp",
        "next",
        "prev",
        "torch",
        "volume",
        "ring",
        "dnd",
        "brightness",
        "rotate",
        "screen-timeout"
    )

    private val ARGS = mapOf(
        "media" to listOf("play", "pause", "toggle", "next", "prev", "stop"),
        "torch" to listOf("on", "off"),
        "rotate" to listOf("on", "off", "status"),
        "dnd" to listOf("on", "off", "alarms", "none", "status"),
        "ring" to listOf("normal", "vibrate", "silent"),
        "volume" to listOf("up", "down", "mute", "unmute", "0", "25", "50", "75", "100"),
        "brightness" to listOf("auto", "up", "down", "25", "50", "75", "100"),
        "screen-timeout" to listOf("15s", "30s", "1m", "2m", "5m", "10m", "30m"),
    )

    /** Argument completions for the suggestion strip: the arguments of [head] that start with [arg]. */
    fun suggest(head: String, arg: String): List<String> =
        ARGS[head].orEmpty()
            .filter { it.startsWith(arg, ignoreCase = true) && !it.equals(arg, ignoreCase = true) }
}
