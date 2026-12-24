// LAST_UPDATED: [2026-12-25 Fri 00:26]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import java.time.LocalDate
import java.time.ZoneId

/**
 * A source of log lines, used to show only the lines from that source. It is either:
 * - one name (a script, a feed, an app's notifications), as shown at the end of each line (`· xkcd`);
 * - a whole [Kind];
 * - in a search only, the lines of one day ([OnDay]).
 *
 * `log only xkcd` filters the log. `/@xkcd words` filters a search ([LogQuery]).
 */
sealed class LogFilter {
    /** The name shown on the filter bar and in suggestions: `xkcd`, `Hacker News`, `feeds`. */
    abstract val label: String

    /** The form typed after `@` or `log only`: lowercase letters and digits only (`hackernews`). */
    abstract val word: String

    abstract fun matches(e: LogEntry): Boolean

    /**
     * A condition on the log table that every line [matches] accepts passes too, with its arguments.
     * The database leaves out most other lines with it, so they aren't read and parsed. The lines it
     * lets through are still checked with [matches]. Null when it can't narrow.
     */
    abstract val sql: Sql?

    /**
     * What is stored for this filter while it is on ([com.mtwabpin.kolahal.data.LogRepository.filter]), which [restored] reads:
     * a kind's word, or the name as typed. [Kind.LINKS] has a word of its own, as it is a kind only while Lab has it.
     */
    val kept: String
        get() = when {
            this == OfKind(Kind.LINKS) -> KEPT_LINKS
            this is OfKind -> word
            else -> label
        }

    /** A WHERE condition and its arguments. */
    data class Sql(val where: String, val args: List<String>)

    /**
     * [STARRED] means the lines you starred, of any kind ([LogEntry.starred]), and [LINKS] the lines
     * with a web address, in what they open or in their text. [former] is another word
     * that gives the kind when typed or read back from a saved filter, and isn't offered: `scripts` for [SCRIPTS].
     */
    enum class Kind(val word: String, val former: String? = null) {
        COMMANDS("commands"), SCRIPTS("plugins", former = "scripts"), FEEDS("feeds"), NOTIFICATIONS("notifications"),
        APPS("apps"), CALLS("calls"), REMINDERS("reminders"), LINKS("links"), STARRED("starred"),
    }

    data class OfKind(val kind: Kind) : LogFilter() {
        override val label get() = kind.word
        override val word get() = kind.word
        override fun matches(e: LogEntry) = when (kind) {
            Kind.STARRED -> e.starred
            Kind.LINKS -> hasLink(e)
            else -> kind in kindsOf(e)
        }

        override val sql
            get() = when (kind) {
                Kind.STARRED -> Sql("starred = 1", emptyList())
                // A script line's text can go on in its context, where JSON escapes the address's slashes.
                Kind.LINKS -> Sql(
                    "(ctx LIKE ? OR text LIKE ? OR ctx LIKE ?)",
                    listOf("%\"${LogContext.URL}\"%", "%http%://%", "%\"${LogContext.BODY}\"%http%")
                )
                Kind.FEEDS -> hasKey(com.mtwabpin.kolahal.feeds.FeedWorker.CTX_FEED)
                Kind.NOTIFICATIONS -> hasKey(com.mtwabpin.kolahal.notifications.KolahalNotificationListener.CTX_KEY)
                Kind.SCRIPTS -> Sql(
                    "(kind = ? OR ctx LIKE ?)",
                    listOf(LogKind.SCRIPT.key, "%\"${LogContext.SCRIPT}\"%")
                )
                // Most lines are commands' (anything with no other source): nothing to leave out.
                Kind.COMMANDS -> null
                else -> KIND_SOURCES.entries.firstOrNull { it.value == kind }
                    ?.let { Sql("source = ?", listOf(it.key)) }
            }
    }

    /** A script, a feed or an app: the name at the end of a line. Case and spaces are ignored. */
    data class Named(override val label: String) : LogFilter() {
        override val word get() = key(label)
        override fun matches(e: LogEntry) =
            word.isNotEmpty() && (key(e.source) == word || key(e.ctx.script) == word)

        // The letters of [word] in order, anything between them (case, spaces and signs don't count). LIKE ignores
        // case for ASCII only, so a word with other letters isn't narrowed.
        override val sql
            get() = word.takeIf { w -> w.isNotEmpty() && w.all { it.code < 128 } }?.let { w ->
                val letters = anyI(w.toList().joinToString("%"))
                Sql(
                    "(source LIKE ? OR ctx LIKE ?)",
                    listOf("%$letters%", "%\"${LogContext.SCRIPT}\":\"%$letters%")
                )
            }
    }

    /** The lines of [day], from its first moment in [zone] to its last. A search's only (`/@yesterday`): `log only` takes no day. */
    data class OnDay(val day: LocalDate, val zone: ZoneId) : LogFilter() {
        override val label get() = day.toString()
        override val word get() = day.toString()

        /** When the day starts, and when the next one does, in milliseconds. */
        val start: Long = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end: Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        override fun matches(e: LogEntry) = e.ts in start until end

