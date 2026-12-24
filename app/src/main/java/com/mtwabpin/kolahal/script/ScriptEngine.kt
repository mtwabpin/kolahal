// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang

/**
 * A scripting runtime. Both implementations expose the same [HostApi] surface. So a script's
 * behavior depends only on its language syntax, not on the engine that runs it.
 */
interface ScriptEngine {
    /**
     * Runs [code] to completion.
     *
     * @param repl true when the code is a one-liner typed at the prompt. Its value is then returned.
     * @param args arguments when the script is run as a command (`args` / `argline` globals).
     * @param event what started the run: a device event or a daily time (`event` global; nil/null otherwise).
     * @param modules what the script's `require` gives: each name of its `@modules` line with the module's code, or null when
     *   its file is missing. Empty for a script without the line, which has no `require`.
     * @return a printable form of the result value, or null when there is nothing to show.
     */
    suspend fun run(
        code: String,
        chunkName: String,
        host: HostApi,
        timeoutMs: Long,
        repl: Boolean,
        args: List<String> = emptyList(),
        event: Map<*, *>? = null,
        modules: Map<String, String?> = emptyMap(),
    ): String?

    companion object {
        /**
         * What the module [module] of the script [script] is called where a line is shown (`forecast:12`): by its name, or
         * with its folder when the script has the same name.
         */
        fun moduleLabel(module: String, script: String): String =
            if (module == script) PluginPack.MODULES + module else module

        fun forLang(lang: ScriptLang): ScriptEngine = when (lang) {
            ScriptLang.LUA -> LuaEngine()
            ScriptLang.JS -> JsEngine()
        }
    }
}
