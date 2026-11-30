/**
 * Manual Review - Reviewed
 */
package com.mtwabpin.kolahal.widgets

/**
 * The icons a widget can name: `icon = "sun"` draws a line icon in the card's color, where an
 * emoji keeps its own colors. Pure: the drawables are in the ui layer (`widgetIconDrawable`).
 * - A name is lower case. An `icon` that is a name from [NAMES] is that icon. Any other text of up
 *   to 4 characters is drawn as it is: an emoji or a letter.
 * - The icons are Material Symbols Rounded (Apache License 2.0), in `res/drawable/wi_<name>.xml`.
 * - A name, once here, stays: a script may use it. New names can be added.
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
            "bluetooth",
            "battery",
            "bolt",
            "torch",
            "camera",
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

    /** Whether [icon] names one of the icons. */
    fun isName(icon: String): Boolean = icon in SET

    /** A word that looks like an icon name: lower-case letters, perhaps with a hyphen. */
    private val NAME_LIKE = Regex("[a-z]+(-[a-z]+)*")

    /** Whether [icon] looks like a name but is none: a typo, such as "sunn". Such an icon is an error. */
    fun looksLikeName(icon: String): Boolean =
        icon.length > 4 && NAME_LIKE.matches(icon) && !isName(icon)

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
     * alone. Other text (an emoji) gets none, and stays allowed.
     */
    fun suggest(typed: String): List<String> {
        val t = typed.trim().lowercase()
        val sorted = NAMES.sorted()
        if (t.isEmpty()) return sorted
        if (t in SET) return emptyList()
        return sorted.filter { it.startsWith(t) } + sorted.filter { t in it && !it.startsWith(t) }
    }
}
