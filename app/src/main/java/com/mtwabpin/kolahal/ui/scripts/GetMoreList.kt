// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.ui.noMatchText
import com.mtwabpin.kolahal.ui.shaders.ShaderPage

/** The two kinds of things that are shared. [one] begins a row while both kinds show. */
internal enum class SharedKind(val label: String, val one: String) {
    PLUGIN("Plugins", "Plugin"),
    SHADER("Shaders", "Shader");

    val other: SharedKind get() = if (this == PLUGIN) SHADER else PLUGIN
}

/** Whether this is a plugin or a shader. */
internal val ScriptSources.Listed.kind: SharedKind get() = if (this is SharedShader) SharedKind.SHADER else SharedKind.PLUGIN

/**
 * Where a shared plugin or shader stands. [takenBy]: the other source its name was installed from, if that is why it is
 * taken. [taken]: why a shader's name can't be used.
 */
internal data class SharedState(val state: ScriptCatalog.State, val takenBy: String? = null, val taken: String? = null)

/**
 * A copy of it is installed: up to date, edited, with an update, or its name installed
 * from another source ([SharedState.takenBy]). A name taken by a command, an app or one of
 * your own isn't a copy of it.
 */
internal fun SharedState?.installed(): Boolean = when (this?.state) {
    ScriptCatalog.State.INSTALLED,
    ScriptCatalog.State.UPDATE_AVAILABLE,
    ScriptCatalog.State.MODIFIED -> true

    ScriptCatalog.State.NAME_TAKEN -> takenBy != null
    else -> false
}

/** The chips of Get more by where each stands. One at most is on. */
internal enum class SharedFilter(val label: String) {
    /** Every one with a copy installed: up to date, edited, with an update, or its name installed from another source. */
    INSTALLED("Installed"),

    /** Those with an update. */
    UPDATES("Updates"),

    /** Every one without a copy installed, also one that can't be: its name is taken, or it needs a newer Kolahal. */
    NOT_INSTALLED("Not installed");

    /** Whether the list shows one that stands at [state] while this is on. */
    fun keeps(state: SharedState?): Boolean = when (this) {
        INSTALLED -> state.installed()
        UPDATES -> state?.state == ScriptCatalog.State.UPDATE_AVAILABLE
        NOT_INSTALLED -> state != null && !state.installed()
    }
}

/**
 * The filters that are on. Each narrows the list; with none, all of it shows.
 * [tags]: the chips after the others, by id: what a shader is (`dark`), or a tag (`tag:rain`). All of them must match.
 */
internal data class SharedFilters(
    val kind: SharedKind? = null,
    val standing: SharedFilter? = null,
    val tags: List<String> = emptyList(),
)

/** One chip under the search. [id] tells it from the others while they come and go. A tap sets the filters to [tap]. */
internal data class SharedChip(val id: String, val label: String, val on: Boolean, val tap: SharedFilters)

/**
 * What Get more shows of [all] ([sharedList]): the rows, the chips, each with its count, and what it says when nothing is left.
 * - [states]: where each stands, by its key. They are read off the main thread. Until they are [ready], a count that
 *   depends on them isn't shown.
 * - [query]: the search ([ScriptSources.found]).
 *
 * Plain functions of these and the filters (GetMoreListTest).
 */
