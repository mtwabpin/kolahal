// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.shader.SharedShader

/**
 * A starter set of a source: a shader and a few plugins that go together, all of the same list, to install at once.
 * [lines] are what home could show with them, for the set's picture: a line that begins with `$ ` is a command.
 */
data class StarterSet(
    val name: String,
    val title: String,
    val desc: String,
    val shader: SharedShader,
    val plugins: List<ScriptCatalog.Entry>,
    val lines: List<String>,
    /** The name of the source that has it ([ScriptSources.Source.name]). */
    val source: String,
) {
    val key: String get() = "set $source/$name"
}

/**
 * The sets in the sources' lists: the optional `sets` of an index.json, beside its `scripts` and `shaders`. What a set has is
 * decided there, so a set can change without a new version of the app, and a list without sets shows nothing of them.
 *
 * Plain Kotlin, so the JVM tests check it (StarterSetsTest). [ScriptCatalog] reads the lists.
 */
object StarterSets {
    /** The most sets of one source, plugins of one set, and lines of its picture with their characters. */
    const val MAX_SETS = 8
    const val MAX_PLUGINS = 6
    const val MAX_LINES = 8
    const val MAX_LINE = 48

    /**
     * The sets of an index's `sets` value ([list]), of the [plugins] and [shaders] of the same list, for the version
     * [kolahal]. Null, or anything that isn't a list, is no sets. A set is left out whole, as a part of it isn't what it says:
     * - when it has no name or title, or its name is there twice;
     * - when its shader or one of its plugins isn't in the list, or needs a newer Kolahal;
     * - when its shader is a one-off, which can't be on over home.
     */
    fun parse(list: Any?, plugins: List<ScriptCatalog.Entry>, shaders: List<SharedShader>, kolahal: String): List<StarterSet> {
        fun works(e: ScriptSources.Listed) = e.requires?.let { ScriptMeta.isNewer(it, kolahal) } != true
        return (list as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().mapNotNull { m ->
            fun str(key: String) = ScriptCatalog.listText(m[key])
            fun names(key: String) = (m[key] as? List<*>).orEmpty().map { it.toString() }
            val name = str("name")?.takeIf(ScriptNames.NAME::matches) ?: return@mapNotNull null
            val shader = shaders.firstOrNull { it.name == m["shader"] }?.takeIf { !it.once && works(it) } ?: return@mapNotNull null
            val wanted = names("plugins").distinct().takeIf { it.size in 1..MAX_PLUGINS } ?: return@mapNotNull null
            StarterSet(
                name = name,
                title = str("title") ?: return@mapNotNull null,
                desc = str("desc").orEmpty(),
                shader = shader,
                plugins = wanted.map { p -> plugins.firstOrNull { it.name == p && !it.isTemplate && works(it) } ?: return@mapNotNull null },
                lines = names("lines").mapNotNull { ScriptCatalog.listText(it) }.take(MAX_LINES).map { it.take(MAX_LINE) },
                source = shader.source,
            )
        }.distinctBy { it.name }.take(MAX_SETS)
    }
}
