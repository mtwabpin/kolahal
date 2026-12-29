// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang

/**
 * A plugin's modules: its other code files, which its main file names in `@modules` and takes in with `require`.
 * - The main file is the plugin: it has the header, and it is what a run starts. It is in the script list's table.
 * - The modules are files beside the plugin's shaders and web files ([PluginPack]), in the plugin's own language.
 * - A header line in a module counts for nothing. What the plugin may do comes from the main file and the switches.
 *
 * Two names for one module: `forecast`, as `@modules` and `require` write it, and `modules/forecast.lua`, as [PluginPack] has it.
 * A plugin without the line has none, and nothing here changes it.
 */
object PluginModules {
    /** The files that [code] names in its `@modules` line, as [PluginPack] has them. */
    fun named(code: String, lang: ScriptLang): List<String> =
        ScriptMeta.parse(code).modules.map { PluginPack.moduleFile(it, lang) }

    /** The modules among [files], all as [PluginPack] has them: their texts by `forecast`. Only those in [lang]. */
    fun texts(files: Map<String, String>, lang: ScriptLang): Map<String, String> =
        files.filterKeys { PluginPack.isModule(it) && it.endsWith(".${lang.ext}") }.mapKeys { nameOf(it.key) }

    /** The other way: [modules], by `forecast`, as the files [PluginPack] has. */
    fun files(modules: Map<String, String>, lang: ScriptLang): Map<String, String> =
        modules.mapKeys { PluginPack.moduleFile(it.key, lang) }

    /** `forecast`, from `modules/forecast.lua`. */
    fun nameOf(file: String): String = file.removePrefix(PluginPack.MODULES).substringBeforeLast('.')

    /**
     * [names], an `@modules` line's, with [name] in it again, which is gone from [had]: after the nearest one before it that
     * is still there, or first. At the end when none of [had] is there.
     */
    fun putBack(names: List<String>, name: String, had: List<String>): List<String> {
        val others = names - name
        val before = had.takeWhile { it != name }.lastOrNull { it in others }
        val at = if (before != null) others.indexOf(before) + 1 else if (others.any { it in had }) 0 else others.size
        return others.take(at) + name + others.drop(at)
    }

    /** The modules [code] names that [modules], by `forecast`, doesn't have. */
    fun missing(code: String, modules: Map<String, String>): List<String> =
        ScriptMeta.parse(code).modules.filter { it !in modules }

    /** What the editor points out of [s] with the main file [code], just saved, and its modules as they are stored ([ScriptCheck.check]). */
    fun issues(context: Context, s: Script, code: String): List<ScriptCheck.Issue> {
        val names = ScriptMeta.parse(code).modules
        if (names.isEmpty()) return ScriptCheck.check(code, s.lang)
        val modules = PluginPack.modules(context, s.name, code, s.lang)
        return ScriptCheck.check(code, s.lang, names.associateWith { modules[it] })
    }

    /** What changed in one [file] of a plugin, by the name it is shown by: `weather.lua`, `modules/forecast.lua` or `web/lesson.html`. */
    class FileDiff(val file: String, val hunks: List<LineDiff.Hunk>)

    /**
     * Your copy [s] against the shared version, whose main file is [code] and whose modules and web files are [others], named as
     * in [Script.others]: each file that differs, the main file first. A file only one of them has shows all its lines. Empty
     * when nothing differs.
     */
    fun compare(s: Script, code: String, others: Map<String, String>): List<FileDiff> {
        val yours = s.others
        return (listOf(FileDiff("${s.name}.${s.lang.ext}", hunks(code, s.code))) +
            (others.keys + yours.keys).map {
                val file = if (PluginPack.isWeb(it)) PluginPack.WEB_FILES + it else PluginPack.moduleFile(it, s.lang)
                FileDiff(file, hunks(others[it].orEmpty(), yours[it].orEmpty()))
            }).filter { it.hunks.isNotEmpty() }
    }

    private fun hunks(shared: String, yours: String) = LineDiff.hunks(LineDiff.lines(shared, yours))
}
