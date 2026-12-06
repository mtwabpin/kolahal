// LAST_UPDATED: [2026-11-30 Mon 18:20]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

/**
 * Every Material Symbols Rounded icon, by Google's name, for a widget's `icon`, from the font in the
 * app's assets ([FOLDER], made by tools/material-symbols.sh).
 * - `rocket_launch` is the outline icon, `rocket_launch.fill` the filled one ([FILL]). Google's
 *   names are lower-case letters, digits and underscores, never a dot, so no name ends in `.fill`.
 * - A built-in name ([WidgetIcons.NAMES]) keeps its own drawable: `home` is Kolahal's, not the
 *   font's. Only other names are drawn from the font (`home.fill` is the font's).
 * - The names are read once, when first asked for, from what [install] gives. Pure: the app
 *   installs the asset's text (LauncherApp), a test installs its own. Until then there are none.
 */
object MaterialSymbols {
    /** The filled form of an icon: its name and this. */
    const val FILL = ".fill"

    /** The longest name, with [FILL]: Google's longest is 43 characters. */
    const val MAX_NAME = 48

    /** The assets, as tools/material-symbols.sh writes them. */
    const val FOLDER = "material-symbols"
    const val NAMES_FILE = "$FOLDER/codepoints.txt"
    const val OUTLINE_FILE = "$FOLDER/outline.ttf"
    const val FILLED_FILE = "$FOLDER/filled.ttf"

    /** An icon of the font: its character, outline or [filled]. */
    data class Glyph(val codepoint: Int, val filled: Boolean) {
        val text: String get() = String(Character.toChars(codepoint))
    }

    /** Google's codepoints file, "name hex" on each line, as a map. Lines that aren't so are left out. */
    fun parse(text: String): Map<String, Int> = buildMap {
        text.lineSequence().forEach { line ->
            val parts = line.trim().split(' ')
            if (parts.size == 2 && parts[0].isNotEmpty()) parts[1].toIntOrNull(16)?.let { put(parts[0], it) }
        }
    }

    private val lock = Any()
    private var source: () -> String? = { null }

    @Volatile
    private var loaded: Map<String, Int>? = null

    @Volatile
    private var sorted: List<String>? = null

    @Volatile
    private var listed: List<String>? = null

    /** Where the names come from: the codepoints file's text, or null when it can't be read. */
    fun install(source: () -> String?) = synchronized(lock) {
        this.source = source
        loaded = null
        sorted = null
        listed = null
    }

    private fun names(): Map<String, Int> = loaded ?: synchronized(lock) {
        loaded ?: (runCatching { source() }.getOrNull()?.let(::parse).orEmpty()).also { loaded = it }
    }

    /** Reads the names now, off the main thread, so that the first widget's check needn't. */
    fun preload() {
        names()
    }

    /**
     * Every name of the font, A to Z, leaving out the built-in ones ([WidgetIcons.NAMES]), as the
     * script editor's reference lists them after those.
     */
    fun all(): List<String> = listed ?: names().keys.filterNot(WidgetIcons::isBuiltIn).sorted().also { listed = it }

    /** The font's icon [icon] names, or null: for a built-in name, or a name the font hasn't. */
    fun glyph(icon: String): Glyph? {
        if (WidgetIcons.isBuiltIn(icon)) return null
        val filled = icon.endsWith(FILL)
        val name = if (filled) icon.dropLast(FILL.length) else icon
        return names()[name]?.let { Glyph(it, filled) }
    }

    /** Whether [icon] is the font's: [glyph] has it. */
    fun isName(icon: String): Boolean = glyph(icon) != null

    /**
     * The font's names that start with [typed], A to Z, at most [cap], leaving out the built-in
     * ones. A whole name offers its filled form. Nothing for an empty [typed]: there are thousands.
     */
    fun suggest(typed: String, cap: Int): List<String> {
        if (typed.isEmpty() || cap <= 0) return emptyList()
        val filled = if (isName(typed) && !typed.endsWith(FILL)) listOf(typed + FILL) else emptyList()
        val all = sorted ?: names().keys.sorted().also { sorted = it }
        return (filled + all.asSequence()
            .filter { it.startsWith(typed) && it != typed && !WidgetIcons.isBuiltIn(it) }
            .take(cap))
            .take(cap)
    }
}
