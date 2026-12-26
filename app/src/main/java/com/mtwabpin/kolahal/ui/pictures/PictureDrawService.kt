// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.pictures.PicturePlan
import com.mtwabpin.kolahal.ui.theme.applyTermSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Draws the pictures of plugins, in the `:pictures` process, for [PictureMaker], which binds it. The theme, the font and every
 * setting are one for a process: in this one they are the defaults ([Config] reads no file here), with times on the 24-hour clock
 * and in English. So a picture looks the same on every phone, and home's own look doesn't change while one is drawn.
 *
 * Each message asks for one shot ([DRAW]): a plan's file, the shot's place in it, and the file for its picture, a PNG. The
 * answer says what went wrong, or nothing. A shader that brings this process down takes only its own picture with it.
 */
class PictureDrawService : Service() {
    private val scope = MainScope()
    private val one = Mutex()
    private var stage: PictureStage? = null
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what == DRAW) {
            // The message is Android's to use again once this returns.
            val asked = Bundle(message.data)
            val answer = message.replyTo
            val id = message.arg1
            scope.launch {
                val wrong = one.withLock { draw(asked) }
                runCatching {
                    answer?.send(Message.obtain(null, DRAW, id, 0).apply { data = Bundle().apply { putString(PROBLEM, wrong) } })
                }
            }
        }
        true
    })

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        scope.cancel()
        stage?.close()
        stage = null
        super.onDestroy()
    }

    /** Draws what [asked] says into its file. What went wrong, as a sentence's end, or null. */
    private suspend fun draw(asked: Bundle): String? = try {
        look()
        val plan = checkNotNull(withContext(Dispatchers.IO) { PicturePlan.decode(File(checkNotNull(asked.getString(PLAN))).readText()) }) { UNREADABLE }
        val shot = checkNotNull(plan.shots.getOrNull(asked.getInt(SHOT))) { UNREADABLE }
        val on = stage ?: PictureStage(this).also { stage = it }
        val picture = on.draw(plan, shot)
        withContext(Dispatchers.IO) {
            File(checkNotNull(asked.getString(OUT))).outputStream().use { check(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) { "the picture couldn't be written" } }
        }
        picture.recycle()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.message ?: "it can't be drawn"
    }

    /** The look of every picture. Set for each: Android puts the phone's language back when a setting of the phone changes. */
    private fun look() {
        Locale.setDefault(Locale.US)
        val config = Config.get(this)
        config.preview(Keys.CLOCK_24H, "on")
        applyTermSettings(this, config, dark = true)
    }

    internal companion object {
        const val DRAW = 1

        /** In a message: the file of the plan ([PicturePlan.encode]), which of its shots, and the file for the picture. */
        const val PLAN = "plan"
        const val SHOT = "shot"
        const val OUT = "out"

        /** In an answer: what went wrong, or null. */
        const val PROBLEM = "problem"

        private const val UNREADABLE = "what it shows can't be read"
    }
}
