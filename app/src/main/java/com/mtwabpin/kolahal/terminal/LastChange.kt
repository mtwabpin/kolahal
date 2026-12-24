// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.os.SystemClock
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.data.Changes
import com.mtwabpin.kolahal.data.Changes.Area
import com.mtwabpin.kolahal.data.Changes.Change
import com.mtwabpin.kolahal.data.Changes.Item
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderSafety

/**
 * The last change you made with a command or in Settings, which `undo` takes back ([Lab.Feature.UNDO]). It is kept in memory only.
 *
 * It is what changed while the command ran, or while Settings set it ([during], [settings]). What Kolahal changes by itself, such as a
 * shader it turns off for being slow, is not among it, so `undo` never takes that back as if it were yours.
 */
class LastChange private constructor(private val context: Context) {
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)

    /** [undone]: `undo` took it back, so [changes] is what it did, and `undo` again does the reverse. */
    private class Kept(val changes: List<Change>, val undone: Boolean, val inSettings: Boolean, val at: Long)

    private var kept: Kept? = null

    /** The command run since [kept] whose work can't be taken back, or null. */
    private var other: String? = null

    /** Runs [block], the command [line], and remembers what it changed. [typed]: not sent by a plugin. */
    fun during(line: String, typed: Boolean, block: () -> Unit) {
        if (!Lab.has(Lab.Feature.UNDO)) return block()
        val before = read()
        val was = kept
        block()
        // `undo` itself has replaced it.
        if (kept !== was || !Lab.has(Lab.Feature.UNDO)) return
        val changes = Changes.between(before, read())
        if (changes.isNotEmpty()) keep(changes, inSettings = false)
        else if (typed) changesOther(line)?.let { synchronized(this) { other = it } }
    }

    /** Runs [block], a change made on a page of Settings or in an app's sheet, and remembers it. */
    fun <T> settings(block: () -> T): T {
        if (!Lab.has(Lab.Feature.UNDO)) return block()
        val before = read()
        val result = block()
        if (Lab.has(Lab.Feature.UNDO)) Changes.between(before, read()).takeIf { it.isNotEmpty() }?.let { keep(it, inSettings = true) }
        return result
    }

    @Synchronized
    private fun keep(changes: List<Change>, inSettings: Boolean) {
        val now = SystemClock.elapsedRealtime()
        // One tap in Settings can set several, one after the other (Reset to default): they are one change.
        val same = kept?.takeIf { inSettings && it.inSettings && !it.undone && other == null && now - it.at < ONE_TAP_MS }
        val all = if (same == null) changes else Changes.joined(same.changes, changes)
        kept = all.takeIf { it.isNotEmpty() }?.let { Kept(it, undone = false, inSettings, now) }
        other = null
    }

    sealed interface Result {
        /** There is no change to take back. */
        data object Nothing : Result

        /** The last command, [name], did something `undo` can't take back. [earlier]: there is a change before it, which the next `undo` takes. */
        data class Not(val name: String, val earlier: Boolean) : Result

        /**
         * [done] is what `undo` did: each from what it was to what it is now. [again]: it brought back what an `undo` had taken away.
         * [left]: what it left alone, as it has changed since, or its app isn't there now.
         */
        data class Done(val done: List<Change>, val again: Boolean, val left: List<Item>) : Result
    }

    /** Takes back the last change; or, when `undo` was the last, brings it back. */
    @Synchronized
    fun undo(): Result {
        other?.let {
            other = null
            return Result.Not(it, earlier = kept != null)
        }
        val last = kept ?: return Result.Nothing
        val now = read()
        val (mine, left) = last.changes.partition { now[it.item] == it.new && there(it.item) }
        val done = mine.map { it.reversed() }
        done.forEach(::put)
        if (done.any { it.item.area == Area.HIDDEN || it.item.area == Area.LABEL }) AppRepository.get(context).refresh()
        kept = if (done.isEmpty()) null else Kept(done, undone = !last.undone, inSettings = false, at = 0)
        return Result.Done(done, again = last.undone, left.map { it.item })
    }

    /** Forgets it all. For the tests. */
    @Synchronized
    internal fun forget() {
        kept = null
        other = null
    }

    /** The app with [key] in the list as it shows: none of a locked private space. */
    fun appOf(key: String) = AppRepository.get(context).apps.value.firstOrNull { it.key == key }

    private fun there(item: Item) = when (item.area) {
        Area.HIDDEN, Area.LABEL -> appOf(item.name) != null
        Area.SETTING, Area.ALIAS -> true
    }

    /** The values there are now. */
    private fun read(): Map<Item, String> = buildMap {
        for (key in Keys.ALL) config.stored(key)?.let { put(Item(Area.SETTING, key.key), it) }
        prefs.hiddenKeys().forEach { put(Item(Area.HIDDEN, it), "") }
        prefs.labels().forEach { (app, label) -> put(Item(Area.LABEL, app), label) }
        val eager = prefs.eagerAliases()
        prefs.aliases().forEach { (name, expansion) -> put(Item(Area.ALIAS, name), alias(expansion, name in eager)) }
    }

    /** Gives [change]'s item its new value. */
    private fun put(change: Change) {
        val (item, _, value) = change
        when (item.area) {
            Area.SETTING -> {
                val key = Keys.byName(item.name) ?: return
                if (value == null) config.reset(key) else config.keep(key, value)
                // As `config` does: one turned off for being slow may be tried again.
                if (key == Keys.SCREEN_SHADER && config[Keys.SCREEN_SHADER] != ShaderCatalog.OFF) ShaderSafety.get(context).turnedOn()
            }

            Area.HIDDEN -> prefs.setHidden(item.name, value != null)
            Area.LABEL -> prefs.setLabel(item.name, value)
            Area.ALIAS -> prefs.setAlias(item.name, value?.drop(1), value?.let(::eager) == true)
        }
    }

    companion object : Singleton<LastChange>(::LastChange, mainOnly = true) {
        /** Settings set within this time of each other were one tap. */
        private const val ONE_TAP_MS = 500L

        /** An alias's value: whether it is eager, then what it stands for. */
        private fun alias(expansion: String, eager: Boolean) = (if (eager) "e" else "-") + expansion

        /** Whether the alias with this [value] is eager. What it stands for follows the first letter. */
        fun eager(value: String) = value.startsWith("e")

        /**
         * The commands that change things `undo` can't take back. Without them, `undo` after `todo rm 3` would take back an earlier
         * setting, as if that were what you meant.
         */
        private val OTHERS = setOf(
            "todo", "note", "notes", "remind", "timer", "alarm", "feed", "notifs", "mute", "unmute", "plugin", "shader", "widget", "clear",
            "pin", "unpin", "uninstall", "backup", "wallpaper", "volume", "brightness", "torch", "ring", "dnd", "reply", "contacts",
        )

        /** First words with which one of them only shows something. */
        private val SHOWS = setOf("ls", "list", "all", "today", "week", "find", "search", "past", "muted", "read", "info", "log")

        /** The name of the command [line] when it may have changed something `undo` can't take back. Null for one that didn't. */
        internal fun changesOther(line: String): String? {
            val (word, _, args) = CommandParsing.words(line)
            val name = InstantRun.canonical(word)
            return name.takeIf { it in OTHERS && (it == "clear" || args.isNotEmpty() && args[0].lowercase() !in SHOWS && !args[0].startsWith("#")) }
        }
    }
}
