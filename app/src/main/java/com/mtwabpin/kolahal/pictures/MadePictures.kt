// LAST_UPDATED: [2026-12-26 Sat 11:44]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import android.os.SystemClock
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginZip
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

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

    /** The zip of the pictures of [name] for the computer. It goes [KEEP_MS] after it was written ([deleteOld]). */
    fun ready(name: String) = File(folder("out"), "$name.zip")

    /**
     * Deletes the zips, sent and made, that are older than [KEEP_MS], and at the start of home's process also every one made before
     * [startedAt]: nobody comes for those any more.
     */
    fun deleteOld(startedAt: Long = 0) {
        val now = System.currentTimeMillis()
        for (sent in folder("in").listFiles().orEmpty()) if (isOld(sent.lastModified(), now)) sent.delete()
        for (made in folder("out").listFiles().orEmpty()) if (made.lastModified() < startedAt || isOld(made.lastModified(), now)) made.delete()
    }

    private fun statusFile(name: String) = File(folder("status"), "$name.json")

    /** How far the run of [name] is. One that Kolahal was closed in counts as failed: nobody goes on with it. */
    fun status(name: String): PicturesStatus {
        if (refusals.isRefused(name)) return PicturesStatus(PicturesStatus.State.FAILED, busy(name))
        running[name]?.let { return it }
        val last = PicturesStatus.parse(runCatching { statusFile(name).readText() }.getOrNull()) ?: return PicturesStatus(PicturesStatus.State.NONE)
        val open = last.state == PicturesStatus.State.ASKING || last.state == PicturesStatus.State.WORKING
        return if (open) PicturesStatus(PicturesStatus.State.FAILED, STOPPED) else last
    }

    /**
     * A second request for [name] while a run of that name works isn't taken. For a moment the status is that refusal, for the computer
     * that asked. Then it is the first run's again, which goes on and ends as if nobody had asked.
     */
    fun refuse(name: String) {
        sent(name).delete()
        refusals.refuse(name)
    }

    fun setStatus(name: String, status: PicturesStatus) {
        // A request that is taken ends the refusal of an earlier one.
        if (status.state == PicturesStatus.State.ASKING) refusals.end(name)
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
        /** Not CatalogPictures' folder, which that trims as its own. */
        private const val ROOT = "plugin-pictures-computer"

        /** How long the computer can get the pictures once they are made: it does so at once. */
        const val KEEP_MS = 10 * 60_000L

        /**
         * Whether a file written at [writtenAt] is too old at [now] to be of use. One a little later than [now] was written since that was
         * read: it is the one that just came. One much later is from before the clock went back, and is as good as old.
         */
        fun isOld(writtenAt: Long, now: Long): Boolean = abs(now - writtenAt) >= KEEP_MS

        /** The folder that the app's FileProvider shares (res/xml/picture_paths.xml). */
        private const val SHARED = "plugin-pictures-share"

        /** The status of each run of this process, by the plugin's name. */
        private val running = ConcurrentHashMap<String, PicturesStatus>()

        private val refusals = Refusals(SystemClock::elapsedRealtime)

        /** What a second request hears while the pictures of [name] are being made ([refuse]). */
        fun busy(name: String) = "Pictures of $name are being made already"

        const val STOPPED = "Kolahal was closed while it made the pictures. Run it again."
    }
}

/** Which plugins' requests were refused a moment ago ([MadePictures.refuse]), by the clock [now], in milliseconds. */
internal class Refusals(private val now: () -> Long) {
    private val until = ConcurrentHashMap<String, Long>()

    fun refuse(name: String) {
        until[name] = now() + SHOWN_MS
    }

    fun end(name: String) {
        until.remove(name)
    }

    fun isRefused(name: String): Boolean = until[name]?.let { now() < it } == true

    companion object {
        /** Longer than the computer takes to believe an end that reads as the one before it: 5 seconds. */
        const val SHOWN_MS = 10_000L
    }
}

/** One picture: its name, and its file's bytes. */
internal class Made(val name: PluginPictures.Name, val webp: ByteArray)
