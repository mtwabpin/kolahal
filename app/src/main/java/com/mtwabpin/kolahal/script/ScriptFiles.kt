// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.net.Uri
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders

/** Single-file script import/export, for files picked in the system file manager. */
class ScriptFiles(private val context: Context) {
    private val scripts = ScriptRepository.get(context)

    data class ImportResult(
        val created: List<String>,
        val updated: List<String>,
        val skipped: List<String>,
        /** The shaders (`.agsl` files), now the user's own ([Shaders]). */
        val shaders: List<String> = emptyList(),
    )

    /**
     * Saves one shader per `.agsl` file as the user's own. Any other file is skipped, scripts too:
     * the Shaders screen adds only shaders.
     */
    fun importShaders(uris: List<Uri>): ImportResult {
        val shaders = ArrayList<String>()
        val skipped = ArrayList<String>()
        for (uri in uris) {
            val fileName = nameOf(uri)
            if (isShader(fileName)) importShader(uri, fileName, shaders, skipped)
            else skipped += "$fileName (not .${ShaderCatalog.EXT})"
        }
        return ImportResult(emptyList(), emptyList(), skipped, shaders)
    }

    private fun nameOf(uri: Uri): String =
        Files.displayName(context, uri) ?: uri.lastPathSegment ?: "?"

    private fun isShader(fileName: String) =
        fileName.endsWith(".${ShaderCatalog.EXT}", ignoreCase = true)

    /** Saves the shader in the file at [uri]: its name goes into [shaders], or why it can't into [skipped]. */
    private fun importShader(
        uri: Uri,
        fileName: String,
        shaders: MutableList<String>,
        skipped: MutableList<String>
    ) {
        runCatching {
            val name = ShaderCatalog.nameOf(fileName) ?: error("not a name a shader can have")
            Shaders.save(context, name, Files.readText(context, uri))
            shaders += name
        }.onFailure { skipped += "$fileName (${it.message})" }
    }

    /**
     * Creates or updates one script per `.lua` / `.js` file. The file name becomes the script name. An `.agsl` file becomes a
     * shader. A `.zip` is one script with the files it brings ([PluginFile]). A file that another picked one names in its
     * `@modules` line comes in as that one's module, not as a script.
     */
    fun import(uris: List<Uri>): ImportResult {
        val created = ArrayList<String>()
        val updated = ArrayList<String>()
        val skipped = ArrayList<String>()
        val shaders = ArrayList<String>()
        val importer = ScriptImport(context)
        val codes = uris.associateWith { nameOf(it) }
            .filterValues { ScriptLang.of(it.substringAfterLast('.', "")) != null }
            .mapValues { (uri, name) -> name.lowercase() to runCatching { Files.readText(context, uri) } }
        // The picked files that others name as their modules, by `forecast.lua`.
        val picked = codes.values.toMap()
        fun modulesOf(code: String, lang: ScriptLang): Map<String, String> = PluginModules.named(code, lang).mapNotNull { file ->
            picked[file.removePrefix(PluginPack.MODULES)]?.getOrNull()?.let { file to it }
        }.toMap()
        val asModules = codes.values.flatMapTo(HashSet<String>()) { (name, code) ->
            val lang = ScriptLang.of(name.substringAfterLast('.', ""))
            if (lang == null) emptyList() else modulesOf(code.getOrNull().orEmpty(), lang).keys.map { it.removePrefix(PluginPack.MODULES) } - name
        }
        for (uri in uris) {
            val fileName = nameOf(uri)
            if (isShader(fileName)) {
                importShader(uri, fileName, shaders, skipped)
                continue
            }
            if (fileName.lowercase() in asModules) continue
            val zip = if (!fileName.endsWith(".${PluginFile.EXT}", ignoreCase = true)) null else runCatching {
                context.contentResolver.openInputStream(uri)?.let(PluginFile::read) ?: error("can't open the file")
            }.getOrElse {
                skipped += "$fileName (${if (it is IllegalArgumentException) it.message else "it can't be read"})"
                continue
            }
            // A zip's plugin is called what its main file is.
            val mainFile = if (zip == null) fileName else "${zip.name}.${zip.lang.ext}"
            val lang = ScriptLang.of(mainFile.substringAfterLast('.', ""))
            val name =
                mainFile.substringBeforeLast('.').lowercase().replace(Regex("[^a-z0-9_-]"), "-")
                    .trim('-').take(40)
            if (lang == null || name.isEmpty()) {
                skipped += "$fileName (not .lua / .js)"
                continue
            }
            // A new name can't be a built-in's (an app's is fine). A script that already exists is updated, whatever its name.
            if (scripts.byName(name) == null) ScriptNames.clash(context, name)?.let { why ->
                skipped += "$fileName ($why)"
                continue
            }
            val code = (if (zip != null) Result.success(zip.code) else codes.getValue(uri).second).getOrElse {
                skipped += "$fileName (${it.message})"
                continue
            }
            // A script from a file arrives switched off. So does a script whose code a file replaces.
            // Switching it on is the user's approval of its timers, triggers and `@uses`.
            // A file brings no settings: a new script gets the timers its code suggests, and only
            // replaced code sets a script's timers again.
            val modules = zip?.files?.filterKeys(PluginPack::isModule) ?: modulesOf(code, lang).takeIf { it.isNotEmpty() }
            // The shaders and web files a zip brings. Without any, those here stay, as from a backup.
            val own = zip?.files?.filterKeys { !PluginPack.isModule(it) }.orEmpty()
            val otherFiles = own.isNotEmpty() && own != PluginPack.all(context, name).filterKeys { !PluginPack.isModule(it) }
            when (val outcome = importer.add(name, lang, code, otherFiles = otherFiles, modules = modules, resync = false)) {
                is ScriptImport.Outcome.Skipped -> skipped += when (val why = outcome.why) {
                    // Written for a newer Kolahal, so it may call things this version doesn't have.
                    is ScriptImport.Why.NeedsNewer -> "$fileName (needs Kolahal ${why.version})"
                    is ScriptImport.Why.OtherLanguage -> "$fileName (a ${why.has.ext} plugin '$name' exists)"
                    is ScriptImport.Why.MissingModules -> "$fileName (${why.text})"
                    is ScriptImport.Why.ModulesTooLarge -> "$fileName (${ScriptImport.Why.ModulesTooLarge.TEXT})"
                }

                is ScriptImport.Outcome.Imported -> {
                    if (otherFiles && !PluginPack.restore(context, name, own)) skipped += "files of $fileName"
                    when (outcome.change) {
                        ScriptImport.Change.CREATED -> created += "$name.${lang.ext}"
                        ScriptImport.Change.UPDATED -> updated += "$name.${lang.ext}"
                        ScriptImport.Change.UNCHANGED -> if (otherFiles) updated += "$name.${lang.ext}"
                    }
                }
            }
        }
        return ImportResult(created, updated, skipped, shaders)
    }

    /** Writes [script] to [uri]: its code, or a zip when it has modules ([PluginFile]). */
    fun export(script: Script, uri: Uri) {
        if (!PluginFile.isZip(script)) return Files.writeText(context, uri, script.code)
        val files = PluginPack.all(context, script.name)
        Files.write(context, uri) { PluginFile.write(script, files, it) }
    }
}
