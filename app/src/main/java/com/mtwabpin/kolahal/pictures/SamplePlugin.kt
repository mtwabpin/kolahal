// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.PluginFile
import com.mtwabpin.kolahal.script.PluginModules
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginSetup
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.shader.ShaderCatalog
import java.io.InputStream

/**
 * A plugin sent from a computer to have its pictures made: its folder as a zip, read as Import reads one ([PluginFile.read]),
 * with its [SampleEntries]. Nothing of it is installed here: [SampleRun] does that, once the person at the phone agrees.
 */
internal class SamplePlugin(
    val name: String,
    val lang: ScriptLang,
    val code: String,
    val files: Map<String, String>,
    val sample: SampleEntries,
) {
    companion object {
        /**
         * Reads the zip of the plugin [name] for Kolahal [version]. Throws an [IllegalArgumentException] with a sentence for its
         * author when it can't be used: it comes from outside, so its names, sizes and files are checked as Import checks them,
         * and nothing is unpacked to a path of its own.
         */
        fun read(input: InputStream, name: String, version: String): SamplePlugin {
            val read = try {
                PluginFile.read(input, beside = setOf(SampleEntries.FILE))
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("The zip of $name can't be used: ${e.message}")
            }
            require(ScriptNames.NAME.matches(name) && read.name == name) { "The zip has the plugin ${read.name.takeWhole(60)}, not $name." }
            ScriptMeta.requires(read.code)?.takeIf { ScriptMeta.needsNewer(read.code, version) }
                ?.let { throw IllegalArgumentException("$name needs Kolahal $it or newer, and this phone has $version.") }
            val missing = PluginModules.missing(read.code, PluginModules.texts(read.files, read.lang)).map { "$it.${read.lang.ext}" }
            require(missing.isEmpty()) { "$name names files that aren't in its folder: ${missing.joinToString()}." }
            val web = ScriptMeta.web(read.code).filter { it !in read.files }
            require(web.isEmpty()) { "$name names files that aren't in its folder: ${web.joinToString { "web/$it" }}." }
            require(!ScriptMeta.isScreen(read.code)) { SCREEN }
            require(!PluginSetup.needed(ScriptMeta.parse(read.code))) { "$name has to be set up before it runs. Set it up on the phone, and add --as-is to picture it as it is." }
            val drawn = ScriptMeta.widget(read.code) != null || ScriptMeta.hasPage(read.code) || ScriptMeta.isCommand(read.code)
            require(drawn) { "$name has no widget, page or command, so there is nothing to make a picture of." }
            val sample = read.beside[SampleEntries.FILE]?.let(SampleEntries::parse) ?: SampleEntries()
            val options = ScriptMeta.options(read.code).map { it.name }
            (sample.options.keys - options.toSet()).firstOrNull()?.let { throw IllegalArgumentException("sample.json sets an option that $name doesn't have: ${it.takeWhole(40)}") }
            return SamplePlugin(name, read.lang, read.code, read.files, sample)
        }

        /** What is said of a plugin that takes the whole screen (`@uses tty`). */
        const val SCREEN = "It fills the whole screen by itself, and pictures are of a page, a widget or a command."

        /** What is said when a plugin of that name is there already: a sample run never touches it. */
        fun taken(name: String) = "$name is on this phone with entries of its own. Use an emulator, or add --as-is to picture it as it is."
    }
}

/** What can be pictured of a plugin with [code]: a widget, a page or what its command prints, and not one that takes the whole screen. */
internal fun canBePictured(code: String): Boolean = ScriptMeta.parse(code).run { !isScreen && (widget != null || hasPage || isCommand) }