internal class GetMoreList(
    private val all: List<ScriptSources.Listed>,
    private val states: Map<String, SharedState>,
    private val ready: Boolean,
    private val query: String,
) {
    private val found = ScriptSources.found(all, query)

    /** The rows, in the list's order, or in the search's. Those with their key in [also] stay, whatever the filters say. */
    fun shown(filters: SharedFilters, also: Collection<String> = emptyList()): List<ScriptSources.Listed> =
        if (also.isEmpty()) found.filter { passes(it, filters) }
        else also.toSet().let { stay -> found.filter { it.key in stay || passes(it, filters) } }

    /**
     * The chips: the two kinds always, then where each stands, then what they are and their tags. A count is how many the
     * list has after a tap on it, beside the others that are on. A chip that would leave nothing is left out, unless it is
     * on, and so is Not installed while nothing is installed, as it is the whole list then.
     */
    fun chips(filters: SharedFilters): List<SharedChip> {
        val kinds = SharedKind.entries.map { k ->
            if (filters.kind == k) chip(k.name, k.label, filters, off = kept(filters, null))
            else chip(k.name, k.label, kept(filters, k))
        }
        val standing = SharedFilter.entries.mapNotNull { s ->
            val with = filters.copy(standing = s)
            when {
                filters.standing == s -> chip(s.name, s.label, with, off = filters.copy(standing = null))
                !ready || shown(with).isEmpty() -> null
                s == SharedFilter.NOT_INSTALLED && shown(filters.copy(standing = null)).none { states[it.key].installed() } -> null
                else -> chip(s.name, s.label, with)
            }
        }
        val tags = tagChips(filters).mapNotNull { (id, label) ->
            val with = filters.copy(tags = filters.tags + id)
            when {
                id in filters.tags -> chip(id, label, filters, off = filters.copy(tags = filters.tags - id))
                shown(with).isEmpty() -> null
                else -> chip(id, label, with)
            }
        }
        return kinds + standing + tags
    }

    /** One chip, with the count of what shows [with] it. One that is on has what a tap leaves, [off]. */
    private fun chip(id: String, label: String, with: SharedFilters, off: SharedFilters? = null): SharedChip {
        val counted = ready || with.standing == null
        return SharedChip(id, if (counted) "$label · ${shown(with).size}" else label, on = off != null, tap = off ?: with)
    }

    /**
     * What a shader is, as the chips of the Shaders tab say it, and the [MAX_TAGS] commonest tags: of the kind that is on,
     * those that some of them have but not all. A tag needs two. Those that are on stay.
     */
    private fun tagChips(filters: SharedFilters): List<Pair<String, String>> {
        val pool = all.filter { filters.kind == null || it.kind == filters.kind }
        fun useful(id: String) = id in filters.tags || pool.count { has(it, id) } in 1 until pool.size
        val tags = pool.flatMap { e -> e.tags.map(String::lowercase).distinct() }.groupingBy { it }.eachCount()
            .filterValues { it > 1 }.entries.sortedWith(compareBy({ -it.value }, { it.key }))
            .map { (tag, _) -> TAG + tag }.filter(::useful)
        return LOOKS.filterKeys(::useful).map { (id, look) -> id to look.chip.label } +
                tags.filterIndexed { i, id -> i < MAX_TAGS || id in filters.tags }
                    .map { it to it.removePrefix(TAG).replaceFirstChar(Char::titlecase) }
    }

    private fun has(e: ScriptSources.Listed, id: String): Boolean =
        if (id.startsWith(TAG)) e.tags.any { it.equals(id.removePrefix(TAG), ignoreCase = true) }
        else e is SharedShader && LOOKS[id]?.has?.invoke(e) == true

    private fun passes(e: ScriptSources.Listed, filters: SharedFilters): Boolean =
        (filters.kind == null || e.kind == filters.kind) &&
                (filters.standing == null || filters.standing.keeps(states[e.key])) &&
                filters.tags.all { has(e, it) }

    /** [filters] with [kind] in place of theirs. A tag that none of that kind has goes: with it, nothing could show. */
    private fun kept(filters: SharedFilters, kind: SharedKind?): SharedFilters =
        filters.copy(kind = kind, tags = filters.tags.filter { id -> all.any { (kind == null || it.kind == kind) && has(it, id) } })

    /**
     * [filters] once nothing stands where they say any more, neither a plugin nor a shader: then that filter is off, as
     * after the last update is installed. While the states are being read, all stay.
     */
    fun settled(filters: SharedFilters): SharedFilters =
        if (!ready || all.isEmpty() || filters.standing == null || all.any { filters.standing.keeps(states[it.key]) }) filters
        else filters.copy(standing = null)

    /** What a search finds of the kind that the filters leave out: "3 shaders match", and the filters that show them. Null for none. */
    fun elsewhere(filters: SharedFilters): Pair<String, SharedFilters>? {
        val kind = filters.kind?.other ?: return null
        if (query.isBlank()) return null
        val there = kept(filters, kind)
        val n = shown(there).size
        if (n == 0) return null
        val count = if (kind == SharedKind.SHADER) ScriptSources.shaderCount(n) else ScriptSources.scriptCount(n)
        return "$count ${if (n == 1) "matches" else "match"}" to there
    }

    /** What the page says when it shows no row. */
    fun nothing(filters: SharedFilters): String {
        val one = filters.kind?.one?.lowercase() ?: "plugin or shader"
        val several = filters.kind?.label?.lowercase() ?: "plugins or shaders"
        val q = query.trim()
        return when {
            filters.tags.isNotEmpty() -> noMatchText(one, q, filtered = true)
            filters.standing == null -> if (q.isEmpty()) "No $several shared yet" else noMatchText(one, q)
            filters.standing == SharedFilter.INSTALLED -> if (q.isEmpty()) "No installed $several" else noMatchText("installed $one", q)
            filters.standing == SharedFilter.UPDATES ->
                if (q.isEmpty()) "No ${filters.kind?.let { "$one " }.orEmpty()}updates" else noMatchText("$one with an update", q)

            q.isNotEmpty() -> noMatchText("$one to install", q)
            else -> if (filters.kind == null) "Everything is installed" else "All $several are installed"
        }
    }

    companion object {
        /** The most tags that get a chip; the search finds the others. */
        const val MAX_TAGS = 8

        /** What a tag's chip has before the tag, in its id. */
        private const val TAG = "tag:"

        private fun over(surface: ShaderSurface): (SharedShader) -> Boolean = { it.suits[surface] == ShaderFit.GOOD }

        /** Something a shader can be: the Shaders tab's [chip] for it, and whether a shared one is. */
        private class Look(val chip: ShaderPage.Filter, val has: (SharedShader) -> Boolean)

        /** What a shader can be, by the id of its chip, in the order of the chips. */
        private val LOOKS: Map<String, Look> = linkedMapOf(
            "dark" to Look(ShaderPage.Filter.DARK, over(ShaderSurface.DARK)),
            "light" to Look(ShaderPage.Filter.LIGHT, over(ShaderSurface.LIGHT)),
            "wallpaper" to Look(ShaderPage.Filter.WALLPAPER, over(ShaderSurface.WALLPAPER)),
            "still" to Look(ShaderPage.Filter.STILL) { !it.animated },
            "animated" to Look(ShaderPage.Filter.ANIMATED) { it.animated },
            "tilt" to Look(ShaderPage.Filter.TILT) { it.tilt },
            "adjustable" to Look(ShaderPage.Filter.ADJUSTABLE) { it.adjustable },
            "once" to Look(ShaderPage.Filter.ONCE) { it.once },
        )
    }
}

