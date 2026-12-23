// LAST_UPDATED: [2026-12-23 Wed 09:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderSuits
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.SharedShader

/**
 * The chips of Get more shaders after those of where each stands: what the shaders are, in the words of the Shaders
 * tab's own chips ([ShaderPage.Filter]), then the tags most of them share. Several can be chosen, and a shader must
 * pass them all. Plain functions (SharedShaderChipsTest).
 */
internal object SharedShaderChips {
    /** One chip. [id] is kept while the page is. */
    class Chip(val id: String, val label: String, val keeps: (SharedShader) -> Boolean)

    /** The most tags that get a chip; the search finds the others. */
    const val MAX_TAGS = 8

    private fun over(surface: ShaderSurface): (SharedShader) -> Boolean = { it.suits[surface] == ShaderFit.GOOD }

    private val KINDS = listOf(
        Chip("dark", ShaderPage.Filter.DARK.label, over(ShaderSurface.DARK)),
        Chip("light", ShaderPage.Filter.LIGHT.label, over(ShaderSurface.LIGHT)),
        Chip("wallpaper", ShaderPage.Filter.WALLPAPER.label, over(ShaderSurface.WALLPAPER)),
        Chip("still", ShaderPage.Filter.STILL.label) { !it.animated },
        Chip("animated", ShaderPage.Filter.ANIMATED.label) { it.animated },
        Chip("tilt", ShaderPage.Filter.TILT.label) { it.tilt },
        Chip("adjustable", ShaderPage.Filter.ADJUSTABLE.label) { it.adjustable },
        Chip("once", ShaderPage.Filter.ONCE.label) { it.once },
    )

    /**
     * The chips for the shaders [all]: a kind or a tag that some of them have, but not all, as a chip that keeps every
     * shader does nothing. A tag needs two shaders; the commonest come first. Those [picked] stay.
     */
    fun of(all: List<SharedShader>, picked: Collection<String> = emptyList()): List<Chip> {
        fun useful(c: Chip) = c.id in picked || all.count(c.keeps).let { it > 0 && it < all.size }
        val tags = all.flatMap { e -> e.tags.map(String::lowercase).distinct() }.groupingBy { it }.eachCount()
            .filterValues { it > 1 }.entries.sortedWith(compareBy({ -it.value }, { it.key }))
            .map { (tag, _) -> Chip("tag:$tag", tag.replaceFirstChar(Char::titlecase)) { e -> e.tags.any { it.equals(tag, ignoreCase = true) } } }
            .filter(::useful)
        return KINDS.filter(::useful) + tags.filterIndexed { i, c -> i < MAX_TAGS || c.id in picked }
    }

    /** Whether [e] passes every chip of [chips] that is [picked]. */
    fun keeps(e: SharedShader, chips: List<Chip>, picked: Collection<String>): Boolean =
        chips.all { it.id !in picked || it.keeps(e) }

    /**
     * The chips to show, each with how many of [found] the list has once it is on, beside the others [picked]. One that
     * would leave nothing is left out, unless it is chosen.
     */
    fun counted(chips: List<Chip>, found: List<SharedShader>, picked: Collection<String>): List<Pair<Chip, Int>> {
        val passing = found.filter { keeps(it, chips, picked) }
        return chips.map { it to passing.count(it.keeps) }.filter { (c, count) -> count > 0 || c.id in picked }
    }

    /** What the list says when it shows no shader with chips of these on, and the search [query]. */
    fun noMatch(query: String): String =
        query.trim().let { if (it.isEmpty()) "No shader matches the filters" else "No shader matches “$it” and the filters" }

    /** What a shader works well over, on its sheet: "a dark theme, a light theme". Null when nothing is said. */
    fun worksWellOver(suits: Map<ShaderSurface, ShaderFit>): String? =
        ShaderSuits.HOME.filter { suits[it] == ShaderFit.GOOD }.takeIf { it.isNotEmpty() }
            ?.joinToString(", ") { "a ${it.label.lowercase()}" }
}
