// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.feeds.FeedUrl
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.rules.RuleText
import com.mtwabpin.kolahal.terminal.commands.FeedCommands
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the Rules page and the log say about a rule. Pure, so it is tested on the JVM (RuleWordsTest). */
object RuleWords {
    /** The hint under "Rule added", where the page isn't open already. */
    const val HINT = "'gui when' shows your rules"
    const val FULL = "There are ${RuleStore.MOST} rules already\nDelete one first"
    const val GONE = "Rule was deleted"
    const val NOT_SAVED = "Couldn't save the rule"
    const val NOT_DELETED = "Couldn't delete the rule"

    /** [time] as the clock setting has it, a full hour in its short form: `22:00`, or `10 PM` and `10:30 PM`. */
    fun clock(time: LocalTime, clock24: Boolean, locale: Locale = Locale.getDefault()): String =
        (if (!clock24 && time.minute == 0) DateTimeFormatter.ofPattern("h a", locale) else TimeFormats.clockFormat(clock24, locale)).format(time)

    /** What [rule] waits for, as its row says it: "The phone starts charging, after 10 PM". */
    fun title(rule: Rule, clock24: Boolean): String = RuleText.title(rule.on, rule.hours) { clock(it, clock24) }

    /** [title] inside a sentence: "a headset connects", but "Do Not Disturb goes on". */
    fun inside(title: String): String = if (title.startsWith("Do Not Disturb")) title else title.replaceFirstChar(Char::lowercase)

    fun added(rule: Rule, clock24: Boolean): String = "Rule added: ${inside(title(rule, clock24))}"

    fun deleted(rule: Rule, clock24: Boolean): String = "Deleted rule: ${inside(title(rule, clock24))}"

    /** When it last ran ([at]), seen from [nowMs]: "Ran today 7:15 PM", "Ran Sat 12 Dec 09:00", or "Not run yet". */
    fun ran(at: Long?, nowMs: Long, zone: ZoneId, clock24: Boolean, locale: Locale = Locale.getDefault()): String {
        if (at == null) return "Not run yet"
        val t = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day = t.toLocalDate()
        val said = if (day == today || day == today.minusDays(1)) TimeFormats.dayLabel(day, today, locale)
        else day.format(TimeFormats.dayFormat(day.year, today.year, locale))
        return "Ran $said ${TimeFormats.clockFormat(clock24, locale).format(t)}"
    }

    /** [rule] as one would type it, to copy. */
    fun typed(rule: Rule): String = "when ${RuleText.write(rule)}"

    /** Whether [rule]'s command holds a feed's name and password, which the log never has ([FeedCommands.carriesLogin]). */
    private fun carriesLogin(rule: Rule) = Chains.split(rule.run).any(FeedCommands::carriesLogin)

    /** [rule]'s command as the log may show it: a feed's address without its name and password. */
    fun command(rule: Rule): String =
        if (carriesLogin(rule)) rule.run.split(' ').joinToString(" ") { FeedUrl.shown(it) } else rule.run

    /** What Copy on a line about [rule] gives, or null when the line may not hold it. The Rules page copies any. */
    fun copied(rule: Rule): String? = if (carriesLogin(rule)) null else typed(rule)

    /**
     * The context of a line about [rule]: Copy gives it as typed. The words of a notification's rule are often
     * somebody's, so such a line stays out of backups ([LogContext.PERSONAL]).
     */
    fun context(rule: Rule): LogContext = LogContext.of(
        LogContext.COPY to copied(rule),
        LogContext.PERSONAL to if (rule.on.kind == RuleKind.NOTIFICATION && rule.on.words != null) "1" else null,
    )
}
