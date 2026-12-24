// LAST_UPDATED: [2026-12-25 Fri 01:01]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

/**
 * The names shaders have: installed ones and the user's own are `.agsl` files ([Shaders] reads them from the phone).
 * As plain Kotlin. No shader comes with Kolahal, only templates.
 */
object ShaderCatalog {
    /** `screen.shader`'s value for no shader. */
    const val OFF = "off"

    /** A shader file's extension. */
    const val EXT = "agsl"

    /**
     * Shaders to start your own from, as assets (`shaders/template-<idea>.agsl`), in the order
     * Add shader → Start from a template lists them. They are never listed or used, only copied as a shader of the
     * user's ([yourName]).
     */
    val TEMPLATES = listOf(
        "template-empty", "template-tint", "template-scene", "template-moving", "template-touch", "template-value", "template-once",
    )

    /**
     * What the `shader` command reads as its own words: no shader has one of these names. It reads `list` and `remove`
     * too, but a shader may already be called that: `shader use list` turns it on.
     */
    val WORDS =
        listOf("ls", "use", "on", OFF, "set", "reset", "follow", "values", "play", "words", "get", "check", "reload", "save", "edit", "rm", "delete")

    /** A shader's name: one word at the prompt, like a script's. */
    private val NAME = Regex("[a-z0-9][a-z0-9_-]{0,39}")
    private val NOT_NAME = Regex("[^a-z0-9_-]+")

    /** Whether a shader can be called [name]. */
    fun valid(name: String): Boolean = NAME.matches(name) && name !in WORDS

    /**
     * The shader a file gives: `My Glow.agsl` is `my-glow`. Null when [fileName] isn't an `.agsl`
     * file, or leaves no name a shader can have.
     */
    fun nameOf(fileName: String): String? {
        if (!fileName.endsWith(".$EXT", ignoreCase = true)) return null
        return fileName.dropLast(EXT.length + 1).lowercase().replace(NOT_NAME, "-").trim('-', '_')
            .take(40).takeIf(::valid)
    }

    /**
     * The name of a copy of the template [template]: `template-tint` gives `my-tint`, then `my-tint-2`,
     * `my-tint-3` and on while [taken] says a name is taken.
     */
    fun yourName(template: String, taken: (String) -> Boolean): String {
        val base = "my-" + template.removePrefix("template-")
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }
            .first { valid(it) && !taken(it) }
    }
}
