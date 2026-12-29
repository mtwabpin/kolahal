// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleText
import com.mtwabpin.kolahal.terminal.commands.AppCommands
import java.time.LocalTime

/**
 * A rule while its sheet is open: Next time… on a line, Add rule, or Edit.
 * - [id]: the rule being edited, null for a new one.
 * - [app], [words]: kept while another event is picked, so going back to a notification has them again.
 * - [about]: the title of the notification that Next time… was tapped on, for the chips that say or remind of it. The
 *   words in the field may be only a part of it.
 * - [next]: whether Next time… made it, which names the sheet.
 */
data class RuleDraft(
    val id: Long? = null,
    val kind: RuleKind = RuleKind.HEADSET,
    val app: RuleApp? = null,
    val words: String = "",
    val run: String = "",
    val hours: Hours? = null,
    val about: String? = null,
    val next: Boolean = false,
) {
    /** What it waits for: the app and the words only where the event has them. */
    val on: RuleEvent
        get() = RuleEvent(kind, app.takeIf { kind.hasApp }, words.trim().takeIf { kind.hasText && it.isNotEmpty() })

    /** The rule it makes, with id 0 when it is a new one. */
    val rule: Rule get() = Rule(id = id ?: 0, on = on, run = run.trim(), hours = hours)

    /** The rule as one would type it, as far as it goes: `when headset:` before there is a command. */
    val typed: String get() = "when ${RuleText.event(on, hours)}: ${run.trim()}".trim()

    /** It as plain strings, for an activity's saved state. [restored] reads them. */
    fun saved(): ArrayList<String?> = arrayListOf(
        id?.toString(), kind.name, app?.pkg, app?.name, words, run, hours?.from?.toString(), hours?.to?.toString(), about, next.toString(),
    )

    companion object {
        /** The longest text its fields take. */
        const val MAX_WORDS = 200
        const val MAX_RUN = 2_000

        /** The sheet for [rule], to change it. */
        fun of(rule: Rule): RuleDraft =
            RuleDraft(id = rule.id, kind = rule.on.kind, app = rule.on.app, words = rule.on.words.orEmpty(), run = rule.run, hours = rule.hours)

        /** What [saved] kept, or null when it can't be read. */
        fun restored(from: List<String?>): RuleDraft? = runCatching {
            RuleDraft(
                id = from[0]?.toLong(),
                kind = RuleKind.valueOf(from[1]!!),
                app = from[2]?.let { RuleApp(it, from[3] ?: it) },
                words = from[4].orEmpty(),
                run = from[5].orEmpty(),
                hours = from[6]?.let { Hours(LocalTime.parse(it), from[7]?.let(LocalTime::parse)) },
                about = from[8],
                next = from[9].toBoolean(),
            )
        }.getOrNull()
    }
}

/**
 * The commands that the sheet's chips write, and how one goes into the field. The text of a notification is written
 * into a command only here, by your tap, where you see it before the rule is added: without what would end the command or
 * start another ([plain]). An event's own text never is.
 */
object RuleCommands {
    const val RING_NORMAL = "ring normal"
    const val DND_ON = "dnd on"
    const val TORCH_ON = "torch on"

    /** The most characters of a notification's title that a command takes. */
    private const val MAX_TITLE = 100
    private val SPACES = Regex("\\s+")
    private val ANDS = Regex("&{2,}")
    private val OPENING_QUOTES = Regex("(^| )'+")

    /** [run] with [command] in it: alone in an empty field, else after `&&`. One that is there already isn't written twice. */
    fun with(run: String, command: String): String {
        val now = run.trim().removeSuffix(Chains.AND).trimEnd()
        return when {
            now.isEmpty() -> command
            command in Chains.split(now) -> run
            else -> "$now ${Chains.AND} $command"
        }
    }

    fun speak(draft: RuleDraft): String = "tts \"${title(draft)}\""

    fun remind(draft: RuleDraft): String = "remind 10m ${title(draft)}"

    /** The line that opens [app], one of [apps]: by its name, or its package where that doesn't name it alone, and its profile's flag. */
    fun open(app: AppEntry, apps: List<AppEntry>): String {
        val shared = apps.any { it.pkg != app.pkg && it.label.equals(app.label, ignoreCase = true) }
        // `open maps:home` starts an app's shortcut.
        val name = if (shared || ':' in app.label) app.pkg else AppCommands.nameOf(app.label.lowercase(), app.pkg)
        val kind = app.profile.kind
        val flagged = kind != ProfileKind.PERSONAL || apps.any { it.pkg == app.pkg && it.profile.kind != ProfileKind.PERSONAL }
        return "open $name" + if (flagged) " ${kind.flag}" else ""
    }

    /** What Speak it says and Remind me reminds of: the notification's title, else the words, else whose it is. */
    private fun title(draft: RuleDraft): String =
        listOf(draft.about.orEmpty(), draft.words, "A notification" + draft.app?.let { " from ${it.name}" }.orEmpty(), "A notification")
            .firstNotNullOf { plain(it).ifEmpty { null } }

    /** [text] as words that stay one argument of one command: no double quotes, `|` or `&&`, and no word that opens a quote. */
    internal fun plain(text: String): String = text.takeWhole(MAX_TITLE)
        .replace("\"", "").replace('|', ' ').replace(ANDS, "&").replace(SPACES, " ")
        .replace(OPENING_QUOTES, "$1").replace(SPACES, " ").trim()
}
