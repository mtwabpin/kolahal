// LAST_UPDATED: [2026-12-23 Wed 10:58]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.graphics.Bitmap
import com.mtwabpin.kolahal.widgets.ShaderPicture

/**
 * What `shader.picture` needs of the screen's code, which draws it
 * ([com.mtwabpin.kolahal.ui.wallpaper.PluginPicture]).
 */
internal object PluginPictures {
    /** What a run gets instead of a picture on Android 12 and older, where there are no shaders. */
    const val NEEDS = "shader.picture needs Android 13"

    /** What drawing one came to: a picture, or in words why there is none. */
    sealed class Result {
        class Drawn(val bitmap: Bitmap) : Result()
        class Refused(val why: String) : Result()
    }

    /** Draws what a plugin asked for with the shader's code, on Android 13 and newer. It asks `cancelled` while it waits for the frame. */
    fun interface Drawer {
        fun draw(context: Context, plugin: String, asked: ShaderPicture, code: String, cancelled: () -> Boolean): Result
    }

    /**
     * Set as the :script process starts, by
     * [com.mtwabpin.kolahal.ui.wallpaper.PluginPictureProvider].
     */
    @Volatile
    var drawer: Drawer? = null
}
