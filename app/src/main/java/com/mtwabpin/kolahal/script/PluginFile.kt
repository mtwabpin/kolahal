// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.shader.ShaderCatalog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream

/**
 * A plugin as one file, for Export and Import.
 * - One without modules is its code: `clock.lua`, as ever.
 * - One with modules or data files is a zip, laid out as a plugin's folder in the shared repository is: `weather.lua`,
 *   `modules/forecast.lua`, `shaders/rings.agsl`, `web/lesson.html` and `data/words.json`. So nothing of it is lost on the way, and its folder
 *   can be zipped by hand too.
 *
 * A zip comes from outside. Nothing is unpacked: no name in it becomes a path. Its files are read into memory, up to a
 * limit, and only those the main file names are taken, by names a plugin's files can have. Its data files are too large for
 * that: [eachData] gives them as streams, in a second reading.
 */
internal object PluginFile {
    const val EXT = "zip"

    /** The most a zip's files hold together, unzipped, and how many there are: a guard against a damaged or hostile zip, with room for all that a plugin can bring. */
    private const val MAX_BYTES = PluginPack.MAX_WEB_BYTES + Files.MAX_BYTES
    private const val MAX_FILES = 20_000
    private const val SHADERS = "shaders/"

    /** What is read of a zip: the main file's name without its ending ([name]) as it is written there, and the plugin's [files] as [PluginPack] has them. [beside]: the text of the files that were asked for beside them, by their path in its folder.
     * [data]: its data files, each by its place in the zip. */
    class Read(
        val name: String,
        val lang: ScriptLang,
        val code: String,
        val files: Map<String, String>,
        val beside: Map<String, String> = emptyMap(),
        val data: Map<String, String> = emptyMap(),
    )

    private val DATA = Regex("(?:[^/]+/)?${PluginDataFiles.DATA_FILES}([^/]+)")

    /** What [s] is called as one file: `clock.lua`, or `weather.zip`. */
    fun nameFor(s: Script): String = "${s.name}." + if (isZip(s)) EXT else s.lang.ext

    /** Whether [s] is a zip as one file: it names modules or data files. */
    fun isZip(s: Script): Boolean = ScriptMeta.parse(s.code).let { it.modules.isNotEmpty() || it.data.isNotEmpty() }

    /** Writes [s] with [files], those it has ([PluginPack.all]), and its [data] files, by name, as a zip. Of its modules, those its main file names. */
    fun write(s: Script, files: Map<String, String>, out: OutputStream, data: Map<String, File> = emptyMap()) {
        val named = PluginModules.named(s.code, s.lang)
        val parts = listOf(PluginZip.Part("${s.name}.${s.lang.ext}", s.code, null)) +
            files.filterKeys { !PluginPack.isModule(it) || it in named }.map { (name, text) -> PluginZip.Part(pathOf(name), text, null) } +
            data.map { (name, file) -> PluginZip.Part(PluginDataFiles.DATA_FILES + name, null, file) }
        PluginZip.write(parts, out) {}
    }

    /** Where the file [name] of a plugin ([PluginPack]) is in the zip. */
    private fun pathOf(name: String): String = when {
        PluginPack.isModule(name) -> name
        PluginPack.isWeb(name) -> PluginPack.WEB_FILES + name
        else -> "$SHADERS$name.${ShaderCatalog.EXT}"
    }

    /**
     * Reads a plugin's zip. Throws an [IllegalArgumentException] that says why it can't be one. [beside]: files of its folder to
     * hand over as well, though the plugin has no use for them ([Read.beside]).
     */
    fun read(input: InputStream, beside: Set<String> = emptySet()): Read {
        val texts = LinkedHashMap<String, String>()
        val names = HashSet<String>()
        var left = MAX_BYTES
        val datas = LinkedHashMap<String, String>()
        var dataLeft = PluginDataFiles.MAX_BYTES
        var count = 0
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= MAX_FILES) { "it has too many files" }
                val data = DATA.matchEntire(entry.name)?.groupValues?.get(1)?.takeIf(PluginDataFiles::isData)
                if (data != null) {
                    require(Files.copyLimited(zip, Counted { dataLeft -= it }, dataLeft)) { "its data files are too large" }
                    require(datas.values.none { it == data }) { "it has two files named $data" }
                    datas[entry.name] = data
                    continue
                }
                // What isn't taken is read too, a folder's entry included, which can have packed data as well: the next entry
                // reads over it, however large it gets. The size as written can be wrong, so the limit is for what is read.
                val out = ByteArrayOutputStream()
                require(Files.copyLimited(zip, out, left)) { "it is too large" }
                left -= out.size()
                if (entry.isDirectory) continue
                val name = entry.name
                // What a computer adds by itself.
                if (name.startsWith("__MACOSX/") || name.substringAfterLast('/').startsWith(".")) continue
                require(PluginZip.nameProblem(name) == null) { "it has a file whose name can't be used" }
                require(names.add(name.lowercase())) { "it has two files named $name" }
                texts[name] = out.toString(Charsets.UTF_8.name())
            }
        }
        // A folder that was zipped whole: its files are one level down.
        val top = (texts.keys + datas.keys).map { it.substringBefore('/', "") }.distinct().singleOrNull().orEmpty()
        val all = if (top.isEmpty()) texts else texts.mapKeys { it.key.removePrefix("$top/") }
        val mains = all.keys.filter { '/' !in it && ScriptLang.of(it.substringAfterLast('.', "")) != null }
        require(mains.isNotEmpty()) { "it has no plugin" }
        val main = requireNotNull(mains.singleOrNull()) { "it has several plugins, and a zip can bring one" }
        val lang = ScriptLang.of(main.substringAfterLast('.'))!!
        val code = all.getValue(main)
        val parsed = ScriptMeta.parse(code)
        val named = parsed.shaders + parsed.web + PluginModules.named(code, lang)
        val files = named.mapNotNull { name -> all[pathOf(name)]?.let { name to it } }.toMap()
        require(PluginPack.fits(PluginPack.sizes(files))) { "its files are too large" }
        // Those of the plugin's own folder, not of one in it.
        val folder = (if (top.isEmpty()) "" else "$top/") + PluginDataFiles.DATA_FILES
        val data = datas.filter { (place, name) -> place == folder + name && name in parsed.data }
        return Read(main.substringBeforeLast('.'), lang, code, files, all.filterKeys { it in beside }, data)
    }

    /** Reads the zip once more, and hands [take] each of its [data] files ([Read.data]) by name, as a stream to read before it returns. */
    fun eachData(input: InputStream, data: Map<String, String>, take: (String, InputStream) -> Unit) = ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            data[entry.name]?.let { take(it, zip) }
        }
    }

    /** Takes what is written to it nowhere, and tells [count] how much it was. */
    private class Counted(private val count: (Int) -> Unit) : OutputStream() {
        override fun write(b: Int) = count(1)
        override fun write(b: ByteArray, off: Int, len: Int) = count(len)
    }
}
