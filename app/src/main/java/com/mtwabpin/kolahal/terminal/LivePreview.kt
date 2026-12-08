// LAST_UPDATED: [2026-12-08 Tue 12:02]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.Keys

/**
 * Shows on home what the line in the prompt would change, before you press Enter.
 * Examples: `theme dracula`, `font fira-code`, `config set font.size 18`.
 * Nothing is saved until the command runs.
 */
data class LivePreview(
    val theme: String? = null,
    val font: String? = null,
    val fontSize: Int? = null
) {
    val label: String get() = theme ?: font?.let { "font $it" } ?: "font size $fontSize"

    companion object {
        private val SPACES = Regex("\\s+")

        /** The commands a preview can come from. */
        private val HEADS = setOf("theme", "font", "config", "set")

        /**
         * Returns the preview for [line], or for the line Enter runs in its place ([enterLine]: `theme ro` runs
         * `theme rose-pine`, so it shows rose-pine). It needs a complete value, and the value must differ
         * from the current one. [enterLine] is asked only for the commands that can preview.
         */
        fun of(
            line: String,
            config: Config,
            enterLine: (String) -> String? = { null },
            hasCustomFont: () -> Boolean,
        ): LivePreview? = typed(line, config, hasCustomFont)
            ?: line.trim().substringBefore(' ').lowercase().takeIf { it in HEADS }
                ?.let { enterLine(line) }?.let { typed(it, config, hasCustomFont) }

        /** The preview for [line] as it is. */
        private fun typed(line: String, config: Config, hasCustomFont: () -> Boolean): LivePreview? {
            val words = line.trim().lowercase().split(SPACES)
            val rest = words.drop(1)
            val (key, value) = when (words[0]) {
                "theme" -> rest.singleOrNull()?.let { Keys.THEME to it }
                "font" -> rest.singleOrNull()?.let { Keys.FONT to it }
                // Accepts the same forms as `config`: `config set font.size 18`, `config font.size 18`, `set font.size 18`.
                "config", "set" -> (if (rest.firstOrNull() == "set") rest.drop(1) else rest).takeIf { it.size == 2 }
                    ?.let { Keys.byName(it[0]) to it[1] }

                else -> null
            } ?: return null
            return when (key) {
                Keys.THEME -> Keys.THEME.parse(value)?.takeIf { it != config[Keys.THEME] }
                    ?.let { LivePreview(theme = it) }

                Keys.FONT -> Keys.FONT.parse(value)
                    ?.takeIf { it != config[Keys.FONT] && (it != FontFiles.CUSTOM || hasCustomFont()) }
                    ?.let { LivePreview(font = it) }

                Keys.FONT_SIZE -> Keys.FONT_SIZE.parse(value)
                    ?.takeIf { it != config[Keys.FONT_SIZE] }?.let { LivePreview(fontSize = it) }

                else -> null
            }
        }
    }
}
