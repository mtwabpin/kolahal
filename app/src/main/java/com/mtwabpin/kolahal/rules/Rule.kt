// REVIEWED: no
package com.mtwabpin.kolahal.rules

import java.time.LocalTime

/**
 * One rule of `when`: at [on], within [hours], Kolahal runs [run], a command line as it would be typed.
 * - Only you make a rule: typed, on the Rules page, or with Next time… on a line of the log. A plugin can't.
 * - [ranAt]: when it last ran, in milliseconds. Null: not yet.
 *
 * [RuleText] reads and writes it as one line, [RuleStore] keeps it.
 */
data class Rule(
    val id: Long = 0,
    val on: RuleEvent,
    val run: String,
    val hours: Hours? = null,
    val enabled: Boolean = true,
    val ranAt: Long? = null,
)

/** An app a notification comes from: its package, and its [name] as it was when the rule was made. */
data class RuleApp(val pkg: String, val name: String)

/**
 * What a rule waits for: [kind], and for a notification the [app] it is from (null: any app). With [words], only one
 * whose text has them, in any case: a notification, a todo or a reminder ([RuleKind.hasText]).
 */
data class RuleEvent(val kind: RuleKind, val app: RuleApp? = null, val words: String? = null) {
    /** Whether an event that carries [payload] is this one. Its name is [RuleKind.event] already. */
    fun fits(payload: Map<String, Any?>): Boolean {
        if (!kind.fits(payload)) return false
        if (app != null && payload["pkg"] != app.pkg) return false
        val wanted = words?.takeIf { it.isNotBlank() } ?: return true
        return listOf(payload["title"], payload["text"]).any { (it as? String)?.let(::flat)?.contains(flat(wanted), ignoreCase = true) == true }
    }

    private companion object {
        /** Every kind of space there is: a line break and one that doesn't break too, which Java's `\s` leaves out and Android's has. */
        val SPACES = Regex("[\\s\\p{Z}]+")

        /** [text] with one space for each run of them, as the log shows it: that is where the words are read and copied from. */
        fun flat(text: String) = text.replace(SPACES, " ").trim()
    }
}

/**
 * The part of the day a rule runs in: from [from] on, up to [to]. A [to] before [from] is on the next day (22:00 to 6:00).
 * Without [to] it ends at midnight: "after 22:00".
 */
data class Hours(val from: LocalTime, val to: LocalTime? = null) {
    fun has(time: LocalTime): Boolean = when {
        to == null -> time >= from
        to > from -> time >= from && time < to
        else -> time >= from || time < to
    }
}

/**
 * The events a rule can wait for, in the order they are offered.
 * - [words]: as typed after `when`.
 * - [title]: what happens, as the Rules page says it.
 * - [said]: that it happened, as the log says it when a rule runs.
 * - [event]: the event of Kolahal's that tells of it, one of [com.mtwabpin.kolahal.script.ScriptMeta.EVENTS]. Where that
 *   event has two sides, [field] of it must be [value].
 */
enum class RuleKind(
    val words: String,
    val title: String,
    val said: String,
    val event: String,
    private val field: String? = null,
    private val value: Any? = null,
) {
    HEADSET("headset", "A headset connects", "Headset connected", "headset"),
    CHARGER("charger", "The phone starts charging", "Charging", "charger"),
    UNPLUGGED("unplugged", "The phone stops charging", "Unplugged", "unplug"),
    BATTERY_LOW("battery low", "The battery gets low", "Battery low", "battery", "low", true),
    BATTERY_OK("battery ok", "The battery is no longer low", "Battery no longer low", "battery", "low", false),
    WIFI("wifi", "The phone connects to Wi-Fi", "Connected to Wi-Fi", "wifi"),
    OFFLINE("offline", "The phone goes offline", "Went offline", "offline"),
    NOTIFICATION("notification", "A notification", "Notification", "notification"),
    REMINDER("reminder", "A reminder is due", "Reminder due", "reminder"),
    TODO("todo done", "A todo is done", "Todo done", "todo"),
    UNLOCK("unlock", "You unlock the phone", "Unlocked", "unlock"),
    SCREEN_OFF("screen off", "The screen goes off", "Screen went off", "screen-off"),
    DND_ON("dnd on", "Do Not Disturb goes on", "Do Not Disturb went on", "do-not-disturb", "on", true),
    DND_OFF("dnd off", "Do Not Disturb goes off", "Do Not Disturb went off", "do-not-disturb", "on", false),
    RINGER_NORMAL("ringer normal", "The ringer goes to normal", "Ringer set to normal", "ringer", "mode", "normal"),
    RINGER_VIBRATE("ringer vibrate", "The ringer goes to vibrate", "Ringer set to vibrate", "ringer", "mode", "vibrate"),
    RINGER_SILENT("ringer silent", "The ringer goes to silent", "Ringer set to silent", "ringer", "mode", "silent"),
    POWER_SAVER_ON("power-saver on", "Power saving goes on", "Power saving went on", "power-saver", "on", true),
    POWER_SAVER_OFF("power-saver off", "Power saving goes off", "Power saving went off", "power-saver", "on", false),
    AIRPLANE_ON("airplane on", "Airplane mode goes on", "Airplane mode went on", "airplane", "on", true),
    AIRPLANE_OFF("airplane off", "Airplane mode goes off", "Airplane mode went off", "airplane", "on", false),
    VPN_ON("vpn on", "A VPN goes on", "VPN went on", "vpn", "on", true),
    VPN_OFF("vpn off", "A VPN goes off", "VPN went off", "vpn", "on", false),
    DARK_ON("dark on", "The phone's dark theme goes on", "Dark theme went on", "theme", "dark", true),
    DARK_OFF("dark off", "The phone's dark theme goes off", "Dark theme went off", "theme", "dark", false),
    RESTART("restart", "The phone has restarted", "Phone restarted", "boot");

    /** Whether it carries a text that a rule can look for words in. */
    val hasText: Boolean get() = this == NOTIFICATION || this == REMINDER || this == TODO

    /** Whether it comes from an app that a rule can name. */
    val hasApp: Boolean get() = this == NOTIFICATION

    internal fun fits(payload: Map<String, Any?>): Boolean = field == null || payload[field] == value

    companion object {
        fun named(words: String): RuleKind? = entries.firstOrNull { it.words.equals(words, ignoreCase = true) }
    }
}
