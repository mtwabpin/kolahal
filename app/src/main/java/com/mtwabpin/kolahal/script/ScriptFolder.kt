// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import androidx.documentfile.provider.DocumentFile
import com.mtwabpin.kolahal.data.DamagedDb
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders

/**
 * Syncs scripts with a folder the user picks (Storage Access Framework). The user can then edit them
 * on a computer, keep them in git, or move them to another phone.
 * - Code goes to `<name>.lua` / `<name>.js`.
 * - A plugin's modules go to `modules/<name>/<module>.lua`, where an older Kolahal doesn't take them for plugins.
 * - Timers and flags go to `kolahal.json` in the same folder.
 */
class ScriptFolder(private val context: Context) {
    private val prefs = Stores.SCRIPT_FOLDER.open(context)
    private val scripts = ScriptRepository.get(context)

    val uri: Uri? get() = prefs.getString(KEY_URI, null)?.let(Uri::parse)

    fun setFolder(tree: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(tree, flags)
        val old = uri
        prefs.edit { putString(KEY_URI, tree.toString()).remove(KEY_EXPORTED) }
        PluginFolders.noteOwn(context)
        // Release the previous folder's grant, unless backups also go there.
        old?.takeIf { it != tree }?.let { Files.releaseFolder(context, it) }
    }

    /** Forgets the folder, and releases its grant unless something else uses it. The files stay. Without a folder, nothing happens. */
    fun clearFolder() {
        val old = uri ?: return
        prefs.edit { remove(KEY_URI).remove(KEY_EXPORTED) }
        Files.releaseFolder(context, old)
        PluginFolders.noteOwn(context)
    }

    private fun folder(): DocumentFile {
        val tree = uri ?: throw IllegalStateException("there is no plugin folder\nRun 'plugin dir' to pick one")
        val dir = DocumentFile.fromTreeUri(context, tree)
        if (dir == null || !dir.canWrite()) throw IllegalStateException("the plugin folder can't be opened\nRun 'plugin dir' to pick it again")
        return dir
    }

    /** Writes every script plus the manifest. Returns the number of scripts written. */
    fun export(): Int = export(folder())

    /** [export] into [dir]: the picked folder, or a folder a test made. */
    internal fun export(dir: DocumentFile): Int {
        val all = scripts.all()
        // List the folder once, instead of one provider round-trip per findFile() call.
        val files = dir.listFiles().associateBy { it.name }
        // Remove the files of scripts deleted on this phone since its last export. Remove only those:
        // the folder can hold scripts that another phone exported and this one doesn't have.
        // While kolahal.db is set aside as damaged, a missing plugin wasn't deleted: its file may be the last copy of it.
        val current = all.map { "${it.name}.${it.lang.ext}" }.toSet()
        val deleted = prefs.getStringSet(KEY_EXPORTED, emptySet()).orEmpty()
            .filterTo(HashSet()) { it !in current && !DamagedDb.held(context, DamagedDb.MAIN) }
        deleted.forEach { files[it]?.delete() }
        val held = exportModules(dir, all, deletedToo = prefs.getStringSet(KEY_EXPORTED, emptySet()).orEmpty())
        // Keep the manifest entries of other phones' scripts too. Otherwise a phone that imports them
        // later would give them the timers their code suggests, not the ones set for them.
        val mine = all.mapTo(HashSet()) { it.name }
        val others =
            files[MANIFEST]?.let { readManifest(it.uri) }.orEmpty().values.filter { entry ->
                val file = "${entry["name"]}.${entry["lang"]}"
                entry["name"]?.toString()?.lowercase() !in mine && file in files && file !in deleted
            }
        for ((_, name, lang, code) in all) {
            val fileName = "$name.${lang.ext}"
            val file = files[fileName] ?: dir.createFile(MIME_TEXT, fileName)
            ?: throw IllegalStateException("can't create $fileName")
            context.contentResolver.openOutputStream(file.uri, "wt")!!
                .use { it.write(code.toByteArray()) }
        }
        val manifest = mapOf(
            "version" to 1,
            "scripts" to all.map {
                mapOf(
                    "name" to it.name,
                    "lang" to it.lang.ext,
                    "every" to it.intervalMin,
                    "at" to it.atTimes,
                    "notify" to it.notify,
                    "enabled" to it.enabled,
                    "widget" to it.widgetOn,
                    "page" to it.pageOn,
                )
            } + others,
        )
        val manifestFile = files[MANIFEST] ?: dir.createFile("application/json", MANIFEST)
        ?: throw IllegalStateException("can't create $MANIFEST")
        context.contentResolver.openOutputStream(manifestFile.uri, "wt")!!.use {
            it.write(Json.stringify(manifest).toByteArray())
        }
        // Remember what this export wrote. The next export deletes the files of scripts removed since then.
        prefs.edit { putStringSet(KEY_EXPORTED, current + all.flatMap { modulePaths(it) } + held) }
        return all.size
    }

