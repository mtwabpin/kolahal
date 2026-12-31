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
     * `@modules` line comes in as that one's module, not as a script ([PickedCode]), and a data file that one names in its
     * `@data` line as its data file ([PluginDataFiles]).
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
        val picked = PickedCode(codes.values.mapNotNull { (name, code) -> code.getOrNull()?.let { name to it } }.toMap())
        val datas = uris.associateBy { nameOf(it).lowercase() }.filterKeys(PluginDataFiles::isData)
        val named = codes.values.flatMap { (_, code) -> code.getOrNull()?.let(ScriptMeta::data).orEmpty() }.toSet()
        for (uri in uris) {
            val fileName = nameOf(uri)
            if (isShader(fileName)) {
                importShader(uri, fileName, shaders, skipped)
                continue
            }
            if (fileName.lowercase().let { it in datas && it in named }) continue
            if (fileName.lowercase() in picked.modules) continue
            picked.problems[fileName.lowercase()]?.let { why ->
                skipped += "$fileName ($why)"
                continue
            }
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
            val modules = zip?.files?.filterKeys(PluginPack::isModule) ?: picked.of(fileName.lowercase()).takeIf { it.isNotEmpty() }
            // The shaders and web files a zip brings. Without any, those here stay, as from a backup.
            val own = zip?.files?.filterKeys { !PluginPack.isModule(it) }.orEmpty()
            val otherFiles = own.isNotEmpty() && own != PluginPack.all(context, name).filterKeys { !PluginPack.isModule(it) }
            when (val outcome = importer.add(name, lang, code, otherFiles = otherFiles, modules = modules, resync = false)) {
                is ScriptImport.Outcome.Skipped -> skipped += when (val why = outcome.why) {
                    // Written for a newer Kolahal, so it may call things this version doesn't have.
                    is ScriptImport.Why.NeedsNewer -> "$fileName (needs Kolahal ${why.version})"
                    is ScriptImport.Why.OtherLanguage -> "$fileName (a ${why.has.ext} plugin '$name' exists)"
                    is ScriptImport.Why.MissingModules -> "$fileName (${why.text})"
                    is ScriptImport.Why.CodeTooLarge -> "$fileName (${ScriptImport.Why.CodeTooLarge.TEXT})"
                    is ScriptImport.Why.ModulesTooLarge -> "$fileName (${ScriptImport.Why.ModulesTooLarge.TEXT})"
                }

                is ScriptImport.Outcome.Imported -> {
                    if (otherFiles && !PluginPack.restore(context, name, own)) skipped += "files of $fileName"
                    val withData = runCatching {
                        importData(name, uri, zip, datas.filterKeys { zip == null && it in ScriptMeta.data(code) })
                    }.getOrElse { e ->
                        skipped += "data of $fileName (${e.message})"
                        false
                    }
                    when (outcome.change) {
                        ScriptImport.Change.CREATED -> created += "$name.${lang.ext}"
                        ScriptImport.Change.UPDATED -> updated += "$name.${lang.ext}"
                        ScriptImport.Change.UNCHANGED -> if (otherFiles || withData) updated += "$name.${lang.ext}"
                    }
                }
            }
        }
        return ImportResult(created, updated, skipped, shaders)
    }

    /**
     * Takes the data files that came with the plugin [name]: those of its [zip] at [uri], or the [picked] ones by name. One that
     * didn't come stays the one it had. Returns whether another one came than those here, which makes its setup due. Throws when one can't be used.
     */
    private fun importData(name: String, uri: Uri, zip: PluginFile.Read?, picked: Map<String, Uri>): Boolean {
        val script = scripts.byName(name) ?: return false
        val came = ArrayList<DataFile>()
        fun open(uri: Uri) = context.contentResolver.openInputStream(uri) ?: error("can't open the file")
        if (zip != null && zip.data.isNotEmpty()) PluginFile.eachData(open(uri), zip.data) { file, input ->
            came += PluginDataFiles.take(context, script.id, file, input)
        }
        for ((file, from) in picked) open(from).use { came += PluginDataFiles.take(context, script.id, file, it) }
        if (came.isEmpty()) return false
        val before = PluginDataFiles.state(context, script.id).wanted
        val wanted = before.filter { b -> came.none { it.name == b.name } } + came
        PluginDataFiles.want(context, script.id, wanted)
        ScriptScheduler.sync(context, script)
        return came.any { c -> before.none { it.name == c.name && it.sha256 == c.sha256 } }
    }

    /** Writes [script] to [uri]: its code, or a zip when it has modules or data files ([PluginFile]). A data file that isn't on the phone yet isn't in it. */
    fun export(script: Script, uri: Uri) {
        if (!PluginFile.isZip(script)) return Files.writeText(context, uri, script.code)
        val files = PluginPack.all(context, script.name)
        val data = script.parsed.data.mapNotNull { name ->
            (PluginDataFiles.find(context, script.id, name, setup = true) ?: PluginDataFiles.find(context, script.id, name, setup = false))
                ?.let { name to PluginDataFiles.file(context, script.id, it) }
        }.toMap()
        Files.write(context, uri) { PluginFile.write(script, files, it, data) }
    }
}

/**
 * Which of the code files picked together are plugins and which are modules of one. [picked]: their texts by name in small
 * letters, `forecast.lua`.
 *
 * A file that another one names in its `@modules` line is that one's module. When it has a plugin's header itself, it may be
 * meant as either, and two files can name each other: then neither it nor the one that names it is taken, and [problems]
 * says so of both. Picked one after the other, the files come in as what they are.
 */
internal class PickedCode(private val picked: Map<String, String>) {
    private val named: Map<String, List<String>> = picked.mapValues { (name, code) ->
        val lang = ScriptLang.of(name.substringAfterLast('.', "")) ?: return@mapValues emptyList()
        PluginModules.named(code, lang).map { it.removePrefix(PluginPack.MODULES) }.filter { it != name && it in picked }
    }

    /** Why a file isn't taken, by its name. */
    val problems: Map<String, String> = LinkedHashMap<String, String>().apply {
        for ((name, others) in named) for (other in others) if (ScriptCheck.hasHeader(picked.getValue(other))) {
            putIfAbsent(name, "it names $other as its module, which has a plugin's header")
            putIfAbsent(other, "it has a plugin's header, and $name names it as its module")
        }
        // Alone they would come in as plugins, which they aren't.
        val refused = keys.toList()
        val taken = named.filterKeys { it !in refused }.values.flatten().toSet()
        for (name in refused) for (other in named[name].orEmpty()) if (other !in taken) putIfAbsent(other, "it is a module of $name, which isn't taken")
    }

    /** The files that come in as a module of another one. */
    val modules: Set<String> = named.filterKeys { it !in problems }.values.flatten().toSet() - problems.keys

    /** The modules that the file [name] brings, as [PluginPack] has them. */
    fun of(name: String): Map<String, String> = named[name].orEmpty().associate { PluginPack.MODULES + it to picked.getValue(it) }
}