        override val sql get() = Sql("(ts >= ? AND ts < ?)", listOf(start.toString(), end.toString()))
    }

    companion object {
        /** A web address in a line's text. */
        private val WEB = Regex("https?://", RegexOption.IGNORE_CASE)

        /** Whether [e] opens a link, or has a web address in its text or its body. */
        private fun hasLink(e: LogEntry): Boolean =
            e.ctx.url != null || WEB.containsMatchIn(e.text) || e.ctx.body?.let(WEB::containsMatchIn) == true

        /** Sources that are a kind of their own. Every line from such a source ends with the same word. */
        private val KIND_SOURCES = mapOf(
            "apps" to Kind.APPS,
            com.mtwabpin.kolahal.calls.CallEvents.SOURCE to Kind.CALLS,
            "remind" to Kind.REMINDERS,
        )

        fun key(name: String?): String = name.orEmpty().lowercase().filter { it.isLetterOrDigit() }

        /**
         * The LIKE pattern [pattern] with any letter where it has an i. Turkish's İ and ı are an i when case is ignored
         * here ("İnternet" is `internet`), but not to LIKE. The lines it lets through are checked as they are read.
         */
        fun anyI(pattern: String): String = pattern.replace('i', '_').replace('I', '_')

        /** A line whose context has [key] (stored as JSON, so the key is in quotes). */
        private fun hasKey(key: String) = Sql("ctx LIKE ?", listOf("%\"$key\"%"))

        /** The condition for a line of any of [filters], or null if one of them can't narrow. */
        fun sqlOfAny(filters: List<LogFilter>): Sql? {
            val each = filters.map { it.sql ?: return null }.ifEmpty { return null }
            return Sql(
                each.joinToString(" OR ", "(", ")") { "(${it.where})" },
                each.flatMap { it.args })
        }

        /** The kinds that can be asked for: [Kind.LINKS] only with Lab's search by day and kind. */
        private fun kinds(): List<Kind> = if (Lab.has(Lab.Feature.LOG_SEARCH)) Kind.entries else Kind.entries - Kind.LINKS

        /** [kept] for [Kind.LINKS]. No name is stored so: [parse] takes the `@` away. */
        private const val KEPT_LINKS = "@links"

        /** The filter that was stored as [text] ([kept]). Null for one that can't be asked for any more: `links` with Lab's switch off. */
        fun restored(text: String): LogFilter? =
            if (text == KEPT_LINKS && !Lab.has(Lab.Feature.LOG_SEARCH)) null else parse(text)

        /** Parses `xkcd`, `@feeds`, `Hacker News`. A kind's word gives that kind. Anything else is a name. */
        fun parse(text: String): LogFilter? {
            val name = text.trim().removePrefix("@").trim()
            if (key(name).isEmpty()) return null
            val word = name.lowercase()
            return kinds().firstOrNull { it.word == word || it.former == word }?.let(::OfKind) ?: Named(
                name
            )
        }

        /**
         * Returns the kinds that [e] belongs to. A line can belong to two kinds: when a command runs
         * a script, what the script logs belongs to both the script and the command ([LogContext.FROM]).
         */
        fun kindsOf(e: LogEntry): Set<Kind> {
            val ctx = e.ctx.values
            val own = when {
                com.mtwabpin.kolahal.feeds.FeedWorker.CTX_FEED in ctx -> Kind.FEEDS
                com.mtwabpin.kolahal.notifications.KolahalNotificationListener.CTX_KEY in ctx -> Kind.NOTIFICATIONS
                e.source in KIND_SOURCES -> KIND_SOURCES.getValue(e.source!!)
                e.ctx.script != null || e.kind == LogKind.SCRIPT -> Kind.SCRIPTS
                else -> null
            }
            // Commands are: typed lines, what they printed, and lines with no other source (output from before 0.4.2).
            val command =
                e.kind == LogKind.COMMAND || LogContext.FROM in ctx || (own == null && e.source == null)
            return setOfNotNull(own, Kind.COMMANDS.takeIf { command })
        }

        /** The filter for "Only …" in [e]'s long-press menu: its script, feed or app, or else its kind. */
        fun forLine(e: LogEntry): LogFilter? {
            val kinds = kindsOf(e)
            val name = e.ctx.script ?: e.source
            KIND_SOURCES[e.source]?.let { return OfKind(it) }
            return when {
                name != null && kinds.any { it == Kind.SCRIPTS || it == Kind.FEEDS || it == Kind.NOTIFICATIONS } -> Named(
                    name
                )

                Kind.COMMANDS in kinds -> OfKind(Kind.COMMANDS)
                else -> null
            }
        }

        /** Returns the kinds, then [names] (the log's sources, newest first), that start with [typed]. */
        fun suggestions(typed: String, names: List<String>): List<LogFilter> {
            val start = key(typed)
            val kinds = kinds().map(::OfKind)
            val named = names.filter { key(it).isNotEmpty() && it !in KIND_SOURCES }.map(::Named)
            return (kinds + named).filter { it.word.startsWith(start) }.distinctBy { it.word }
        }
    }
}