    /** The modules of [s] as their files are named in the folder: `modules/weather/forecast.lua`. */
    private fun modulePaths(s: Script): List<String> = s.modules.keys.map { "${PluginPack.MODULES}${s.name}/$it.${s.lang.ext}" }

    /**
     * Writes the modules of [all] into the folder [dir], and removes those that the last export wrote ([deletedToo]) and no
     * plugin here has now, by the rule for the plugins' own files. The folder isn't touched when there are neither.
     * While a plugin here misses a module, the ones in the folder by its name stay, under any plugin's name: they may be the
     * last copy. Returns those, for a later export to remove.
     */
    private fun exportModules(dir: DocumentFile, all: List<Script>, deletedToo: Set<String>): Set<String> {
        val current = all.flatMap { modulePaths(it) }.toSet()
        val missing = all.flatMapTo(HashSet<String>()) { s -> s.required.filterValues { it == null }.keys.map { "$it.${s.lang.ext}" } }
        val (held, gone) = (if (DamagedDb.held(context, DamagedDb.MAIN)) emptyList()
        else deletedToo.filter { it.startsWith(PluginPack.MODULES) && it !in current }).partition { it.substringAfterLast('/') in missing }
        if (current.isEmpty() && gone.isEmpty()) return held.toSet()
        val root = dir.findFile(MODULES)?.takeIf { it.isDirectory }
        for (path in gone) {
            val (_, plugin, file) = path.split('/').takeIf { it.size == 3 } ?: continue
            root?.findFile(plugin)?.takeIf { it.isDirectory }?.findFile(file)?.delete()
        }
        if (current.isEmpty()) return held.toSet()
        val to = root ?: dir.createDirectory(MODULES) ?: throw IllegalStateException("can't create $MODULES")
        for (s in all) {
            if (s.modules.isEmpty()) continue
            val sub = to.findFile(s.name)?.takeIf { it.isDirectory } ?: to.createDirectory(s.name)
            ?: throw IllegalStateException("can't create $MODULES/${s.name}")
            val files = sub.listFiles().associateBy { it.name }
            for ((module, text) in s.modules) {
                val fileName = "$module.${s.lang.ext}"
                val file = files[fileName] ?: sub.createFile(MIME_TEXT, fileName)
                ?: throw IllegalStateException("can't create $fileName")
                context.contentResolver.openOutputStream(file.uri, "wt")!!.use { it.write(text.toByteArray()) }
            }
        }
        return held.toSet()
    }

    /**
     * The modules the folder has for the plugin [name], of those its [code] names, as [PluginPack] has them. Only a file by a
     * module's name is looked for. Null when the folder has none for it: an older Kolahal exported it, or it was put there alone.
     */
    private fun importModules(dir: DocumentFile, name: String, code: String, lang: ScriptLang): Map<String, String>? {
        val named = PluginModules.named(code, lang)
        if (named.isEmpty()) return null
        val sub = dir.findFile(MODULES)?.takeIf { it.isDirectory }?.findFile(name)?.takeIf { it.isDirectory } ?: return null
        val files = sub.listFiles().filterNot { it.isDirectory }.associateBy { it.name }
        return named.mapNotNull { file ->
            files[file.removePrefix(PluginPack.MODULES)]?.let { readText(it.uri) }?.let { file to it }
        }.toMap()
    }

    /**
     * Writes the user's own shaders into `shaders/<name>.agsl` in the folder: those they wrote, and those they edited. An
     * installed one is fetched again instead, and read back from here an old file of it would keep it from updates. Returns how many.
     */
    fun exportShaders(): Int = exportShaders(folder())

    internal fun exportShaders(dir: DocumentFile): Int {
        val store = ShaderStore(context)
        val mine = Shaders.names.mapNotNull { name -> Shaders.source(context, name)?.let { name to it } }
            .filter { (name, code) -> store.origin(name)?.isCode(code) != true }
        mine.forEach { (name, code) -> exportShader(dir, name, code) }
        return mine.size
    }

    /** Writes shader [name] with [code] into the folder's `shaders` folder. Returns its path there. */
    fun exportShader(name: String, code: String): String = exportShader(folder(), name, code)

    private fun exportShader(dir: DocumentFile, name: String, code: String): String {
        val fileName = "$name.${ShaderCatalog.EXT}"
        val sub = dir.findFile(Shaders.DIR) ?: dir.createDirectory(Shaders.DIR)
        ?: throw IllegalStateException("can't create ${Shaders.DIR}")
        val file = sub.findFile(fileName) ?: sub.createFile(MIME_TEXT, fileName)
        ?: throw IllegalStateException("can't create $fileName")
        context.contentResolver.openOutputStream(file.uri, "wt")!!
            .use { it.write(code.toByteArray()) }
        return "${Shaders.DIR}/$fileName"
    }

    /**
     * The names of the shaders whose files are in the folder, at the top and in its `shaders` folder:
     * those [importShaders] would read.
     */
    fun shaderNames(): Set<String> = shaderNames(folder())

