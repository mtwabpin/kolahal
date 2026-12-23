// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.shader.SharedShader

/**
 * What installing a [StarterSet] does on this phone: the [plugins] and the [shader] (null: not that) that come, and whether
 * its shader is turned on over home ([use]). What a person has already stays as it is, whatever its version or source.
 */
data class SetPlan(val plugins: List<ScriptCatalog.Entry>, val shader: SharedShader?, val use: Boolean) {
    /** What comes, in the order it is installed. */
    val items: List<ScriptSources.Listed> get() = buildList {
        addAll(plugins)
        if (shader != null) add(shader)
    }

    /** Nothing of the set is left to install, so there is nothing to offer. */
    val nothing: Boolean get() = plugins.isEmpty() && shader == null

    companion object {
        /** Those with which a set's shader is on the phone, and is that source's. */
        private val HERE = setOf(ScriptCatalog.State.INSTALLED, ScriptCatalog.State.UPDATE_AVAILABLE, ScriptCatalog.State.MODIFIED)

        /**
         * The plan for [set]:
         * - [state]: where each of its plugins and its shader stands; null while that isn't known, and then it doesn't come.
         * - [inUse]: a shader is set over home already. Then it stays, and the set's isn't turned on.
         * - [draws]: this phone can draw shaders. On one that can't, the set is its plugins alone.
         */
        fun of(set: StarterSet, inUse: Boolean, draws: Boolean, state: (ScriptSources.Listed) -> ScriptCatalog.State?): SetPlan {
            val shader = state(set.shader)
            val comes = draws && shader == ScriptCatalog.State.NOT_INSTALLED
            return SetPlan(
                plugins = set.plugins.filter { state(it) == ScriptCatalog.State.NOT_INSTALLED },
                shader = set.shader.takeIf { comes },
                use = draws && !inUse && (comes || shader in HERE),
            )
        }
    }
}

/** Installs several things as one: all of them, or none. */
internal object AllOrNothing {
    /**
     * [fetch]es each of [items] before anything is changed, so a download that fails changes nothing. Then [put]s them, one
     * after the other. When one can't be put, those before it are taken back, the last first, and the error is thrown.
     * Returns what each [put] gave, for an Undo.
     */
    suspend fun <I, F, P> run(items: List<I>, fetch: suspend (I) -> F, put: (I, F) -> P, takeBack: (P) -> Unit): List<P> {
        val fetched = items.map { it to fetch(it) }
        val done = ArrayList<P>()
        try {
            for ((item, files) in fetched) done += put(item, files)
        } catch (e: Exception) {
            // One that can't be taken back doesn't keep the others here.
            done.asReversed().forEach { runCatching { takeBack(it) } }
            throw e
        }
        return done
    }
}
