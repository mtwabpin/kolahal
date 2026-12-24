// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.terminal.commands.AliasCommands
import com.mtwabpin.kolahal.terminal.commands.Aliases

/**
 * What `gui alias` reads and changes: your aliases, by the same rules as the `alias` command
 * ([Aliases.define]). [com.mtwabpin.kolahal.apps.AppPrefs] keeps them.
 */
class AliasEditing(context: Context) {
    private val prefs = AppPrefs.get(context)
    private val conf = Config.get(context)
    private val lastChange = LastChange.get(context)

    /** One alias: its [name], what it stands for, as written, and whether it is [eager]. */
    data class Row(val name: String, val expansion: String, val eager: Boolean)

    /** Every alias, A–Z. */
    fun rows(): List<Row> {
        val eager = prefs.eagerAliases()
        return prefs.aliases().map { (name, expansion) -> Row(name, expansion, name in eager) }
    }

    /**
     * Whether [name] may stand for [expansion] ([Aliases.define]); [editing] is the alias being
     * changed, null for a new one. Its old name doesn't count when the loop check reads the others.
     * A misspelt [Aliases.EAGER] as the last word is refused, as `alias` refuses it ([Aliases.misspelt]).
     */
    fun check(name: String, expansion: String, eager: Boolean, editing: String?): Aliases.Request {
        expansion.trim().substringAfterLast(' ').takeIf(Aliases::misspelt)?.let { return Aliases.Request.UnknownOption(it) }
        return Aliases.define(name.trim().lowercase(), expansion, eager, TtyCommands.reserved(conf)) {
            if (it == editing) null else prefs.alias(it)
        }
    }

    /** What is wrong with [request], in the words the `alias` command uses, one line; null when nothing is. */
    fun problem(request: Aliases.Request): String? = when (request) {
        is Aliases.Request.Define, Aliases.Request.ShowAll, is Aliases.Request.Show -> null
        Aliases.Request.Usage -> "A name and an expansion are needed"
        is Aliases.Request.BadName -> "One word, without spaces or ="
        is Aliases.Request.BuiltIn -> AliasCommands.builtIn(request.name).replace("\n", ". ")
        is Aliases.Request.Loop -> AliasCommands.loop(request).replace("\n", ". ")
        is Aliases.Request.UnknownOption -> AliasCommands.unknownOption(request.word).replace("\n", ". ")
    }

    /** Whether an alias called [name] exists already. */
    fun exists(name: String): Boolean = prefs.alias(name.trim().lowercase()) != null

    /** Saves [define]. An alias renamed from [old] leaves its old name. */
    fun save(define: Aliases.Request.Define, old: String?) = lastChange.settings {
        if (old != null && old != define.name) prefs.setAlias(old, null)
        prefs.setAlias(define.name, define.expansion, define.eager)
    }

    fun setEager(row: Row, on: Boolean) = lastChange.settings { prefs.setAlias(row.name, row.expansion, on) }

    fun remove(row: Row) = lastChange.settings { prefs.setAlias(row.name, null) }

    /** Puts [row] back as it was, for Undo. */
    fun restore(row: Row) = lastChange.settings { prefs.setAlias(row.name, row.expansion, row.eager) }
}
