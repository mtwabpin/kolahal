// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.mtwabpin.kolahal.pictures.Made
import com.mtwabpin.kolahal.pictures.PictureFit
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.terminal.pictures.PictureParts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** The pictures made of a plugin, in their order ([PluginPictures.Name]), and a sentence for each part that has none. */
internal class MadeSet(val pictures: List<Made>, val missing: List<String>)

/**
 * Makes the pictures of a plugin: each shot of its [PictureParts] is drawn in the `:pictures` process ([PictureDrawService]), then
 * written as WebP within the limits of [PluginPictures].
 */
internal object PictureMaker {
    /** One plugin at a time: there is one screen to draw on. */
    private val one = Mutex()

    /** The longest one shot is waited for: a web page, with the start of its process. */
    private const val SHOT_MS = 40_000L

    suspend fun make(context: Context, parts: PictureParts): MadeSet = one.withLock {
        val app = context.applicationContext
        val folder = File(app.cacheDir, "plugin-pictures-drawn")
        try {
            withContext(Dispatchers.IO) {
                folder.deleteRecursively()
                check(folder.mkdirs()) { "The phone's storage can't be written." }
                File(folder, "plan").writeText(parts.plan.encode())
            }
            val missing = ArrayList(parts.missing)
            val drawn = ArrayList<Pair<PluginPictures.Kind, File>>()
            Drawer(app).use { drawer ->
                parts.plan.shots.filterNotNull().forEachIndexed { i, shot ->
                    val file = File(folder, "$i.png")
                    val wrong = drawer.draw(File(folder, "plan"), i, file)
                    if (wrong == null) drawn += shot.kind to file
                    else missing += "${nameOf(shot)} couldn't be drawn: ${wrong.trimEnd('.')}."
                }
            }
            withContext(Dispatchers.IO) { fit(drawn.sortedBy { it.first }, missing) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
        }
    }

    /** What a sentence calls [shot]. */
    private fun nameOf(shot: PicturePlan.Shot): String = when (shot) {
        is PicturePlan.Shot.Page -> if (shot.args.isEmpty()) "Its page" else "Its page '${shot.args}'"
        is PicturePlan.Shot.Widget -> "Its widget at ${shot.size.id}"
        is PicturePlan.Shot.Command -> "What '${shot.lines.first().text}' printed"
    }

    /** [drawn] as WebP files, each and all together small enough, with the names their order gives them. */
    private fun fit(drawn: List<Pair<PluginPictures.Kind, File>>, missing: MutableList<String>): MadeSet {
        fun webp(kind: PluginPictures.Kind, file: File, most: Long): ByteArray? = runCatching {
            val picture = checkNotNull(BitmapFactory.decodeFile(file.path)) { "it can't be read" }
            try {
                PictureFit.webp(picture, most)
            } finally {
                picture.recycle()
            }
        }.onFailure { missing += "A picture of its ${kind.word} couldn't be made small enough: ${it.message}." }.getOrNull()

        val first = drawn.mapNotNull { (kind, file) -> webp(kind, file, PluginPictures.MAX_BYTES)?.let { Triple(kind, file, it) } }
        val most = PictureFit.share(first.map { it.third.size.toLong() })
        val fitted = first.mapNotNull { (kind, file, bytes) ->
            (if (most == null || bytes.size <= most) bytes else webp(kind, file, most))?.let { kind to it }
        }
        val names = PicturePlan.names(fitted.map { it.first })
        return MadeSet(fitted.mapIndexed { i, (_, bytes) -> Made(names[i], bytes) }, missing)
    }

    /** The line to [PictureDrawService], on the main thread. Its process may die under a shot: the next one starts it again. */
    private class Drawer(private val context: Context) : AutoCloseable {
        private var service: CompletableDeferred<Messenger>? = null
        private var answer: CompletableDeferred<String?>? = null
        private var asked = 0
        private var connection: ServiceConnection? = null
        private val main = Handler(Looper.getMainLooper())
        private val home = Messenger(Handler(Looper.getMainLooper()) { message ->
            // An answer to a shot that isn't waited for any more counts for nothing.
            if (message.arg1 == asked) answer?.complete(message.data.getString(PictureDrawService.PROBLEM))
            true
        })

        private class Answer(val problem: String?)

        /** Draws the shot [shot] of the plan in the file [plan] into [out]. What went wrong, or null. */
        suspend fun draw(plan: File, shot: Int, out: File): String? = withContext(Dispatchers.Main) {
            val to = withTimeoutOrNull(SHOT_MS) { connect().await() } ?: return@withContext "Kolahal couldn't start drawing"
            val waiting = CompletableDeferred<String?>()
            answer = waiting
            asked++
            val message = Message.obtain(null, PictureDrawService.DRAW, asked, 0).apply {
                replyTo = home
                data = Bundle().apply {
                    putString(PictureDrawService.PLAN, plan.path)
                    putInt(PictureDrawService.SHOT, shot)
                    putString(PictureDrawService.OUT, out.path)
                }
            }
            if (runCatching { to.send(message) }.isFailure) {
                disconnect()
                return@withContext STOPPED
            }
            val done = withTimeoutOrNull(SHOT_MS) { Answer(waiting.await()) }
            if (done == null) {
                disconnect()
                "it took too long"
            } else done.problem
        }

        private fun connect(): CompletableDeferred<Messenger> {
            service?.let { return it }
            val coming = CompletableDeferred<Messenger>()
            service = coming
            val made = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    coming.complete(Messenger(binder))
                }

                // Its process died: a shader, most likely.
                override fun onServiceDisconnected(name: ComponentName) {
                    if (connection !== this) return
                    disconnect()
                    answer?.complete(STOPPED)
                }
            }
            connection = made
            context.bindService(Intent(context, PictureDrawService::class.java), made, Context.BIND_AUTO_CREATE)
            return coming
        }

        private fun disconnect() {
            connection?.let { runCatching { context.unbindService(it) } }
            connection = null
            service = null
        }

        /** What closes it may be on another thread. */
        override fun close() {
            main.post { disconnect() }
        }

        private companion object {
            const val STOPPED = "Kolahal stopped while it drew it"
        }
    }
}
