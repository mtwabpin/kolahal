// LAST_UPDATED: [2026-12-26 Sat 10:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.content.Context
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.pictures.MadePictures
import com.mtwabpin.kolahal.pictures.PicturesStatus
import com.mtwabpin.kolahal.pictures.PicturesStatus.State
import com.mtwabpin.kolahal.pictures.SamplePlugin
import com.mtwabpin.kolahal.pictures.canBePictured
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.pictures.PictureParts
import com.mtwabpin.kolahal.terminal.pictures.SampleRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * What a computer asks for ([PluginPicturesActivity]): the pictures of a plugin it sent, which is here only while they are made
 * ([sample]), or of the one that is on this phone, as it is ([installed]).
 */
internal class ComputerPictures private constructor(val name: String, val code: String, private val sample: SamplePlugin?, private val installed: Script?) {
    val title: String = ScriptMeta.title(code) ?: name
    val isSample: Boolean get() = sample != null

    /** Makes them and leaves them for the computer. It goes on when its window closes. Returns how it ended. */
    fun make(context: Context): Deferred<PicturesStatus> {
        val app = context.applicationContext
        val files = MadePictures(app)
        files.setStatus(name, PicturesStatus(State.WORKING, "Making the pictures"))
        return scope.async {
            val end = try {
                val set = if (sample != null) SampleRun.with(app, sample) { draw(app, files, it) }
                else draw(app, files, PictureParts.now(app, checkNotNull(installed)))
                val said = set.missing.joinToString(" ")
                if (set.pictures.isEmpty()) PicturesStatus(State.FAILED, said.ifEmpty { "There was nothing to make a picture of." })
                else {
                    withContext(Dispatchers.IO) { files.pack(name, set.pictures) }
                    PicturesStatus(State.DONE, said, set.pictures.map { it.name.file })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PicturesStatus(State.FAILED, e.message ?: "The pictures couldn't be made.")
            }
            files.setStatus(name, end)
            end
        }
    }

    /** What is known to be missing is said while the rest is drawn, for the computer to print. */
    private suspend fun draw(context: Context, files: MadePictures, parts: PictureParts): MadeSet {
        if (parts.missing.isNotEmpty()) files.setStatus(name, PicturesStatus(State.WORKING, parts.missing.joinToString(" ")))
        return PictureMaker.make(context, parts)
    }

    companion object {
        /** Not a window's: the pictures are finished, and a plugin sent for them taken away, after it closed. */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        /**
         * Reads what the computer asks for: the plugin [name] it sent, or with [sample] false the one on this phone. The zip it sent
         * is deleted. Throws an [IllegalArgumentException] with a sentence for the plugin's author. Not on the main thread.
         */
        fun read(context: Context, name: String, sample: Boolean): ComputerPictures {
            val files = MadePictures(context)
            files.ready(name).delete()
            val there = ScriptRepository.get(context).byName(name)
            if (!sample) {
                val script = requireNotNull(there) { "$name isn't on this phone. Install it there first, or leave out --as-is." }
                require(!ScriptMeta.isScreen(script.code)) { SamplePlugin.SCREEN }
                require(canBePictured(script.code)) { "$name has no widget, page or command, so there is nothing to make a picture of." }
                return ComputerPictures(name, script.code, null, script)
            }
            val zip = files.sent(name)
            try {
                require(there == null) { SamplePlugin.taken(name) }
                require(zip.exists()) { "The computer sent no zip of $name. Run it again." }
                val plugin = try {
                    zip.inputStream().use { SamplePlugin.read(it, name, BuildConfig.VERSION_NAME) }
                } catch (e: IOException) {
                    throw IllegalArgumentException("The zip of $name can't be read. Run it again.", e)
                }
                return ComputerPictures(name, plugin.code, plugin, null)
            } finally {
                zip.delete()
            }
        }
    }
}
