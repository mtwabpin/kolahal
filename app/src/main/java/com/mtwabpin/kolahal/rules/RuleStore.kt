// REVIEWED: no
package com.mtwabpin.kolahal.rules

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Your rules ([Rule]), in the order they were made. In the main process only.
 *
 * They are one list in [Stores.RULES], each as its line ([RuleText]) with the package of its app beside it: a line names
 * the app as you do. When each last ran is a value of its own, as it changes far more often.
 */
class RuleStore private constructor(context: Context) {
    private val prefs = Stores.RULES.open(context)

    /** The rows this version can't read, from a newer Kolahal: they are written back as they are. */
    private var unread = emptyList<Map<*, *>>()
    private val _rules = MutableStateFlow(read())

    val rules: StateFlow<List<Rule>> = _rules.asStateFlow()

    fun all(): List<Rule> = _rules.value

    fun byId(id: Long): Rule? = all().firstOrNull { it.id == id }

    /** Adds [rule] at the end and returns it with its id. Null when there are [MOST] already. One that couldn't be read back is refused ([check]). */
    @Synchronized
    fun add(rule: Rule): Rule? {
        check(rule)
        val now = all()
        if (now.size >= MOST) return null
        // Never an id that was used: what a rule left running still names it.
        val id = maxOf(prefs.getLong(LAST_ID, 0), now.maxOfOrNull { it.id } ?: 0) + 1
        val added = rule.copy(id = id, ranAt = null)
        prefs.edit { putLong(LAST_ID, id) }
        write(now + added)
        return added
    }

    /** Puts [rule] in place of the one with its id. False when that is gone. */
    @Synchronized
    fun replace(rule: Rule): Boolean {
        check(rule)
        return change(rule.id) { rule.copy(ranAt = it.ranAt) }
    }

    private fun check(rule: Rule) = require(kept(rule)) { "This rule can't be kept: ${RuleText.event(rule.on, rule.hours)}" }

    /** A rule is stored as its line, so one whose line reads as something else would be gone after the next start. */
    private fun kept(rule: Rule) = fromJson(toJson(listOf(rule))) == listOf(rule.copy(ranAt = null))

    @Synchronized
    fun setEnabled(id: Long, on: Boolean): Boolean = change(id) { it.copy(enabled = on) }

    /** Turns those of [ids] on or off, in one write that is on the storage when this returns. Returns the ones it changed. */
    @Synchronized
    fun setEnabled(ids: Collection<Long>, on: Boolean): List<Long> {
        val now = all()
        val changed = now.filter { it.id in ids && it.enabled != on }.map { it.id }
        if (changed.isNotEmpty()) write(now.map { if (it.id in changed) it.copy(enabled = on) else it }, atOnce = true)
        return changed
    }

    /**
     * Gives the rules that run a command of [lines] what it stands for there, in one write that is on the storage when this
     * returns: a plugin has another name. A rule that couldn't be kept so stays as it is.
     */
    @Synchronized
    fun rewrite(lines: Map<String, String>) {
        val now = all()
        val next = now.map { r -> lines[r.run]?.let { r.copy(run = it) }?.takeIf(::kept) ?: r }
        if (next != now) write(next, atOnce = true)
    }

    /** Deletes it, and returns what [putBack] needs to undo that. Null when it is gone. */
    @Synchronized
    fun delete(id: Long): Deleted? {
        val now = all()
        val at = now.indexOfFirst { it.id == id }
        if (at < 0) return null
        write(now - now[at])
        prefs.edit { remove(RAN + id) }
        return Deleted(now[at], at)
    }

    class Deleted(val rule: Rule, val at: Int)

    @Synchronized
    fun putBack(deleted: Deleted) {
        val now = all()
        if (now.any { it.id == deleted.rule.id }) return
        deleted.rule.ranAt?.let { ran -> prefs.edit { putLong(RAN + deleted.rule.id, ran) } }
        write(now.toMutableList().apply { add(deleted.at.coerceAtMost(size), deleted.rule) })
    }

