// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginZip
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * How far the pictures that a computer asked for are ([PicturesProvider]): [state], a sentence for the author ([said]), and the
 * [pictures] made, by file name.
 */
internal data class PicturesStatus(val state: State, val said: String = "", val pictures: List<String> = emptyList()) {
    enum class State(val id: String) { NONE("none"), ASKING("asking"), WORKING("working"), DONE("done"), FAILED("failed"), CANCELLED("cancelled") }

    /** As the computer reads it. With no run there is only the state. */
    fun json(): String =
        if (state == State.NONE) Json.stringify(mapOf("state" to state.id))
        else Json.stringify(linkedMapOf("state" to state.id, "said" to said, "pictures" to pictures))

    companion object {
        fun parse(text: String?): PicturesStatus? = runCatching {
            val map = Json.decode(text!!) as Map<*, *>
            PicturesStatus(
                State.entries.first { it.id == map["state"] }, map["said"] as? String ?: "",
                Json.listOrNull(map["pictures"]).orEmpty().map { it.toString() },
            )
        }.getOrNull()
    }
}

/**
 * The files of the pictures being made, all in the app's cache: the zips a computer sent and gets back, how far each run is, and
 * the zip that Share sends. Every name is checked by who asks ([com.mtwabpin.kolahal.script.ScriptNames.NAME]), as it becomes a file's.
 */
internal class MadePictures(context: Context) {
    private val cache = context.cacheDir

    /** The folder of this kind, made when it isn't there. */
    private fun folder(name: String) = File(cache, "$ROOT/$name").apply { mkdirs() }

    /** The zip of the plugin [name] that a computer sent. */
    fun sent(name: String) = File(folder("in"), "$name.zip")

    /** The zip of the pictures of [name] for the computer. */
    fun ready(name: String) = File(folder("out"), "$name.zip")

    private fun statusFile(name: String) = File(folder("status"), "$name.json")

    /** How far the run of [name] is. One that Kolahal was closed in counts as failed: nobody goes on with it. */
    fun status(name: String): PicturesStatus {
        running[name]?.let { return it }
        val last = PicturesStatus.parse(runCatching { statusFile(name).readText() }.getOrNull()) ?: return PicturesStatus(PicturesStatus.State.NONE)
        val open = last.state == PicturesStatus.State.ASKING || last.state == PicturesStatus.State.WORKING
        return if (open) PicturesStatus(PicturesStatus.State.FAILED, STOPPED) else last
    }

    fun setStatus(name: String, status: PicturesStatus) {
        running[name] = status
        runCatching { statusFile(name).writeText(status.json()) }
    }

    /** Puts [pictures] in the computer's zip, at its root. */
    fun pack(name: String, pictures: List<Made>) = ready(name).outputStream().use { write(pictures, "", it) }

    /** The zip that Share sends: a `pictures` folder, as it goes beside the plugin. It takes the place of the one before. */
    fun shared(name: String, pictures: List<Made>): File {
        val folder = File(cache, SHARED).apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() }
        return File(folder, "$name-pictures.zip").apply { outputStream().use { write(pictures, "${PluginPictures.FOLDER}/", it) } }
    }

    private fun write(pictures: List<Made>, folder: String, out: java.io.OutputStream) {
        val temp = pictures.map { made -> made to File.createTempFile("picture", null, cache) }
        try {
            temp.forEach { (made, file) -> file.writeBytes(made.webp) }
            PluginZip.write(temp.map { (made, file) -> PluginZip.Part(folder + made.name.file, null, file) }, out) {}
        } finally {
            temp.forEach { (_, file) -> file.delete() }
        }
    }

    companion object {
        private const val ROOT = "plugin-pictures"

        /** The folder that the app's FileProvider shares (res/xml/picture_paths.xml). */
        private const val SHARED = "plugin-pictures-share"

        /** The status of each run of this process, by the plugin's name. */
        private val running = ConcurrentHashMap<String, PicturesStatus>()

        const val STOPPED = "Kolahal was closed while it made the pictures. Run it again."
    }
}

/** One picture: its name, and its file's bytes. */
internal class Made(val name: PluginPictures.Name, val webp: ByteArray)
