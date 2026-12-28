// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.takeWhole

/**
 * `api [lua|js]`: the script editor's reference over home, in Lua or JavaScript. With no script to
 * put things in, a tap on an entry copies what the editor would insert. Pure, for unit tests.
 */
object ApiCommand {
    /** The longest copied text the log line shows whole. */
    private const val SHOWN = 30

    /** The language [args] ask for: Lua with none, `lua` or `js`. Null for anything else: a usage error. */
    fun lang(args: List<String>): ScriptLang? = when (args.size) {
        0 -> ScriptLang.LUA
        1 -> when (args[0].lowercase()) {
            "lua" -> ScriptLang.LUA
            "js" -> ScriptLang.JS
            else -> null
        }

        else -> null
    }

    /** What the log says once [text] is copied: the text itself when it is one short line. */
    fun copied(text: String): String {
        val t = text.trim()
        val what = when {
            '\n' in t -> "${t.lines().size} lines"
            t.length > SHOWN -> t.takeWhole(SHOWN - 1) + "…"
            else -> t
        }
        return "Copied $what\nPaste it into a plugin"
    }
}
