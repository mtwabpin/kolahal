/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.widgets

/**
 * The icons a widget can name: `icon = "sun"` draws a line icon in the card's color, where an
 * emoji keeps its own colors. Pure: the drawables are in the ui layer (`widgetIconDrawable`).
 * - A name is lower case. An `icon` that is a name from [NAMES] is that icon. Any other text of up
 *   to 4 characters is drawn as it is: an emoji or a letter.
 * - The icons are Material Symbols Rounded (Apache License 2.0), in `res/drawable/wi_<name>.xml`.
 * - A name, once here, stays: a script may use it. New names can be added.
 * - The debug build also takes any Material Symbols name ([MaterialSymbols]), drawn from a font.
 *   A built-in name keeps priority. The release build has no font: only [NAMES] are names there.
 */
object WidgetIcons {
    /** The names in groups, as the script editor's reference and the scripting guide show them. */
    val GROUPS: List<Pair<String, List<String>>> = listOf(
        "Weather" to listOf(
            "sun",
            "moon",
            "cloud",
            "rain",
            "snow",
            "storm",
            "wind",
            "fog",
            "temp",
            "drop"
        ),
        "Time" to listOf("alarm", "timer", "clock", "calendar", "bell"),
        "Home and device" to listOf(
            "home",
            "work",
            "lock",
            "unlock",
            "wifi",
            "battery",
            "bolt",
            "torch",
            "phone",
            "dnd"
        ),
        "People and talk" to listOf("person", "people", "mail", "chat", "quote"),
        "Media" to listOf("music", "play", "pause", "news", "book", "feed"),
        "Signs" to listOf(
            "heart",
            "star",
            "check",
            "flag",
            "fire",
            "leaf",
            "trophy",
            "ball",
            "cricket"
        ),
        "Money and charts" to listOf("money", "cart", "chart", "up", "down", "parcel", "gift"),
        "Going places" to listOf("car", "bus", "train", "plane", "walk", "pin", "globe", "coffee"),
        "Work" to listOf("code", "bug", "link"),
    )

    /** Every icon name: the names of all [GROUPS]. */
    val NAMES: List<String> = GROUPS.flatMap { it.second }

    private val SET = NAMES.toHashSet()

    /** Whether [icon] is one of the built-in icons, [NAMES]: those have a drawable. */
    fun isBuiltIn(icon: String): Boolean = icon in SET

    /** Whether [icon] names one of the icons: a built-in one, or in the debug build the font's ([MaterialSymbols]). */
    fun isName(icon: String): Boolean = isBuiltIn(icon) || MaterialSymbols.isName(icon)

    /** A word that looks like an icon name: lower-case letters, perhaps with a hyphen. */
    private val NAME_LIKE = Regex("[a-z]+(-[a-z]+)*")

    /** With the font ([MaterialSymbols]), its names too: letters, digits and underscores, perhaps with `.fill` (or a typo of it). */
    private val SYMBOL_LIKE = Regex("[a-z][a-z0-9]*([_-][a-z0-9]+)*(\\.[a-z]+)?")

    /** Whether [icon] looks like a name but is none: a typo, such as "sunn". Such an icon is an error. */
    fun looksLikeName(icon: String): Boolean =
        icon.length > 4 && !isName(icon) &&
            (NAME_LIKE.matches(icon) || (MaterialSymbols.present() && SYMBOL_LIKE.matches(icon)))

    /** The longest icon name: a built-in one is short, and the font's ([MaterialSymbols]) longer. */
    fun maxName(builtIn: Int): Int = if (MaterialSymbols.present()) maxOf(builtIn, MaterialSymbols.MAX_NAME) else builtIn

    /**
     * Whether a script's `@option` [name] takes an icon, so the places that set it offer the names
     * ([suggest]): `icon`, or a name that ends in it (`left_icon`, `leftIcon`), perhaps with a number
     * after (`icon2`). `lexicon` is none. A script reads such an option as `icon = options.icon`.
     */
    fun isIconOption(name: String): Boolean {
        val n = name.trimEnd { it.isDigit() }
        return n.equals("icon", ignoreCase = true) || n.endsWith("_icon", ignoreCase = true) ||
            (n.length > 4 && n.endsWith("Icon"))
    }

    /**
     * The names to offer for what is [typed] in an icon's box, A to Z: those that start with it,
     * then those that contain it. Every name while the box is empty, none once a whole name is typed
     * alone. Other text (an emoji) gets none, and stays allowed. In the debug build, the font's
     * names that start with it follow ([MaterialSymbols.suggest]): no more than there are [NAMES].
     */
    fun suggest(typed: String): List<String> {
        val t = typed.trim().lowercase()
        val sorted = NAMES.sorted()
        if (t.isEmpty()) return sorted
        if (t in SET) return emptyList()
        val own = sorted.filter { it.startsWith(t) } + sorted.filter { t in it && !it.startsWith(t) }
        return own + MaterialSymbols.suggest(t, NAMES.size - own.size)
    }

    /**
     * The names to complete [typed] with at the prompt (`script set`), A to Z: every built-in name,
     * then in the debug build the font's that start with [typed], no more than there are [NAMES].
     */
    fun completions(typed: String): List<String> =
        NAMES.sorted() + MaterialSymbols.suggest(typed.lowercase(), NAMES.size)
}