    internal fun shaderNames(dir: DocumentFile): Set<String> {
        val places = listOfNotNull(dir, dir.findFile(Shaders.DIR)?.takeIf { it.isDirectory })
        return places.flatMap { it.listFiles().toList() }
            .mapNotNullTo(HashSet()) { file -> file.name?.takeIf { !file.isDirectory }?.let(ShaderCatalog::nameOf) }
    }

    /** Shader files read from the folder: the names kept, and those that were not (with why). */
    data class ShaderImport(val names: List<String>, val skipped: List<String>)

    /**
     * Reads the `.agsl` files at the top of the folder and in its `shaders` folder, which become the
     * user's own shaders ([Shaders.save]).
     */
    fun importShaders(): ShaderImport = importShaders(folder())

    internal fun importShaders(dir: DocumentFile): ShaderImport {
        val names = LinkedHashSet<String>()
        val skipped = ArrayList<String>()
        val places = listOfNotNull(dir, dir.findFile(Shaders.DIR)?.takeIf { it.isDirectory })
        for (place in places) for (file in place.listFiles()) {
            val fileName = file.name ?: continue
            if (file.isDirectory || !fileName.endsWith(".${ShaderCatalog.EXT}", ignoreCase = true)) continue
            val name = ShaderCatalog.nameOf(fileName)
            if (name == null) {
                skipped += fileName
                continue
            }
            val code = readText(file.uri) ?: continue
            runCatching { Shaders.save(context, name, code) }
                .onSuccess { names += name }
                .onFailure { skipped += "$fileName (${it.message})" }
        }
        return ShaderImport(names.toList(), skipped)
    }

    data class ImportResult(
        val created: Int,
        val updated: Int,
        val skipped: List<String>,
        /** The shaders that came along ([importShaders]). */
        val shaders: List<String> = emptyList(),
    )

    /** Reads `*.lua` / `*.js` from the folder, creates or updates scripts, and applies the manifest. Shaders (`*.agsl`) come along. */
    fun import(): ImportResult = import(folder())

    internal fun import(dir: DocumentFile): ImportResult {
        val files = dir.listFiles()
        val settings =
            files.firstOrNull { it.name == MANIFEST }?.let { readManifest(it.uri) }.orEmpty()

        var created = 0
        // Counts only scripts the import changed. The same code and settings again are not an update.
        var updated = 0
        val skipped = ArrayList<String>()
        // One for this import: two files can give one name (`Foo.lua`, `foo.lua`), and the second must
        // stay switched off, as the first does.
        val importer = ScriptImport(context)
        for (file in files) {
            val fileName = file.name ?: continue
            val lang = ScriptLang.of(fileName.substringAfterLast('.', "")) ?: continue
            if (file.isDirectory) continue
            val name = fileName.substringBeforeLast('.').lowercase()
            // The same rules as a backup: no names of built-in commands.
            if (!ScriptImport.named(name)) {
                skipped += fileName
                continue
            }
            val code = readText(file.uri) ?: continue
            // The script's entry in kolahal.json holds its timers and switch. A new script without one gets
            // the timers its code suggests. New scripts from a folder arrive switched off, as from a backup.
            when (val outcome = importer.add(name, lang, code, settings = settings[name], modules = importModules(dir, name, code, lang))) {
                is ScriptImport.Outcome.Skipped -> skipped += when (val why = outcome.why) {
                    is ScriptImport.Why.NeedsNewer -> "$fileName (needs Kolahal ${why.version})"
                    is ScriptImport.Why.OtherLanguage -> fileName
                    is ScriptImport.Why.MissingModules -> "$fileName (${why.text})"
                    is ScriptImport.Why.CodeTooLarge -> "$fileName (${ScriptImport.Why.CodeTooLarge.TEXT})"
                    is ScriptImport.Why.ModulesTooLarge -> "$fileName (${ScriptImport.Why.ModulesTooLarge.TEXT})"
                }

                is ScriptImport.Outcome.Imported -> when (outcome.change) {
                    ScriptImport.Change.CREATED -> created++
                    ScriptImport.Change.UPDATED -> updated++
                    ScriptImport.Change.UNCHANGED -> Unit
                }
            }
        }
        val shaders = importShaders(dir)
        return ImportResult(created, updated, skipped + shaders.skipped, shaders.names)
    }

    /** Manifest entries keyed by script name. */
    private fun readManifest(uri: Uri): Map<String?, Map<*, *>> =
        (readText(uri)?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() }
            ?.get("scripts") as? List<*>)
            .orEmpty().filterIsInstance<Map<*, *>>()
            .associateBy { it["name"]?.toString()?.lowercase() }

    private fun readText(uri: Uri): String? =
        runCatching {
            Files.readText(
                context,
                uri
            )
        }.getOrNull() // size-capped, like single-file import

    internal companion object {
        const val KEY_URI = "uri"

        /** The files this phone's last export wrote. */
        private const val KEY_EXPORTED = "exported"
        const val MANIFEST = "kolahal.json"

        /** The folder with a folder for each plugin's modules. */
        private const val MODULES = "modules"
        const val MIME_TEXT = "application/octet-stream"
    }
}