/**
 * The plugins and shaders of [sources] as one list: those of Kolahal's own together, then one source after the other, and in
 * each its plugins and its shaders together by name. Each of the lists keeps its own order.
 */
internal fun sharedList(sources: List<ScriptCatalog.Listing>): List<ScriptSources.Listed> {
    val (own, added) = sources.partition { it.source.builtIn }
    return (listOf(own) + added.map(::listOf)).flatMap { together ->
        val lists = together.flatMap { listOf<List<ScriptSources.Listed>>(it.offered, it.shaders) }.map(::ArrayDeque)
        buildList {
            while (true) add((lists.filter { it.isNotEmpty() }.minByOrNull { it.first().name } ?: break).removeFirst())
        }
    }
}

/**
 * What a row says at its end where there is nothing to tap, never cut off: "Edited", "Name taken", "Needs 1.2". Null for
 * one with a button. The full sentence is [stateLabel]'s. [requires] is its entry's.
 */
internal fun shortStateLabel(state: SharedState?, requires: String?): String? =
    when (state?.state) {
        ScriptCatalog.State.MODIFIED -> "Edited"
        ScriptCatalog.State.NAME_TAKEN -> "Name taken"
        ScriptCatalog.State.NEEDS_NEWER -> requires?.let { "Needs $it" } ?: "Needs newer"
        else -> null
    }