    /** The rule [id] ran at [at]. */
    @Synchronized
    fun ran(id: Long, at: Long) {
        if (byId(id) == null) return
        prefs.edit { putLong(RAN + id, at) }
        _rules.value = all().map { if (it.id == id) it.copy(ranAt = at) else it }
    }

    /** Reads them again, after a restore wrote the file. */
    @Synchronized
    fun reload() {
        _rules.value = read()
    }

    private fun change(id: Long, to: (Rule) -> Rule): Boolean {
        val now = all()
        if (now.none { it.id == id }) return false
        write(now.map { if (it.id == id) to(it) else it })
        return true
    }

    private fun write(rules: List<Rule>, atOnce: Boolean = false) {
        prefs.edit(commit = atOnce) { putString(LIST, toJson(rules, unread)) }
        _rules.value = rules
    }

    private fun read(): List<Rule> = fromJson(runCatching { prefs.getString(LIST, null) }.getOrNull()) { unread = it }
        .map { r -> r.copy(ranAt = runCatching { prefs.getLong(RAN + r.id, 0) }.getOrDefault(0).takeIf { it > 0 }) }

    companion object : Singleton<RuleStore>(::RuleStore, mainOnly = true) {
        /** The most rules there can be. */
        const val MOST = 100

        /** The key of the list in [Stores.RULES]. */
        const val LIST = "rules"
        private const val LAST_ID = "last"
        private const val RAN = "ran:"

        /**
         * What is worth a look after a backup file was imported: one line for each rule it brought that is on, such as
         * `when headset: open music`, whatever it runs, as a rule runs by itself. One that was there [before], with the same
         * event and command, is yours and isn't listed.
         */
        fun review(before: List<Rule>, after: List<Rule>): List<String> {
            // The package too: a line names an app as you do, and two apps may have one name.
            fun same(r: Rule) = RuleText.write(r) to r.on.app?.pkg
            val mine = before.map(::same).toSet()
            // The event and the command are cut each on its own, so that a long event never hides what the rule runs.
            return after.filter { it.enabled && same(it) !in mine }.map { r ->
                "${RuleText.WHEN} ${short(RuleText.event(r.on, r.hours), MAX_EVENT)}: ${short(r.run, MAX_COMMAND)}"
            }
        }

        private fun short(text: String, most: Int) = if (text.length > most) text.takeWhole(most - 1) + "…" else text

        /** The most characters that [review] shows of an event, and of a command. */
        private const val MAX_EVENT = 60
        private const val MAX_COMMAND = 100

        /** [rules] as they are stored, and after them the rows [unread] that [fromJson] couldn't read. */
        internal fun toJson(rules: List<Rule>, unread: List<Map<*, *>> = emptyList()): String = Json.stringify(rules.map { r ->
            listOfNotNull(
                "id" to r.id,
                "line" to RuleText.write(r),
                r.on.app?.let { "pkg" to it.pkg },
                r.on.app?.let { "app" to it.name },
                // As they are: a line can't hold both kinds of quotes.
                r.on.words?.let { "words" to it },
                "on" to r.enabled,
            ).toMap()
        } + unread)

        /** The rules of [text]. The rows that can't be read, from a newer Kolahal or a changed file, go to [unread]. */
        internal fun fromJson(text: String?, unread: (List<Map<*, *>>) -> Unit = {}): List<Rule> {
            val rows = text?.let { runCatching { Json.parse(it) as? List<*> }.getOrNull() }.orEmpty().filterIsInstance<Map<*, *>>()
            val read = rows.map { it to rule(it) }
            unread(read.filter { it.second == null }.take(MOST).map { it.first })
            return read.mapNotNull { it.second }.distinctBy { it.id }
        }

        private fun rule(row: Map<*, *>): Rule? {
            val id = (row["id"] as? Number)?.toLong() ?: return null
            val app = (row["pkg"] as? String)?.let { RuleApp(it, row["app"] as? String ?: it) }
            val rule = (RuleText.read(row["line"] as? String ?: return null) { app } as? RuleText.Read.Ok)?.rule ?: return null
            return rule.copy(id = id, enabled = row["on"] != false, on = rule.on.copy(words = row["words"] as? String ?: rule.on.words))
        }
    }
}
